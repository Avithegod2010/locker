package app.locker.vault.data

import android.content.Context
import android.os.ParcelFileDescriptor
import java.io.File

/**
 * A PDF that can be opened for rendering, one seekable descriptor at a time.
 *
 * [android.graphics.pdf.PdfRenderer] takes ownership of the descriptor it is given and closes
 * it, so a source must hand out a fresh descriptor for every renderer. That is what lets the
 * PDF tools read straight out of the encrypted vault instead of decrypting a copy to the cache:
 * the encrypted implementation opens a new authenticated reader and proxy descriptor per call.
 */
fun interface PdfSource {
    /** Opens a new descriptor, or returns null when the vault is locked or the file is gone. */
    fun open(): ParcelFileDescriptor?
}

/** A PDF that already exists as a plaintext file, such as a new tool output or a test fixture. */
class FilePdfSource(private val file: File) : PdfSource {
    override fun open(): ParcelFileDescriptor? = runCatching {
        ParcelFileDescriptor.open(file, ParcelFileDescriptor.MODE_READ_ONLY)
    }.getOrNull()
}

/**
 * Reads a PDF from the encrypted vault through [EncryptedProxyFile]. Each [open] call takes a
 * fresh reader; the proxy callback closes that reader when the descriptor is released, and a
 * vault lock closes every live reader so a tool fails instead of reading stale plaintext.
 */
class EncryptedPdfSource(
    private val context: Context,
    private val repository: VaultRepository,
    private val itemId: String
) : PdfSource {
    override fun open(): ParcelFileDescriptor? {
        val reader = runCatching { repository.openStreamingReader(itemId) }.getOrNull()
            ?: return null
        return try {
            EncryptedProxyFile.open(context, reader)
        } catch (_: Throwable) {
            runCatching { reader.close() }
            null
        }
    }
}
