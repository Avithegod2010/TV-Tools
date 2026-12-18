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

internal enum class InstallReply { SUCCESS, REJECTED, UNCONFIRMED }

/** Only a standalone success verdict counts; conflicting errors take priority. */
internal fun interpretInstallReply(output: String): InstallReply = when {
    installReplyIsExplicitError(output) ||
        output.lineSequence().any {
            val line = it.trim()
            line.equals("Failure", ignoreCase = true) ||
                line.startsWith("Failure [", ignoreCase = true) ||
                line.startsWith("Failure:", ignoreCase = true)
        } -> InstallReply.REJECTED
    output.lineSequence().any { it.trim().equals("Success", ignoreCase = true) } ->
        InstallReply.SUCCESS
    else -> InstallReply.UNCONFIRMED
}

internal data class InstalledPackage(
    val versionCode: Long?,
    val versionName: String? = null,
    val lastUpdateTime: String? = null,
    val confirmedAbsent: Boolean = false,
)

/** A blank, failed, or unfamiliar package query is unknown, not an uninstalled app. */
internal fun parseInstalledPackage(output: String, packageName: String): InstalledPackage? {
    val lines = output.lineSequence().map { it.trim() }.filter { it.isNotEmpty() }.toList()
    if (lines == listOf("Unable to find package: $packageName")) {
        return InstalledPackage(versionCode = null, confirmedAbsent = true)
    }
    // A dump can include other packages or an older hidden-system record of the same
    // package. Only the live entry in the Packages section is evidence.
    val targetHeader = "Package [$packageName] ("
    val fields = output.lineSequence()
        .dropWhile { it.trim() != "Packages:" }
        .drop(1)
        .takeWhile { it.isBlank() || it.first().isWhitespace() }
        .dropWhile { !it.trimStart().startsWith(targetHeader) }
        .drop(1)
        .takeWhile { it.isNotBlank() && !it.trimStart().startsWith("Package [") }
        .map { it.trim() }
        .toList()
    val version = fields.firstOrNull { it.startsWith("versionCode=") }
        ?.substringAfter('=')?.substringBefore(' ')?.toLongOrNull() ?: return null
    val name = fields.firstOrNull { it.startsWith("versionName=") }
        ?.substringAfter('=')?.takeIf { it.isNotEmpty() }
    val updated = fields.firstOrNull { it.startsWith("lastUpdateTime=") }
        ?.substringAfter('=')?.takeIf { it.isNotEmpty() }
    return InstalledPackage(version, name, updated)
}
