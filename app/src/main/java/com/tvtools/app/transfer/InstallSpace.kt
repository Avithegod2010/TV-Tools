package com.tvtools.app.transfer

/** Headroom kept free on the TV beyond the APK size so `pm install` can unpack. */
internal const val INSTALL_SPACE_MARGIN_BYTES: Long = 32L * 1024L * 1024L

/**
 * Free bytes an install of [apkBytes] should leave on the TV, margin included.
 * The staged copy in /data/local/tmp and the unpacked copy under /data/app coexist, so
 * the APK is counted twice.
 */
internal fun installRequiredBytes(
    apkBytes: Long,
    margin: Long = INSTALL_SPACE_MARGIN_BYTES,
): Long = apkBytes.coerceAtLeast(0L) * 2 + margin.coerceAtLeast(0L)

/** An unknown [freeBytes] never blocks an install; only a known shortfall does. */
internal fun installHasRoom(
    apkBytes: Long,
    freeBytes: Long?,
    margin: Long = INSTALL_SPACE_MARGIN_BYTES,
): Boolean = freeBytes == null || freeBytes >= installRequiredBytes(apkBytes, margin)