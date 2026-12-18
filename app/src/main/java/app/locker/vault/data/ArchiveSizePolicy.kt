package app.locker.vault.data

import java.io.FilterInputStream
import java.io.FilterOutputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream

internal class ArchiveSizeExceeded : IOException("Locker backups cannot exceed the 16 GiB restore limit")

/** One limit for encrypted bytes on disk, including metadata, framing, and authentication tags. */
internal object ArchiveSizePolicy {
    const val MAX_WIRE_BYTES: Long = 16L * 1024 * 1024 * 1024

    fun requireSize(bytes: Long, limit: Long = MAX_WIRE_BYTES) {
        if (bytes > limit) throw ArchiveSizeExceeded()
    }

    fun input(source: InputStream, limit: Long = MAX_WIRE_BYTES): InputStream =
        object : FilterInputStream(source) {
            private var remaining = limit
            override fun read(): Int = source.read().also {
                if (it >= 0) {
                    if (remaining == 0L) throw ArchiveSizeExceeded()
                    remaining--
                }
            }

            override fun read(b: ByteArray, off: Int, len: Int): Int {
                if (len == 0) return 0
                if (remaining == 0L) return read()
                return source.read(b, off, minOf(len.toLong(), remaining).toInt()).also {
                    if (it > 0) remaining -= it
                }
            }
        }

    fun output(destination: OutputStream, limit: Long = MAX_WIRE_BYTES): OutputStream =
        object : FilterOutputStream(destination) {
            private var remaining = limit
            override fun write(b: Int) {
                if (remaining == 0L) throw ArchiveSizeExceeded()
                destination.write(b)
                remaining--
            }

            override fun write(b: ByteArray, off: Int, len: Int) {
                if (len.toLong() > remaining) throw ArchiveSizeExceeded()
                destination.write(b, off, len)
                remaining -= len
            }
        }
}
