package com.tvtools.app.data

import java.io.File
import java.io.IOException
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.CoroutineStart
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertThrows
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
    fun `metadata cannot redirect the deletion`() = runBlocking {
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
    fun `an empty package value does not wipe the backup store`() = runBlocking {
        val (manager, root) = manager()
        backupDir(root, "com.one", "pkg=\n")
        backupDir(root, "com.two", "pkg=com.two\n")

        manager.delete(manager.list().first { it.dir.name == "com.one" })

        assertTrue(root.isDirectory)
        assertFalse(File(root, "com.one").exists())
        assertTrue(File(root, "com.two").exists())
    }

    @Test
    fun `metadata that disagrees with the folder is flagged and never trusted`() = runBlocking {
        val (manager, root) = manager()
        backupDir(root, "com.listed", "pkg=com.other\nlabel=Other\n")

        val backup = manager.list().single()

        assertEquals("com.other", backup.packageName)
        assertTrue(backup.metadataMismatch)
        assertEquals("com.listed", backup.dir.name)
    }

    @Test
    fun `oversized metadata is ignored instead of read into memory`() = runBlocking {
        val (manager, root) = manager()
        backupDir(root, "com.big", "pkg=com.big\nlabel=" + "x".repeat(1024 * 1024))

        val backup = manager.list().single()

        assertEquals("com.big", backup.packageName)
        assertFalse(backup.metadataMismatch)
        assertEquals("com.big", backup.label)
    }

    @Test
    fun `a backup that is not a child of the store deletes nothing`() = runBlocking {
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

    private val packageName = "com.fixture"
    private val tvApp = TvApp(packageName, "/base.apk", 8, false, "Fixture", "2")

    private fun prior(root: File): File =
        backupDir(root, packageName, "pkg=$packageName\nlabel=Old\nversion=1\ndate=12\n").apply {
            File(this, "split_1.apk").writeText("old split")
            File(this, "data.tar").writeText("separately saved data")
        }

    private fun snapshot(dir: File): Map<String, String> =
        dir.listFiles().orEmpty().associate { it.name to it.readText() }

    private suspend fun create(
        manager: BackupManager,
        files: List<String> = listOf("new base"),
        expectedSize: suspend (String) -> Long = { files[it.toInt()].length.toLong() },
        pull: suspend (String, File, Long) -> Unit = { remote, out, _ -> out.writeText(files[remote.toInt()]) },
    ): AppBackup = manager.createApkBackup(tvApp, { files.indices.map(Int::toString) }, expectedSize, pull)

    @Test
    fun `first backup publishes every APK and its metadata`() = runBlocking {
        val (manager, _) = manager()
        val created = create(manager, files = listOf("new base", "new split"))
        assertTrue(created.apkFiles.all(File::isFile))
        assertEquals(listOf("new base", "new split"), created.apkFiles.map(File::readText))
        assertEquals(created, manager.list().single())
        assertFalse(created.hasData)
    }

    @Test
    fun `successful refresh replaces stale splits and keeps separately saved app data`() = runBlocking {
        val (manager, root) = manager()
        val target = prior(root)
        val created = create(manager)
        assertEquals(setOf("base.apk", "meta.txt", "data.tar"), snapshot(target).keys)
        assertEquals("new base", File(target, "base.apk").readText())
        assertEquals("separately saved data", File(target, "data.tar").readText())
        assertEquals("2", manager.list().single().version)
        assertTrue(created.hasData)
    }

    @Test
    fun `APK creation preserves a data-only directory`() = runBlocking {
        val (manager, root) = manager()
        val target = File(root, packageName).apply { mkdir() }
        File(target, "data.tar").writeText("data only")
        assertTrue(manager.list().isEmpty())
        assertTrue(create(manager).hasData)
        assertEquals("data only", File(target, "data.tar").readText())
    }

    @Test
    fun `failed split transfer preserves the prior generation byte for byte`() {
        val (manager, root) = manager()
        val target = prior(root)
        val before = snapshot(target)
        assertThrows(IOException::class.java) {
            runBlocking {
                create(manager, listOf("new base", "new split"), pull = { path, out, _ ->
                    if (path == "1") {
                        out.writeText("partial")
                        throw IOException("fixture disconnected")
                    }
                    out.writeText("new base")
                })
            }
        }
        assertEquals(before, snapshot(target))
        assertEquals("1", runBlocking { manager.list().single().version })
    }

    @Test
    fun `wrong size and empty remote size do not publish a backup`() {
        val (manager, root) = manager()
        val target = prior(root)
        val before = snapshot(target)
        assertThrows(IOException::class.java) {
            runBlocking {
                create(manager, pull = { _, out, _ -> out.writeText("short") })
            }
        }
        assertThrows(IOException::class.java) { runBlocking { create(manager, expectedSize = { 0 }) } }
        assertEquals(before, snapshot(target))
    }

    @Test
    fun `cancelled refresh leaves the previous backup available and propagates cancellation`() {
        val (manager, root) = manager()
        val target = prior(root)
        val before = snapshot(target)
        assertThrows(CancellationException::class.java) {
            runBlocking {
                create(manager, pull = { _, out, _ ->
                    out.writeText("partial")
                    throw CancellationException("fixture cancelled")
                })
            }
        }
        assertEquals(before, snapshot(target))
        assertEquals("1", runBlocking { manager.list().single().version })
    }

    @Test
    fun `failure to publish rolls back the rename`() {
        val root = temp.newFolder("backups")
        val target = prior(root)
        val before = snapshot(target)
        val store = BackupRefreshStore(root) { from, to ->
            from.name != "staging" && from.renameTo(to)
        }
        assertThrows(IOException::class.java) { runBlocking { create(BackupManager(root, store)) } }
        assertEquals(before, snapshot(target))
        assertEquals("1", runBlocking { BackupManager(root).list().single().version })
    }

    @Test
    fun `failed rollback keeps the previous backup for next access`() {
        val root = temp.newFolder("backups")
        val target = prior(root)
        val before = snapshot(target)
        val store = BackupRefreshStore(root) { from, to ->
            // The old directory can be moved aside, but storage rejects both later moves.
            from == target && from.renameTo(to)
        }
        assertThrows(IOException::class.java) { runBlocking { create(BackupManager(root, store)) } }
        assertFalse(target.exists())
        assertEquals("1", runBlocking { BackupManager(root).list().single().version })
        assertEquals(before, snapshot(target))
    }

    @Test
    fun `restart restores an interrupted swap and discards abandoned staging`() = runBlocking {
        val (_, root) = manager()
        val target = prior(root)
        val before = snapshot(target)
        val work = File(root.parentFile, ".tvtools-refresh-backups")
        val previous = File(work, "previous").apply { mkdirs() }
        assertTrue(target.renameTo(File(previous, packageName)))
        val staging = File(work, "staging").apply { mkdir() }
        File(staging, "base.apk").writeText("not published")
        assertEquals("1", BackupManager(root).list().single().version)
        assertEquals(before, snapshot(target))
        assertFalse(staging.exists())
    }

    @Test
    fun `an older row cannot delete a newly published backup`() {
        val (manager, root) = manager()
        prior(root)
        val oldRow = runBlocking { manager.list().single() }
        val replacement = runBlocking { create(manager) }
        assertThrows(IOException::class.java) { runBlocking { manager.delete(oldRow) } }
        assertEquals(replacement, runBlocking { manager.list().single() })
    }

    @Test
    fun `separate managers serialize reads and mutations during replacement`() = runBlocking {
        val (writer, root) = manager()
        prior(root)
        val reader = BackupManager(root)
        val started = CompletableDeferred<Unit>()
        val release = CompletableDeferred<Unit>()
        withTimeout(5_000) {
            val refreshing = async {
                create(writer, pull = { _, file, _ ->
                    started.complete(Unit)
                    release.await()
                    file.writeText("new base")
                })
            }
            started.await()
            withContext(Dispatchers.IO) {
                // list() uses this same dispatcher; undispatched start reaches the lock
                // immediately instead of merely queueing a read that has not run yet.
                val listing = async(start = CoroutineStart.UNDISPATCHED) { reader.list() }
                assertFalse(listing.isCompleted)
                release.complete(Unit)
                assertEquals(refreshing.await(), listing.await().single())
            }
        }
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
