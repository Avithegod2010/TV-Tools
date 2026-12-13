package com.tvtools.app.util

/**
 * Text that arrives from a TV listing, a content provider or an imported backup is data.
 * These helpers exist so it stays data: callers validate with them *before* a value
 * becomes a path component or part of a shell command.
 *
 * Nothing here touches the Android framework, so every rule is unit-testable on the JVM.
 */

/** Android package names: letters/digits/underscore segments, dot separated. */
private val PACKAGE_NAME = Regex("[A-Za-z][A-Za-z0-9_]*(?:\\.[A-Za-z][A-Za-z0-9_]*)*")

/** Longest legal file name on the TV and on shared storage. */
internal const val MAX_FILE_NAME_LENGTH = 255

/** [pm list packages] output can be ubuntu-long; a real name never is. */
private const val MAX_PACKAGE_NAME_LENGTH = 200

internal fun isValidPackageName(name: String): Boolean =
    name.length in 1..MAX_PACKAGE_NAME_LENGTH && PACKAGE_NAME.matches(name)

/**
 * True when [name] can be used as a single path segment: no separators, no parent
 * references, no control characters. This is the rule that stops a listing name from
 * becoming "somewhere else on the phone".
 */
internal fun isSafeFileName(name: String): Boolean =
    name.isNotBlank() &&
        name.length <= MAX_FILE_NAME_LENGTH &&
        name != "." &&
        name != ".." &&
        name.none { it == '/' || it == '\\' || it == '\u0000' || it.code < 0x20 || it.code == 0x7F }

/**
 * The last segment of a name, cleaned so it is always a usable file name. Used where the
 * user asked for "that file" and refusing the transfer would be worse than renaming it.
 */
internal fun safeFileName(name: String, fallback: String): String {
    val segment = name.substringAfterLast('/').substringAfterLast('\\')
    val cleaned = segment
        .filter { it.code >= 0x20 && it.code != 0x7F }
        .filterNot { it == '/' || it == '\\' || it == '\u0000' }
        .trim()
        .take(MAX_FILE_NAME_LENGTH)
    return cleaned.takeIf { it.isNotEmpty() && it != "." && it != ".." } ?: fallback
}

/**
 * A multi-segment relative path as found inside an archive: no absolute root, no
 * separator, no "." or ".." segment, bounded depth.
 */
internal fun isSafeRelativePath(path: String, maxDepth: Int = 8): Boolean {
    if (path.isEmpty() || path.length > 512) return false
    if (path.startsWith('/') || path.startsWith('\\')) return false
    if (path.any { it == '\\' || it == '\u0000' || it.code < 0x20 || it.code == 0x7F }) return false
    val segments = path.split('/')
    if (segments.size > maxDepth) return false
    return segments.all { isSafeFileName(it) }
}
