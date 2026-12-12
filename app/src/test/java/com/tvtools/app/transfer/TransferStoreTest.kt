package com.tvtools.app.transfer

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferStoreTest {
    private fun directory(): File = Files.createTempDirectory("transfer-store").toFile()

    @Test
    fun `active and interrupted tasks survive a round trip`() {
        val dir = directory()
        val store = TransferStore(dir)
        val active = TransferTask(
            id = "one",
            kind = TransferKind.INSTALL,
            label = "Demo",
            stage = TransferStage.SENDING,
            packageName = "com.demo",
            totalBytes = 200,
            doneBytes = 50,
            expectedHost = "192.168.1.10",
            remotePath = "/data/local/tmp/tvtools_install_one.apk",
            cachedPaths = listOf("/tmp/one.apk"),
            incomingVersionCode = 7,
        )
        val interrupted = active.copy(id = "two", stage = TransferStage.INTERRUPTED, restored = true)
        store.save(listOf(active, interrupted))

        val loaded = TransferStore(dir).load()
        assertEquals(listOf("one", "two"), loaded.map { it.id })
        assertEquals(TransferStage.SENDING, loaded[0].stage)
        assertEquals(50, loaded[0].doneBytes)
        assertEquals("192.168.1.10", loaded[0].expectedHost)
        assertTrue(loaded[1].restored)
    }

    @Test
    fun `finished tasks are not persisted`() {
        val dir = directory()
        TransferStore(dir).save(
            listOf(
                TransferTask(id = "done", kind = TransferKind.UPLOAD, label = "a", stage = TransferStage.DONE),
                TransferTask(id = "failed", kind = TransferKind.UPLOAD, label = "b", stage = TransferStage.FAILED),
                TransferTask(id = "cancelled", kind = TransferKind.UPLOAD, label = "c", stage = TransferStage.CANCELLED),
                TransferTask(id = "queued", kind = TransferKind.UPLOAD, label = "d", stage = TransferStage.PREPARING),
            ),
        )
        assertEquals(listOf("queued"), TransferStore(dir).load().map { it.id })
    }

    @Test
    fun `a corrupt file never blocks startup`() {
        val dir = directory().apply { mkdirs() }
        File(dir, "transfers-v1.json").writeText("{not json")
        assertTrue(TransferStore(dir).load().isEmpty())
    }

    @Test
    fun `an unknown kind is dropped instead of crashing`() {
        val dir = directory().apply { mkdirs() }
        File(dir, "transfers-v1.json").writeText("""[{"id":"x","kind":"SOMETHING_NEW","label":"x"}]""")
        assertNull(TransferStore(dir).load().firstOrNull())
    }
}