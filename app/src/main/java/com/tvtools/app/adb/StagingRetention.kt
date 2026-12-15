package com.tvtools.app.adb

/** The only /data/local/tmp entries the staging sweep may delete. */
private val STAGING_ENTRY_NAME = Regex("tvtools_(?:install|split)_[A-Za-z0-9-]{1,40}(?:\\.apk)?")

/**
 * Names from an `ls -1 /data/local/tmp` listing that are this app's staging entries and
 * no longer referenced by a pending transfer. Everything else is left alone.
 */
internal fun stagingSweepNames(listing: String, keepIds: Set<String>): List<String> =
    listing.replace("\r\n", "\n").lineSequence()
        .map { it.trim() }
        .filter { STAGING_ENTRY_NAME.matches(it) }
        .filter { name ->
            val id = when {
                name.startsWith("tvtools_install_") -> name.removePrefix("tvtools_install_")
                name.startsWith("tvtools_split_") -> name.removePrefix("tvtools_split_")
                else -> ""
            }.take(8)
            id.isNotEmpty() && id !in keepIds
        }
        .toList()
