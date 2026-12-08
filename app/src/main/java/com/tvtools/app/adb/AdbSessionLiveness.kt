package com.tvtools.app.adb

/** Three failed probes in a row, not two, before a busy TV is treated as gone. */
internal const val MISSED_HEARTBEATS_BEFORE_DISCONNECT = 3

/** Transport timers and transfer leases are serialized by AdbClient's session lock. */
internal class AdbSessionLiveness {
    private var transfers = 0
    private var missedHeartbeats = 0

    val hasTransfer: Boolean get() = transfers > 0

    fun startTransfer() {
        transfers++
        missedHeartbeats = 0
    }

    fun endTransfer() {
        check(transfers > 0)
        transfers--
    }

    /** Any completed command proves the link is alive and clears earlier probe failures. */
    fun recordSuccess() {
        missedHeartbeats = 0
    }

    fun shouldDisconnectAfterHeartbeat(replied: Boolean): Boolean {
        if (replied || hasTransfer) {
            missedHeartbeats = 0
            return false
        }
        return ++missedHeartbeats >= MISSED_HEARTBEATS_BEFORE_DISCONNECT
    }
}

/**
 * A command that completed recently is stronger evidence than a shell probe. This keeps the
 * watchdog from tearing down a slow TV while stats polling or a remote key press is working.
 */
internal fun recentlyAlive(lastSuccessMs: Long, nowMs: Long, windowMs: Long): Boolean =
    lastSuccessMs > 0 && nowMs >= lastSuccessMs && nowMs - lastSuccessMs < windowMs

/**
 * A heartbeat reply proves the transport only when the shell answered at all. Some TVs echo
 * the command or append a newline, and an older check compared the exact string, which made
 * a healthy session look dead every few probes. An empty reply is the only failure signal
 * here; a timeout or a dropped stream is handled by the caller.
 */
internal fun heartbeatReplyIsAlive(reply: String): Boolean = reply.isNotBlank()
