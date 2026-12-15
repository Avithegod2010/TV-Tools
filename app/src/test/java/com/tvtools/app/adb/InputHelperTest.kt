package com.tvtools.app.adb

import com.tvtools.app.util.sha256Hex
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Assert.assertThrows
import org.junit.Test

class InputHelperTest {
    private val hash = sha256Hex("jar".toByteArray())

    @Test
    fun `the launch command verifies the digest before app_process`() {
        val command = inputServerLaunchCommand("/data/local/tmp/tvtools-input.jar", hash)

        val check = command.indexOf("sha256sum /data/local/tmp/tvtools-input.jar")
        val launch = command.indexOf("app_process")
        assertTrue(check in 0 until launch)
        assertTrue(command.contains("= \"$hash\" ] || exit 1"))
        assertTrue(command.contains("com.tvtools.app.input.InputServer"))
    }

    @Test
    fun `only a real digest and a tmp path are interpolated`() {
        assertThrows(IllegalArgumentException::class.java) {
            inputServerLaunchCommand("/data/local/tmp/tvtools-input.jar", "latest")
        }
        assertThrows(IllegalArgumentException::class.java) {
            inputServerLaunchCommand("/data/local/tmp/tvtools-input.jar", "0".repeat(63) + "; id")
        }
        assertThrows(IllegalArgumentException::class.java) {
            inputServerLaunchCommand("/sdcard/tvtools-input.jar", hash)
        }
        assertThrows(IllegalArgumentException::class.java) {
            inputServerLaunchCommand("/data/local/tmp/a b;id", hash)
        }
    }

    @Test
    fun `a missing or different remote copy asks for a push`() {
        assertTrue(needsInputJarPush(null, hash))
        assertTrue(needsInputJarPush("", hash))
        assertTrue(needsInputJarPush("0".repeat(64) + "  /data/local/tmp/tvtools-input.jar", hash))
        assertFalse(needsInputJarPush("$hash  /data/local/tmp/tvtools-input.jar\n", hash))
    }
}
