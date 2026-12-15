package com.tvtools.app.transfer

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TransferLogicTest {
    @Test
    fun `progress is clamped and safe on unknown totals`() {
        assertEquals(0, transferPercent(0, 100))
        assertEquals(50, transferPercent(50, 100))
        assertEquals(100, transferPercent(250, 100))
        assertEquals(0, transferPercent(10, 0))
        assertEquals(0, transferPercent(-5, 100))
    }

    @Test
    fun `speed and eta use only elapsed bytes`() {
        assertEquals(0, transferBytesPerSecond(0, 1_000))
        assertEquals(0, transferBytesPerSecond(100, 0))
        assertEquals(2_000, transferBytesPerSecond(2_000, 1_000))
        assertEquals(10L, transferEtaSeconds(total = 1_000, done = 0, bytesPerSecond = 100))
        assertNull(transferEtaSeconds(total = 1_000, done = 1_000, bytesPerSecond = 100))
    }

    @Test
    fun `package state separates new, upgrade and reinstall`() {
        assertEquals(PackageState.ABSENT, packageState(null, 5))
        assertEquals(PackageState.OLDER, packageState(4, 5))
        assertEquals(PackageState.SAME_VERSION, packageState(5, 5))
        assertEquals(PackageState.NEWER, packageState(6, 5))
    }

    @Test
    fun `a new install is proven by the published version`() {
        assertTrue(
            installLandedFromState(
                before = null,
                after = PackageSnapshot(versionCode = 5, lastUpdateTime = "t1"),
                incomingVersionCode = 5,
                predicted = PackageState.ABSENT,
                requireChangedUpdateTime = false,
            ),
        )
        assertFalse(
            installLandedFromState(
                before = null,
                after = PackageSnapshot(versionCode = 4, lastUpdateTime = "t1"),
                incomingVersionCode = 5,
                predicted = PackageState.ABSENT,
                requireChangedUpdateTime = false,
            ),
        )
    }

    @Test
    fun `an upgrade is proven when the version reached the target`() {
        val before = PackageSnapshot(versionCode = 4, lastUpdateTime = "t1")
        assertTrue(
            installLandedFromState(
                before = before,
                after = PackageSnapshot(versionCode = 5, lastUpdateTime = "t2"),
                incomingVersionCode = 5,
                predicted = PackageState.OLDER,
                requireChangedUpdateTime = false,
            ),
        )
    }

    @Test
    fun `a reinstall needs a changed update time, not just a matching version`() {
        val before = PackageSnapshot(versionCode = 5, lastUpdateTime = "t1")
        // The old copy already reports version 5. This must not count as success.
        assertFalse(
            installLandedFromState(
                before = before,
                after = PackageSnapshot(versionCode = 5, lastUpdateTime = "t1"),
                incomingVersionCode = 5,
                predicted = PackageState.SAME_VERSION,
                requireChangedUpdateTime = true,
            ),
        )
        assertTrue(
            installLandedFromState(
                before = before,
                after = PackageSnapshot(versionCode = 5, lastUpdateTime = "t2"),
                incomingVersionCode = 5,
                predicted = PackageState.SAME_VERSION,
                requireChangedUpdateTime = true,
            ),
        )
    }

    @Test
    fun `a missing snapshot never proves anything`() {
        assertFalse(
            installLandedFromState(
                before = null,
                after = null,
                incomingVersionCode = 5,
                predicted = PackageState.ABSENT,
                requireChangedUpdateTime = false,
            ),
        )
    }

    @Test
    fun `split bundles are recognised by every common archive extension`() {
        listOf("apks", "xapk", "zip", "apkm", "APKM").forEach { extension ->
            assertTrue(extension, isApkBundleExtension(extension))
        }
        assertFalse(isApkBundleExtension("apk"))
        assertFalse(isApkBundleExtension(""))
    }

    @Test
    fun `installs get one retry and only unsupported phases are cancellable`() {
        assertEquals(2, defaultAttempts(TransferKind.INSTALL))
        assertEquals(2, defaultAttempts(TransferKind.UPLOAD))
        val preparing = TransferTask(id = "a", kind = TransferKind.INSTALL, label = "x")
        assertTrue(preparing.canCancel)
        assertFalse(preparing.copy(stage = TransferStage.INSTALLING).canCancel)
        assertFalse(preparing.copy(stage = TransferStage.VERIFYING).canCancel)
        assertTrue(preparing.copy(stage = TransferStage.RECONNECTING).canCancel)
    }
}