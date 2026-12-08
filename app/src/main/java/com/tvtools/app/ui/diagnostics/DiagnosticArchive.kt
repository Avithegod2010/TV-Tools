package com.tvtools.app.ui.diagnostics

import com.tvtools.app.data.RemoteLayoutAttachment
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.time.LocalDateTime
import java.time.format.DateTimeFormatter
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

internal const val MAX_DIAGNOSTIC_ATTACHMENTS = 5
internal const val MAX_DIAGNOSTIC_ATTACHMENT_BYTES = 10_000_000L
internal const val MAX_DIAGNOSTIC_TOTAL_BYTES = 20_000_000L

internal class DiagnosticAttachmentLimitException : IOException()

internal data class DiagnosticArchiveDocument(
    val displayName: String,
    /** Known size from the content provider; null when the provider will not say. */
    val sizeBytes: Long? = null,
    val open: () -> InputStream,
)

/** Where the archive writer is, so a large ZIP is never a silent spinner. */
internal enum class DiagnosticArchiveStage { REPORT, LAYOUT, ATTACHMENT, FINISHING, SAVING }

internal data class DiagnosticArchiveProgress(
    val stage: DiagnosticArchiveStage,
    val doneBytes: Long = 0L,
    val totalBytes: Long = 0L,
    /** 1-based position of the attachment being packed, 0 outside that stage. */
    val fileIndex: Int = 0,
    val fileCount: Int = 0,
    val fileName: String? = null,
) {
    /** Only a fully known total can be turned into a percentage. */
    val percent: Int?
        get() = if (totalBytes > 0L && doneBytes <= totalBytes) {
            ((doneBytes * 100) / totalBytes).toInt().coerceIn(0, 100)
        } else null
}

private val archiveTimeFormat = DateTimeFormatter.ofPattern("yyyy-MM-dd-HHmmss")

/**
 * The date and time in the file name make two reports from the same phone tell
 * apart at a glance in the issue thread, and stop the file manager offering
 * "TV-Tools-diagnostics (1).zip".
 */
internal fun diagnosticArchiveFileName(now: LocalDateTime): String =
    "TV-Tools-diagnostics-${now.format(archiveTimeFormat)}.zip"

internal fun diagnosticAttachmentName(providerName: String): String {
    val name = providerName.substringAfterLast('/').substringAfterLast('\\')
    return buildString {
        for (character in name.take(100)) {
            append(
                if (character.isLetterOrDigit() ||
                    Character.getType(character) == Character.NON_SPACING_MARK.toInt() ||
                    Character.getType(character) == Character.COMBINING_SPACING_MARK.toInt() ||
                    character in " ._-"
                ) character else '_',
            )
        }
    }.trim(' ', '.', '_').ifBlank { "attachment" }
}

/** Closes the stream after writing a ZIP with only fixed and safe, relative entry names. */
internal fun writeDiagnosticArchive(
    output: OutputStream,
    report: String,
    layoutSnapshot: String?,
    attachments: List<DiagnosticArchiveDocument>,
    onProgress: (DiagnosticArchiveProgress) -> Unit = {},
    checkActive: () -> Unit,
) {
    if (attachments.size > MAX_DIAGNOSTIC_ATTACHMENTS) throw DiagnosticAttachmentLimitException()
    val reportBytes = report.toByteArray(Charsets.UTF_8)
    val layoutBytes = layoutSnapshot?.toByteArray(Charsets.UTF_8)
    // A provider that hides a size makes the total a guess. Report no total at all in
    // that case so the UI shows megabytes written instead of a misleading percentage.
    val totalKnown = attachments.all { it.sizeBytes != null }
    val totalBytes = if (totalKnown) {
        reportBytes.size.toLong() + (layoutBytes?.size ?: 0) + attachments.sumOf { it.sizeBytes ?: 0L }
    } else {
        0L
    }
    var doneBytes = 0L
    fun report(stage: DiagnosticArchiveStage, index: Int = 0, name: String? = null) {
        onProgress(
            DiagnosticArchiveProgress(
                stage = stage,
                doneBytes = doneBytes,
                totalBytes = totalBytes,
                fileIndex = index,
                fileCount = attachments.size,
                fileName = name,
            ),
        )
    }

    ZipOutputStream(output).use { zip ->
        checkActive()
        report(DiagnosticArchiveStage.REPORT)
        zip.putBytes("tv-tools-diagnostics.txt", reportBytes)
        doneBytes += reportBytes.size
        report(DiagnosticArchiveStage.REPORT)

        if (layoutBytes != null) {
            checkActive()
            report(DiagnosticArchiveStage.LAYOUT)
            zip.putBytes(RemoteLayoutAttachment.FILE_NAME, layoutBytes)
            doneBytes += layoutBytes.size
            report(DiagnosticArchiveStage.LAYOUT)
        }

        var remainingBytes = MAX_DIAGNOSTIC_TOTAL_BYTES
        attachments.forEachIndexed { index, attachment ->
            checkActive()
            val name = diagnosticAttachmentName(attachment.displayName)
            val fileLimit = minOf(MAX_DIAGNOSTIC_ATTACHMENT_BYTES, remainingBytes)
            report(DiagnosticArchiveStage.ATTACHMENT, index + 1, name)
            zip.putNextEntry(ZipEntry("attachments/${index + 1}-$name"))
            val copied = attachment.open().use { input ->
                copyDiagnosticAttachment(input, zip, fileLimit, checkActive) { written ->
                    onProgress(
                        DiagnosticArchiveProgress(
                            stage = DiagnosticArchiveStage.ATTACHMENT,
                            doneBytes = doneBytes + written,
                            totalBytes = totalBytes,
                            fileIndex = index + 1,
                            fileCount = attachments.size,
                            fileName = name,
                        ),
                    )
                }
            }
            remainingBytes -= copied
            doneBytes += copied
            zip.closeEntry()
            report(DiagnosticArchiveStage.ATTACHMENT, index + 1, name)
        }
        checkActive()
        report(DiagnosticArchiveStage.FINISHING)
    }
    onProgress(
        DiagnosticArchiveProgress(
            stage = DiagnosticArchiveStage.FINISHING,
            doneBytes = doneBytes,
            totalBytes = totalBytes,
            fileCount = attachments.size,
        ),
    )
}

private fun ZipOutputStream.putBytes(name: String, content: ByteArray) {
    putNextEntry(ZipEntry(name))
    write(content)
    closeEntry()
}

internal fun copyDiagnosticAttachment(
    input: InputStream,
    output: OutputStream,
    byteLimit: Long,
    checkActive: () -> Unit,
    onProgress: (Long) -> Unit = {},
): Long {
    val buffer = ByteArray(DEFAULT_BUFFER_SIZE)
    var byteCount = 0L
    while (true) {
        checkActive()
        // Read at most one byte over the remaining limit to tell EOF from an oversized file.
        val request = minOf(buffer.size.toLong(), byteLimit - byteCount + 1).toInt()
        val read = input.read(buffer, 0, request)
        if (read < 0) return byteCount
        if (read == 0) throw IOException("Attachment stream made no progress")
        if (read > byteLimit - byteCount) throw DiagnosticAttachmentLimitException()
        output.write(buffer, 0, read)
        byteCount += read
        onProgress(byteCount)
    }
}
