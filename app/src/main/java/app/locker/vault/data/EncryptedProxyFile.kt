package app.locker.vault.data

import android.content.Context
import android.os.Handler
import android.os.HandlerThread
import android.os.ParcelFileDescriptor
import android.os.ProxyFileDescriptorCallback
import android.os.storage.StorageManager
import java.io.IOException
import java.util.concurrent.atomic.AtomicBoolean

/**
 * Exposes an [EncryptedFileReader] as a real, seekable `ParcelFileDescriptor` through
 * [StorageManager.openProxyFileDescriptor] (API 26+). This is what lets `PdfRenderer` and other
 * native consumers read a PDF straight out of the encrypted vault with no plaintext file on disk.
 *
 * The descriptor is created for this app only; nothing is exported to other apps.
 */
object EncryptedProxyFile {

    private val handlerThread: HandlerThread by lazy {
        HandlerThread("locker-encrypted-fd").apply { start() }
    }
    private val handler: Handler by lazy { Handler(handlerThread.looper) }

    /** Largest single read serviced for a native consumer. Keeps a hard memory ceiling. */
    private const val MAX_READ_BYTES: Int = 4 * 1024 * 1024

    fun open(context: Context, reader: EncryptedFileReader): ParcelFileDescriptor {
        val storage = context.getSystemService(Context.STORAGE_SERVICE) as? StorageManager
            ?: throw IOException("Storage service unavailable")
        val released = AtomicBoolean(false)
        val callback = object : ProxyFileDescriptorCallback() {
            override fun onGetSize(): Long = reader.size

            override fun onRead(offset: Long, size: Int, out: ByteArray): Int {
                if (offset < 0L || size <= 0 || offset >= reader.size) return 0
                val wanted = minOf(
                    size.toLong(),
                    reader.size - offset,
                    MAX_READ_BYTES.toLong()
                ).toInt()
                if (wanted <= 0) return 0
                return reader.read(offset, out, 0, wanted)
            }

            override fun onRelease() {
                if (released.compareAndSet(false, true)) {
                    runCatching { reader.close() }
                }
            }
        }
        return storage.openProxyFileDescriptor(
            ParcelFileDescriptor.MODE_READ_ONLY,
            callback,
            handler
        )
    }
}
