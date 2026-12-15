package com.tvtools.app.util

import java.io.File
import java.nio.file.Files
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class HashesTest {

    @Test
    fun `sha256 matches the known vector`() {
        assertEquals(
            "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad",
            sha256Hex("abc".toByteArray(Charsets.UTF_8)),
        )
    }

    @Test
    fun `a file and its bytes hash the same`() {
        val bytes = ByteArray(40_000) { (it % 251).toByte() }
        val file = File(Files.createTempDirectory("hash").toFile(), "blob").apply { writeBytes(bytes) }
        assertEquals(sha256Hex(bytes), sha256Hex(file))
    }

    @Test
    fun `sha256sum lines are parsed only when they hold a real digest`() {
        val digest = "ba7816bf8f01cfea414140de5dae2223b00361a396177a9cb410ff61f20015ad"
        assertEquals(digest, parseSha256Sum("$digest  /data/local/tmp/tvtools-input.jar\n"))
        assertEquals(digest, parseSha256Sum(digest.uppercase()))
        assertNull(parseSha256Sum(""))
        assertNull(parseSha256Sum("sha256sum: not found"))
        assertNull(parseSha256Sum("zz".repeat(32)))
    }
}
