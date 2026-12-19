package app.locker.vault.data

import com.github.junrar.Archive
import com.github.junrar.exception.RarException
import com.github.junrar.exception.UnsupportedRarEncryptedException
import app.locker.vault.core.FilePreviewKinds
import com.github.junrar.exception.WrongPasswordException
import net.lingala.zip4j.exception.ZipException
import net.lingala.zip4j.io.inputstream.ZipInputStream
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.InputStream

enum class ArchiveFormat { ZIP, RAR }

data class ArchiveEntryInfo(
    val index: Int,
    val name: String,
    val size: Long,
    val directory: Boolean,
    val encrypted: Boolean
)

sealed interface ArchiveListResult {
    data class Listed(
        val format: ArchiveFormat,
        val entries: List<ArchiveEntryInfo>,
        val encrypted: Boolean
    ) : ArchiveListResult
    data object PasswordRequired : ArchiveListResult
    data class Failed(val message: String) : ArchiveListResult
}

sealed interface ArchiveEntryResult {
    data class Data(val bytes: ByteArray) : ArchiveEntryResult
    data object TooLarge : ArchiveEntryResult
    data object Unsupported : ArchiveEntryResult
    data class Failed(val message: String) : ArchiveEntryResult
}

/**
 * Lists and previews entries of ZIP and RAR archives from an in-memory copy of the encrypted
 * vault item. Passwords are only used for the current operation; nothing is extracted to disk.
 */
object ArchiveInspector {
    const val MAX_ENTRIES = 2_000
    private const val MAX_SCAN_BYTES = 64L * 1024 * 1024

    fun formatOf(bytes: ByteArray, fileName: String): ArchiveFormat? {
        if (bytes.size >= 7 &&
            bytes[0] == 0x52.toByte() && bytes[1] == 0x61.toByte() &&
            bytes[2] == 0x72.toByte() && bytes[3] == 0x21.toByte() &&
            bytes[4] == 0x1A.toByte() && bytes[5] == 0x07.toByte()
        ) {
            return ArchiveFormat.RAR
        }
        if (bytes.size >= 4 && bytes[0] == 0x50.toByte() && bytes[1] == 0x4B.toByte()) {
            return ArchiveFormat.ZIP
        }
        return when (FilePreviewKinds.extensionOf(fileName)) {
            "rar" -> ArchiveFormat.RAR
            "zip" -> ArchiveFormat.ZIP
            else -> null
        }
    }

    fun list(bytes: ByteArray, format: ArchiveFormat, password: CharArray?): ArchiveListResult =
        when (format) {
            ArchiveFormat.ZIP -> listZip(bytes, password)
            ArchiveFormat.RAR -> listRar(bytes, password)
        }

    fun readEntry(
        bytes: ByteArray,
        format: ArchiveFormat,
        password: CharArray?,
        entryIndex: Int,
        maxBytes: Int
    ): ArchiveEntryResult = when (format) {
        ArchiveFormat.ZIP -> readZipEntry(bytes, password, entryIndex, maxBytes)
        ArchiveFormat.RAR -> readRarEntry(bytes, password, entryIndex, maxBytes)
    }

    private fun listZip(bytes: ByteArray, password: CharArray?): ArchiveListResult {
        val pw = password ?: CharArray(0)
        return try {
            ZipInputStream(ByteArrayInputStream(bytes), pw).use { zip ->
                val entries = mutableListOf<ArchiveEntryInfo>()
                var total = 0L
                var encrypted = false
                var index = 0
                while (true) {
                    val header = zip.nextEntry ?: break
                    if (entries.size >= MAX_ENTRIES) {
                        return ArchiveListResult.Failed("This archive has too many entries to preview.")
                    }
                    val directory = header.isDirectory || header.fileName.endsWith("/")
                    if (header.isEncrypted) encrypted = true
                    entries += ArchiveEntryInfo(
                        index = index++,
                        name = header.fileName,
                        size = header.uncompressedSize.takeIf { it >= 0L } ?: 0L,
                        directory = directory,
                        encrypted = header.isEncrypted
                    )
                    if (!directory) {
                        total = drain(zip, total)
                        if (total < 0) {
                            return ArchiveListResult.Failed("This archive expands too much to preview safely.")
                        }
                    }
                }
                ArchiveListResult.Listed(ArchiveFormat.ZIP, entries, encrypted)
            }
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                if (password == null) ArchiveListResult.PasswordRequired
                else ArchiveListResult.Failed("Incorrect archive password.")
            } else {
                ArchiveListResult.Failed("Could not read this ZIP archive.")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ArchiveListResult.Failed("Could not read this ZIP archive.")
        }
    }

    private fun readZipEntry(
        bytes: ByteArray,
        password: CharArray?,
        entryIndex: Int,
        maxBytes: Int
    ): ArchiveEntryResult {
        val pw = password ?: CharArray(0)
        return try {
            ZipInputStream(ByteArrayInputStream(bytes), pw).use { zip ->
                var index = 0
                var total = 0L
                while (true) {
                    val header = zip.nextEntry ?: return ArchiveEntryResult.Failed("Entry not found.")
                    val directory = header.isDirectory || header.fileName.endsWith("/")
                    if (index == entryIndex) {
                        if (directory) return ArchiveEntryResult.Unsupported
                        if (header.uncompressedSize > maxBytes) return ArchiveEntryResult.TooLarge
                        val out = ByteArrayOutputStream()
                        val buffer = ByteArray(32 * 1024)
                        while (true) {
                            val count = zip.read(buffer)
                            if (count <= 0) break
                            if (out.size().toLong() + count > maxBytes) return ArchiveEntryResult.TooLarge
                            out.write(buffer, 0, count)
                        }
                        return ArchiveEntryResult.Data(out.toByteArray())
                    }
                    if (!directory) {
                        total = drain(zip, total)
                        if (total < 0) return ArchiveEntryResult.TooLarge
                    }
                    index++
                }
                @Suppress("UNREACHABLE_CODE")
                ArchiveEntryResult.Failed("Entry not found.")
            }
        } catch (e: ZipException) {
            if (e.type == ZipException.Type.WRONG_PASSWORD) {
                ArchiveEntryResult.Failed("Incorrect archive password.")
            } else {
                ArchiveEntryResult.Failed("Could not read this ZIP entry.")
            }
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ArchiveEntryResult.Failed("Could not read this ZIP entry.")
        }
    }

    private fun listRar(bytes: ByteArray, password: CharArray?): ArchiveListResult {
        return try {
            val archive = openRar(bytes, password)
            archive.use { rar ->
                val entries = mutableListOf<ArchiveEntryInfo>()
                val headers = rar.fileHeaders
                if (headers.size > MAX_ENTRIES) {
                    return ArchiveListResult.Failed("This archive has too many entries to preview.")
                }
                headers.forEachIndexed { index, header ->
                    entries += ArchiveEntryInfo(
                        index = index,
                        name = header.fileName,
                        size = header.fullUnpackSize.takeIf { it >= 0L } ?: 0L,
                        directory = header.isDirectory,
                        encrypted = header.isEncrypted
                    )
                }
                val encrypted = rar.isEncrypted || entries.any { it.encrypted }
                // junrar validates the password only when an entry is decrypted; probe the first
                // file now so a wrong password is rejected while the password field is still open.
                if (encrypted && password != null && password.isNotEmpty()) {
                    val probe = headers.firstOrNull { !it.isDirectory && it.isEncrypted }
                        ?: headers.firstOrNull { !it.isDirectory }
                    if (probe != null) {
                        val stream = rar.getInputStream(probe)
                        stream.use { it.read() }
                    }
                }
                ArchiveListResult.Listed(ArchiveFormat.RAR, entries, encrypted)
            }
        } catch (_: WrongPasswordException) {
            if (password == null || password.isEmpty()) ArchiveListResult.PasswordRequired
            else ArchiveListResult.Failed("Incorrect archive password.")
        } catch (_: UnsupportedRarEncryptedException) {
            ArchiveListResult.Failed("This encrypted RAR version is not supported.")
        } catch (_: RarException) {
            if (password == null) ArchiveListResult.PasswordRequired
            else ArchiveListResult.Failed("Could not read this RAR archive or the password is wrong.")
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ArchiveListResult.Failed("Could not read this RAR archive.")
        }
    }

    private fun readRarEntry(
        bytes: ByteArray,
        password: CharArray?,
        entryIndex: Int,
        maxBytes: Int
    ): ArchiveEntryResult {
        return try {
            val archive = openRar(bytes, password)
            archive.use { rar ->
                val headers = rar.fileHeaders
                val header = headers.getOrNull(entryIndex)
                    ?: return ArchiveEntryResult.Failed("Entry not found.")
                if (header.isDirectory) return ArchiveEntryResult.Unsupported
                if (header.fullUnpackSize > maxBytes) return ArchiveEntryResult.TooLarge
                val input: InputStream = rar.getInputStream(header)
                input.use { stream ->
                    val out = ByteArrayOutputStream()
                    val buffer = ByteArray(32 * 1024)
                    while (true) {
                        val count = stream.read(buffer)
                        if (count <= 0) break
                        if (out.size().toLong() + count > maxBytes) return ArchiveEntryResult.TooLarge
                        out.write(buffer, 0, count)
                    }
                    return ArchiveEntryResult.Data(out.toByteArray())
                }
            }
        } catch (_: WrongPasswordException) {
            ArchiveEntryResult.Failed("Incorrect archive password.")
        } catch (_: UnsupportedRarEncryptedException) {
            ArchiveEntryResult.Failed("This encrypted RAR version is not supported.")
        } catch (_: RarException) {
            ArchiveEntryResult.Failed("Could not read this RAR entry or the password is wrong.")
        } catch (e: Exception) {
            if (e is kotlinx.coroutines.CancellationException) throw e
            ArchiveEntryResult.Failed("Could not read this RAR entry.")
        }
    }

    private fun openRar(bytes: ByteArray, password: CharArray?): Archive {
        val stream = ByteArrayInputStream(bytes)
        return if (password == null || password.isEmpty()) {
            Archive(stream)
        } else {
            Archive(stream, String(password))
        }
    }

    /** Drains an entry with a hard cap; returns -1 when the cap is exceeded. */
    private fun drain(input: InputStream, already: Long): Long {
        val buffer = ByteArray(32 * 1024)
        var total = already
        while (true) {
            val count = input.read(buffer)
            if (count <= 0) return total
            total += count
            if (total > MAX_SCAN_BYTES) return -1L
        }
    }
}
