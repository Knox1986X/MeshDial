package com.meshvault.app.core

import java.io.File
import kotlin.test.AfterTest
import kotlin.test.Test
import kotlin.test.assertEquals
import kotlin.test.assertFails
import kotlin.test.assertFalse
import kotlin.test.assertNotNull
import kotlin.test.assertNull
import kotlin.test.assertTrue

/**
 * Тесты движка сейфа. Гоняются в CI (`:composeApp:desktopTest`) — это единственный способ
 * убедиться, что формат и крипто работают одинаково на всех платформах (обе — JVM).
 */
class VaultStoreTest {

    private val dir = File(System.getProperty("java.io.tmpdir"), "meshvault-test-" + System.nanoTime())

    @AfterTest
    fun cleanup() {
        dir.deleteRecursively()
    }

    @Test
    fun createAddReopen() {
        val store = VaultStore(dir)
        assertFalse(store.exists(), "новый сейф ещё не существует")

        val session = store.create("1234")
        session.add("Первый файл", VaultKind.PHOTO, "1 МБ")
        session.close()

        assertTrue(store.exists())
        val reopened = assertNotNull(store.unlock("1234"), "верный PIN должен открывать сейф")
        val items = reopened.items()
        assertEquals(1, items.size)
        assertEquals("Первый файл", items.first().title)
        assertEquals(VaultKind.PHOTO, items.first().kind)
        reopened.close()
    }

    @Test
    fun wrongPinRejected() {
        VaultStore(dir).create("1234").close()
        assertNull(VaultStore(dir).unlock("0000"))
    }

    @Test
    fun headerHasNoPlainPin() {
        VaultStore(dir).create("4321").close()
        val header = File(dir, "header.json").readText()
        assertFalse(header.contains("4321"), "PIN не должен лежать в открытом виде")
    }

    @Test
    fun tamperedDataDetected() {
        val session = VaultStore(dir).create("1234")
        session.add("секрет", VaultKind.NOTE)
        session.close()

        val items = File(dir, "items.bin")
        val bytes = items.readBytes()
        bytes[bytes.size - 1] = (bytes.last().toInt() xor 1).toByte()
        items.writeBytes(bytes)

        val reopened = assertNotNull(VaultStore(dir).unlock("1234"))
        assertFails { reopened.items() }
    }

    @Test
    fun deleteRemovesOnlyTarget() {
        val session = VaultStore(dir).create("1234")
        val a = session.add("A", VaultKind.DOC)
        session.add("B", VaultKind.DOC)
        session.remove(a.id)
        val titles = session.items().map { it.title }
        assertEquals(listOf("B"), titles)
        session.close()
    }
}
