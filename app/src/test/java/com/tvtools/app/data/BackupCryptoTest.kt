package com.tvtools.app.data

import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.File
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupCryptoTest {
    @get:Rule val temp = TemporaryFolder()

    private fun zipOf(vararg entries: Pair<String, ByteArray>): ByteArray {
        val bytes = ByteArrayOutputStream()
        ZipOutputStream(bytes).use { zip ->
            entries.forEach { (name, content) ->
                zip.putNextEntry(ZipEntry(name))
                zip.write(content)
                zip.closeEntry()
            }
        }
        return bytes.toByteArray()
    }

    private fun extract(zip: ByteArray, root: File, maxTotal: Long = Long.MAX_VALUE, maxEntries: Int = 10_000): Int =
        BackupCrypto.extractZip(
            ByteArrayInputStream(zip),
            root,
            maxTotalBytes = maxTotal,
            maxEntryBytes = Long.MAX_VALUE,
            maxEntries = maxEntries,
        )

    @Test
    fun `an exported backup imports back byte for byte`() {
        val source = temp.newFolder("backups")
        val packageDir = File(source, "com.a").apply { mkdirs() }
        File(packageDir, "base.apk").writeText("apk-bytes")
        File(packageDir, "meta.txt").writeText("pkg=com.a\nlabel=A\n")
        val archive = temp.newFile("backup.tvtools")
        val passphrase = "correct horse".toCharArray()

        BackupCrypto.export(source, archive, passphrase)

        val restored = temp.newFolder("restored")
        val count = BackupCrypto.import(archive, restored, passphrase)

        assertEquals(2, count)
        assertEquals("apk-bytes", File(File(restored, "com.a"), "base.apk").readText())
        assertEquals("pkg=com.a\nlabel=A\n", File(File(restored, "com.a"), "meta.txt").readText())
    }

    @Test
    fun `a wrong passphrase is rejected and writes nothing`() {
        val source = temp.newFolder("backups")
        File(File(source, "com.a").apply { mkdirs() }, "base.apk").writeText("apk")
        val archive = temp.newFile("backup.tvtools")
        BackupCrypto.export(source, archive, "right".toCharArray())
        val restored = temp.newFolder("restored")

        assertThrows(IllegalArgumentException::class.java) {
            BackupCrypto.import(archive, restored, "wrong".toCharArray())
        }
        assertTrue(restored.listFiles().isNullOrEmpty())
    }

    @Test
    fun `an entry that climbs out of the store is refused`() {
        val root = temp.newFolder("restored")
        val zip = zipOf("../escape.txt" to "pwned".toByteArray())

        assertThrows(IllegalArgumentException::class.java) { extract(zip, root) }

        assertTrue(root.listFiles().isNullOrEmpty())
        assertFalse(File(root.parentFile, "escape.txt").exists())
    }

    @Test
    fun `an absolute or backslash member is refused`() {
        val root = temp.newFolder("restored")
        assertThrows(IllegalArgumentException::class.java) {
            extract(zipOf("/absolute.txt" to "x".toByteArray()), root)
        }
        assertThrows(IllegalArgumentException::class.java) {
            extract(zipOf("com.a\\..\\x" to "x".toByteArray()), root)
        }
    }

    @Test
    fun `a compressed member cannot expand past the budget`() {
        val root = temp.newFolder("restored")
        val zip = zipOf("com.a/big.bin" to ByteArray(2 * 1024 * 1024))

        assertThrows(IllegalArgumentException::class.java) {
            extract(zip, root, maxTotal = 1024L * 1024L)
        }

        assertTrue(root.listFiles().isNullOrEmpty())
    }

    @Test
    fun `an archive with too many entries is refused`() {
        val root = temp.newFolder("restored")
        val zip = zipOf(
            "com.a/one" to "1".toByteArray(),
            "com.a/two" to "2".toByteArray(),
            "com.a/three" to "3".toByteArray(),
        )

        assertThrows(IllegalArgumentException::class.java) { extract(zip, root, maxEntries = 2) }
        assertTrue(root.listFiles().isNullOrEmpty())
    }

    @Test
    fun `an ordinary nested backup is published`() {
        val root = temp.newFolder("restored")
        val zip = zipOf("com.a/base.apk" to "apk".toByteArray(), "com.a/meta.txt" to "pkg=com.a".toByteArray())

        assertEquals(2, extract(zip, root))

        assertEquals("apk", File(File(root, "com.a"), "base.apk").readText())
    }
}
