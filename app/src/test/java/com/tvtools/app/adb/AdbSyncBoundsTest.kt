package com.tvtools.app.adb

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.IOException
import org.junit.Assert.assertEquals
import org.junit.Assert.assertThrows
import org.junit.Test

class AdbSyncBoundsTest {

    private fun sync(input: ByteArray): AdbSync =
        AdbSync(ByteArrayInputStream(input), ByteArrayOutputStream(), 64 * 1024) { _, _ -> "protocol error" }

    private fun le(vararg values: Int): ByteArray {
        val out = ByteArrayOutputStream()
        values.forEach { value ->
            out.write(value and 0xFF)
            out.write((value shr 8) and 0xFF)
            out.write((value shr 16) and 0xFF)
            out.write((value shr 24) and 0xFF)
        }
        return out.toByteArray()
    }

    private fun concat(vararg parts: ByteArray): ByteArray {
        val out = ByteArrayOutputStream()
        parts.forEach { out.write(it) }
        return out.toByteArray()
    }

    private fun id(text: String): ByteArray = text.toByteArray(Charsets.US_ASCII)

    @Test
    fun `a FAIL header cannot ask for a gigabyte`() {
        val input = concat(id("FAIL"), le(0x40000000))
        assertThrows(IOException::class.java) { sync(input).stat("/sdcard") }
    }

    @Test
    fun `a negative FAIL length is refused`() {
        val input = concat(id("FAIL"), le(-1))
        assertThrows(IOException::class.java) { sync(input).stat("/sdcard") }
    }

    @Test
    fun `a DENT name length cannot ask for two gigabytes`() {
        val input = concat(id("DENT"), le(0x8000, 0, 0, 0x7FFFFFFF))
        assertThrows(IOException::class.java) { sync(input).list("/sdcard") }
    }

    @Test
    fun `an ordinary listing still decodes`() {
        val name = "clip.mp4".toByteArray(Charsets.UTF_8)
        val input = concat(
            id("DENT"), le(0x8000, 10, 0, name.size), name,
            id("DONE"), ByteArray(16),
        )

        val entries = sync(input).list("/sdcard")

        assertEquals(1, entries.size)
        assertEquals("clip.mp4", entries.single().name)
        assertEquals(10L, entries.single().size)
    }
}
