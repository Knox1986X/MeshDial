package com.meshvault.app.core

import com.sun.net.httpserver.HttpExchange
import com.sun.net.httpserver.HttpServer
import java.net.InetSocketAddress
import java.net.URLDecoder
import kotlin.test.AfterTest
import kotlin.test.BeforeTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals

/**
 * Протокольные тесты клиента Google Drive против локального мок-сервера.
 * Проверяем то, что легко сломать и невозможно проверить без аккаунта:
 * обмен refresh-token → access-token, создание папок, multipart-загрузку,
 * обновление объекта, листинг, скачивание и удаление.
 */
class GoogleDriveCloudTest {

    private lateinit var server: HttpServer
    private val folders = HashMap<String, String>() // "parent|name" -> id
    private val fileNames = HashMap<String, String>()
    private val fileParents = HashMap<String, String>()
    private val fileData = HashMap<String, ByteArray>()
    private var counter = 0

    private val base: String get() = "http://127.0.0.1:${server.address.port}"

    @BeforeTest
    fun start() {
        server = HttpServer.create(InetSocketAddress("127.0.0.1", 0), 0)
        server.createContext("/token") { exchange ->
            respond(exchange, """{"access_token":"test-token","expires_in":3600}""")
        }
        server.createContext("/upload/drive/v3/files") { exchange -> handleUpload(exchange) }
        server.createContext("/drive/v3/files") { exchange -> handleFiles(exchange) }
        server.createContext("/drive/v3/about") { exchange ->
            respond(exchange, """{"storageQuota":{"usage":"100","limit":"1000"}}""")
        }
        server.start()
    }

    @AfterTest
    fun stop() {
        server.stop(0)
    }

    @Test
    fun uploadListDownloadUpdateDelete() {
        val cloud = GoogleDriveCloud(
            clientId = "cid",
            refreshToken = "refresh",
            apiBase = base,
            tokenUrl = "$base/token",
        )

        cloud.probe() // создаёт папку MeshVault
        cloud.upload("blobs/aa.bin", byteArrayOf(1, 2, 3))

        assertEquals(1, cloud.list("blobs").size)
        assertContentEquals(byteArrayOf(1, 2, 3), cloud.download("blobs/aa.bin"))

        // Повторная загрузка того же пути должна обновить объект, а не создать дубль.
        cloud.upload("blobs/aa.bin", byteArrayOf(7, 7, 7))
        assertEquals(1, cloud.list("blobs").size)
        assertContentEquals(byteArrayOf(7, 7, 7), cloud.download("blobs/aa.bin"))

        cloud.delete("blobs/aa.bin")
        assertEquals(0, cloud.list("blobs").size)

        assertEquals(100L to 1000L, cloud.quota())
    }

    @Test
    fun binaryPayloadIsNotCorrupted() {
        val cloud = GoogleDriveCloud("cid", "refresh", apiBase = base, tokenUrl = "$base/token")
        val payload = Crypto.randomBytes(70_000)
        cloud.upload("blobs/big.bin", payload)
        assertContentEquals(payload, cloud.download("blobs/big.bin"))
    }

    // ── мок-сервер ─────────────────────────────────────────────────────────

    private fun handleFiles(exchange: HttpExchange) {
        val path = exchange.requestURI.path
        val method = exchange.requestMethod
        when {
            method == "GET" && path == "/drive/v3/files" -> {
                val query = URLDecoder.decode(exchange.requestURI.rawQuery ?: "", "UTF-8")
                val parent = Regex("'([^']+)' in parents").find(query)?.groupValues?.get(1) ?: ""
                val children = fileParents.filterValues { it == parent }.keys +
                    folders.filterKeys { it.startsWith("$parent|") }.values
                val json = children.joinToString(",", "[", "]") { id ->
                    """{"id":"$id","name":"${fileNames[id] ?: id}"}"""
                }
                respond(exchange, """{"files":$json}""")
            }
            method == "POST" -> {
                val body = String(exchange.requestBody.readBytes())
                val name = Regex("\"name\":\"([^\"]+)\"").find(body)?.groupValues?.get(1) ?: "x"
                val parent = Regex("\"parents\":\\[\"([^\"]+)\"\\]").find(body)?.groupValues?.get(1) ?: "root"
                val id = "f${++counter}"
                folders["$parent|$name"] = id
                fileNames[id] = name
                respond(exchange, """{"id":"$id"}""")
            }
            method == "DELETE" -> {
                val id = path.substringAfterLast('/')
                fileData.remove(id)
                fileNames.remove(id)
                fileParents.remove(id)
                respond(exchange, "{}")
            }
            method == "GET" -> {
                val id = path.substringAfterLast('/')
                respondBytes(exchange, fileData[id] ?: ByteArray(0))
            }
            else -> respond(exchange, "{}")
        }
    }

    private fun handleUpload(exchange: HttpExchange) {
        val body = exchange.requestBody.readBytes()
        if (exchange.requestMethod == "PATCH") {
            val id = exchange.requestURI.path.substringAfterLast('/')
            fileData[id] = body
            respond(exchange, """{"id":"$id"}""")
            return
        }

        val metadataEnd = indexOf(body, "\r\n--".encodeToByteArray(), 0)
        val metadata = String(body, 0, metadataEnd)
        val name = Regex("\"name\":\"([^\"]+)\"").find(metadata)?.groupValues?.get(1) ?: "x"
        val parent = Regex("\"parents\":\\[\"([^\"]+)\"\\]").find(metadata)?.groupValues?.get(1) ?: "root"
        val dataStart = indexOf(body, "\r\n\r\n".encodeToByteArray(), metadataEnd) + 4
        val dataEnd = indexOf(body, "\r\n--".encodeToByteArray(), dataStart)

        val id = "b${++counter}"
        fileData[id] = body.copyOfRange(dataStart, dataEnd)
        fileNames[id] = name
        fileParents[id] = parent
        respond(exchange, """{"id":"$id","name":"$name"}""")
    }

    private fun indexOf(haystack: ByteArray, needle: ByteArray, from: Int): Int {
        outer@ for (i in from..haystack.size - needle.size) {
            for (j in needle.indices) {
                if (haystack[i + j] != needle[j]) continue@outer
            }
            return i
        }
        return haystack.size
    }

    private fun respond(exchange: HttpExchange, json: String) {
        respondBytes(exchange, json.encodeToByteArray(), "application/json")
    }

    private fun respondBytes(exchange: HttpExchange, bytes: ByteArray, contentType: String = "application/octet-stream") {
        exchange.responseHeaders.add("Content-Type", contentType)
        exchange.sendResponseHeaders(200, bytes.size.toLong())
        exchange.responseBody.use { it.write(bytes) }
    }
}
