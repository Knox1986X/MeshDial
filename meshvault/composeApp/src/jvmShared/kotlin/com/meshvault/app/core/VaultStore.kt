package com.meshvault.app.core

import java.io.File

/**
 * Локальный сейф v1.
 *
 *   <dataDir>/vault/header.json            открытый заголовок: KDF, параметры, соль, check
 *   <dataDir>/vault/manifest.bin          AES-256-GCM(K_meta): записи + tombstones
 *   <dataDir>/vault/blobs/<2>/<addr>.bin  шифрованные чанки по 1 МиБ
 *   <dataDir>/vault/thumbs/<2>/<addr>.bin шифрованные превью
 *   <dataDir>/vault/cloud.cfg             настройки облака (зашифрованы K_meta)
 *
 * Манифест — это состояние для слияния: записи и «надгробия» удалённых записей
 * (id → время удаления). Слияние двух устройств: запись побеждает по updatedAt,
 * удаление скрывает запись, если случилось позже последнего изменения.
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

internal data class VaultState(
    val entries: List<FileMeta>,
    val tombstones: Map<String, Long>,
)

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

    fun headerBytes(): ByteArray = headerFile.readBytes()

    /** Присоединиться к существующему сейфу: берём заголовок из облака до разблокировки. */
    fun adoptHeader(bytes: ByteArray) {
        writeAtomic(headerFile, bytes)
    }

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
        val salt = Crypto.unb64(header.field("salt"))
        val master = when (header.field("kdf")) {
            Crypto.ARGON2 -> Crypto.argon2id(
                pin,
                salt,
                header.field("m").toIntOrNull() ?: 16384,
                header.field("t").toIntOrNull() ?: 3,
                header.field("p").toIntOrNull() ?: 1,
            )
            // Совместимость с сейфами первой сборки.
            else -> Crypto.pbkdf2(pin, salt, header.field("iter").toIntOrNull() ?: 200_000)
        }
        val keys = Keys.derive(master)
        master.fill(0)
        return try {
            Crypto.open(keys.meta, Crypto.unb64(header.field("check")))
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

/** Открытая сессия: ключи в памяти, работа с состоянием, блобами и настройками облака. */
class VaultSession internal constructor(private val root: File, private val keys: Keys) {

    private val manifestFile = File(root, "manifest.bin")
    private val cloudConfigFile = File(root, "cloud.cfg")
    private val blobsDir = File(root, "blobs")
    private val thumbsDir = File(root, "thumbs")

    // ── чтение ─────────────────────────────────────────────────────────────

    fun items(): List<FileMeta> = state().entries.sortedByDescending { it.addedAt }

    fun stats(): VaultStats {
        val blobFiles = if (blobsDir.exists()) blobsDir.walkTopDown().filter { it.isFile }.toList() else emptyList()
        return VaultStats(
            files = state().entries.size,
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
        val now = System.currentTimeMillis()
        val entry = FileMeta(
            id = newId(),
            title = title.trim().ifEmpty { "Без названия" },
            kind = kind,
            size = 0,
            addedAt = now,
            updatedAt = now,
            chunks = emptyList(),
            thumb = null,
            mime = "text/plain",
            note = note,
        )
        val current = state()
        save(current.copy(entries = current.entries + entry))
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

        val now = System.currentTimeMillis()
        val entry = FileMeta(
            id = newId(),
            title = title.trim().ifEmpty { "Без названия" },
            kind = kind,
            size = bytes.size.toLong(),
            addedAt = now,
            updatedAt = now,
            chunks = addresses,
            thumb = thumbAddr,
            mime = guessMime(title),
        )
        val current = state()
        save(current.copy(entries = current.entries + entry))
        return entry
    }

    fun remove(id: String) {
        val current = state()
        val tombstones = current.tombstones.toMutableMap()
        tombstones[id] = System.currentTimeMillis()
        save(
            VaultState(
                entries = current.entries.filterNot { it.id == id },
                tombstones = tombstones,
            ),
        )
        gc()
    }

    /** Удаляет блобы и превью, на которые больше не ссылается ни одна запись. */
    fun gc() {
        val entries = state().entries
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

    // ── синхронизация ──────────────────────────────────────────────────────

    /** Зашифрованный манифест — то, что уезжает в облако. */
    fun exportManifest(): ByteArray {
        if (!manifestFile.exists()) save(VaultState(emptyList(), emptyMap()))
        return manifestFile.readBytes()
    }

    /** Зашифрованный манифест другого устройства: расшифровать, слить, сохранить. */
    fun mergeRemote(cipher: ByteArray): Int {
        val remoteText = try {
            Crypto.open(keys.meta, cipher).decodeToString()
        } catch (t: Throwable) {
            return 0 // чужой/битый манифест — молча игнорируем, синк продолжается
        }
        if (remoteText.isBlank()) return 0
        val local = state()
        val remote = decodeState(remoteText)
        val merged = merge(local, remote)
        val changed = countChanges(local, merged)
        if (changed > 0) save(merged)
        return changed
    }

    fun tombstones(): Map<String, Long> = state().tombstones

    fun hasBlob(addr: String): Boolean = blobPath(addr).exists()

    fun blobBytes(addr: String): ByteArray? =
        blobPath(addr).takeIf { it.exists() }?.readBytes()

    fun putBlob(addr: String, cipher: ByteArray) {
        val path = blobPath(addr)
        if (!path.exists()) writeAtomic(path, cipher)
    }

    fun hasThumb(addr: String): Boolean = thumbPath(addr).exists()

    fun thumbBytes(addr: String): ByteArray? =
        thumbPath(addr).takeIf { it.exists() }?.readBytes()

    fun putThumb(addr: String, cipher: ByteArray) {
        val path = thumbPath(addr)
        if (!path.exists()) writeAtomic(path, cipher)
    }

    fun saveCloudConfig(text: String) {
        writeAtomic(cloudConfigFile, Crypto.seal(keys.meta, text.encodeToByteArray()))
    }

    fun loadCloudConfig(): String? = try {
        if (cloudConfigFile.exists()) {
            Crypto.open(keys.meta, cloudConfigFile.readBytes()).decodeToString()
        } else {
            null
        }
    } catch (t: Throwable) {
        null
    }

    // ── внутренности ───────────────────────────────────────────────────────

    private fun newId(): String = Crypto.b64(Crypto.randomBytes(9)).replace("+", "-").replace("/", "_")

    private fun blobPath(addr: String) = File(File(blobsDir, addr.take(2)), "$addr.bin")

    private fun thumbPath(addr: String) = File(File(thumbsDir, addr.take(2)), "$addr.bin")

    private fun state(): VaultState {
        // Новое устройство присоединяется к сейфу, имея только заголовок: манифеста ещё нет.
        if (!manifestFile.exists()) return VaultState(emptyList(), emptyMap())
        return try {
            val raw = Crypto.open(keys.meta, manifestFile.readBytes()).decodeToString()
            decodeState(raw)
        } catch (t: Throwable) {
            error("манифест сейфа повреждён или изменён: ${t.message}")
        }
    }

    private fun save(next: VaultState) {
        val plain = encodeState(next).encodeToByteArray()
        val sealed = Crypto.seal(keys.meta, plain)
        plain.fill(0)
        writeAtomic(manifestFile, sealed)
    }

    private fun decodeState(raw: String): VaultState {
        val entries = ArrayList<FileMeta>()
        val tombstones = HashMap<String, Long>()
        raw.lineSequence().filter { it.isNotBlank() }.forEach { line ->
            when {
                line.startsWith("t|") -> {
                    val parts = line.split("|")
                    if (parts.size >= 3) {
                        val id = String(Crypto.unb64(parts[1]))
                        val ts = parts[2].toLongOrNull() ?: 0L
                        tombstones[id] = ts
                    }
                }
                line.startsWith("e|") -> parseEntry(line.removePrefix("e|"))?.let { entries += it }
                else -> parseEntry(line)?.let { entries += it } // формат первой сборки
            }
        }
        return VaultState(entries, tombstones)
    }

    private fun parseEntry(payload: String): FileMeta? {
        val parts = payload.split("|").map { String(Crypto.unb64(it)) }
        if (parts.size < 9) return null
        val addedAt = parts[4].toLongOrNull() ?: 0L
        // legacy-формат: id|title|kind|size|addedAt|chunks|thumb|mime|note
        val updatedAt = if (parts.size >= 10) parts[5].toLongOrNull() ?: addedAt else addedAt
        val shift = if (parts.size >= 10) 1 else 0
        return FileMeta(
            id = parts[0],
            title = parts[1],
            kind = runCatching { VaultKind.valueOf(parts[2]) }.getOrDefault(VaultKind.DOC),
            size = parts[3].toLongOrNull() ?: 0L,
            addedAt = addedAt,
            updatedAt = updatedAt,
            chunks = parts[5 + shift].split(",").filter { it.isNotBlank() },
            thumb = parts[6 + shift].ifBlank { null },
            mime = parts[7 + shift],
            note = parts[8 + shift],
        )
    }

    private fun encodeState(next: VaultState): String = buildString {
        next.entries.forEach { entry ->
            val fields = listOf(
                entry.id,
                entry.title,
                entry.kind.name,
                entry.size.toString(),
                entry.addedAt.toString(),
                entry.updatedAt.toString(),
                entry.chunks.joinToString(","),
                entry.thumb ?: "",
                entry.mime,
                entry.note,
            ).joinToString("|") { Crypto.b64(it.encodeToByteArray()) }
            append("e|").append(fields).append('\n')
        }
        next.tombstones.forEach { (id, ts) ->
            append("t|").append(Crypto.b64(id.encodeToByteArray())).append('|').append(ts).append('\n')
        }
    }

    private fun merge(local: VaultState, remote: VaultState): VaultState {
        val byId = LinkedHashMap<String, FileMeta>()
        (local.entries + remote.entries).forEach { entry ->
            val existing = byId[entry.id]
            if (existing == null || entry.updatedAt > existing.updatedAt) byId[entry.id] = entry
        }
        val tombstones = HashMap<String, Long>()
        (local.tombstones.keys + remote.tombstones.keys).forEach { id ->
            val a = local.tombstones[id] ?: 0L
            val b = remote.tombstones[id] ?: 0L
            tombstones[id] = maxOf(a, b)
        }
        val visible = byId.values.filter { entry -> (tombstones[entry.id] ?: 0L) < entry.updatedAt }
        return VaultState(visible, tombstones)
    }

    private fun countChanges(before: VaultState, after: VaultState): Int {
        val beforeIds = before.entries.associateBy { it.id }
        val afterIds = after.entries.associateBy { it.id }
        var changed = 0
        afterIds.forEach { (id, entry) ->
            val old = beforeIds[id]
            if (old == null || old.updatedAt != entry.updatedAt) changed++
        }
        changed += beforeIds.keys.count { it !in afterIds }
        return changed
    }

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
