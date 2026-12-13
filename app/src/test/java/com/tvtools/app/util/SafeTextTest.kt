package com.tvtools.app.util

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SafeTextTest {

    @Test
    fun `package names keep only name characters`() {
        assertTrue(isValidPackageName("com.spotify.tv.android"))
        assertTrue(isValidPackageName("com.a_b.c1"))
        assertTrue(isValidPackageName("themed"))
    }

    @Test
    fun `package names reject anything a shell would read as more than a name`() {
        listOf(
            "com.x; reboot",
            "com.x && id",
            "com.x`id`",
            "com.x\$(id)",
            "com.x|sh",
            "com.x\nreboot",
            "com..x",
            "../outside",
            "..",
            "",
            "/data/local/tmp",
            "com.x/../../y",
            "com.x y",
            "x".repeat(300),
        ).forEach { name ->
            assertFalse(name, isValidPackageName(name))
        }
    }

    @Test
    fun `file names reject separators, parents and control characters`() {
        listOf("..", ".", "", "a/b", "a\\b", "a\u0000b", "a\nb", "a\rb", "a\u007fb")
            .forEach { assertFalse(it, isSafeFileName(it)) }
        listOf("base.apk", "Holiday clip.mp4", "यूनिकोड.mkv", "-dash.apk", "a b  c.txt")
            .forEach { assertTrue(it, isSafeFileName(it)) }
    }

    @Test
    fun `a hostile listing name keeps only its last segment`() {
        assertEquals("base.apk", safeFileName("../../files/backups/base.apk", "fallback"))
        assertEquals("clip.mp4", safeFileName("Movies\\clip.mp4", "fallback"))
        assertEquals("clip.mp4", safeFileName("clip\n.mp4", "fallback"))
        assertEquals("fallback", safeFileName("..", "fallback"))
        assertEquals("fallback", safeFileName("", "fallback"))
        assertEquals("fallback", safeFileName("folder/", "fallback"))
    }

    @Test
    fun `relative archive paths are bounded and contained`() {
        assertTrue(isSafeRelativePath("com.spotify/base.apk"))
        assertTrue(isSafeRelativePath("com.spotify/meta.txt"))
        assertFalse(isSafeRelativePath("../escape.txt"))
        assertFalse(isSafeRelativePath("com.spotify/../../escape.txt"))
        assertFalse(isSafeRelativePath("/absolute.txt"))
        assertFalse(isSafeRelativePath("a\\b.txt"))
        assertFalse(isSafeRelativePath("a//b.txt"))
        assertFalse(isSafeRelativePath("a/b/c/d/e/f/g/h/i.txt"))
        assertFalse(isSafeRelativePath("a/\u0000/b"))
    }
}
