package com.tvtools.app.adb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class InstallCommandResultTest {
    @Test
    fun `an old pm rejecting the grant flag is recognised`() {
        assertTrue(installReplyShowsUnknownGrantOption("Error: Unknown option: -g"))
        assertTrue(installReplyShowsUnknownGrantOption("pm: unrecognized option -g"))
        assertTrue(installReplyShowsUnknownGrantOption("Error: invalid option -- -g"))
        assertFalse(installReplyShowsUnknownGrantOption("Success"))
        assertFalse(installReplyShowsUnknownGrantOption("Failure [INSTALL_FAILED_INVALID_APK]"))
    }

    @Test
    fun `explicit command errors are separated from progress lines`() {
        assertTrue(installReplyIsExplicitError("Error: Could not access the Package Manager. Is the system running?"))
        assertTrue(installReplyIsExplicitError("Exception occurred while executing 'install':"))
        assertTrue(installReplyIsExplicitError("Error: Unknown option: -g"))
        assertTrue(installReplyIsExplicitError("/system/bin/sh: pm: command not found"))
        assertFalse(installReplyIsExplicitError(""))
        assertFalse(installReplyIsExplicitError("Performing Streamed Install"))
        assertFalse(installReplyIsExplicitError("Success"))
        assertFalse(installReplyIsExplicitError("Failure [INSTALL_FAILED_INVALID_APK]"))
    }

    @Test
    fun `an explicit error takes priority and success must be a standalone verdict`() {
        assertEquals(InstallReply.SUCCESS, interpretInstallReply("Performing Streamed Install\r\n Success "))
        assertEquals(InstallReply.REJECTED, interpretInstallReply("Error: Not a Success\nSuccess"))
        assertEquals(InstallReply.REJECTED, interpretInstallReply("Success\nFailure [INSTALL_FAILED_INVALID_APK]"))
        assertEquals(InstallReply.UNCONFIRMED, interpretInstallReply("No success was reported"))
        assertEquals(InstallReply.UNCONFIRMED, interpretInstallReply(""))
    }

    @Test
    fun `only an explicit matching absent response is evidence of absence`() {
        val target = "com.example.app"
        assertEquals(InstalledPackage(null, confirmedAbsent = true), parseInstalledPackage("Unable to find package: $target\r\n", target))
        assertNull(parseInstalledPackage("", target))
        assertNull(parseInstalledPackage("Unable to find package: com.example.other", target))
        assertNull(parseInstalledPackage("java.lang.SecurityException", target))
        assertNull(parseInstalledPackage("versionName=1.0", target))
        assertNull(parseInstalledPackage("versionCode=5\nversionName=1.0", target))
        val dump = """
            Packages:
              Package [com.example.other] (xyz):
                versionCode=9
              Package [com.example.app] (abc):
                versionCode=4294967398 minSdk=26
                versionName=v2
                lastUpdateTime=2026-01-01 10:00:00

            Hidden system packages:
              Package [com.example.app] (def):
                versionCode=1
        """.trimIndent()
        assertEquals(InstalledPackage(4294967398, "v2", "2026-01-01 10:00:00"), parseInstalledPackage(dump, target))
        assertNull(parseInstalledPackage(dump.replaceFirst("Package [com.example.app]", "Package [com.example.not-app]"), target))
    }
}
