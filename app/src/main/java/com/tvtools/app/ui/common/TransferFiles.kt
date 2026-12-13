package com.tvtools.app.ui.common

import android.content.Context
import android.net.Uri
import com.tvtools.app.R
import com.tvtools.app.adb.AdbClient
import com.tvtools.app.util.isSafeFileName
import java.io.File
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.runInterruptible
import kotlinx.coroutines.withContext

/** Kept as the UI-facing name for the shared rule in [com.tvtools.app.util.isSafeFileName]. */
internal fun isTransferFileName(name: String): Boolean = isSafeFileName(name)

internal suspend fun <T> withStagedUpload(
    context: Context,
    uri: Uri,
    send: suspend (File) -> T,
): T = withContext(Dispatchers.IO) {
    val temporary = File.createTempFile("tvtools-upload-", ".part", context.cacheDir)
    try {
        runInterruptible {
            val input = context.contentResolver.openInputStream(uri)
                ?: throw IOException(context.getString(R.string.couldnt_read_the_selected_file))
            input.use { source -> temporary.outputStream().use { source.copyTo(it) } }
        }
        send(temporary)
    } finally {
        temporary.delete()
    }
}

/** The old copy stays in place until a complete new download is ready in the same directory. */
internal suspend fun receiveFileAtomically(destination: File, receive: suspend (File) -> Unit): Unit =
    withContext(Dispatchers.IO) {
        val temporary = File.createTempFile(".tvtools-download-", ".part", destination.parentFile)
        try {
            receive(temporary)
            ensureActive()
            Files.move(temporary.toPath(), destination.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
        } finally {
            temporary.delete()
        }
    }

internal fun Context.transferErrorDetail(error: Exception): String =
    if (error is AdbClient.SelectedSessionLost) getString(R.string.network_changed) else error.message.orEmpty()
