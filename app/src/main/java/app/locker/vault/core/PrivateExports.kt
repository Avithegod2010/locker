package app.locker.vault.core

import android.content.ContentResolver
import android.net.Uri
import android.provider.DocumentsContract
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.withContext
import java.io.OutputStream

internal object PrivateExports {
    /**
     * Only for a URI just returned by CreateDocument. On failures remove the new document
     * when possible, or truncate it if the provider does not support deletion.
     */
    suspend fun writeNewDocument(
        resolver: ContentResolver,
        uri: Uri,
        writer: suspend (OutputStream) -> Boolean
    ): Boolean = withContext(Dispatchers.IO) {
        var complete = false
        try {
            val written = resolver.openOutputStream(uri)?.use { writer(it) } ?: false
            ensureActive()
            complete = written
            written
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            false
        } finally {
            if (!complete) {
                val deleted = runCatching { DocumentsContract.deleteDocument(resolver, uri) }
                    .getOrDefault(false)
                if (!deleted) runCatching { resolver.openOutputStream(uri, "wt")?.close() }
            }
        }
    }
}
