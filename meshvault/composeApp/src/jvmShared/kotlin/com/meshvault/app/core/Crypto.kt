package com.meshvault.app.core

import java.security.SecureRandom
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Крипто-примитивы скелета MeshVault.
 *
 * ВАЖНО (см. docs/meshvault/crypto.md):
 *  - здесь PBKDF2-HMAC-SHA256 как временная замена Argon2id: PBKDF2 есть в любом JVM/Android
 *    без внешних зависимостей, поэтому скелет собирается где угодно. В M1 заменяется на
 *    Argon2id (BouncyCastle) с калибровкой параметров — формат заголовка это уже предусматривает
 *    (поле "kdf").
 *  - AES-256-GCM — целевой контентный примитив и остаётся как есть.
 */
object Crypto {

    const val KDF_NAME = "pbkdf2-sha256"
    const val DEFAULT_ITERATIONS = 200_000
    private const val KEY_BYTES = 32
    private const val GCM_NONCE = 12
    private const val GCM_TAG_BITS = 128
    private const val GCM_TAG_BYTES = 16

    private val random = SecureRandom()

    fun randomBytes(size: Int): ByteArray {
        val out = ByteArray(size)
        random.nextBytes(out)
        return out
    }

    fun deriveKey(pin: String, salt: ByteArray, iterations: Int = DEFAULT_ITERATIONS): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    /** nonce || ciphertext || tag */
    fun seal(key: ByteArray, plaintext: ByteArray): ByteArray {
        val nonce = randomBytes(GCM_NONCE)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        return nonce + cipher.doFinal(plaintext)
    }

    /** Бросает AEADBadTagException, если ключ неверный или данные изменены. */
    fun open(key: ByteArray, sealed: ByteArray): ByteArray {
        require(sealed.size >= GCM_NONCE + GCM_TAG_BYTES) { "ciphertext too short" }
        val nonce = sealed.copyOfRange(0, GCM_NONCE)
        val body = sealed.copyOfRange(GCM_NONCE, sealed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        return cipher.doFinal(body)
    }
}
