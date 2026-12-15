package com.tvtools.app.adb

import java.util.Locale

/**
 * True when a `pm` reply says the `-g` flag is not supported. Package manager shells
 * before Android 6 predate runtime-permission granting, so the install must be retried
 * without `-g` instead of being reported as an unexplained failure.
 */
internal fun installReplyShowsUnknownGrantOption(output: String): Boolean {
    val text = output.lowercase(Locale.ROOT)
    return text.contains("-g") && (
        text.contains("unknown option") ||
            text.contains("unrecognized option") ||
            text.contains("invalid option") ||
            text.contains("unknown flag")
        )
}

/**
 * A reply that is clearly an error from the shell or package manager, as opposed to a
 * progress line or an empty reply. Used when neither "Success" nor "Failure" appeared.
 */
internal fun installReplyIsExplicitError(output: String): Boolean {
    val text = output.lowercase(Locale.ROOT)
    if (text.contains("unknown option") || text.contains("unrecognized option") ||
        text.contains("invalid option") || text.contains("command not found")
    ) return true
    return text.lineSequence().any { line ->
        val trimmed = line.trimStart()
        trimmed.startsWith("error:") || trimmed.startsWith("error ") ||
            trimmed.startsWith("exception:") || trimmed.startsWith("exception ")
    }
}
