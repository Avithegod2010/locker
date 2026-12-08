package app.locker.vault.data

import app.locker.vault.core.Crypto
import java.io.Closeable
import java.io.File
import java.io.IOException
import java.io.RandomAccessFile
import java.nio.ByteBuffer

/**
 * Authenticated, random-access view over one encrypted Locker file.
 *
 * The reader never decrypts more than one chunk (128 KiB) at a time, apart from a single
 * hot-chunk cache, so memory stays bounded for gigabyte videos and PDFs. Every chunk is
 * authenticated with AES-GCM before any of its plaintext is returned; a truncated, reordered,
 * substituted or bit-flipped chunk becomes an [IOException], never a corrupt frame on screen.
 *
 * Lifecycle: the reader owns a copy of the file key and wipes it on [close]. The file store
 * keeps a registry of live readers so locking the vault closes them immediately; every later
 * read fails with [IOException] even if a player or renderer still holds a reference.
 */
class EncryptedFileReader internal constructor(
    private val file: File,
    private val fileKey: ByteArray,
    private val itemId: String,
    private val kind: Int,
    private val prefix: ByteArray,
    private val chunkOffsets: LongArray,
    private val chunkSizes: IntArray,
    private val onClosed: (EncryptedFileReader) -> Unit
) : Closeable {

    private val access = RandomAccessFile(file, "r")
    private var closed = false
    private var cachedIndex = -1
    private var cached: ByteArray? = null

    /** Plaintext length, verified against the chunk table while opening. */
    val size: Long = chunkSizes.fold(0L) { acc, value -> acc + value }

    /** Number of authenticated chunks in the file. */
    val chunkCount: Int = chunkOffsets.size

    /**
     * Reads up to [length] plaintext bytes at [offset]. Returns the number of bytes copied,
     * or 0 at end of file. Throws [IOException] when the vault locked or a chunk fails auth.
     */
    @Synchronized
    fun read(offset: Long, destination: ByteArray, destinationOffset: Int, length: Int): Int {
        ensureOpen()
        if (offset < 0L) throw IOException("Invalid read offset")
        if (length <= 0) return 0
        if (offset >= size) return 0
        val wanted = minOf(length.toLong(), size - offset).toInt()
        var copied = 0
        while (copied < wanted) {
            val absolute = offset + copied
            val index = (absolute / EncryptedFileFormat.CHUNK_SIZE).toInt()
            val within = (absolute % EncryptedFileFormat.CHUNK_SIZE).toInt()
            val chunk = chunkAt(index)
            val available = chunkSizes[index] - within
            if (available <= 0) throw IOException("Chunk layout mismatch")
            val take = minOf(available, wanted - copied)
            System.arraycopy(chunk, within, destination, destinationOffset + copied, take)
            copied += take
        }
        return copied
    }

    /** Reads exactly [length] bytes at [offset], or throws when the range is not available. */
    @Synchronized
    fun readFully(offset: Long, length: Int): ByteArray {
        if (length < 0) throw IOException("Invalid read length")
        val out = ByteArray(length)
        var done = 0
        while (done < length) {
            val read = read(offset + done, out, done, length - done)
            if (read <= 0) throw IOException("Unexpected end of encrypted file")
            done += read
        }
        return out
    }

    @Synchronized
    fun isClosed(): Boolean = closed

    @Synchronized
    override fun close() {
        if (closed) return
        closed = true
        cached?.fill(0)
        cached = null
        cachedIndex = -1
        Crypto.wipe(fileKey)
        runCatching { access.close() }
        onClosed(this)
    }

    private fun ensureOpen() {
        if (closed) throw IOException("Vault is locked")
    }

    private fun chunkAt(index: Int): ByteArray {
        ensureOpen()
        if (index !in chunkOffsets.indices) throw IOException("Chunk index out of range")
        cached?.let { if (cachedIndex == index) return it }
        cached?.fill(0)
        cached = null
        cachedIndex = -1

        val offset = chunkOffsets[index]
        val expectedCipher = chunkSizes[index] + EncryptedFileFormat.TAG_BYTES
        val buffer = ByteArray(expectedCipher)
        access.seek(offset)
        access.readFully(buffer)
        val plaintext = Crypto.decryptStreamChunk(
            fileKey,
            EncryptedFileFormat.nonce(prefix, index),
            buffer,
            EncryptedFileFormat.aad(itemId, index, kind)
        ) ?: throw IOException("Encrypted chunk failed authentication")
        if (plaintext.size != chunkSizes[index]) {
            plaintext.fill(0)
            throw IOException("Encrypted chunk has an unexpected size")
        }
        cached = plaintext
        cachedIndex = index
        return plaintext
    }

    companion object {
        /**
         * Opens [file] and validates its header and chunk table. [expectedSize] is the
         * plaintext size recorded in the vault item; when it is non-negative a mismatch is
         * treated as corruption or truncation.
         */
        fun open(
            file: File,
            fileKey: ByteArray,
            itemId: String,
            kind: Int,
            expectedSize: Long = -1L,
            onClosed: (EncryptedFileReader) -> Unit = {}
        ): EncryptedFileReader {
            if (!file.isFile) throw IOException("Encrypted file is missing")
            RandomAccessFile(file, "r").use { input ->
                val header = ByteArray(EncryptedFileFormat.HEADER_BYTES)
                if (file.length() < EncryptedFileFormat.HEADER_BYTES) {
                    throw IOException("Encrypted file is truncated")
                }
                input.readFully(header)
                if (!header.copyOfRange(0, 4).contentEquals(EncryptedFileFormat.MAGIC)) {
                    throw IOException("Not a Locker file")
                }
                if (header[4].toInt() != EncryptedFileFormat.VERSION) {
                    throw IOException("Unsupported encrypted file version")
                }
                val prefix = header.copyOfRange(5, 13)

                val offsets = ArrayList<Long>()
                val sizes = ArrayList<Int>()
                val fileLength = file.length()
                val lengthBytes = ByteArray(4)
                var position = EncryptedFileFormat.HEADER_BYTES.toLong()
                while (position < fileLength) {
                    if (fileLength - position < 4L) throw IOException("Encrypted file is truncated")
                    input.seek(position)
                    input.readFully(lengthBytes)
                    val cipherLength = ByteBuffer.wrap(lengthBytes).int
                    if (cipherLength <= EncryptedFileFormat.TAG_BYTES ||
                        cipherLength > EncryptedFileFormat.CHUNK_SIZE + EncryptedFileFormat.TAG_BYTES
                    ) {
                        throw IOException("Encrypted file has an invalid chunk length")
                    }
                    val dataOffset = position + 4L
                    if (dataOffset + cipherLength > fileLength) {
                        throw IOException("Encrypted file is truncated")
                    }
                    offsets += dataOffset
                    sizes += cipherLength - EncryptedFileFormat.TAG_BYTES
                    if (offsets.size > EncryptedFileFormat.MAX_CHUNK_COUNT) {
                        throw IOException("Encrypted file has too many chunks")
                    }
                    position = dataOffset + cipherLength
                }

                if (sizes.isNotEmpty()) {
                    for (index in 0 until sizes.size - 1) {
                        if (sizes[index] != EncryptedFileFormat.CHUNK_SIZE) {
                            throw IOException("Encrypted file chunk table is inconsistent")
                        }
                    }
                    val last = sizes.last()
                    if (last <= 0 || last > EncryptedFileFormat.CHUNK_SIZE) {
                        throw IOException("Encrypted file chunk table is inconsistent")
                    }
                }

                val total = sizes.fold(0L) { acc, value -> acc + value }
                if (expectedSize >= 0L && total != expectedSize) {
                    throw IOException("Encrypted file size does not match the vault record")
                }

                return EncryptedFileReader(
                    file = file,
                    fileKey = fileKey,
                    itemId = itemId,
                    kind = kind,
                    prefix = prefix,
                    chunkOffsets = offsets.toLongArray(),
                    chunkSizes = sizes.toIntArray(),
                    onClosed = onClosed
                )
            }
        }
    }
}
