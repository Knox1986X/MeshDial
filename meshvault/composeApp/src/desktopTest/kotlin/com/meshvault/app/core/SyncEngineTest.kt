package com.meshvault.app.core

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertContentEquals
import kotlin.test.assertEquals
import kotlin.test.assertNotNull
import kotlin.test.assertTrue

/**
 * Синхронизация двух устройств через «облако» — обычную папку.
 * Проверяем главное: файл, добавленный на A, появляется на B целиком (манифест + блобы + превью),
 * а удаление на A доезжает до B и не «воскресает».
 */
class SyncEngineTest {

    private val dir = File(System.getProperty("java.io.tmpdir"), "meshvault-sync-" + System.nanoTime())
    private val cloudDir = File(dir, "cloud")

    private fun kdf() = KdfParams(
        memoryKiB = 1024,
        iterations = 1,
        parallelism = 1,
        salt = Crypto.randomBytes(16),
    )

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun twoDevicesExchangeFileAndDeletion() {
        val storeA = VaultStore(File(dir, "a"), kdf())
        val sessionA = storeA.create("1234")
        SyncEngine(storeA, sessionA, FolderCloud(cloudDir), "devA").sync()

        // Второе устройство входит в тот же сейф: заголовок берём из облака, PIN тот же.
        val headerBytes = assertNotNull(File(cloudDir, "header.json").takeIf { it.isFile }?.readBytes())
        val storeB = VaultStore(File(dir, "b"), kdf())
        storeB.adoptHeader(headerBytes)
        val sessionB = assertNotNull(storeB.unlock("1234"))
        SyncEngine(storeB, sessionB, FolderCloud(cloudDir), "devB").sync()

        // A добавляет фото с превью.
        val payload = Crypto.randomBytes(300_000)
        val thumb = Crypto.randomBytes(512)
        sessionA.putFile("cat.jpg", VaultKind.PHOTO, payload, thumb)
        SyncEngine(storeA, sessionA, FolderCloud(cloudDir), "devA").sync()

        // B видит запись и может прочитать файл и превью.
        SyncEngine(storeB, sessionB, FolderCloud(cloudDir), "devB").sync()
        val onB = sessionB.items().single()
        assertEquals("cat.jpg", onB.title)
        assertContentEquals(payload, sessionB.readFile(onB))
        assertContentEquals(thumb, sessionB.readThumb(onB))

        // A удаляет → tombstone доезжает до B.
        sessionA.remove(sessionA.items().single().id)
        SyncEngine(storeA, sessionA, FolderCloud(cloudDir), "devA").sync()
        SyncEngine(storeB, sessionB, FolderCloud(cloudDir), "devB").sync()
        assertTrue(sessionB.items().isEmpty(), "удаление должно доехать до второго устройства")

        sessionA.close()
        sessionB.close()
    }

    @Test
    fun identicalFilesUploadOnce() {
        val storeA = VaultStore(File(dir, "a"), kdf())
        val sessionA = storeA.create("1234")
        val cloud = FolderCloud(cloudDir)
        val chunk = Crypto.randomBytes(120_000)
        sessionA.putFile("one.jpg", VaultKind.PHOTO, chunk)
        sessionA.putFile("two.jpg", VaultKind.PHOTO, chunk)
        val report = SyncEngine(storeA, sessionA, cloud, "devA").sync()
        assertEquals(1, report.pushedBlobs, "одинаковый чанк должен выгрузиться один раз")
        assertEquals(1, cloud.list("blobs").size)
        sessionA.close()
    }

    @Test
    fun manifestSurvivesRoundTripBetweenDevices() {
        val storeA = VaultStore(File(dir, "a"), kdf())
        val sessionA = storeA.create("1234")
        sessionA.putRecord("Пароль от Wi-Fi", VaultKind.KEY, "home-1234")
        SyncEngine(storeA, sessionA, FolderCloud(cloudDir), "devA").sync()

        val storeB = VaultStore(File(dir, "b"), kdf())
        storeB.adoptHeader(assertNotNull(File(cloudDir, "header.json").readBytes()))
        val sessionB = assertNotNull(storeB.unlock("1234"))
        val report = SyncEngine(storeB, sessionB, FolderCloud(cloudDir), "devB").sync()

        assertEquals(1, report.mergedEntries)
        assertEquals("home-1234", sessionB.items().single().note)
        sessionA.close()
        sessionB.close()
    }
}
