package com.tvtools.app.adb

private const val STAGING_DIRECTORY = "/data/local/tmp/"
private val SHORT_ID = "[0-9a-f]{8}"
private val UUID_ID = "$SHORT_ID-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{4}-[0-9a-f]{12}"
private val SINGLE_APK = Regex("tvtools_install_(?:$SHORT_ID|$UUID_ID)\\.apk")
private val SPLIT_DIRECTORY = Regex("tvtools_split_$SHORT_ID")
private val SPLIT_MEMBER = Regex("(tvtools_split_$SHORT_ID)/(?:0|[1-9][0-9]?)\\.apk")

/** The listing entry corresponding to this staged APK, including the parent for split APKs. */
internal fun installStagingEntry(path: String): String? {
    if (!path.startsWith(STAGING_DIRECTORY)) return null
    val relative = path.removePrefix(STAGING_DIRECTORY)
    if (SINGLE_APK.matches(relative)) return relative
    return SPLIT_MEMBER.matchEntire(relative)?.groupValues?.get(1)
}

/** Exact generated names from the listing; arbitrary paths and lookalike names are not ours. */
internal fun stagingSweepNames(listing: String, keepEntries: Set<String> = emptySet()): List<String> =
    listing.lineSequence()
        .filter { SINGLE_APK.matches(it) || SPLIT_DIRECTORY.matches(it) }
        .filterNot { it in keepEntries }
        .toList()
