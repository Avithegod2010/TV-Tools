package com.tvtools.app.util

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class SafePathsTest {

    private fun tempDir(): File = Files.createTempDirectory("safe-paths").toFile()

    @Test
    fun `a plain child resolves under its root`() {
        val root = tempDir()
        assertEquals(File(root.canonicalFile, "base.apk"), resolveChild(root, "base.apk"))
    }

    @Test
    fun `traversal and separators do not resolve`() {
        val root = tempDir()
        listOf("../escape", "a/b", "a\\b", "..", ".", "").forEach {
            assertNull(it, resolveChild(root, it))
        }
    }

    @Test
    fun `containment follows the canonical path`() {
        val root = tempDir()
        val nested = File(root, "a/b").apply { mkdirs() }
        assertTrue(isInside(root, nested))
        assertTrue(isInside(root, root))
        assertFalse(isInside(root, File(root.parentFile, "elsewhere")))
    }
}
