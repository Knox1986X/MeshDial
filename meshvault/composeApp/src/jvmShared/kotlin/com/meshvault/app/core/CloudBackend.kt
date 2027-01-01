package com.meshvault.app.core

import java.io.File

data class RemoteFile(val path: String, val size: Long, val modified: Long)

/**
 * Абстракция облака: плоское хранилище объектов по путям.
 * Один и тот же движок синхронизации работает и с папкой (Google Drive/MEGA/Yandex desktop-клиент),
 * и с Google Drive по REST.
 */
interface CloudBackend {
    val label: String

    /** Проверка доступа; бросает исключение, если облако недоступно. */
    fun probe()

    fun list(prefix: String): List<RemoteFile>
    fun download(path: String): ByteArray?
    fun upload(path: String, bytes: ByteArray)
    fun delete(path: String)

    /** used to total в байтах, null если провайдер не отдаёт квоту. */
    fun quota(): Pair<Long, Long>?
}

/**
 * Облако как локальная папка. Хитрость: на Zorin и Windows в эту папку уже смотрит
 * официальный клиент Google Drive / MEGA / Яндекс.Диска — то есть синхронизация между
 * устройствами работает без единой строки OAuth, а шифрование остаётся нашим.
 */
class FolderCloud(private val root: File) : CloudBackend {

    override val label: String get() = "Папка · ${root.absolutePath}"

    override fun probe() {
        if (!root.exists() && !root.mkdirs()) error("папка недоступна: ${root.absolutePath}")
        if (!root.isDirectory) error("это не папка: ${root.absolutePath}")
        if (!root.canWrite()) error("нет прав на запись: ${root.absolutePath}")
    }

    override fun list(prefix: String): List<RemoteFile> {
        val dir = File(root, prefix)
        if (!dir.isDirectory) return emptyList()
        return dir.listFiles()
            ?.filter { it.isFile }
            ?.map { RemoteFile("$prefix/${it.name}", it.length(), it.lastModified()) }
            ?: emptyList()
    }

    override fun download(path: String): ByteArray? = File(root, path).takeIf { it.isFile }?.readBytes()

    override fun upload(path: String, bytes: ByteArray) = writeAtomic(File(root, path), bytes)

    override fun delete(path: String) {
        File(root, path).delete()
    }

    override fun quota(): Pair<Long, Long>? {
        val usable = root.usableSpace
        val total = root.totalSpace
        return if (total > 0) (total - usable) to total else null
    }
}

/** Настройки облака. Хранятся зашифрованными (K_meta) в папке сейфа. */
data class CloudConfig(
    val type: String = "",
    val folder: String = "",
    val clientId: String = "",
    val clientSecret: String = "",
    val refreshToken: String = "",
    val deviceId: String = "",
) {
    fun encode(): String = listOf(
        "type=$type",
        "folder=$folder",
        "client=$clientId",
        "secret=$clientSecret",
        "refresh=$refreshToken",
        "device=$deviceId",
    ).joinToString("\n")

    fun backend(): CloudBackend? = when (type) {
        "folder" -> if (folder.isNotBlank()) FolderCloud(File(folder)) else null
        "drive" -> if (clientId.isNotBlank() && refreshToken.isNotBlank()) {
            GoogleDriveCloud(clientId = clientId, refreshToken = refreshToken, clientSecret = clientSecret)
        } else {
            null
        }
        else -> null
    }

    fun withDeviceId(): CloudConfig =
        if (deviceId.isNotBlank()) this else copy(deviceId = newDeviceId())

    companion object {
        fun decode(text: String?): CloudConfig {
            if (text.isNullOrBlank()) return CloudConfig()
            val map = text.lineSequence().mapNotNull { line ->
                val idx = line.indexOf('=')
                if (idx <= 0) null else line.substring(0, idx) to line.substring(idx + 1)
            }.toMap()
            return CloudConfig(
                type = map["type"] ?: "",
                folder = map["folder"] ?: "",
                clientId = map["client"] ?: "",
                clientSecret = map["secret"] ?: "",
                refreshToken = map["refresh"] ?: "",
                deviceId = map["device"] ?: "",
            )
        }

        fun newDeviceId(): String =
            Crypto.b64(Crypto.randomBytes(6)).replace("+", "-").replace("/", "_")
    }
}
