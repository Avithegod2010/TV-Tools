package com.tvtools.app.data

import com.tvtools.app.util.copyLimited
import com.tvtools.app.util.isInside
import com.tvtools.app.util.isSafeRelativePath
import javax.crypto.CipherOutputStream
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.security.SecureRandom
import java.util.UUID
import java.util.zip.ZipEntry
import java.util.zip.ZipInputStream
import java.util.zip.ZipOutputStream
import javax.crypto.Cipher
import javax.crypto.SecretKeyFactory
import javax.crypto.spec.GCMParameterSpec
import javax.crypto.spec.PBEKeySpec
import javax.crypto.spec.SecretKeySpec

/**
 * Password-encrypted export of the whole backups folder.
 * File layout: MAGIC(4) + salt(16) + iv(12) + AES-GCM ciphertext (zip).
 *
 * Import treats the archive as hostile input: every member name is checked, the expansion
 * is bounded, and nothing is written outside the backup store.
 */
object BackupCrypto {
    internal class InvalidBackupException : IllegalArgumentException("Not a TV Tools backup")

    /** The archive is valid but larger than a TV Tools backup can legitimately be. */
    internal class BackupTooLargeException :
        IllegalArgumentException("This backup is larger than TV Tools can import")

    private val MAGIC = byteArrayOf('T'.code.toByte(), 'V'.code.toByte(), 'T'.code.toByte(), '1'.code.toByte())
    private const val ITERATIONS = 120_000
    private const val SALT_BYTES = 16
    private const val IV_BYTES = 12
    private const val TAG_BITS = 128
    private const val HEADER_BYTES = 4 + SALT_BYTES + IV_BYTES

    /** Bounds that keep a crafted document from exhausting storage or the heap. */
    internal const val MAX_ENCRYPTED_BYTES = 1024L * 1024 * 1024
    internal const val MAX_TOTAL_BYTES = 1024L * 1024 * 1024
    internal const val MAX_ENTRY_BYTES = 256L * 1024 * 1024
    internal const val MAX_ENTRIES = 10_000
    private const val MAX_DEPTH = 8

    fun export(backupsRoot: File, output: File, passphrase: CharArray) {
        val zipTmp = File.createTempFile("tvtools_export", ".zip")
        try {
            ZipOutputStream(zipTmp.outputStream().buffered()).use { zos ->
                backupsRoot.walkTopDown().filter { it.isFile }.forEach { f ->
                    val rel = f.relativeTo(backupsRoot).invariantSeparatorsPath
                    zos.putNextEntry(ZipEntry(rel))
                    f.inputStream().use { it.copyTo(zos) }
                    zos.closeEntry()
                }
            }
            val salt = ByteArray(SALT_BYTES).also { SecureRandom().nextBytes(it) }
            val iv = ByteArray(IV_BYTES).also { SecureRandom().nextBytes(it) }
            val cipher = Cipher.getInstance("AES/GCM/NoPadding")
            cipher.init(Cipher.ENCRYPT_MODE, derive(passphrase, salt), GCMParameterSpec(TAG_BITS, iv))
            output.outputStream().buffered().use { out ->
                out.write(MAGIC)
                out.write(salt)
                out.write(iv)
                // Stream the archive through the cipher so a large backup does not have to
                // fit in the heap alongside its ciphertext.
                CipherOutputStream(out, cipher).use { encrypted ->
                    zipTmp.inputStream().use { it.copyTo(encrypted) }
                }
            }
        } finally {
            zipTmp.delete()
        }
    }

    /** Restores into [backupsRoot]; returns number of files written. */
    fun import(input: File, backupsRoot: File, passphrase: CharArray): Int {
        if (input.length() > MAX_ENCRYPTED_BYTES) throw BackupTooLargeException()
        if (input.length() <= HEADER_BYTES) throw InvalidBackupException()
        val plain = File.createTempFile("tvtools_import", ".zip")
        try {
            input.inputStream().buffered().use { source ->
                val header = ByteArray(HEADER_BYTES)
                if (readFully(source, header) != HEADER_BYTES) throw InvalidBackupException()
                if (!header.copyOfRange(0, 4).contentEquals(MAGIC)) throw InvalidBackupException()
                val salt = header.copyOfRange(4, 4 + SALT_BYTES)
                val iv = header.copyOfRange(4 + SALT_BYTES, HEADER_BYTES)
                val cipher = Cipher.getInstance("AES/GCM/NoPadding")
                cipher.init(Cipher.DECRYPT_MODE, derive(passphrase, salt), GCMParameterSpec(TAG_BITS, iv))
                try {
                    CipherOutputStream(plain.outputStream().buffered(), cipher).use { out ->
                        if (copyLimited(source, out, MAX_ENCRYPTED_BYTES) <= 0) throw InvalidBackupException()
                    }
                } catch (_: IOException) {
                    // A wrong passphrase or a modified archive fails the GCM tag on close.
                    throw InvalidBackupException()
                }
            }
            plain.inputStream().buffered().use { zip ->
                return extractZip(zip, backupsRoot)
            }
        } finally {
            plain.delete()
        }
    }

    /**
     * Validates and extracts [zip] under [backupsRoot].
     *
     * Members are written into a private staging directory first, so a rejected archive
     * leaves nothing behind, and the total expansion is capped rather than trusted.
     */
    internal fun extractZip(
        zip: InputStream,
        backupsRoot: File,
        maxTotalBytes: Long = MAX_TOTAL_BYTES,
        maxEntryBytes: Long = MAX_ENTRY_BYTES,
        maxEntries: Int = MAX_ENTRIES,
    ): Int {
        backupsRoot.mkdirs()
        val staging = File(backupsRoot, ".import-" + UUID.randomUUID())
        var count = 0
        var total = 0L
        try {
            ZipInputStream(zip).use { zis ->
                var entry = zis.nextEntry
                while (entry != null) {
                    if (count >= maxEntries) throw BackupTooLargeException()
                    val relative = entry.name.trimEnd('/')
                    if (relative.isEmpty() || !isSafeRelativePath(relative, MAX_DEPTH)) {
                        throw InvalidBackupException()
                    }
                    count++
                    if (!entry.isDirectory) {
                        val allowance = minOf(maxEntryBytes, maxTotalBytes - total)
                        if (allowance <= 0) throw BackupTooLargeException()
                        val target = File(staging, relative)
                        if (!isInside(staging, target)) throw InvalidBackupException()
                        target.parentFile?.mkdirs()
                        val written = try {
                            target.outputStream().use { out -> copyLimited(zis, out, allowance) }
                        } catch (_: IOException) {
                            throw BackupTooLargeException()
                        }
                        total += written
                    }
                    zis.closeEntry()
                    entry = zis.nextEntry
                }
            }
            if (count == 0) throw InvalidBackupException()
            return publish(staging, backupsRoot)
        } finally {
            staging.deleteRecursively()
        }
    }

    /** Moves every staged file into place; the staging tree is deleted by the caller. */
    private fun publish(staging: File, root: File): Int {
        val files = staging.walkTopDown().filter { it.isFile }.toList()
        var moved = 0
        files.forEach { file ->
            val relative = file.relativeTo(staging).invariantSeparatorsPath
            if (!isSafeRelativePath(relative, MAX_DEPTH)) throw InvalidBackupException()
            val target = File(root, relative)
            if (!isInside(root, target)) throw InvalidBackupException()
            target.parentFile?.mkdirs()
            java.nio.file.Files.move(
                file.toPath(),
                target.toPath(),
                java.nio.file.StandardCopyOption.REPLACE_EXISTING,
            )
            moved++
        }
        return moved
    }

    private fun readFully(input: InputStream, buffer: ByteArray): Int {
        var offset = 0
        while (offset < buffer.size) {
            val read = input.read(buffer, offset, buffer.size - offset)
            if (read < 0) break
            offset += read
        }
        return offset
    }

    private fun derive(passphrase: CharArray, salt: ByteArray): SecretKeySpec {
        val spec = PBEKeySpec(passphrase, salt, ITERATIONS, 256)
        val factory = SecretKeyFactory.getInstance("PBKDF2WithHmacSHA256")
        val key = factory.generateSecret(spec).encoded
        return SecretKeySpec(key, "AES")
    }
}
