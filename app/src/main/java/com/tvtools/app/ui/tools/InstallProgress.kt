package com.tvtools.app.ui.tools

import kotlin.math.max

enum class InstallStage {
    PREPARING, SENDING, RECONNECTING, VERIFYING, INSTALLING,
    DONE, FAILED, CANCELLED, INTERRUPTED;

    val isTerminal: Boolean
        get() = this == DONE || this == FAILED || this == CANCELLED || this == INTERRUPTED

    /** True while the TV is checking or installing the uploaded APK. */
    val isInstallActive: Boolean
        get() = this == VERIFYING || this == INSTALLING
}

/** State of an APK install shown in the Tools tab. */
data class InstallProgress(
    val title: String,
    val packageName: String? = null,
    val versionName: String? = null,
    /** Previewed before the upload; null until the TV has been asked about the package. */
    val kind: InstallKind? = null,
    val installedVersionCode: Long? = null,
    val installedVersionName: String? = null,
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    val stage: InstallStage = InstallStage.PREPARING,
    val startedAtMs: Long = System.currentTimeMillis(),
    val error: String? = null,
    /** 1 on the first try; higher after the link dropped and the upload restarted. */
    val attempt: Int = 1,
) {
    val percent: Int get() = installPercent(doneBytes, totalBytes)
    val bytesPerSecond: Long get() = installBytesPerSecond(doneBytes, System.currentTimeMillis() - startedAtMs)
    val etaSeconds: Long? get() = installEtaSeconds(totalBytes, doneBytes, bytesPerSecond)
    val isFinished: Boolean get() = stage.isTerminal

    val canCancel: Boolean
        get() = stage == InstallStage.PREPARING ||
            stage == InstallStage.SENDING ||
            stage == InstallStage.RECONNECTING
}

/**
 * One automatic retry after a dropped link. The APK is local, so restarting the upload
 * is safe; deterministic `pm` failures are never retried.
 */
internal const val INSTALL_ATTEMPTS = 2

internal fun installPercent(done: Long, total: Long): Int =
    if (total <= 0L) 0 else ((done.coerceIn(0L, total) * 100) / total).toInt().coerceIn(0, 100)

internal fun installBytesPerSecond(done: Long, elapsedMs: Long): Long =
    if (done <= 0L || elapsedMs <= 0L) 0 else max(0L, done * 1000 / elapsedMs)

internal fun installEtaSeconds(total: Long, done: Long, bytesPerSecond: Long): Long? {
    if (total <= 0L || done >= total || bytesPerSecond <= 0L) return null
    val remaining = total - done
    return (remaining + bytesPerSecond - 1) / bytesPerSecond
}

