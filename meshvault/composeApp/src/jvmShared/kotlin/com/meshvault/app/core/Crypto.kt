package com.meshvault.app.core

import java.nio.ByteBuffer
import java.security.SecureRandom
import java.util.Base64
import javax.crypto.Cipher
import javax.crypto.Mac
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec
import org.bouncycastle.crypto.generators.Argon2BytesGenerator
import org.bouncycastle.crypto.params.Argon2Parameters

/**
 * Крипто-ядро MeshVault v1.
 *
 * Модель (см. docs/meshvault/crypto.md):
 *   PIN --Argon2id--> master(32B) --HKDF--> K_content / K_meta / K_addr / K_thumb
 *
 * Чанки адресуются по содержимому: addr = HMAC(K_addr, plaintext), поэтому одинаковые
 * куски файлов не дублируются в хранилище. Ключ и nonce чанка выводятся из его addr
 * (конвергентное шифрование): один и тот же plaintext всегда даёт один и тот же блоб,
 * а разные — разные. Для чужого облака это просто случайные объекты.
 */
object Crypto {

    const val ARGON2 = "argon2id"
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

    // ── KDF ────────────────────────────────────────────────────────────────

    fun argon2id(pin: String, salt: ByteArray, memoryKiB: Int, iterations: Int, parallelism: Int): ByteArray {
        val params = Argon2Parameters.Builder(Argon2Parameters.ARGON2_id)
            .withVersion(Argon2Parameters.ARGON2_VERSION_13)
            .withIterations(iterations)
            .withMemoryAsKB(memoryKiB)
            .withParallelism(parallelism)
            .withSalt(salt)
            .build()
        val generator = Argon2BytesGenerator().apply { init(params) }
        val out = ByteArray(KEY_BYTES)
        generator.generateBytes(pin.encodeToByteArray(), out)
        return out
    }

    /** Нужен только для сейфов, созданных первой версией приложения (kdf=pbkdf2-sha256). */
    fun pbkdf2(pin: String, salt: ByteArray, iterations: Int): ByteArray {
        val spec = PBEKeySpec(pin.toCharArray(), salt, iterations, KEY_BYTES * 8)
        return try {
            SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256").generateSecret(spec).encoded
        } finally {
            spec.clearPassword()
        }
    }

    // ── HKDF / HMAC ────────────────────────────────────────────────────────

    fun hmac(key: ByteArray, data: ByteArray): ByteArray {
        val mac = Mac.getInstance("HmacSHA256")
        mac.init(SecretKeySpec(key, "HmacSHA256"))
        return mac.doFinal(data)
    }

    /** HKDF-SHA256 (extract c нулевой солью + expand с текстовой меткой). */
    fun hkdf(ikm: ByteArray, label: String, length: Int): ByteArray {
        val prk = hmac(ByteArray(32), ikm)
        val info = label.encodeToByteArray()
        val out = ByteArray(length)
        var block = ByteArray(0)
        var counter = 1
        var offset = 0
        while (offset < length) {
            val input = ByteArray(block.size + info.size + 1)
            System.arraycopy(block, 0, input, 0, block.size)
            System.arraycopy(info, 0, input, block.size, info.size)
            input[input.size - 1] = counter.toByte()
            block = hmac(prk, input)
            val take = minOf(length - offset, block.size)
            System.arraycopy(block, 0, out, offset, take)
            offset += take
            counter++
        }
        return out
    }

    // ── AEAD ───────────────────────────────────────────────────────────────

    fun seal(key: ByteArray, plaintext: ByteArray, aad: ByteArray? = null): ByteArray {
        val nonce = randomBytes(GCM_NONCE)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        if (aad != null) cipher.updateAAD(aad)
        return nonce + cipher.doFinal(plaintext)
    }

    fun open(key: ByteArray, sealed: ByteArray, aad: ByteArray? = null): ByteArray {
        require(sealed.size >= GCM_NONCE + GCM_TAG_BYTES) { "ciphertext too short" }
        val nonce = sealed.copyOfRange(0, GCM_NONCE)
        val body = sealed.copyOfRange(GCM_NONCE, sealed.size)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.DECRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        if (aad != null) cipher.updateAAD(aad)
        return cipher.doFinal(body)
    }

    // ── контентные чанки (конвергентное шифрование) ─────────────────────────

    /** Адрес чанка: 22 символа base64url (132 бита) от HMAC(K_addr, plaintext). */
    fun address(addrKey: ByteArray, plaintext: ByteArray): String =
        Base64.getUrlEncoder().withoutPadding().encodeToString(hmac(addrKey, plaintext)).take(22)

    private fun chunkKey(contentKey: ByteArray, address: String): ByteArray =
        hkdf(contentKey, "meshvault/v1/chunk-key/$address", 32)

    private fun chunkNonce(contentKey: ByteArray, address: String): ByteArray =
        hkdf(contentKey, "meshvault/v1/chunk-nonce/$address", GCM_NONCE)

    fun sealByAddress(contentKey: ByteArray, address: String, plaintext: ByteArray): ByteArray {
        val key = chunkKey(contentKey, address)
        val nonce = chunkNonce(contentKey, address)
        val aad = address.encodeToByteArray()
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(Cipher.ENCRYPT_MODE, SecretKeySpec(key, "AES"), GCMParameterSpec(GCM_TAG_BITS, nonce))
        cipher.updateAAD(aad)
        val body = cipher.doFinal(plaintext)
        key.fill(0)
        return nonce + body
    }

    fun openByAddress(contentKey: ByteArray, address: String, sealed: ByteArray): ByteArray {
        require(sealed.size >= GCM_NONCE + GCM_TAG_BYTES) { "chunk too short" }
        val key = chunkKey(contentKey, address)
        val cipher = Cipher.getInstance("AES/GCM/NoPadding")
        cipher.init(
            Cipher.DECRYPT_MODE,
            SecretKeySpec(key, "AES"),
            GCMParameterSpec(GCM_TAG_BITS, sealed.copyOfRange(0, GCM_NONCE)),
        )
        cipher.updateAAD(address.encodeToByteArray())
        val plain = cipher.doFinal(sealed.copyOfRange(GCM_NONCE, sealed.size))
        key.fill(0)
        return plain
    }

    // ── утилиты ────────────────────────────────────────────────────────────

    fun b64(bytes: ByteArray): String = Base64.getEncoder().encodeToString(bytes)
    fun unb64(text: String): ByteArray = Base64.getDecoder().decode(text)

    fun counterNonce(prefix: ByteArray, counter: Long): ByteArray {
        val buf = ByteBuffer.allocate(8)
        buf.putLong(counter)
        return prefix + buf.array()
    }
}
