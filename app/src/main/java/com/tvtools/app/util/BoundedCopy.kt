package com.tvtools.app.util

import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

/**
 * Copy until end of stream, but never more than [limit] bytes.
 *
 * Archive entries and downloads are attacker-sized; a caller that knows its budget must be
 * able to stop a stream that exceeds it instead of filling the disk or the heap first.
 */
internal fun copyLimited(input: InputStream, output: OutputStream, limit: Long): Long {
    require(limit >= 0) { "limit must not be negative" }
    val buffer = ByteArray(64 * 1024)
    var total = 0L
    while (true) {
        val read = input.read(buffer)
        if (read < 0) return total
        if (read == 0) continue
        total += read
        if (total > limit) throw IOException("stream exceeds its byte budget")
        output.write(buffer, 0, read)
    }
}
