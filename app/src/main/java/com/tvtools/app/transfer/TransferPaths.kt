package com.tvtools.app.transfer

import com.tvtools.app.util.isSafeFileName
import com.tvtools.app.util.safeFileName
import java.io.File

/**
 * Pure path rules for transfers: a name that came from the TV, or a destination that came
 * from a persisted task, is only used after one of these has accepted it.
 */

/** Names the app itself stages under /data/local/tmp, and the only remote paths it deletes. */
private val STAGING_REMOTE_PATH = Regex(
    "^/data/local/tmp/tvtools_(?:install_[0-9A-Za-z-]{8,40}\\.apk|split_[0-9A-Za-z-]{8,40}/[0-9]{1,2}\\.apk|install_[0-9A-Za-z-]{8,40}|split_[0-9A-Za-z-]{8,40})$",
)

/** A download keeps the name the TV offered, but only the last segment of it. */
internal fun safeDownloadName(name: String, fallback: String): String =
    safeFileName(name, fallback)

/**
 * An absolute TV path with every segment checked. Returns null for anything that could
 * climb out of the folder the user selected, or that would reach a shell as more than data.
 */
internal fun normalizeRemotePath(path: String): String? {
    val trimmed = path.trim()
    if (!trimmed.startsWith('/')) return null
    if (trimmed.length > 1024) return null
    if (trimmed.any { it == '\\' || it == '\u0000' || it.code < 0x20 || it.code == 0x7F }) return null
    val segments = trimmed.split('/').drop(1)
    if (segments.isEmpty()) return null
    if (segments.any { it.isEmpty() || it == "." || it == ".." }) return null
    if (segments.any { !isSafeFileName(it) }) return null
    return "/" + segments.joinToString("/")
}

internal fun isStagingRemotePath(path: String): Boolean = STAGING_REMOTE_PATH.matches(path)

/** Local staging lives in one generated folder per task: <stage>/<id>/source*. */
internal fun isStagingLocalPath(stageDir: File, path: String): Boolean {
    val parent = File(path).parentFile ?: return false
    val base = runCatching { stageDir.canonicalFile }.getOrNull() ?: return false
    val owner = runCatching { parent.parentFile?.canonicalFile }.getOrNull() ?: return false
    return owner == base
}

/** How much a split archive may expand to: 4 GiB, and never into the last 256 MiB. */
internal fun splitArchiveBudget(freeBytes: Long): Long =
    (freeBytes - 256L * 1024L * 1024L).coerceIn(0L, 4L * 1024L * 1024L * 1024L)

/**
 * Persisted tasks come back from a JSON file that the app writes but an attacker may have
 * replaced (a crafted backup, or a download that escaped its folder). Rebuild the paths
 * from the rules instead of trusting them.
 */
internal fun sanitizeRestoredTask(task: TransferTask, stageDir: File): TransferTask {
    val local = task.cachedPaths.filter { isStagingLocalPath(stageDir, it) }
    val remote = task.remotePaths.filter { isStagingRemotePath(it) }
    return task.copy(
        // A split APK set cannot be restored by silently dropping a rejected member.
        cachedPaths = if (task.kind == TransferKind.INSTALL && local.size != task.cachedPaths.size)
            emptyList() else local,
        remotePaths = remote,
        remotePath = task.remotePath?.takeIf { isStagingRemotePath(it) },
    )
}
