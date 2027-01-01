package com.meshvault.app.core

import java.io.ByteArrayOutputStream
import java.io.IOException
import java.net.HttpURLConnection
import java.net.URL
import java.net.URLEncoder

/**
 * Google Drive по REST v3.
 *
 * Авторизация: refresh-token (тот, что выдаёт OAuth после согласия пользователя).
 * Приложению не нужен браузер внутри: оно само обменивает refresh-token на access-token.
 * Скоуп для такого сценария — `drive.file` (non-sensitive, без CASA-аудита):
 * приложение видит только то, что создало само.
 *
 * В облаке создаётся папка MeshVault с подпапками manifests/blobs/thumbs — та же схема,
 * что и у FolderCloud, поэтому движок синхронизации один и тот же.
 */
class GoogleDriveCloud(
    private val clientId: String,
    private val refreshToken: String,
    private val clientSecret: String = "",
    private val rootFolderName: String = "MeshVault",
    private val apiBase: String = "https://www.googleapis.com",
    private val tokenUrl: String = "https://oauth2.googleapis.com/token",
) : CloudBackend {

    override val label: String = "Google Drive"

    private var accessToken: String? = null
    private var tokenExpiresAt: Long = 0L
    private val folderIds = HashMap<String, String>()
    private val idCache = HashMap<String, String>()

    override fun probe() {
        rootId()
        quota()
    }

    override fun list(prefix: String): List<RemoteFile> {
        val parent = subfolderId(prefix)
        val query = enc("'$parent' in parents and trashed=false")
        val json = execute(
            "GET",
            "$apiBase/drive/v3/files?q=$query&fields=files(id,name,size,modifiedTime)&pageSize=1000",
            null,
            null,
        ).decodeToString()
        return parseObjects(json).mapNotNull { obj ->
            val id = obj["id"] ?: return@mapNotNull null
            val name = obj["name"] ?: return@mapNotNull null
            val path = "$prefix/$name"
            idCache[path] = id
            RemoteFile(path, obj["size"]?.toLongOrNull() ?: 0L, 0L)
        }
    }

    override fun download(path: String): ByteArray? {
        val id = fileId(path) ?: return null
        return try {
            execute("GET", "$apiBase/drive/v3/files/$id?alt=media", null, null)
        } catch (e: IOException) {
            null
        }
    }

    override fun upload(path: String, bytes: ByteArray) {
        val slash = path.indexOf('/')
        val prefix = if (slash > 0) path.substring(0, slash) else ""
        val name = if (slash > 0) path.substring(slash + 1) else path
        val parent = if (prefix.isEmpty()) rootId() else subfolderId(prefix)

        val existing = fileId(path)
        if (existing != null) {
            // HttpURLConnection не умеет PATCH; Drive для files.update принимает и PATCH, и PUT.
            execute("PUT", "$apiBase/upload/drive/v3/files/$existing?uploadType=media", bytes, "application/octet-stream")
            return
        }

        val boundary = "mv" + Crypto.b64(Crypto.randomBytes(8)).replace("+", "").replace("/", "").replace("=", "")
        val metadata = "{\"name\":\"$name\",\"parents\":[\"$parent\"]}"
        val body = ByteArrayOutputStream().apply {
            write("--$boundary\r\nContent-Type: application/json; charset=UTF-8\r\n\r\n".toByteArray())
            write(metadata.toByteArray())
            write("\r\n--$boundary\r\nContent-Type: application/octet-stream\r\n\r\n".toByteArray())
            write(bytes)
            write("\r\n--$boundary--\r\n".toByteArray())
        }.toByteArray()

        val json = execute(
            "POST",
            "$apiBase/upload/drive/v3/files?uploadType=multipart",
            body,
            "multipart/related; boundary=$boundary",
        ).decodeToString()
        parseObjects(json).firstOrNull()?.get("id")?.let { idCache[path] = it }
    }

    override fun delete(path: String) {
        val id = fileId(path) ?: return
        execute("DELETE", "$apiBase/drive/v3/files/$id", null, null)
        idCache.remove(path)
    }

    override fun quota(): Pair<Long, Long>? = runCatching {
        val json = execute("GET", "$apiBase/drive/v3/about?fields=storageQuota", null, null).decodeToString()
        val used = Regex("\"usage\"\\s*:\\s*\"?(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()
        val total = Regex("\"limit\"\\s*:\\s*\"?(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull()
        if (used != null && total != null) used to total else null
    }.getOrNull()

    // ── внутренности ───────────────────────────────────────────────────────

    private fun rootId(): String = folderIds.getOrPut("") { ensureFolder(rootFolderName, "root") }

    private fun subfolderId(prefix: String): String =
        folderIds.getOrPut(prefix) { ensureFolder(prefix, rootId()) }

    private fun ensureFolder(name: String, parentId: String): String {
        val query = enc(
            "'$parentId' in parents and name='$name' " +
                "and mimeType='application/vnd.google-apps.folder' and trashed=false",
        )
        val found = parseObjects(
            execute("GET", "$apiBase/drive/v3/files?q=$query&fields=files(id,name)", null, null).decodeToString(),
        ).firstOrNull { it["name"] == name }?.get("id")
        if (found != null) return found

        val metadata = "{\"name\":\"$name\",\"mimeType\":\"application/vnd.google-apps.folder\",\"parents\":[\"$parentId\"]}"
        val created = execute("POST", "$apiBase/drive/v3/files", metadata.encodeToByteArray(), "application/json")
            .decodeToString()
        return parseObjects(created).firstOrNull()?.get("id")
            ?: error("Drive: не удалось создать папку «$name»")
    }

    private fun fileId(path: String, refresh: Boolean = false): String? {
        if (!refresh) idCache[path]?.let { return it }
        val prefix = if (path.contains('/')) path.substringBefore('/') else ""
        if (prefix.isNotEmpty()) list(prefix)
        return idCache[path]
    }

    private fun token(): String {
        val now = System.currentTimeMillis()
        accessToken?.let { if (now < tokenExpiresAt - 60_000) return it }

        val form = buildString {
            append("client_id=").append(enc(clientId))
            append("&refresh_token=").append(enc(refreshToken))
            append("&grant_type=refresh_token")
            if (clientSecret.isNotBlank()) append("&client_secret=").append(enc(clientSecret))
        }
        val json = execute("POST", tokenUrl, form.encodeToByteArray(), "application/x-www-form-urlencoded", auth = false)
            .decodeToString()
        val token = Regex("\"access_token\"\\s*:\\s*\"([^\"]+)\"").find(json)?.groupValues?.get(1)
            ?: error("Drive: не удалось обновить access token — ${json.take(200)}")
        val ttl = Regex("\"expires_in\"\\s*:\\s*(\\d+)").find(json)?.groupValues?.get(1)?.toLongOrNull() ?: 3600
        accessToken = token
        tokenExpiresAt = now + ttl * 1000
        return token
    }

    private fun execute(
        method: String,
        url: String,
        body: ByteArray?,
        contentType: String?,
        auth: Boolean = true,
    ): ByteArray {
        val connection = (URL(url).openConnection() as HttpURLConnection).apply {
            requestMethod = method
            connectTimeout = 15_000
            readTimeout = 60_000
            if (auth) setRequestProperty("Authorization", "Bearer ${token()}")
            if (contentType != null) setRequestProperty("Content-Type", contentType)
            if (body != null) doOutput = true
        }
        try {
            if (body != null) connection.outputStream.use { it.write(body) }
            val code = connection.responseCode
            val payload = (if (code in 200..299) connection.inputStream else connection.errorStream)
                ?.use { it.readBytes() } ?: ByteArray(0)
            if (code !in 200..299) {
                throw IOException("Drive HTTP $code: ${payload.decodeToString().take(200)}")
            }
            return payload
        } finally {
            connection.disconnect()
        }
    }

    private fun enc(value: String): String =
        URLEncoder.encode(value, "UTF-8").replace("+", "%20")

    companion object {
        /** Плоский разбор объектов Drive: у файловых метаданных нет вложенных объектов. */
        fun parseObjects(json: String): List<Map<String, String>> =
            Regex("\\{[^{}]*\\}").findAll(json).map { match ->
                Regex("\"([A-Za-z0-9_]+)\"\\s*:\\s*\"([^\"]*)\"")
                    .findAll(match.value)
                    .associate { it.groupValues[1] to it.groupValues[2] }
            }.filter { it.containsKey("id") || it.containsKey("name") }.toList()
    }
}
