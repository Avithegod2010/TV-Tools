package com.tvtools.app.data

import com.tvtools.app.util.isValidPackageName
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.LinkOption

/**
 * Keeps APK refresh work on the same filesystem but outside the backup inventory/export.
 * Callers serialize access to the store. A process exit between the two renames leaves
 * the previous backup in a known location; on next access it is put back, never mixed
 * with partially downloaded files.
 */
internal class BackupRefreshStore(
    private val root: File,
    private val rename: (File, File) -> Boolean = { from, to -> from.renameTo(to) },
) {
    private val work = File(root.absoluteFile.parentFile, ".tvtools-refresh-${root.name}")
    private val previous = File(work, "previous")
    private val staging = File(work, "staging")

    fun recover() {
        if (!exists(work)) return
        checkDirectory(work)
        // Once inside the process-wide store lock, any staging left here is abandoned.
        cleanUp(staging)
        if (!exists(previous)) return
        checkDirectory(previous)
        val saved = previous.listFiles() ?: throw IOException("Could not read backup recovery storage")
        saved.filter { isValidPackageName(it.name) }.forEach { restorePrevious(it, File(root, it.name)) }
    }

    suspend fun <T> replace(target: File, prepare: suspend (File) -> T): T {
        checkDirectory(root)
        if (exists(target)) checkDirectory(target)
        ensureDirectory(work)
        ensureDirectory(previous)
        // Cleanup failure is a hard stop: do not put a new generation into an old stage.
        if (exists(staging)) throw IOException("Could not clear unfinished backup refresh")
        ensureDirectory(staging)
        val saved = File(previous, target.name)
        try {
            val result = prepare(staging)
            if (exists(saved)) throw IOException("Previous backup still needs recovery")
            if (exists(target) && !rename(target, saved)) {
                throw IOException("Could not set aside the previous backup")
            }
            try {
                if (!rename(staging, target)) throw IOException("Could not save the refreshed backup")
            } catch (error: Exception) {
                // If storage also rejects the rollback, leave the previous directory
                // untouched for the next access. Never delete it on an ambiguous failure.
                runCatching { restorePrevious(saved, target) }
                throw error
            }
            cleanUp(saved)
            return result
        } finally {
            cleanUp(staging)
        }
    }

    private fun restorePrevious(saved: File, target: File) {
        if (!exists(saved)) return
        checkDirectory(saved)
        if (exists(target)) {
            checkDirectory(target)
            // The final rename already completed.
            cleanUp(saved)
        } else if (!rename(saved, target)) {
            throw IOException("Could not recover the previous backup")
        }
    }

    private fun ensureDirectory(dir: File) {
        if (!exists(dir) && !dir.mkdirs()) throw IOException("Could not create backup refresh storage")
        checkDirectory(dir)
    }

    private fun checkDirectory(dir: File) {
        if (!Files.isDirectory(dir.toPath(), LinkOption.NOFOLLOW_LINKS)) {
            throw IOException("Backup storage is not a directory")
        }
    }

    private fun exists(file: File): Boolean = Files.exists(file.toPath(), LinkOption.NOFOLLOW_LINKS)

    private fun cleanUp(file: File) {
        // Don't walk through symlinks left under externally stored backup directories.
        if (exists(file)) runCatching {
            if (Files.isDirectory(file.toPath(), LinkOption.NOFOLLOW_LINKS)) {
                file.listFiles()?.forEach(::cleanUp)
            }
            Files.deleteIfExists(file.toPath())
        }
    }
}
