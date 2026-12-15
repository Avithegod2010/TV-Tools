package com.tvtools.app.util

import java.io.File
import java.security.MessageDigest

internal fun sha256Hex(bytes: ByteArray): String = hex(MessageDigest.getInstance("SHA-256").digest(bytes))

internal fun sha256Hex(file: File): String {
    val digest = MessageDigest.getInstance("SHA-256")
    file.inputStream().use { input ->
        val buffer = ByteArray(16 * 1024)
        while (true) {
            val read = input.read(buffer)
            if (read < 0) break
            if (read > 0) digest.update(buffer, 0, read)
        }
    }
    return hex(digest.digest())
}

/** The digest token of a `sha256sum` line, or null when the text is not a SHA-256 value. */
internal fun parseSha256Sum(output: String): String? {
    val token = output.trim().substringBefore(' ').substringBefore('\t').lowercase()
    return token.takeIf { it.length == 64 && it.all { c -> c in '0'..'9' || c in 'a'..'f' } }
}

private fun hex(bytes: ByteArray): String = buildString(bytes.size * 2) {
    bytes.forEach { byte ->
        val value = byte.toInt() and 0xFF
        append(HEX[value ushr 4])
        append(HEX[value and 0x0F])
    }
}

private const val HEX = "0123456789abcdef"
