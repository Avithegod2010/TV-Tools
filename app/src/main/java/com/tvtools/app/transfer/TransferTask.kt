package com.tvtools.app.transfer

import kotlin.math.max

/** One user-visible unit of work: an install, a file upload or a file download. */
enum class TransferKind { INSTALL, UPLOAD, DOWNLOAD }

/**
 * The pipeline is the same for every kind, so the UI can show the same stages:
 * prepare locally, send to the TV, verify the remote copy, install, done.
 */
enum class TransferStage {
    PREPARING,
    SENDING,
    VERIFYING,
    INSTALLING,
    RECONNECTING,
    DONE,
    FAILED,
    CANCELLED,
    INTERRUPTED;

    /** Terminal states never change again; the user may dismiss them. */
    val isTerminal: Boolean
        get() = this == DONE || this == FAILED || this == CANCELLED

    /** Work that is queued or running. A restored interrupted task is not active. */
    val isActive: Boolean
        get() = this == PREPARING || this == SENDING || this == VERIFYING ||
            this == INSTALLING || this == RECONNECTING

    /** The package manager owns this phase; cancelling here would leave a half-install. */
    val isInstalling: Boolean
        get() = this == INSTALLING || this == VERIFYING
}

/** How this APK relates to the copy on the TV. Used only to preview and to verify. */
enum class PackageState { ABSENT, SAME_VERSION, OLDER, NEWER }

data class TransferTask(
    val id: String,
    val kind: TransferKind,
    val label: String,
    val stage: TransferStage = TransferStage.PREPARING,
    val packageName: String? = null,
    val versionName: String? = null,
    val totalBytes: Long = 0,
    val doneBytes: Long = 0,
    /** 1 on the first try; bumped when a transient failure restarts the work. */
    val attempt: Int = 1,
    val maxAttempts: Int = defaultAttempts(kind),
    val error: String? = null,
    val startedAtMs: Long = 0,
    val updatedAtMs: Long = 0,
    /** The TV this work belongs to. A different one must never receive it. */
    val expectedHost: String? = null,
    /** Staged remote APK, kept so a retry does not upload again. */
    val remotePath: String? = null,
    /** Every staged remote path for a split install. */
    val remotePaths: List<String> = emptyList(),
    /** Local copies of the picked files, so a picker grant is not needed again. */
    val cachedPaths: List<String> = emptyList(),
    /** Original content URI, only for display and diagnostics. */
    val sourceUri: String? = null,
    /** Remote path for a download, or the destination folder for an upload. */
    val destination: String? = null,
    /** Version of the APK being installed, used to verify the outcome. */
    val incomingVersionCode: Long? = null,
    /** Package state before the install, used to prove a reinstall actually ran. */
    val previousVersionCode: Long? = null,
    val previousVersionName: String? = null,
    val previousUpdateTime: String? = null,
    val predictedState: PackageState? = null,
    /** The pre-install snapshot is taken once, so a retry can still compare against it. */
    val baselineCaptured: Boolean = false,
    /** True when this task was restored after the process died. */
    val restored: Boolean = false,
) {
    val percent: Int get() = transferPercent(doneBytes, totalBytes)
    val bytesPerSecond: Long get() = transferBytesPerSecond(doneBytes, updatedAtMs - startedAtMs)
    val etaSeconds: Long? get() = transferEtaSeconds(totalBytes, doneBytes, bytesPerSecond)
    val isFinished: Boolean get() = stage.isTerminal
    val canCancel: Boolean get() = stage.isActive && !stage.isInstalling
}

internal fun defaultAttempts(kind: TransferKind): Int = when (kind) {
    // An install is the expensive case; one automatic retry covers a flapping link.
    TransferKind.INSTALL -> 2
    TransferKind.UPLOAD -> 2
    TransferKind.DOWNLOAD -> 2
}

internal fun transferPercent(done: Long, total: Long): Int =
    if (total <= 0L) 0 else ((done.coerceIn(0L, total) * 100) / total).toInt().coerceIn(0, 100)

internal fun transferBytesPerSecond(done: Long, elapsedMs: Long): Long =
    if (done <= 0L || elapsedMs <= 0L) 0 else max(0L, done * 1000 / elapsedMs)

internal fun transferEtaSeconds(total: Long, done: Long, bytesPerSecond: Long): Long? {
    if (total <= 0L || done >= total || bytesPerSecond <= 0L) return null
    val remaining = total - done
    return (remaining + bytesPerSecond - 1) / bytesPerSecond
}

internal fun packageState(installed: Long?, incoming: Long?): PackageState = when {
    installed == null || incoming == null -> PackageState.ABSENT
    incoming > installed -> PackageState.OLDER
    incoming == installed -> PackageState.SAME_VERSION
    else -> PackageState.NEWER
}

/**
 * Did this install actually land? A version comparison is enough for a new install or an
 * upgrade. A reinstall of the same version cannot be proven that way, because the old copy
 * already reports the same version, so it needs a changed update time.
 */
internal fun installLandedFromState(
    before: PackageSnapshot?,
    after: PackageSnapshot?,
    incomingVersionCode: Long?,
    predicted: PackageState?,
    requireChangedUpdateTime: Boolean,
): Boolean {
    if (after == null) return false
    val version = after.versionCode
    if (version == null || incomingVersionCode == null) return false
    return when {
        // A reinstall must move lastUpdateTime; the version alone proves nothing.
        requireChangedUpdateTime || predicted == PackageState.SAME_VERSION ->
            after.lastUpdateTime != null && after.lastUpdateTime != before?.lastUpdateTime

        before == null -> version == incomingVersionCode
        else -> version >= incomingVersionCode
    }
}

/** Version and update time from `dumpsys package`; null fields when the TV hides them. */
data class PackageSnapshot(
    val versionCode: Long? = null,
    val lastUpdateTime: String? = null,
)
