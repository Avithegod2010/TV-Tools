package com.tvtools.app.data

import android.content.Context
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.adbShellQuote
import com.tvtools.app.util.isValidPackageName
import com.tvtools.app.util.resolveChild
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

data class AppBackup(
    /**
     * The directory this row was listed from. It is the backup's filesystem identity:
     * everything the app does to a backup uses [dir], never a value read from its metadata.
     */
    val dir: File,
    val packageName: String,
    val label: String,
    val version: String,
    val date: Long,
    val apkFiles: List<File>,
    val hasData: Boolean = false,
    /** `meta.txt` disagreed with the listed directory. Shown as a warning; never trusted. */
    val metadataMismatch: Boolean = false,
) {
    val totalBytes: Long get() = apkFiles.sumOf { it.length() }
}

/** Stores app backups (base APK + splits + metadata) in app-specific external storage. */
class BackupManager private constructor(
    private val root: File,
    private val noApkPaths: (String) -> String,
    private val refreshStore: BackupRefreshStore = BackupRefreshStore(root),
) {
    constructor(context: Context) : this(
        File(context.getExternalFilesDir(null), "backups"),
        { pkg -> context.getString(R.string.backup_no_apk_paths, pkg) },
    )

    /** Test seam: a plain directory, no Android context. */
    internal constructor(root: File, refreshStore: BackupRefreshStore = BackupRefreshStore(root)) :
        this(root, { pkg -> "No APK paths for $pkg" }, refreshStore)

    init {
        root.mkdirs()
    }

    suspend fun list(): List<AppBackup> = withContext(Dispatchers.IO) {
        storeLock.withLock {
            // If storage is temporarily unavailable, still show other readable backups.
            runCatching { refreshStore.recover() }
            listBackups()
        }
    }

    private fun listBackups(): List<AppBackup> {
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir -> checkedBackupDirectory(dir.name)?.let(::readMeta) }
            ?.sortedByDescending { it.date }
            ?: emptyList()
    }

    private fun readMeta(dir: File): AppBackup? {
        val meta = File(dir, "meta.txt")
        if (!meta.isFile) return null
        // An imported backup is an untrusted document: never pull a metadata file of its
        // choosing into the heap just to draw a row.
        val map = if (meta.length() in 1..META_MAX_BYTES) readMetaLines(meta) else emptyMap()
        val files = dir.listFiles { f -> f.isFile && f.extension == "apk" }?.sortedBy { it.name } ?: return null
        if (files.isEmpty()) return null
        val listedName = dir.name
        val metaPackage = map["pkg"].orEmpty()
        return AppBackup(
            dir = dir,
            // A metadata package that is not a package name is display text at most.
            packageName = metaPackage.takeIf { isValidPackageName(it) } ?: listedName,
            label = map["label"]?.take(MAX_LABEL_CHARS)?.takeIf { it.isNotBlank() } ?: listedName,
            version = map["version"]?.take(MAX_VERSION_CHARS).orEmpty(),
            date = map["date"]?.toLongOrNull() ?: dir.lastModified(),
            apkFiles = files,
            hasData = File(dir, "data.tar").isFile,
            metadataMismatch = metaPackage.isNotEmpty() && metaPackage != listedName,
        )
    }

    private fun readMetaLines(meta: File): Map<String, String> {
        val out = HashMap<String, String>()
        runCatching {
            meta.bufferedReader(Charsets.UTF_8).use { reader ->
                var budget = META_MAX_BYTES
                while (out.size < META_MAX_LINES) {
                    val line = reader.readLine() ?: break
                    budget -= line.length + 1
                    if (budget < 0) break
                    val i = line.indexOf('=')
                    if (i > 0) out[line.substring(0, i)] = line.substring(i + 1)
                }
            }
        }
        return out
    }

    /** Backs up one app: all APK paths (base + splits) + metadata. */
    suspend fun create(
        adb: AdbClient,
        app: TvApp,
        onProgress: ((Long, Long) -> Unit)? = null,
    ): AppBackup {
        val selection = adb.deviceSelection ?: throw AdbClient.SelectedSessionLost()
        return adb.withDeviceSession(selection) {
            createApkBackup(
                app = app,
                paths = { adb.getPackagePaths(app.packageName) },
                expectedSize = { remote ->
                    val stat = adb.statFile(remote)
                    if (stat.exists && !stat.isDirectory) stat.size else 0L
                },
                pull = { remote, out, size ->
                    adb.pullFile(remote, out, expectedSize = size, onProgress = { done ->
                        onProgress?.invoke(done, 0)
                    })
                },
                beforePublish = { adb.requireDeviceSession() },
            )
        }
    }

    internal suspend fun createApkBackup(
        app: TvApp,
        paths: suspend () -> List<String>,
        expectedSize: suspend (String) -> Long,
        pull: suspend (String, File, Long) -> Unit,
        beforePublish: suspend () -> Unit = {},
    ): AppBackup = withStore {
        require(isValidPackageName(app.packageName)) { noApkPaths(app.packageName) }
        val remotePaths = paths()
        require(remotePaths.isNotEmpty()) { noApkPaths(app.packageName) }
        val dir = checkedBackupDirectory(app.packageName) ?: error(noApkPaths(app.packageName))
        refreshStore.replace(dir) { stage ->
            val files = remotePaths.mapIndexed { index, remote ->
                val name = if (index == 0) "base.apk" else "split_$index.apk"
                val expected = expectedSize(remote)
                if (expected <= 0) throw IOException("Could not verify missing or empty APK")
                val staged = File(stage, name)
                pull(remote, staged, expected)
                if (!staged.isFile || staged.length() != expected) {
                    throw IOException("Incomplete APK backup")
                }
                File(dir, name)
            }

            val archive = File(dir, "data.tar")
            val hasData = Files.exists(archive.toPath(), LinkOption.NOFOLLOW_LINKS)
            if (hasData) {
                if (!Files.isRegularFile(archive.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                    throw IOException("Could not retain the previous app data backup")
                }
                val staged = archive.copyTo(File(stage, "data.tar"))
                if (staged.length() != archive.length()) {
                    throw IOException("Could not retain the previous app data backup")
                }
            }

            val date = System.currentTimeMillis()
            File(stage, "meta.txt").writeText(
                "pkg=${app.packageName}\n" +
                    "label=${app.label ?: app.packageName}\n" +
                    "version=${app.versionName ?: ""}\n" +
                    "date=$date\n"
            )

            beforePublish()
            currentCoroutineContext().ensureActive()
            AppBackup(
                dir = dir,
                packageName = app.packageName,
                label = app.label ?: app.packageName,
                version = app.versionName ?: "",
                date = date,
                apkFiles = files,
                hasData = hasData,
            )
        }
    }

    /**
     * Best-effort data backup: tars the app's *external* data
     * (/sdcard/Android/data/<pkg>) which is readable by the shell user.
     * Internal /data/data is not accessible without root.
     */
    suspend fun createDataBackup(adb: AdbClient, packageName: String): Boolean = withStore {
        if (!isValidPackageName(packageName)) return@withStore false
        val dir = resolveChild(root, packageName) ?: return@withStore false
        try {
            val remote = REMOTE_DATA_TAR
            adb.exec(
                "tar -cf $remote -C /sdcard/Android/data ${adbShellQuote(packageName)} 2>/dev/null; " +
                    "stat -c %s $remote 2>/dev/null",
                timeoutMs = 120_000,
            ).trim().toLongOrNull()?.let { size ->
                if (size <= 0) return@withStore false
                dir.mkdirs()
                adb.pullFile(remote, File(dir, "data.tar"))
                adb.exec("rm -f $remote", timeoutMs = 15_000)
                true
            } ?: false
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
    }

    suspend fun restoreDataBackup(adb: AdbClient, backup: AppBackup): Boolean = withStore {
        val dir = resolveChild(root, backup.dir.name) ?: return@withStore false
        val tar = File(dir, "data.tar")
        if (!tar.isFile) return@withStore false
        try {
            adb.pushFile(tar, REMOTE_DATA_TAR)
            // An imported archive can hold any member names. The package it restores into
            // is the one this backup belongs to, so anything else is refused outright.
            val members = adb.exec("tar -tf $REMOTE_DATA_TAR 2>/dev/null", timeoutMs = 30_000)
            if (!archiveBelongsToPackage(members, dir.name)) {
                adb.exec("rm -f $REMOTE_DATA_TAR", timeoutMs = 15_000)
                return@withStore false
            }
            adb.exec(
                "mkdir -p /sdcard/Android/data && " +
                    "tar -xf $REMOTE_DATA_TAR -C /sdcard/Android/data; rm -f $REMOTE_DATA_TAR",
                timeoutMs = 120_000,
            )
            true
        } catch (error: CancellationException) {
            throw error
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Deletes only the directory this row was listed from, and only while it is still a
     * direct child of the backup store. Metadata cannot redirect the deletion.
     */
    suspend fun delete(backup: AppBackup): Unit = withStore {
        val target = checkedBackupDirectory(backup.dir.name) ?: return@withStore
        if (!target.isDirectory || target != backup.dir.canonicalFile) return@withStore
        val current = readMeta(target) ?: return@withStore
        if (current != backup) throw IOException("Backup changed; refresh the list before deleting")
        if (!target.deleteRecursively()) throw IOException("Could not delete the backup")
    }

    suspend fun restoreApkBackup(adb: AdbClient, backup: AppBackup): String = withStore {
        val dir = checkedBackupDirectory(backup.dir.name) ?: throw IOException("Backup is unavailable")
        val current = readMeta(dir) ?: throw IOException("Backup is unavailable")
        if (current != backup) throw IOException("Backup changed; refresh the list before restoring")
        adb.installSplitApk(current.apkFiles)
    }

    suspend fun exportEncrypted(output: File, passphrase: CharArray): Unit = withStore {
        BackupCrypto.export(root, output, passphrase)
    }

    suspend fun importEncrypted(input: File, passphrase: CharArray): Int = withStore {
        BackupCrypto.import(input, root, passphrase)
    }

    private fun checkedBackupDirectory(name: String): File? =
        resolveChild(root, name)?.takeIf { it.name == name }

    private suspend fun <T> withStore(action: suspend () -> T): T = withContext(Dispatchers.IO) {
        storeLock.withLock {
            refreshStore.recover()
            action()
        }
    }

    private companion object {
        // Apps and Backups view models have different manager instances for the same store.
        val storeLock = Mutex()
        const val META_MAX_BYTES = 8 * 1024
        const val META_MAX_LINES = 16
        const val MAX_LABEL_CHARS = 120
        const val MAX_VERSION_CHARS = 40
        const val REMOTE_DATA_TAR = "/data/local/tmp/tvtools_data.tar"
    }
}

/**
 * True when every member of a `tar -tf` listing lives under [pkg] and nowhere else.
 * A single `..` segment, an absolute member or a backslash rejects the whole archive.
 */
internal fun archiveBelongsToPackage(listing: String, pkg: String): Boolean {
    if (!isValidPackageName(pkg)) return false
    val lines = listing.replace("\r\n", "\n").lines().map { it.trim() }.filter { it.isNotEmpty() }
    if (lines.isEmpty()) return false
    return lines.all { line ->
        // tar prints a directory member with a trailing slash: "com.foo/".
        val member = line.removePrefix("./").trimEnd('/')
        if (member.isEmpty()) return@all false
        if (member.startsWith('/')) return@all false
        if (member.any { it == '\\' || it == '\u0000' || it.code < 0x20 || it.code == 0x7F }) return@all false
        val segments = member.split('/')
        segments.firstOrNull() == pkg && segments.none { it.isEmpty() || it == ".." || it == "." }
    }
}
