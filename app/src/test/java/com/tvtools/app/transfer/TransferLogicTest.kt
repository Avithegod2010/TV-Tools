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
    fun `a fresh install requires confirmed absence and the exact incoming version`() {
        val absent = PackageSnapshot(confirmedAbsent = true)
        assertTrue(installLandedFromState(absent, PackageSnapshot(5), 5))
        assertFalse(installLandedFromState(absent, PackageSnapshot(4), 5))
        assertFalse(installLandedFromState(absent, PackageSnapshot(6), 5))
        assertFalse(installLandedFromState(null, PackageSnapshot(5), 5))
        assertFalse(installLandedFromState(PackageSnapshot(), PackageSnapshot(5), 5))
    }

    @Test
    fun `the version must change to the exact target`() {
        assertTrue(installLandedFromState(PackageSnapshot(4), PackageSnapshot(5), 5))
        assertFalse(installLandedFromState(PackageSnapshot(4), PackageSnapshot(6), 5))
        assertFalse(installLandedFromState(PackageSnapshot(6, "t1"), PackageSnapshot(6, "t1"), 5))
        assertFalse(installLandedFromState(PackageSnapshot(6, "t1"), PackageSnapshot(6, "t2"), 5))
    }

    @Test
    fun `a reinstall needs the exact version and two different known update times`() {
        assertTrue(installLandedFromState(PackageSnapshot(5, "t1"), PackageSnapshot(5, "t2"), 5))
        assertFalse(installLandedFromState(PackageSnapshot(5, "t1"), PackageSnapshot(5, "t1"), 5))
        assertFalse(installLandedFromState(PackageSnapshot(5, "t1"), PackageSnapshot(6, "t2"), 5))
        assertFalse(installLandedFromState(PackageSnapshot(5), PackageSnapshot(5, "t2"), 5))
        assertFalse(installLandedFromState(PackageSnapshot(5, "t1"), PackageSnapshot(5, " "), 5))
        assertFalse(installLandedFromState(PackageSnapshot(5, "t1"), PackageSnapshot(5), 5))
    }

    @Test
    fun `missing metadata never proves anything`() {
        assertFalse(installLandedFromState(PackageSnapshot(5), null, 5))
        assertFalse(installLandedFromState(PackageSnapshot(4), PackageSnapshot(5), null))
        assertFalse(installLandedFromState(PackageSnapshot(4), PackageSnapshot(), 5))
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