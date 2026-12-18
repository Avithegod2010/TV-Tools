package com.tvtools.app.transfer

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferPathsTest {

    private val stage = Files.createTempDirectory("transfer-stage").toFile()

    @Test
    fun `a download name from the TV never becomes a path`() {
        assertEquals("base.apk", safeDownloadName("../../files/backups/base.apk", "fallback"))
        assertEquals("video.mp4", safeDownloadName("Movies\\video.mp4", "fallback"))
        assertEquals("fallback", safeDownloadName("..", "fallback"))
        assertEquals("fallback", safeDownloadName("folder/", "fallback"))
    }

    @Test
    fun `remote destinations cannot climb out of the selected folder`() {
        assertEquals("/sdcard/Download/clip.mp4", normalizeRemotePath("/sdcard/Download/clip.mp4"))
        assertNull(normalizeRemotePath("/sdcard/Download/../../data/local/tmp/tvtools-input.jar"))
        assertNull(normalizeRemotePath("/sdcard//clip.mp4"))
        assertNull(normalizeRemotePath("/sdcard/./clip.mp4"))
        assertNull(normalizeRemotePath("sdcard/clip.mp4"))
        assertNull(normalizeRemotePath("/sdcard/a\\b"))
        assertNull(normalizeRemotePath("/sdcard/\u0000"))
        assertNull(normalizeRemotePath(""))
    }

    @Test
    fun `only the app's own staging paths are deletion targets`() {
        assertTrue(isStagingRemotePath("/data/local/tmp/tvtools_install_ab12cd34.apk"))
        assertTrue(isStagingRemotePath("/data/local/tmp/tvtools_split_ab12cd34/0.apk"))
        assertFalse(isStagingRemotePath("/sdcard/Download"))
        assertFalse(isStagingRemotePath("/data/local/tmp/tvtools_install_../../sdcard"))
        assertFalse(isStagingRemotePath("/data/local/tmp/tvtools_input.jar"))
    }

    @Test
    fun `local staging containment is one generated folder deep`() {
        val file = File(File(stage, "taskid"), "source.apk").apply { parentFile.mkdirs(); writeText("x") }
        assertTrue(isStagingLocalPath(stage, file.absolutePath))
        assertFalse(isStagingLocalPath(stage, "/storage/emulated/0/Android/data"))
        assertFalse(isStagingLocalPath(stage, File(stage, "source.apk").absolutePath))
    }

    @Test
    fun `a restored task loses every path the app did not create`() {
        val good = File(File(stage, "taskid"), "source.apk").apply { parentFile.mkdirs(); writeText("x") }
        val task = TransferTask(
            id = "taskid",
            kind = TransferKind.INSTALL,
            label = "Demo",
            stage = TransferStage.INTERRUPTED,
            cachedPaths = listOf(good.absolutePath, "/storage/emulated/0/Android/data"),
            remotePaths = listOf(
                "/data/local/tmp/tvtools_install_ab12cd34.apk",
                "/sdcard",
                "/data/local/tmp/tvtools_install_../../sdcard",
            ),
            remotePath = "/sdcard",
        )

        val cleaned = sanitizeRestoredTask(task, stage)

        assertTrue(cleaned.cachedPaths.isEmpty())
        assertEquals(
            listOf(good.absolutePath),
            sanitizeRestoredTask(task.copy(cachedPaths = listOf(good.absolutePath)), stage).cachedPaths,
        )
        assertEquals(listOf("/data/local/tmp/tvtools_install_ab12cd34.apk"), cleaned.remotePaths)
        assertNull(cleaned.remotePath)
    }

    @Test
    fun `the split budget never eats the last quarter gigabyte`() {
        assertEquals(0L, splitArchiveBudget(100L * 1024 * 1024))
        assertEquals(768L * 1024 * 1024, splitArchiveBudget(1024L * 1024 * 1024))
        assertEquals(4L * 1024 * 1024 * 1024, splitArchiveBudget(100L * 1024 * 1024 * 1024))
    }
}
