package com.tvtools.app.adb

import com.tvtools.app.util.parseSha256Sum

/**
 * The shell command that starts the TV-side input injector.
 *
 * /data/local/tmp is writable by any adb shell user, so a jar of the right size is not
 * proof of the right bytes. The digest check runs in the same shell that starts the
 * process, so the file cannot be swapped between the check and `app_process`.
 */
internal fun inputServerLaunchCommand(remoteJar: String, expectedSha256: String): String {
    require(SAFE_REMOTE_JAR.matches(remoteJar)) { "unexpected input jar path" }
    require(SHA256.matches(expectedSha256)) { "expected digest must be lowercase hex SHA-256" }
    return "h=\$(sha256sum $remoteJar 2>/dev/null | cut -d' ' -f1); " +
        "[ \"\$h\" = \"$expectedSha256\" ] || exit 1; " +
        "CLASSPATH=$remoteJar app_process /system/bin com.tvtools.app.input.InputServer"
}

/** True when the TV's copy of the injector is not the packaged one and must be pushed. */
internal fun needsInputJarPush(remoteSha256: String?, expectedSha256: String): Boolean =
    parseSha256Sum(remoteSha256.orEmpty()) != expectedSha256

private val SAFE_REMOTE_JAR = Regex("/data/local/tmp/[A-Za-z0-9._-]{1,64}")
private val SHA256 = Regex("[0-9a-f]{64}")
