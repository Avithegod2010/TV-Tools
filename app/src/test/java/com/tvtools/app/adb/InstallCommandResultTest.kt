package com.tvtools.app.adb

import org.junit.Assert.assertFalse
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
}
