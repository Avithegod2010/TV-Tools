package com.tvtools.app.util

import java.io.File

/**
 * Filesystem containment. Every path that is built from something the app did not create
 * (backup metadata, an archive entry, a persisted task) goes through one of these first.
 */

/** Resolve [name] as a direct child of [root], or null when it is not a safe child. */
internal fun resolveChild(root: File, name: String): File? {
    if (!isSafeFileName(name)) return null
    val base = runCatching { root.canonicalFile }.getOrNull() ?: return null
    val child = runCatching { File(base, name).canonicalFile }.getOrNull() ?: return null
    return child.takeIf { it.parentFile == base }
}

/** True when [file] is [root] or lives beneath it. */
internal fun isInside(root: File, file: File): Boolean {
    val base = runCatching { root.canonicalFile }.getOrNull() ?: return false
    val target = runCatching { file.canonicalFile }.getOrNull() ?: return false
    return target == base || target.path.startsWith(base.path + File.separator)
}
