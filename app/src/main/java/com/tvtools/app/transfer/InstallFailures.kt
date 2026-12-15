package com.tvtools.app.transfer

import java.util.Locale

/** Why `pm install` failed, derived from its output so the app can explain it. */
enum class InstallFailureKind { STORAGE, SIGNATURE, DOWNGRADE, INVALID_APK, CONFLICT, UNKNOWN }

/** Archive names that hold a split APK set rather than one APK. */
private val APK_BUNDLE_EXTENSIONS = setOf("apks", "xapk", "zip", "apkm")

internal fun isApkBundleExtension(extension: String): Boolean =
    extension.lowercase(Locale.ROOT) in APK_BUNDLE_EXTENSIONS

/**
 * Classifies the most common `pm install` failures. Order matters: a signature
 * clash is reported as `INSTALL_FAILED_UPDATE_INCOMPATIBLE`, which is also a
 * package conflict, so it is matched before the conflict codes.
 */
internal fun classifyInstallFailure(rawOutput: String): InstallFailureKind {
    // Locale-independent: a Turkish locale maps "I" to "ı" and would hide the codes.
    val text = rawOutput.lowercase(Locale.ROOT)
    return when {
        text.contains("insufficient_storage") ||
            text.contains("no space left") ||
            text.contains("not enough space") -> InstallFailureKind.STORAGE

        text.contains("inconsistent_certificates") ||
            text.contains("update_incompatible") ||
            text.contains("shared_user_incompatible") ||
            text.contains("signatures do not match") ||
            text.contains("signature mismatch") -> InstallFailureKind.SIGNATURE

        text.contains("version_downgrade") ||
            text.contains("downgrade") -> InstallFailureKind.DOWNGRADE

        text.contains("invalid_apk") ||
            text.contains("parse_failed") ||
            text.contains("not_apk") ||
            text.contains("failed to parse") ||
            text.contains("invalid file") -> InstallFailureKind.INVALID_APK

        text.contains("already_exists") ||
            text.contains("conflicting_provider") ||
            text.contains("duplicate_permission") ||
            text.contains("uid_changed") -> InstallFailureKind.CONFLICT

        else -> InstallFailureKind.UNKNOWN
    }
}