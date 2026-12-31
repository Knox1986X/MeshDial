package com.meshvault.app.core

import java.io.File

/**
 * Локальный сейф v1.
 *
 *   <dataDir>/vault/header.json            открытый заголовок: KDF, параметры, соль, check
 *   <dataDir>/vault/manifest.bin          AES-256-GCM(K_meta): список записей и адреса чанков
 *   <dataDir>/vault/blobs/<2>/<addr>.bin  шифрованные чанки по 1 МиБ
 *   <dataDir>/vault/thumbs/<2>/<addr>.bin шифрованные превью
 *
 * Записи и манифест пишутся атомарно (tmp + rename). Ключи живут только в памяти сессии.
 */
data class KdfParams(
    val memoryKiB: Int = 16 * 1024,
    val iterations: Int = 3,
    val parallelism: Int = 1,
    val salt: ByteArray = ByteArray(0),
) {
    companion object {
        fun fresh() = KdfParams(salt = Crypto.randomBytes(16))
    }
}

internal class Keys(
    private val content: ByteArray,
    val meta: ByteArray,
    private val addr: ByteArray,
    private val thumb: ByteArray,
) {
    fun address(plain: ByteArray): String = Crypto.address(addr, plain)

    fun sealChunk(address: String, plain: ByteArray): ByteArray =
        Crypto.sealByAddress(content, address, plain)

    fun openChunk(address: String, sealed: ByteArray): ByteArray =
        Crypto.openByAddress(content, address, sealed)

    fun sealThumb(address: String, plain: ByteArray): ByteArray =
        Crypto.sealByAddress(thumb, address, plain)

    fun openThumb(address: String, sealed: ByteArray): ByteArray =
        Crypto.openByAddress(thumb, address, sealed)

    fun wipe() {
        content.fill(0)
        meta.fill(0)
        addr.fill(0)
        thumb.fill(0)
    }

    companion object {
        fun derive(master: ByteArray) = Keys(
            content = Crypto.hkdf(master, "meshvault/v1/content", 32),
            meta = Crypto.hkdf(master, "meshvault/v1/meta", 32),
            addr = Crypto.hkdf(master, "meshvault/v1/addr", 32),
            thumb = Crypto.hkdf(master, "meshvault/v1/thumb", 32),
        )
    }
}

data class VaultStats(val files: Int, val blobs: Int, val bytes: Long)

class VaultStore(
    private val root: File = File(AppEnv.dataDir, "vault"),
    private val kdf: KdfParams = KdfParams.fresh(),
) {

    private val headerFile = File(root, "header.json")
    private val manifestFile = File(root, "manifest.bin")
    private val blobsDir = File(root, "blobs")
    private val thumbsDir = File(root, "thumbs")

    fun exists(): Boolean = headerFile.exists()

    fun location(): String = root.absolutePath

    fun headerSummary(): String = if (exists()) headerFile.readText().trim() else "сейф не создан"

    fun create(pin: String): VaultSession {
        require(pin.length >= MIN_PIN) { "PIN должен быть не короче $MIN_PIN цифр" }
        root.mkdirs()
        blobsDir.mkdirs()
        thumbsDir.mkdirs()

        val salt = if (kdf.salt.isNotEmpty()) kdf.salt else Crypto.randomBytes(16)
        val master = Crypto.argon2id(pin, salt, kdf.memoryKiB, kdf.iterations, kdf.parallelism)
        val keys = Keys.derive(master)
        master.fill(0)

        val check = Crypto.seal(keys.meta, CHECK_PLAINTEXT.encodeToByteArray())
        val header = buildString {
            append("{\"v\":2,\"kdf\":\"").append(Crypto.ARGON2).append("\",")
            append("\"m\":").append(kdf.memoryKiB).append(',')
            append("\"t\":").append(kdf.iterations).append(',')
            append("\"p\":").append(kdf.parallelism).append(',')
            append("\"salt\":\"").append(Crypto.b64(salt)).append("\",")
            append("\"check\":\"").append(Crypto.b64(check)).append("\"}")
        }
        writeAtomic(headerFile, header.encodeToByteArray())
        writeAtomic(manifestFile, Crypto.seal(keys.meta, "".encodeToByteArray()))
        return VaultSession(root, keys)
    }

    fun unlock(pin: String): VaultSession? {
        if (!exists()) return null
        val header = headerFile.readText()
        val salt = header.field("salt").let(Crypto::unb64)
        val master = when (header.field("kdf")) {
            Crypto.ARGON2 -> Crypto.argon2id(
                pin,
                salt,
                header.field("m").toIntOrNull() ?: 16384,
                header.field("t").toIntOrNull() ?: 3,
                header.field("p").toIntOrNull() ?: 1,
            )
            // Совместимость с сейфами, созданными первой сборкой.
            else -> Crypto.pbkdf2(pin, salt, header.field("iter").toIntOrNull() ?: 200_000)
        }
        val keys = Keys.derive(master)
        master.fill(0)
        return try {
            Crypto.open(keys.meta, header.field("check").let(Crypto::unb64))
            VaultSession(root, keys)
        } catch (t: Throwable) {
            keys.wipe()
            null
        }
    }

    companion object {
        const val MIN_PIN = 4
        private const val CHECK_PLAINTEXT = "meshvault-check-v1"
    }
}

/** Открытая сессия: ключи в памяти, работа с манифестом и блобами. */
class VaultSession internal constructor(private val root: File, private val keys: Keys) {

    private val manifestFile = File(root, "manifest.bin")
    private val blobsDir = File(root, "blobs")
    private val thumbsDir = File(root, "thumbs")

    // ── чтение ─────────────────────────────────────────────────────────────

    fun items(): List<FileMeta> = decode(readManifest()).sortedByDescending { it.addedAt }

    fun stats(): VaultStats {
        val blobFiles = if (blobsDir.exists()) blobsDir.walkTopDown().filter { it.isFile }.toList() else emptyList()
        return VaultStats(
            files = items().size,
            blobs = blobFiles.size,
            bytes = blobFiles.sumOf { it.length() },
        )
    }

    fun readFile(meta: FileMeta): ByteArray {
        val out = java.io.ByteArrayOutputStream()
        meta.chunks.forEach { addr ->
            val path = blobPath(addr)
            if (!path.exists()) error("чанк ${addr.take(6)}… не найден в локальном хранилище")
            val plain = keys.openChunk(addr, path.readBytes())
            // Проверка адреса: защита от подмены одного чанка другим.
            if (keys.address(plain) != addr) error("чанк ${addr.take(6)}… повреждён")
            out.write(plain)
        }
        return out.toByteArray()
    }

    fun readFile(id: String): ByteArray {
        val meta = items().firstOrNull { it.id == id } ?: error("запись не найдена")
        return readFile(meta)
    }

    fun readThumb(meta: FileMeta): ByteArray? {
        val addr = meta.thumb ?: return null
        val path = thumbPath(addr)
        if (!path.exists()) return null
        return keys.openThumb(addr, path.readBytes())
    }

    fun readThumb(id: String): ByteArray? = items().firstOrNull { it.id == id }?.let { readThumb(it) }

    // ── запись ─────────────────────────────────────────────────────────────

    fun putRecord(title: String, kind: VaultKind, note: String = ""): FileMeta {
        val entry = FileMeta(
            id = newId(),
            title = title.trim().ifEmpty { "Без названия" },
            kind = kind,
            size = 0,
            addedAt = System.currentTimeMillis(),
            chunks = emptyList(),
            thumb = null,
            mime = "text/plain",
            note = note,
        )
        persist(items() + entry)
        return entry
    }

    fun putFile(
        title: String,
        kind: VaultKind,
        bytes: ByteArray,
        thumbnail: ByteArray? = null,
    ): FileMeta {
        val addresses = ArrayList<String>()
        var offset = 0
        while (offset < bytes.size) {
            val end = minOf(offset + CHUNK_SIZE, bytes.size)
            val plain = bytes.copyOfRange(offset, end)
            val addr = keys.address(plain)
            val path = blobPath(addr)
            if (!path.exists()) {
                path.parentFile?.mkdirs()
                writeAtomic(path, keys.sealChunk(addr, plain))
            }
            addresses += addr
            offset = end
        }

        val thumbAddr = thumbnail?.let { thumb ->
            val addr = keys.address(thumb)
            val path = thumbPath(addr)
            if (!path.exists()) {
                path.parentFile?.mkdirs()
                writeAtomic(path, keys.sealThumb(addr, thumb))
            }
            addr
        }

        val entry = FileMeta(
            id = newId(),
            title = title.trim().ifEmpty { "Без названия" },
            kind = kind,
            size = bytes.size.toLong(),
            addedAt = System.currentTimeMillis(),
            chunks = addresses,
            thumb = thumbAddr,
            mime = guessMime(title),
        )
        persist(items() + entry)
        return entry
    }

    fun remove(id: String) {
        persist(items().filterNot { it.id == id })
        gc()
    }

    /** Удаляет блобы и превью, на которые больше не ссылается ни одна запись. */
    fun gc() {
        val entries = items()
        val liveBlobs = entries.flatMap { it.chunks }.toSet()
        val liveThumbs = entries.mapNotNull { it.thumb }.toSet()
        blobsDir.walkTopDown().filter { it.isFile }.forEach { file ->
            if (file.nameWithoutExtension !in liveBlobs) file.delete()
        }
        thumbsDir.walkTopDown().filter { it.isFile }.forEach { file ->
            if (file.nameWithoutExtension !in liveThumbs) file.delete()
        }
    }

    fun close() = keys.wipe()

    // ── внутренности ───────────────────────────────────────────────────────

    private fun newId(): String = Crypto.b64(Crypto.randomBytes(9)).replace("+", "-").replace("/", "_")

    private fun blobPath(addr: String) = File(File(blobsDir, addr.take(2)), "$addr.bin")

    private fun thumbPath(addr: String) = File(File(thumbsDir, addr.take(2)), "$addr.bin")

    private fun readManifest(): String = try {
        Crypto.open(keys.meta, manifestFile.readBytes()).decodeToString()
    } catch (t: Throwable) {
        error("манифест сейфа повреждён или изменён: ${t.message}")
    }

    private fun persist(list: List<FileMeta>) {
        val plain = encode(list).encodeToByteArray()
        val sealed = Crypto.seal(keys.meta, plain)
        plain.fill(0)
        writeAtomic(manifestFile, sealed)
    }

    private fun encode(list: List<FileMeta>): String = list.joinToString("\n") { entry ->
        listOf(
            entry.id,
            entry.title,
            entry.kind.name,
            entry.size.toString(),
            entry.addedAt.toString(),
            entry.chunks.joinToString(","),
            entry.thumb ?: "",
            entry.mime,
            entry.note,
        ).joinToString("|") { Crypto.b64(it.encodeToByteArray()) }
    }

    private fun decode(raw: String): List<FileMeta> = raw.lineSequence()
        .filter { it.isNotBlank() }
        .mapNotNull { line ->
            val parts = line.split("|").map { String(Crypto.unb64(it)) }
            if (parts.size < 9) return@mapNotNull null
            FileMeta(
                id = parts[0],
                title = parts[1],
                kind = runCatching { VaultKind.valueOf(parts[2]) }.getOrDefault(VaultKind.DOC),
                size = parts[3].toLongOrNull() ?: 0L,
                addedAt = parts[4].toLongOrNull() ?: 0L,
                chunks = parts[5].split(",").filter { it.isNotBlank() },
                thumb = parts[6].ifBlank { null },
                mime = parts[7],
                note = parts[8],
            )
        }
        .toList()

    companion object {
        /** 1 МиБ: компромисс между случайным доступом, памятью на T606 и оверхедом на чанк. */
        const val CHUNK_SIZE = 1 shl 20
    }
}

internal fun writeAtomic(target: File, data: ByteArray) {
    target.parentFile?.mkdirs()
    val tmp = File(target.parentFile, target.name + ".tmp")
    tmp.writeBytes(data)
    if (target.exists() && !target.delete()) tmp.delete()
    if (!tmp.renameTo(target)) {
        target.writeBytes(data)
        tmp.delete()
    }
}

internal fun String.field(name: String): String =
    Regex("\"$name\"\\s*:\\s*\"?([^\",}]+)\"?").find(this)?.groupValues?.get(1)?.trim()
        ?: error("в заголовке сейфа нет поля '$name'")
