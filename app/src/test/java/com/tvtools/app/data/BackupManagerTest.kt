package com.tvtools.app.data

import java.io.File
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

class BackupManagerTest {
    @get:Rule val temp = TemporaryFolder()

    private fun backupDir(root: File, name: String, meta: String?): File {
        val dir = File(root, name).apply { mkdirs() }
        File(dir, "base.apk").writeText("apk")
        if (meta != null) File(dir, "meta.txt").writeText(meta)
        return dir
    }

    private fun manager(): Pair<BackupManager, File> {
        val root = temp.newFolder("backups")
        return BackupManager(root) to root
    }

    @Test
    fun `metadata cannot redirect the deletion`() {
        val (manager, root) = manager()
        val victim = File(root.parentFile, "victim").apply {
            mkdirs()
            File(this, "keep.txt").writeText("keep")
        }
        val listed = backupDir(root, "com.good", "pkg=../../victim\nlabel=Good\n")
        assertEquals(listed.canonicalFile, manager.list().single().dir.canonicalFile)

        manager.delete(manager.list().single())

        assertFalse(listed.exists())
        assertTrue(victim.exists())
        assertTrue(File(victim, "keep.txt").exists())
    }

    @Test
    fun `an empty package value does not wipe the backup store`() {
        val (manager, root) = manager()
        backupDir(root, "com.one", "pkg=\n")
        backupDir(root, "com.two", "pkg=com.two\n")

        manager.delete(manager.list().first { it.dir.name == "com.one" })

        assertTrue(root.isDirectory)
        assertFalse(File(root, "com.one").exists())
        assertTrue(File(root, "com.two").exists())
    }

    @Test
    fun `metadata that disagrees with the folder is flagged and never trusted`() {
        val (manager, root) = manager()
        backupDir(root, "com.listed", "pkg=com.other\nlabel=Other\n")

        val backup = manager.list().single()

        assertEquals("com.other", backup.packageName)
        assertTrue(backup.metadataMismatch)
        assertEquals("com.listed", backup.dir.name)
    }

    @Test
    fun `oversized metadata is ignored instead of read into memory`() {
        val (manager, root) = manager()
        backupDir(root, "com.big", "pkg=com.big\nlabel=" + "x".repeat(1024 * 1024))

        val backup = manager.list().single()

        assertEquals("com.big", backup.packageName)
        assertFalse(backup.metadataMismatch)
        assertEquals("com.big", backup.label)
    }

    @Test
    fun `a backup that is not a child of the store deletes nothing`() {
        val (manager, root) = manager()
        val outside = File(root.parentFile, "elsewhere").apply {
            mkdirs()
            File(this, "keep.txt").writeText("keep")
        }
        val forged = AppBackup(
            dir = outside,
            packageName = "com.evil",
            label = "Evil",
            version = "",
            date = 0,
            apkFiles = emptyList(),
        )

        manager.delete(forged)

        assertTrue(File(outside, "keep.txt").exists())
    }

    @Test
    fun `a data archive belongs to exactly one package`() {
        assertTrue(archiveBelongsToPackage("com.a\ncom.a/base.apk\ncom.a/sub/file", "com.a"))
        assertTrue(archiveBelongsToPackage("com.a/", "com.a"))
        assertFalse(archiveBelongsToPackage("com.a/../com.b/file", "com.a"))
        assertFalse(archiveBelongsToPackage("com.b/base.apk", "com.a"))
        assertFalse(archiveBelongsToPackage("/com.a/base.apk", "com.a"))
        assertFalse(archiveBelongsToPackage("com.a\\base.apk", "com.a"))
        assertFalse(archiveBelongsToPackage("", "com.a"))
        assertFalse(archiveBelongsToPackage("com.a/base.apk", "../outside"))
    }
}
