package com.tvtools.app.adb

import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class AdbSessionLivenessTest {
    @Test
    fun twoMissesStillKeepTheSession() {
        val session = AdbSessionLiveness()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
    }

    @Test
    fun theThirdMissClosesTheSession() {
        val session = AdbSessionLiveness()
        repeat(MISSED_HEARTBEATS_BEFORE_DISCONNECT - 1) {
            assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        }
        assertTrue(session.shouldDisconnectAfterHeartbeat(replied = false))
    }

    @Test
    fun aSuccessfulHeartbeatClearsAnEarlierMiss() {
        val session = AdbSessionLiveness()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = true))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
    }

    @Test
    fun aSuccessfulCommandClearsAnEarlierMiss() {
        val session = AdbSessionLiveness()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        session.recordSuccess()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
    }

    @Test
    fun aTransferKeepsAPreexistingSlowProbeFromClosingItsTransport() {
        val session = AdbSessionLiveness()
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        session.startTransfer()
        session.startTransfer()
        session.endTransfer()
        assertTrue(session.hasTransfer)
        repeat(4) { assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false)) }
        session.endTransfer()
        assertFalse(session.hasTransfer)
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertFalse(session.shouldDisconnectAfterHeartbeat(replied = false))
        assertTrue(session.shouldDisconnectAfterHeartbeat(replied = false))
    }

    @Test
    fun aRecentCommandCountsAsAliveOnlyInsideItsWindow() {
        assertFalse(recentlyAlive(lastSuccessMs = 0, nowMs = 10_000, windowMs = 20_000))
        assertTrue(recentlyAlive(lastSuccessMs = 5_000, nowMs = 10_000, windowMs = 20_000))
        assertFalse(recentlyAlive(lastSuccessMs = 5_000, nowMs = 30_000, windowMs = 20_000))
        assertFalse(recentlyAlive(lastSuccessMs = 30_000, nowMs = 10_000, windowMs = 20_000))
    }

    @Test
    fun anyShellReplyProvesTheTransportIsAlive() {
        assertTrue(heartbeatReplyIsAlive("tvtools-heartbeat"))
        // A TV whose shell echoes the command or appends a newline is still healthy.
        assertTrue(heartbeatReplyIsAlive("tvtools-heartbeat\r\n"))
        assertTrue(heartbeatReplyIsAlive("tvtools-heartbeat\ntvtools-heartbeat\n"))
        assertFalse(heartbeatReplyIsAlive(""))
        assertFalse(heartbeatReplyIsAlive(" \r\n"))
    }
}
