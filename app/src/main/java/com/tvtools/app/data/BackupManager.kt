package com.tvtools.app.data

import android.content.Context
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.adb.adbShellQuote
import com.tvtools.app.util.isValidPackageName
import com.tvtools.app.util.resolveChild
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.io.File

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
) {
    constructor(context: Context) : this(
        File(context.getExternalFilesDir(null), "backups"),
        { pkg -> context.getString(R.string.backup_no_apk_paths, pkg) },
    )

    /** Test seam: a plain directory, no Android context. */
    internal constructor(root: File) : this(root, { pkg -> "No APK paths for $pkg" })

    init {
        root.mkdirs()
    }

    fun list(): List<AppBackup> {
        return root.listFiles()
            ?.filter { it.isDirectory }
            ?.mapNotNull { dir -> readMeta(dir) }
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
    ): AppBackup = withContext(Dispatchers.IO) {
        // The package name decides a directory and reaches a shell command. It is a name
        // from the TV, so it is checked here rather than trusted from the caller.
        require(isValidPackageName(app.packageName)) { noApkPaths(app.packageName) }
        val paths = adb.getPackagePaths(app.packageName)
        require(paths.isNotEmpty()) { noApkPaths(app.packageName) }

        val dir = resolveChild(root, app.packageName) ?: error(noApkPaths(app.packageName))
        if (dir.exists()) dir.deleteRecursively()
        dir.mkdirs()

        val files = ArrayList<File>()
        paths.forEachIndexed { index, remote ->
            val name = if (index == 0) "base.apk" else "split_$index.apk"
            val out = File(dir, name)
            adb.pullFile(remote, out, onProgress = { done ->
                onProgress?.invoke(done, 0)
            })
            files.add(out)
        }

        File(dir, "meta.txt").writeText(
            "pkg=${app.packageName}\n" +
                "label=${app.label ?: app.packageName}\n" +
                "version=${app.versionName ?: ""}\n" +
                "date=${System.currentTimeMillis()}\n"
        )

        AppBackup(
            dir = dir,
            packageName = app.packageName,
            label = app.label ?: app.packageName,
            version = app.versionName ?: "",
            date = System.currentTimeMillis(),
            apkFiles = files,
        )
    }

    /**
     * Best-effort data backup: tars the app's *external* data
     * (/sdcard/Android/data/<pkg>) which is readable by the shell user.
     * Internal /data/data is not accessible without root.
     */
    suspend fun createDataBackup(adb: AdbClient, packageName: String): Boolean = withContext(Dispatchers.IO) {
        if (!isValidPackageName(packageName)) return@withContext false
        val dir = resolveChild(root, packageName) ?: return@withContext false
        try {
            val remote = REMOTE_DATA_TAR
            adb.exec(
                "tar -cf $remote -C /sdcard/Android/data ${adbShellQuote(packageName)} 2>/dev/null; " +
                    "stat -c %s $remote 2>/dev/null",
                timeoutMs = 120_000,
            ).trim().toLongOrNull()?.let { size ->
                if (size <= 0) return@withContext false
                dir.mkdirs()
                adb.pullFile(remote, File(dir, "data.tar"))
                adb.exec("rm -f $remote", timeoutMs = 15_000)
                true
            } ?: false
        } catch (_: Exception) {
            false
        }
    }

    suspend fun restoreDataBackup(adb: AdbClient, backup: AppBackup): Boolean = withContext(Dispatchers.IO) {
        val dir = resolveChild(root, backup.dir.name) ?: return@withContext false
        val tar = File(dir, "data.tar")
        if (!tar.isFile) return@withContext false
        try {
            adb.pushFile(tar, REMOTE_DATA_TAR)
            // An imported archive can hold any member names. The package it restores into
            // is the one this backup belongs to, so anything else is refused outright.
            val members = adb.exec("tar -tf $REMOTE_DATA_TAR 2>/dev/null", timeoutMs = 30_000)
            if (!archiveBelongsToPackage(members, dir.name)) {
                adb.exec("rm -f $REMOTE_DATA_TAR", timeoutMs = 15_000)
                return@withContext false
            }
            adb.exec(
                "mkdir -p /sdcard/Android/data && " +
                    "tar -xf $REMOTE_DATA_TAR -C /sdcard/Android/data; rm -f $REMOTE_DATA_TAR",
                timeoutMs = 120_000,
            )
            true
        } catch (_: Exception) {
            false
        }
    }

    /**
     * Deletes only the directory this row was listed from, and only while it is still a
     * direct child of the backup store. Metadata cannot redirect the deletion.
     */
    fun delete(backup: AppBackup) {
        val target = resolveChild(root, backup.dir.name) ?: return
        if (target.isDirectory) target.deleteRecursively()
    }

    fun rootDir(): File = root

    private companion object {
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
