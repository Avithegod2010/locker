package app.locker.vault.data

import java.nio.ByteBuffer

/**
 * On-disk format shared by the writer ([EncryptedFileStore]) and the random-access reader
 * ([EncryptedFileReader]). Keeping these constants in one place is what guarantees that the
 * streaming reader can never silently drift from what the app already wrote to disk.
 *
 * Layout:
 *   "LKR1" | version (1) | nonce prefix (8) | repeated [ ciphertext length (4) | ciphertext+tag ]
 *
 * Every chunk is one AES-256-GCM message with a nonce derived from the prefix and the chunk
 * index. The associated data binds the item id, the chunk index and the kind (body/thumbnail),
 * so a chunk cannot be moved between offsets, files or thumbnails without failing auth.
 */
internal object EncryptedFileFormat {
    val MAGIC = byteArrayOf('L'.code.toByte(), 'K'.code.toByte(), 'R'.code.toByte(), '1'.code.toByte())
    const val VERSION: Int = 1

    const val CHUNK_SIZE: Int = 128 * 1024
    const val TAG_BYTES: Int = 16
    const val PREFIX_BYTES: Int = 8
    const val HEADER_BYTES: Int = 4 + 1 + PREFIX_BYTES
    const val MAX_CHUNK_COUNT: Int = 1 shl 20

    const val KIND_FILE: Int = 0
    const val KIND_THUMB: Int = 1

    fun nonce(prefix: ByteArray, index: Int): ByteArray =
        prefix + ByteBuffer.allocate(4).putInt(index).array()

    fun aad(itemId: String, index: Int, kind: Int): ByteArray =
        "locker:chunk:$kind:$index:$itemId".toByteArray()
}
