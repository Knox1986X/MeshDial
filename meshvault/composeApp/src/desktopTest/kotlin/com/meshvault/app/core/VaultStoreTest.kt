package com.meshvault.app.core

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Тесты движка v1: чанкование, дедупликация, обнаружение подмены, GC, Argon2 в заголовке.
 * Гоняются в CI на той же JVM, что и десктоп-сборка.
 */
class VaultStoreTest {

    private val dir = File(System.getProperty("java.io.tmpdir"), "meshvault-test-" + System.nanoTime())

    // Дешёвые параметры KDF: тесты не должны ждать Argon2 по 16 МиБ на каждое открытие.
    private fun cheapKdf() = KdfParams(
        memoryKiB = 1024,
        iterations = 1,
        parallelism = 1,
        salt = Crypto.randomBytes(16),
    )

    private fun store() = VaultStore(dir, cheapKdf())

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun putFileRoundtripThroughChunks() {
        val payload = Crypto.randomBytes(2 * VaultSession.CHUNK_SIZE + 12_345)
        val session = store().create("1234")
        val entry = session.putFile("photo.bin", VaultKind.DOC, payload)
        assertEquals(3, entry.chunks.size, "2.5 МиБ должны дать 3 чанка")
        assertContentEquals(payload, session.readFile(entry))
        session.close()

        val reopened = assertNotNull(store().unlock("1234"))
        val meta = reopened.items().single()
        assertContentEquals(payload, reopened.readFile(meta))
        reopened.close()
    }

    @Test
    fun identicalContentIsStoredOnce() {
        val chunk = Crypto.randomBytes(VaultSession.CHUNK_SIZE)
        val session = store().create("1234")
        session.putFile("a.bin", VaultKind.DOC, chunk)
        session.putFile("b.bin", VaultKind.DOC, chunk)
        assertEquals(1, blobFiles().size, "одинаковый чанк должен храниться одним блобом")
        assertEquals(2, session.items().size)
        session.close()
    }

    @Test
    fun tamperedChunkIsDetected() {
        val session = store().create("1234")
        session.putFile("secret.bin", VaultKind.DOC, Crypto.randomBytes(4096))
        session.close()

        val blob = blobFiles().first()
        val bytes = blob.readBytes()
        bytes[bytes.size - 1] = (bytes.last().toInt() xor 0x01).toByte()
        blob.writeBytes(bytes)

        val reopened = assertNotNull(store().unlock("1234"))
        assertFails { reopened.readFile(reopened.items().single()) }
        reopened.close()
    }

    @Test
    fun thumbnailRoundtrip() {
        val thumb = Crypto.randomBytes(600)
        val session = store().create("1234")
        val entry = session.putFile("img.jpg", VaultKind.PHOTO, Crypto.randomBytes(2048), thumb)
        assertNotNull(entry.thumb)
        assertContentEquals(thumb, session.readThumb(entry))
        session.close()
    }

    @Test
    fun removeDeletesOrphanBlobs() {
        val session = store().create("1234")
        val entry = session.putFile("tmp.bin", VaultKind.DOC, Crypto.randomBytes(5000))
        assertEquals(1, blobFiles().size)
        session.remove(entry.id)
        assertTrue(session.items().isEmpty())
        assertEquals(0, blobFiles().size, "GC должен удалить осиротевший блоб")
        session.close()
    }

    @Test
    fun recordsWorkWithoutContent() {
        val session = store().create("1234")
        session.putRecord("Пароль от роутера", VaultKind.KEY, "admin/12345")
        val meta = session.items().single()
        assertFalse(meta.isFile)
        assertEquals("admin/12345", meta.note)
        session.close()
    }

    @Test
    fun wrongPinRejected() {
        store().create("1234").close()
        assertNull(store().unlock("0000"))
    }

    @Test
    fun headerUsesArgon2AndHidesPin() {
        store().create("4321").close()
        val header = File(dir, "header.json").readText()
        assertTrue(header.contains("argon2id"), "в заголовке должен быть Argon2id")
        assertFalse(header.contains("4321"), "PIN не должен лежать в открытом виде")
    }

    private fun blobFiles(): List<File> {
        val blobs = File(dir, "blobs")
        return if (blobs.exists()) blobs.walkTopDown().filter { it.isFile }.toList() else emptyList()
    }
}
