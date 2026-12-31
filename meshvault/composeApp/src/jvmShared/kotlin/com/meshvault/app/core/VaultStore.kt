package com.meshvault.app.core

import java.io.File
import java.util.Base64

/**
 * Локальный сейф на диске (v0 формата — см. docs/meshvault/crypto.md, раздел «формат»).
 *
 *   <dataDir>/vault/header.json  — открытый заголовок: версия, KDF, соль, проверочный блок
 *   <dataDir>/vault/items.bin    — AES-256-GCM(json-подобный список записей)
 *
 * В заголовке нет ни PIN, ни ключа: он нужен, чтобы найти соль и проверить кандидат-ключ.
 * Записи пишутся атомарно (tmp + rename), чтобы обрыв не оставил полуфайл.
 */
class VaultStore(private val root: File = File(AppEnv.dataDir, "vault")) {

    private val headerFile = File(root, "header.json")
    private val itemsFile = File(root, "items.bin")

    fun exists(): Boolean = headerFile.exists()

    fun location(): String = root.absolutePath

    fun headerSummary(): String = if (exists()) headerFile.readText().replace("\n", "") else "сейф не создан"

    fun create(pin: String): VaultSession {
        require(pin.length >= MIN_PIN) { "PIN должен быть не короче $MIN_PIN цифр" }
        root.mkdirs()
        val salt = Crypto.randomBytes(16)
        val key = Crypto.deriveKey(pin, salt, Crypto.DEFAULT_ITERATIONS)
        val check = Crypto.seal(key, CHECK_PLAINTEXT.encodeToByteArray())
        val header = buildString {
            append("{\"v\":1,\"kdf\":\"").append(Crypto.KDF_NAME).append("\",")
            append("\"iter\":").append(Crypto.DEFAULT_ITERATIONS).append(',')
            append("\"salt\":\"").append(salt.b64()).append("\",")
            append("\"check\":\"").append(check.b64()).append("\"}")
        }
        writeAtomic(headerFile, header.encodeToByteArray())
        writeAtomic(itemsFile, Crypto.seal(key, "".encodeToByteArray()))
        return VaultSession(root, key)
    }

    fun unlock(pin: String): VaultSession? {
        if (!exists()) return null
        val header = headerFile.readText()
        val salt = header.field("salt").unb64()
        val iterations = header.field("iter").toIntOrNull() ?: Crypto.DEFAULT_ITERATIONS
        val key = Crypto.deriveKey(pin, salt, iterations)
        return try {
            Crypto.open(key, header.field("check").unb64())
            VaultSession(root, key)
        } catch (t: Throwable) {
            key.fill(0)
            null
        }
    }

    private fun writeAtomic(target: File, data: ByteArray) {
        val tmp = File(target.parentFile, target.name + ".tmp")
        tmp.writeBytes(data)
        if (target.exists() && !target.delete()) tmp.delete()
        if (!tmp.renameTo(target)) {
            target.writeBytes(data)
            tmp.delete()
        }
    }

    companion object {
        const val MIN_PIN = 4
        private const val CHECK_PLAINTEXT = "meshvault-check-v1"
    }
}

/** Открытая сессия: держит ключ в памяти и умеет читать/писать записи. */
class VaultSession internal constructor(private val root: File, private val key: ByteArray) {

    private val itemsFile = File(root, "items.bin")

    fun items(): List<VaultItem> = decode(String(Crypto.open(key, itemsFile.readBytes())))

    fun add(title: String, kind: VaultKind, sizeText: String = "—"): VaultItem {
        val item = VaultItem(
            id = Crypto.randomBytes(8).b64(),
            title = title.trim().ifEmpty { "Без названия" },
            kind = kind,
            sizeText = sizeText,
            addedAt = System.currentTimeMillis(),
        )
        persist(items() + item)
        return item
    }

    fun remove(id: String) {
        persist(items().filterNot { it.id == id })
    }

    fun count(): Int = items().size

    fun close() = key.fill(0)

    private fun persist(list: List<VaultItem>) {
        val plain = encode(list).encodeToByteArray()
        val sealed = Crypto.seal(key, plain)
        plain.fill(0)
        val tmp = File(root, "items.bin.tmp")
        tmp.writeBytes(sealed)
        if (itemsFile.exists() && !itemsFile.delete()) tmp.delete()
        if (!tmp.renameTo(itemsFile)) {
            itemsFile.writeBytes(sealed)
            tmp.delete()
        }
    }

    /** Формат записи: поля через '|', каждое поле в base64 → никаких проблем с разделителями. */
    private fun encode(list: List<VaultItem>): String = list.joinToString("\n") { item ->
        listOf(item.id, item.title, item.kind.name, item.sizeText, item.addedAt.toString())
            .joinToString("|") { it.encodeB64() }
    }

    private fun decode(raw: String): List<VaultItem> = raw.lineSequence()
        .filter { it.isNotBlank() }
        .mapNotNull { line ->
            val parts = line.split("|").map { it.decodeB64() }
            if (parts.size < 5) return@mapNotNull null
            val kind = runCatching { VaultKind.valueOf(parts[2]) }.getOrDefault(VaultKind.DOC)
            VaultItem(
                id = parts[0],
                title = parts[1],
                kind = kind,
                sizeText = parts[3],
                addedAt = parts[4].toLongOrNull() ?: 0L,
            )
        }
        .toList()
}

private fun ByteArray.b64(): String = Base64.getEncoder().encodeToString(this)
private fun String.unb64(): ByteArray = Base64.getDecoder().decode(this)
private fun String.encodeB64(): String = Base64.getEncoder().encodeToString(encodeToByteArray())
private fun String.decodeB64(): String = String(Base64.getDecoder().decode(this))

private fun String.field(name: String): String =
    Regex("\"$name\"\\s*:\\s*\"?([^\",}]+)\"?").find(this)?.groupValues?.get(1)?.trim()
        ?: error("в заголовке сейфа нет поля '$name'")
