package com.meshvault.app.core

data class SyncReport(
    val mergedEntries: Int = 0,
    val pulledBlobs: Int = 0,
    val pushedBlobs: Int = 0,
    val durationMs: Long = 0,
) {
    fun summary(): String = buildString {
        append("слито записей: ").append(mergedEntries)
        append(" · скачано блобов: ").append(pulledBlobs)
        append(" · выгружено: ").append(pushedBlobs)
        append(" · ").append(durationMs).append(" мс")
    }
}

/**
 * Двусторонняя синхронизация одного сейфа через облако.
 *
 * Схема в облаке:
 *   header.json              — заголовок сейфа (нужен, чтобы второе устройство вошло с тем же PIN)
 *   manifests/<device>.man   — состояние конкретного устройства (entries + tombstones)
 *   blobs/<addr>.bin         — шифрованные чанки
 *   thumbs/<addr>.bin        — шифрованные превью
 *
 * Почему «манифест на устройство», а не один общий файл: никаких блокировок и «кто последний
 * записал, тот и прав» на уровне файла. Устройства пишут каждый в свой файл, а состояние
 * собирается слиянием (см. VaultSession.mergeRemote). Конфликт одной записи решается по updatedAt.
 */
class SyncEngine(
    private val store: VaultStore,
    private val session: VaultSession,
    private val cloud: CloudBackend,
    private val deviceId: String,
) {

    fun sync(): SyncReport {
        val started = System.currentTimeMillis()
        cloud.probe()

        // 1. Заголовок: если облако пустое — публикуем свой, иначе второе устройство не войдёт.
        if (cloud.download(HEADER) == null) {
            cloud.upload(HEADER, store.headerBytes())
        }

        // 2. Сливаем манифесты других устройств (свой не трогаем).
        var merged = 0
        val ownManifest = manifestPath()
        cloud.list(MANIFESTS).filter { it.path != ownManifest }.forEach { remote ->
            cloud.download(remote.path)?.let { merged += session.mergeRemote(it) }
        }

        // 3. Индекс удалённых объектов (один листинг на тип, а не запрос на файл).
        val remoteBlobs = cloud.list(BLOBS).map { it.path.substringAfterLast('/') }.toSet()
        val remoteThumbs = cloud.list(THUMBS).map { it.path.substringAfterLast('/') }.toSet()

        val entries = session.items()

        // 4. Тянем недостающее локально.
        var pulled = 0
        entries.forEach { entry ->
            entry.chunks.forEach { addr ->
                val name = "$addr.bin"
                if (!session.hasBlob(addr) && name in remoteBlobs) {
                    cloud.download("$BLOBS/$name")?.let { session.putBlob(addr, it); pulled++ }
                }
            }
            entry.thumb?.let { addr ->
                val name = "$addr.bin"
                if (!session.hasThumb(addr) && name in remoteThumbs) {
                    cloud.download("$THUMBS/$name")?.let { session.putThumb(addr, it); pulled++ }
                }
            }
        }

        // 5. Выгружаем то, чего в облаке нет. alreadyUploaded нужен, потому что один и тот же
        //    чанк может встречаться в нескольких записях (дедупликация по адресу).
        var pushed = 0
        val alreadyUploaded = HashSet<String>()
        entries.forEach { entry ->
            entry.chunks.forEach { addr ->
                val name = "$addr.bin"
                if (name !in remoteBlobs && alreadyUploaded.add(name)) {
                    session.blobBytes(addr)?.let { cloud.upload("$BLOBS/$name", it); pushed++ }
                }
            }
            entry.thumb?.let { addr ->
                val name = "$addr.bin"
                if (name !in remoteThumbs && alreadyUploaded.add("thumb:$name")) {
                    session.thumbBytes(addr)?.let { cloud.upload("$THUMBS/$name", it); pushed++ }
                }
            }
        }

        // 6. Публикуем своё состояние последним.
        cloud.upload(ownManifest, session.exportManifest())

        return SyncReport(
            mergedEntries = merged,
            pulledBlobs = pulled,
            pushedBlobs = pushed,
            durationMs = System.currentTimeMillis() - started,
        )
    }

    private fun manifestPath(): String = "$MANIFESTS/$deviceId.man"

    companion object {
        private const val HEADER = "header.json"
        private const val MANIFESTS = "manifests"
        private const val BLOBS = "blobs"
        private const val THUMBS = "thumbs"
    }
}
