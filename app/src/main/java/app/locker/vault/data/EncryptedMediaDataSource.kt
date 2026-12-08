package app.locker.vault.data

import android.net.Uri
import androidx.media3.common.C
import androidx.media3.datasource.BaseDataSource
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import java.io.IOException

/**
 * Media3 data source that reads Locker's encrypted blob directly, without a decrypted copy on
 * disk. ExoPlayer can seek, buffer and retry exactly as it would with a normal file; each chunk
 * is authenticated by [EncryptedFileReader] before any bytes reach the decoder.
 *
 * The URI is deliberately private to the app: `locker-media://vault/<itemId>`. It is never
 * exported through a ContentProvider, so no other app can request it.
 */
class EncryptedMediaDataSource(
    private val openReader: (String) -> EncryptedFileReader?
) : BaseDataSource(false) {

    private var reader: EncryptedFileReader? = null
    private var currentUri: Uri? = null
    private var bytesRemaining: Long = 0L
    private var readPosition: Long = 0L

    override fun open(dataSpec: DataSpec): Long {
        transferInitializing(dataSpec)
        // Defensive: an unusual caller may open twice without closing; never leak a reader.
        reader?.let { runCatching { it.close() } }
        reader = null
        val itemId = EncryptedMediaUri.itemId(dataSpec.uri)
            ?: throw IOException("Unsupported media URI")
        val opened = openReader(itemId)
            ?: throw IOException("Media is unavailable or the vault is locked")
        reader = opened
        currentUri = dataSpec.uri
        readPosition = dataSpec.position

        if (dataSpec.position >= opened.size) {
            bytesRemaining = 0L
            transferStarted(dataSpec)
            return 0L
        }
        val available = opened.size - dataSpec.position
        bytesRemaining = if (dataSpec.length == C.LENGTH_UNSET.toLong()) {
            available
        } else {
            minOf(dataSpec.length, available)
        }
        transferStarted(dataSpec)
        return bytesRemaining
    }

    override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
        if (length == 0) return 0
        if (bytesRemaining == 0L) return C.RESULT_END_OF_INPUT
        val active = reader ?: throw IOException("Media source is closed")
        val requested = minOf(length.toLong(), bytesRemaining).toInt()
        val read = active.read(readPosition, buffer, offset, requested)
        if (read <= 0) return C.RESULT_END_OF_INPUT
        readPosition += read
        bytesRemaining -= read
        bytesTransferred(read)
        return read
    }

    override fun getUri(): Uri? = currentUri

    override fun close() {
        reader?.let { runCatching { it.close() } }
        reader = null
        currentUri = null
        bytesRemaining = 0L
        readPosition = 0L
        transferEnded()
    }

    class Factory(
        private val openReader: (String) -> EncryptedFileReader?
    ) : DataSource.Factory {
        override fun createDataSource(): DataSource = EncryptedMediaDataSource(openReader)
    }
}

/** Builds and parses the app-private media URIs used by [EncryptedMediaDataSource]. */
object EncryptedMediaUri {
    const val SCHEME: String = "locker-media"

    fun forItem(itemId: String): Uri = Uri.Builder()
        .scheme(SCHEME)
        .authority("vault")
        .appendPath(itemId)
        .build()

    fun itemId(uri: Uri): String? {
        if (!SCHEME.equals(uri.scheme, ignoreCase = true)) return null
        return uri.lastPathSegment?.takeIf { it.isNotBlank() }
    }
}
