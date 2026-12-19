package app.locker.vault.data

import android.content.Context
import android.graphics.Bitmap
import android.graphics.BitmapFactory
import android.graphics.Matrix
import android.media.MediaMetadataRetriever
import android.net.Uri
import android.provider.OpenableColumns
import androidx.exifinterface.media.ExifInterface
import app.locker.vault.core.Crypto
import app.locker.vault.core.MetadataField
import app.locker.vault.core.SensitiveCacheCleaner
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.FileOutputStream
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Collections
import java.util.UUID
import java.util.concurrent.ConcurrentHashMap
import kotlin.math.roundToInt

data class PickedFileInfo(
    val displayName: String,
    val mimeType: String,
    val sizeBytes: Long
)

data class ImportedFile(
    val sizeBytes: Long,
    val wrappedFileKey: String,
    val hasThumbnail: Boolean,
    val contentHash: String,
    /** Capture date read before EXIF was stripped; 0 when the source had none. */
    val takenAt: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    /** Camera, exposure, GPS and codec facts read before the metadata block is removed. */
    val details: Map<String, String> = emptyMap()
)

/** Media facts that must survive EXIF sanitising. */
private data class MediaMetadata(
    val takenAt: Long = 0L,
    val width: Int = 0,
    val height: Int = 0,
    val durationMs: Long = 0L,
    val details: Map<String, String> = emptyMap()
)

/**
 * File bodies are encrypted in 128 KiB AES-256-GCM chunks with a unique key per file.
 * The per-file key is itself wrapped by the vault master key, so files can be streamed
 * without ever putting a whole video or document in memory.
 *
 * On-disk layout:
 *   "LKR1" | version (1) | nonce prefix (8) | repeated [ ciphertext length (4) | ciphertext+tag ]
 */
class EncryptedFileStore(context: Context, dirName: String = "vault") {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    private val vaultDir = File(appContext.filesDir, dirName).apply { mkdirs() }
    private val shareDir = File(appContext.cacheDir, "share").apply { mkdirs() }
    private val cleanupScope = CoroutineScope(SupervisorJob() + Dispatchers.IO)

    /**
     * Live streaming readers. Locking the vault closes every one of them immediately, so a
     * player or renderer that keeps a reference cannot read a single further chunk.
     */
    private val activeReaders: MutableSet<EncryptedFileReader> = Collections.newSetFromMap(
        ConcurrentHashMap<EncryptedFileReader, Boolean>()
    )

    fun describe(uri: Uri): PickedFileInfo {
        var name: String? = null
        var size = -1L
        runCatching {
            resolver.query(uri, null, null, null, null)?.use { cursor ->
                val nameIndex = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                val sizeIndex = cursor.getColumnIndex(OpenableColumns.SIZE)
                if (cursor.moveToFirst()) {
                    if (nameIndex >= 0) name = cursor.getString(nameIndex)
                    if (sizeIndex >= 0 && !cursor.isNull(sizeIndex)) size = cursor.getLong(sizeIndex)
                }
            }
        }
        val displayName = name?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.takeIf { it.isNotBlank() }
            ?: "File_${System.currentTimeMillis()}"
        val guessed = guessMime(displayName)
        val resolved = resolver.getType(uri)
        val mime = when {
            resolved.isNullOrBlank() -> guessed
            resolved == "application/octet-stream" && guessed != "application/octet-stream" -> guessed
            else -> resolved
        }
        return PickedFileInfo(displayName, mime, size)
    }

    suspend fun importFile(
        uri: Uri,
        itemId: String,
        mimeType: String,
        masterKey: ByteArray,
        generateThumbnail: Boolean,
        blobId: String = itemId
    ): ImportedFile = withContext(Dispatchers.IO) {
        val fileKey = Crypto.randomBytes(Crypto.MASTER_KEY_BYTES)
        val storageId = ItemStorage.storageId(itemId, blobId)
        val target = encryptedFile(storageId)
        val thumbTarget = thumbnailFile(storageId)
        // Never overwrite a pre-existing blob. Replacements deliberately use a fresh blob id,
        // so an existing file here is unrelated data that must not be touched on failure.
        check(!target.exists() && !thumbTarget.exists()) { "Encrypted file already exists" }
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        val thumbTemp = File(thumbTarget.parentFile, "${thumbTarget.name}.${UUID.randomUUID()}.tmp")
        var size = 0L
        var hash = ""
        var createdTarget = false
        var createdThumb = false
        try {
            // Read capture date and dimensions for encrypted in-app details; the original bytes
            // including any metadata are stored unchanged.
            val metadata = runCatching { readMediaMetadata(uri, mimeType) }
                .getOrDefault(MediaMetadata())
            resolver.openInputStream(uri)?.use { input ->
                val result = writeEncryptedStream(
                    input = input,
                    target = temp,
                    fileKey = fileKey,
                    itemId = itemId,
                    kind = KIND_FILE
                )
                size = result.first
                hash = result.second
            } ?: throw IllegalStateException("Could not open the selected file")
            if (!temp.renameTo(target)) {
                check(!target.exists()) { "Encrypted file already exists" }
                temp.copyTo(target, overwrite = false)
                temp.delete()
            }
            createdTarget = true

            var hasThumb = false
            if (generateThumbnail) {
                val video = mimeType.startsWith("video/")
                val thumbBytes = runCatching { createThumbnail(uri, video) }.getOrNull()
                if (thumbBytes != null) {
                    runCatching {
                        writeEncryptedBytes(
                            thumbBytes,
                            thumbTemp,
                            fileKey,
                            itemId,
                            KIND_THUMB
                        )
                        if (!thumbTemp.renameTo(thumbTarget)) {
                            check(!thumbTarget.exists()) { "Encrypted thumbnail already exists" }
                            thumbTemp.copyTo(thumbTarget, overwrite = false)
                            thumbTemp.delete()
                        }
                        createdThumb = true
                    }
                    hasThumb = createdThumb && thumbTarget.exists() && thumbTarget.length() > 0
                }
            }

            val wrapped = Crypto.encrypt(
                masterKey,
                fileKey,
                "locker:filekey:$itemId".toByteArray()
            )
            ImportedFile(
                sizeBytes = size,
                wrappedFileKey = Crypto.b64encode(wrapped),
                hasThumbnail = hasThumb,
                contentHash = hash,
                takenAt = metadata.takenAt,
                width = metadata.width,
                height = metadata.height,
                durationMs = metadata.durationMs,
                details = metadata.details
            )
        } catch (t: Throwable) {
            temp.delete()
            thumbTemp.delete()
            // Only this call's freshly created files may be removed. The old live blob is
            // never addressed here because callers pass a fresh blob id for replacements.
            if (createdTarget) runCatching { target.delete() }
            if (createdThumb) runCatching { thumbTarget.delete() }
            throw t
        } finally {
            if (temp.exists()) runCatching { temp.delete() }
            if (thumbTemp.exists()) runCatching { thumbTemp.delete() }
            Crypto.wipe(fileKey)
        }
    }

    /**
     * Creates a new encrypted copy of an item's blob for [newItemId]. The chunk AAD binds the
     * item id, so the ciphertext cannot be copied verbatim: each chunk is decrypted in memory
     * and immediately re-encrypted under the new id with the same file key. No plaintext touches
     * disk. The reader is registered with the store, so a vault lock aborts the copy. The
     * thumbnail is not copied because its AAD also binds the old id.
     */
    suspend fun duplicate(
        masterKey: ByteArray,
        item: VaultItem,
        newItemId: String
    ): ImportedFile = withContext(Dispatchers.IO) {
        val target = encryptedFile(newItemId)
        check(!target.exists()) { "Encrypted file already exists" }
        val temp = File(target.parentFile, "${target.name}.${UUID.randomUUID()}.tmp")
        val fileKey = unwrapFileKey(masterKey, item)
            ?: throw IllegalStateException("Could not read the original file key")
        var createdTarget = false
        try {
            val reader = openReader(masterKey, item)
                ?: throw IllegalStateException("The original file is missing")
            reader.use {
                val (size, hash) = writeEncryptedStream(
                    input = readerStream(reader),
                    target = temp,
                    fileKey = fileKey,
                    itemId = newItemId,
                    kind = KIND_FILE
                )
                if (!temp.renameTo(target)) {
                    check(!target.exists()) { "Encrypted file already exists" }
                    temp.copyTo(target, overwrite = false)
                    temp.delete()
                }
                createdTarget = true
                val wrapped = Crypto.encrypt(
                    masterKey,
                    fileKey,
                    "locker:filekey:$newItemId".toByteArray()
                )
                ImportedFile(
                    sizeBytes = size,
                    wrappedFileKey = Crypto.b64encode(wrapped),
                    hasThumbnail = false,
                    contentHash = hash,
                    takenAt = item.takenAt,
                    width = item.width,
                    height = item.height,
                    durationMs = item.durationMs,
                    details = item.mediaDetails
                )
            }
        } catch (t: Throwable) {
            temp.delete()
            if (createdTarget) runCatching { target.delete() }
            throw t
        } finally {
            if (temp.exists()) runCatching { temp.delete() }
            Crypto.wipe(fileKey)
        }
    }

    /** Sequential view over the random-access reader for the chunked writer. */
    private fun readerStream(reader: EncryptedFileReader): InputStream =
        object : InputStream() {
            private var position = 0L

            override fun read(): Int {
                val one = ByteArray(1)
                return if (read(one, 0, 1) == 1) one[0].toInt() and 0xFF else -1
            }

            override fun read(buffer: ByteArray, offset: Int, length: Int): Int {
                if (length == 0) return 0
                val read = reader.read(position, buffer, offset, length)
                if (read <= 0) return -1
                position += read
                return read
            }
        }

    suspend fun readBytes(
        masterKey: ByteArray,
        item: VaultItem,
        thumbnail: Boolean = false,
        maxBytes: Long = 96L * 1024 * 1024
    ): ByteArray? = withContext(Dispatchers.IO) {
                val target = storageFile(item, thumbnail)
        if (!target.exists()) return@withContext null
        val fileKey = unwrapFileKey(masterKey, item) ?: return@withContext null
        try {
            val output = ByteArrayOutputStream(
                if (thumbnail) 64 * 1024 else minOf(target.length(), 4L * 1024 * 1024).toInt()
            )
            if (!decryptToOutput(
                    source = target,
                    output = output,
                    fileKey = fileKey,
                    itemId = item.id,
                    kind = if (thumbnail) KIND_THUMB else KIND_FILE,
                    maxBytes = maxBytes,
                    expectedSize = if (thumbnail) -1L else item.sizeBytes,
                    expectedHash = if (thumbnail) null else item.contentHash.takeIf { it.isNotBlank() }
                )
            ) {
                null
            } else {
                output.toByteArray()
            }
        } finally {
            Crypto.wipe(fileKey)
        }
    }

    /**
     * Opens an authenticated random-access reader for internal playback/viewing. No plaintext
     * is ever written to disk. The caller owns the reader and must close it; locking the vault
     * closes every live reader as well.
     */
    fun openReader(masterKey: ByteArray, item: VaultItem, thumbnail: Boolean = false): EncryptedFileReader? {
        val target = storageFile(item, thumbnail)
        if (!target.exists()) return null
        val fileKey = unwrapFileKey(masterKey, item) ?: return null
        return try {
            EncryptedFileReader.open(
                file = target,
                fileKey = fileKey,
                itemId = item.id,
                kind = if (thumbnail) KIND_THUMB else KIND_FILE,
                expectedSize = if (thumbnail) -1L else item.sizeBytes,
                onClosed = { reader -> activeReaders.remove(reader) }
            ).also { activeReaders.add(it) }
        } catch (t: Throwable) {
            Crypto.wipe(fileKey)
            throw t
        }
    }

    /** Closes every live reader. Called on lock, wipe and restore. */
    fun closeActiveReaders() {
        activeReaders.toList().forEach { runCatching { it.close() } }
        activeReaders.clear()
    }

    /**
     * Decrypts a file into the app cache **only** for an explicit external action: the share
     * sheet, "export a copy", or an on-demand PDF tool. Internal viewers never call this.
     * The cache is wiped whenever the vault locks.
     */
    suspend fun decryptToShareCache(
        masterKey: ByteArray,
        item: VaultItem
    ): File? = withContext(Dispatchers.IO) {
        val target = storageFile(item, thumbnail = false)
        if (!target.exists()) return@withContext null
        val displayName = safeFileName(item.fileName.ifBlank { item.title })
        val outputFile = File(shareDir, "${safeName(item.id)}_${System.currentTimeMillis()}_$displayName").apply {
            parentFile?.mkdirs()
            // Owner-only permissions inside the app-private cache directory.
            setReadable(true, true)
            setWritable(true, true)
        }
        val fileKey = unwrapFileKey(masterKey, item) ?: return@withContext null
        var complete = false
        try {
            val ok = outputFile.outputStream().use { output ->
                decryptToOutput(
                    source = target,
                    output = output,
                    fileKey = fileKey,
                    itemId = item.id,
                    kind = KIND_FILE,
                    maxBytes = Long.MAX_VALUE,
                    expectedSize = item.sizeBytes,
                    expectedHash = item.contentHash.takeIf { it.isNotBlank() }
                )
            }
            ensureActive()
            if (!ok) return@withContext null
            // The external viewer/share target gets a short-lived copy, not a permanent one.
            cleanupScope.launch {
                delay(120_000)
                runCatching { outputFile.delete() }
            }
            complete = true
            outputFile
        } finally {
            Crypto.wipe(fileKey)
            if (!complete) runCatching { outputFile.delete() }
        }
    }

    /**
     * Produces a plaintext copy for sharing/export with the selected metadata categories
     * removed. The stripped copy is scheduled for deletion like any other share copy; the
     * encrypted vault original is never changed.
     */
    suspend fun prepareForShare(
        masterKey: ByteArray,
        item: VaultItem,
        remove: Set<MetadataField>
    ): File? = withContext(Dispatchers.IO) {
        val source = decryptToShareCache(masterKey, item) ?: return@withContext null
        if (remove.isEmpty() || (!item.isImage && !item.isVideo)) return@withContext source
        val stripped = File(source.parentFile, "s_${source.name}").apply {
            parentFile?.mkdirs()
            setReadable(true, true)
            setWritable(true, true)
        }
        var complete = false
        try {
            val ok = MediaMetadataStripper.strip(source, stripped, item.mimeType, remove)
            ensureActive()
            if (!ok) return@withContext null
            cleanupScope.launch {
                delay(120_000)
                runCatching { stripped.delete() }
            }
            complete = true
            stripped
        } finally {
            runCatching { source.delete() }
            if (!complete) runCatching { stripped.delete() }
        }
    }

    suspend fun exportToStream(
        masterKey: ByteArray,
        item: VaultItem,
        output: OutputStream
    ): Boolean = withContext(Dispatchers.IO) {
        val target = storageFile(item, thumbnail = false)
        if (!target.exists()) return@withContext false
        val fileKey = unwrapFileKey(masterKey, item) ?: return@withContext false
        try {
            decryptToOutput(
                source = target,
                output = output,
                fileKey = fileKey,
                itemId = item.id,
                kind = KIND_FILE,
                maxBytes = Long.MAX_VALUE,
                expectedSize = item.sizeBytes,
                expectedHash = item.contentHash.takeIf { it.isNotBlank() }
            )
        } finally {
            Crypto.wipe(fileKey)
        }
    }

    /** Directory holding the encrypted blobs. Exposed for staged, recoverable restores. */
    fun vaultDirectory(): File = vaultDir

    fun rawFile(itemId: String, blobId: String = ""): File =
        encryptedFile(ItemStorage.storageId(itemId, blobId))

    fun rawThumbnail(itemId: String, blobId: String = ""): File =
        thumbnailFile(ItemStorage.storageId(itemId, blobId))

    /** Verify a staged encrypted blob against its selected metadata without exporting plaintext. */
    internal fun validateRestoreBlob(source: File, masterKey: ByteArray, item: VaultItem, thumbnail: Boolean): Boolean {
        if (!source.isFile) return false
        val fileKey = unwrapFileKey(masterKey, item) ?: return false
        return try {
            val discard = object : OutputStream() {
                override fun write(b: Int) = Unit
                override fun write(b: ByteArray, off: Int, len: Int) = Unit
            }
            decryptToOutput(
                source, discard, fileKey, item.id, if (thumbnail) KIND_THUMB else KIND_FILE,
                Long.MAX_VALUE, if (thumbnail) -1L else item.sizeBytes,
                if (thumbnail) null else item.contentHash.takeIf { it.isNotBlank() },
                requireNonEmpty = thumbnail
            )
        } finally {
            Crypto.wipe(fileKey)
        }
    }

    fun writeRawFile(itemId: String, input: InputStream, blobId: String = "") {
        writeRaw(encryptedFile(ItemStorage.storageId(itemId, blobId)), input)
    }

    fun writeRawThumbnail(itemId: String, input: InputStream, blobId: String = "") {
        writeRaw(thumbnailFile(ItemStorage.storageId(itemId, blobId)), input)
    }

    private fun writeRaw(target: File, input: InputStream) {
        val temp = File(target.parentFile, "${target.name}.restore.tmp")
        try {
            temp.outputStream().use { output -> input.copyTo(output) }
            if (!temp.renameTo(target)) {
                temp.copyTo(target, overwrite = true)
            }
        } finally {
            // No partial encrypted blob may survive a cancelled write.
            if (temp.exists()) runCatching { temp.delete() }
        }
    }

    fun deleteBlobFiles(storageId: String) {
        encryptedFile(storageId).delete()
        thumbnailFile(storageId).delete()
    }

    fun deleteItemFiles(itemId: String, blobId: String = "") {
        val storageId = if (blobId.isBlank()) itemId else ItemStorage.storageId(itemId, blobId)
        deleteBlobFiles(storageId)
        clearShareCacheFor(itemId)
    }

    fun clearShareCacheFor(itemId: String) {
        shareDir.listFiles { file -> file.name.startsWith("${safeName(itemId)}_") }?.forEach { file ->
            runCatching { file.delete() }
        }
    }

    fun clearShareCache() {
        shareDir.deleteRecursively()
        shareDir.mkdirs()
    }

    fun clearSensitiveCaches() {
        // Covers the share cache plus editor/scanner/PDF/media working files that an
        // interrupted session may have left behind. Vault files live in filesDir, never here.
        SensitiveCacheCleaner.clean(appContext.cacheDir)
    }

    fun wipeAll() {
        closeActiveReaders()
        vaultDir.deleteRecursively()
        vaultDir.mkdirs()
        clearSensitiveCaches()
    }

    fun createCameraTempFile(): File {
        val dir = File(appContext.cacheDir, "camera").apply { mkdirs() }
        return File(dir, "capture_${System.currentTimeMillis()}.jpg")
    }

    private fun storageFile(item: VaultItem, thumbnail: Boolean): File {
        val storageId = ItemStorage.storageId(item.id, item.blobId)
        return if (thumbnail) thumbnailFile(storageId) else encryptedFile(storageId)
    }

    // Ids are UUIDs in normal use. Sanitising here is defence in depth: a restored or imported
    // id must never be able to escape the vault directory through a path separator.
    private fun safeName(id: String): String = ItemStorage.fileStem(id)

    private fun encryptedFile(itemId: String) = File(vaultDir, "${safeName(itemId)}.bin")
    private fun thumbnailFile(itemId: String) = File(vaultDir, "${safeName(itemId)}.thumb")

    private fun unwrapFileKey(masterKey: ByteArray, item: VaultItem): ByteArray? {
        val wrapped = item.wrappedFileKey?.let(Crypto::b64decode) ?: return null
        return Crypto.decrypt(
            masterKey,
            wrapped,
            "locker:filekey:${item.id}".toByteArray()
        )
    }

    private fun writeEncryptedStream(
        input: InputStream,
        target: File,
        fileKey: ByteArray,
        itemId: String,
        kind: Int
    ): Pair<Long, String> {
        val digest = MessageDigest.getInstance("SHA-256")
        val prefix = Crypto.randomBytes(8)
        val buffer = ByteArray(CHUNK_SIZE)
        var total = 0L
        var index = 0
        FileOutputStream(target).buffered().use { output ->
            output.write(MAGIC)
            output.write(VERSION)
            output.write(prefix)
            while (true) {
                var read = 0
                while (read < CHUNK_SIZE) {
                    val r = input.read(buffer, read, CHUNK_SIZE - read)
                    if (r < 0) break
                    read += r
                }
                if (read <= 0) break
                digest.update(buffer, 0, read)
                val nonce = nonce(prefix, index)
                val ciphertext = Crypto.encryptStreamChunk(
                    fileKey,
                    nonce,
                    buffer,
                    read,
                    aad(itemId, index, kind)
                )
                output.write(ByteBuffer.allocate(4).putInt(ciphertext.size).array())
                output.write(ciphertext)
                total += read
                index++
                if (read < CHUNK_SIZE) break
            }
        }
        return total to digest.digest().joinToString("") { "%02x".format(it) }
    }

    private fun writeEncryptedBytes(
        bytes: ByteArray,
        target: File,
        fileKey: ByteArray,
        itemId: String,
        kind: Int
    ) {
        bytes.inputStream().use { input ->
            writeEncryptedStream(input, target, fileKey, itemId, kind)
        }
    }

    private fun decryptToOutput(
        source: File,
        output: OutputStream,
        fileKey: ByteArray,
        itemId: String,
        kind: Int,
        maxBytes: Long,
        expectedSize: Long,
        expectedHash: String?,
        requireNonEmpty: Boolean = false
    ): Boolean {
        var totalBytes = 0L
        val digest = expectedHash?.let { MessageDigest.getInstance("SHA-256") }
        try {
            source.inputStream().buffered().use { input ->
                val magic = ByteArray(MAGIC.size)
                if (!readFully(input, magic) || !magic.contentEquals(MAGIC)) return false
                val version = input.read()
                if (version != VERSION) return false
                val prefix = ByteArray(8)
                if (!readFully(input, prefix)) return false
                val lengthBytes = ByteArray(4)
                var index = 0
                while (true) {
                    val first = input.read()
                    if (first < 0) break
                    lengthBytes[0] = first.toByte()
                    if (!readFully(input, lengthBytes, 1, 3)) return false
                    val length = ByteBuffer.wrap(lengthBytes).int
                    if (length <= 16 || length > CHUNK_SIZE + 16) return false
                    val ciphertext = ByteArray(length)
                    if (!readFully(input, ciphertext)) return false
                    val plaintext = Crypto.decryptStreamChunk(
                        fileKey,
                        nonce(prefix, index),
                        ciphertext,
                        aad(itemId, index, kind)
                    ) ?: return false
                    totalBytes += plaintext.size
                    if (totalBytes > maxBytes) return false
                    digest?.update(plaintext)
                    output.write(plaintext)
                    index++
                }
            }
            if (!isDecryptedSizeValid(totalBytes, expectedSize, requireNonEmpty)) return false
            if (digest != null) {
                val actual = digest.digest().joinToString("") { "%02x".format(it) }
                if (!actual.equals(expectedHash, ignoreCase = true)) return false
            }
            return true
        } catch (_: Exception) {
            return false
        }
    }

    private fun createThumbnail(uri: Uri, video: Boolean): ByteArray? {
        if (video) return createVideoThumbnail(uri)
        val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
        resolver.openInputStream(uri)?.use { BitmapFactory.decodeStream(it, null, bounds) }
        if (bounds.outWidth <= 0 || bounds.outHeight <= 0) return null
        var sample = 1
        while (bounds.outWidth / (sample * 2) >= THUMB_MAX && bounds.outHeight / (sample * 2) >= THUMB_MAX) {
            sample *= 2
        }
        val options = BitmapFactory.Options().apply {
            inSampleSize = sample
            inPreferredConfig = Bitmap.Config.ARGB_8888
        }
        val bitmap = resolver.openInputStream(uri)?.use {
            BitmapFactory.decodeStream(it, null, options)
        } ?: return null
        val oriented = applyExifRotation(uri, bitmap)
        val scaled = scaleDown(oriented, THUMB_MAX)
        if (scaled !== oriented) oriented.recycle()
        return ByteArrayOutputStream().use { output ->
            scaled.compress(Bitmap.CompressFormat.JPEG, 82, output)
            scaled.recycle()
            output.toByteArray()
        }
    }

    private fun createVideoThumbnail(uri: Uri): ByteArray? {
        val retriever = MediaMetadataRetriever()
        var frame: Bitmap? = null
        return try {
            resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                retriever.setDataSource(
                    descriptor.fileDescriptor,
                    descriptor.startOffset,
                    descriptor.length
                )
            } ?: return null
            frame = retriever.getFrameAtTime(1_000_000L, MediaMetadataRetriever.OPTION_CLOSEST_SYNC)
                ?: retriever.getFrameAtTime(0L)
                ?: return null
            val rotation = retriever.extractMetadata(
                MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION
            )?.toFloatOrNull() ?: 0f
            val rotated = if (rotation != 0f) {
                val matrix = Matrix().apply { postRotate(rotation) }
                Bitmap.createBitmap(frame!!, 0, 0, frame!!.width, frame!!.height, matrix, true)
            } else {
                frame!!
            }
            val scaled = scaleDown(rotated, THUMB_MAX)
            ByteArrayOutputStream().use { output ->
                scaled.compress(Bitmap.CompressFormat.JPEG, 82, output)
                if (scaled !== rotated) scaled.recycle()
                if (rotated !== frame) rotated.recycle()
                output.toByteArray()
            }
        } catch (_: Exception) {
            null
        } finally {
            frame?.let { if (!it.isRecycled) it.recycle() }
            retriever.release()
        }
    }

    /**
     * Capture time and dimensions straight from the original stream. Images are read through
     * ExifInterface while the file is still untouched, videos through MediaMetadataRetriever.
     */
    private fun readMediaMetadata(uri: Uri, mimeType: String): MediaMetadata {
        if (mimeType.startsWith("image/")) {
            val bounds = BitmapFactory.Options().apply { inJustDecodeBounds = true }
            runCatching {
                resolver.openInputStream(uri)?.use {
                    BitmapFactory.decodeStream(it, null, bounds)
                }
            }
            var takenAt = 0L
            var rotated = false
            val details = LinkedHashMap<String, String>()
            runCatching {
                resolver.openInputStream(uri)?.use { input ->
                    val exif = ExifInterface(input)
                    takenAt = parseExifDate(
                        exif.getAttribute(ExifInterface.TAG_DATETIME_ORIGINAL)
                            ?: exif.getAttribute(ExifInterface.TAG_DATETIME)
                    )
                    val orientation = exif.getAttributeInt(
                        ExifInterface.TAG_ORIENTATION,
                        ExifInterface.ORIENTATION_NORMAL
                    )
                    rotated = orientation == ExifInterface.ORIENTATION_ROTATE_90 ||
                        orientation == ExifInterface.ORIENTATION_ROTATE_270

                    val make = exif.getAttribute(ExifInterface.TAG_MAKE)?.trim().orEmpty()
                    val model = exif.getAttribute(ExifInterface.TAG_MODEL)?.trim().orEmpty()
                    val camera = when {
                        make.isNotBlank() && model.isNotBlank() ->
                            if (model.contains(make, ignoreCase = true)) model else "$make $model"
                        model.isNotBlank() -> model
                        else -> make
                    }
                    if (camera.isNotBlank()) details["camera"] = camera
                    exif.getAttribute(ExifInterface.TAG_LENS_MODEL)
                        ?.trim()
                        ?.takeIf { it.isNotBlank() }
                        ?.let { details["lens"] = it }

                    val aperture = exif.getAttributeDouble(ExifInterface.TAG_F_NUMBER, -1.0)
                    if (aperture > 0.0) {
                        details["aperture"] = "f/" + decimal(aperture, 1)
                    }
                    val exposure = exif.getAttributeDouble(ExifInterface.TAG_EXPOSURE_TIME, -1.0)
                    if (exposure > 0.0) {
                        details["shutter"] = if (exposure >= 1.0) {
                            decimal(exposure, 1) + " s"
                        } else {
                            "1/" + (1.0 / exposure).roundToInt() + " s"
                        }
                    }
                    val iso = exif.getAttribute(ExifInterface.TAG_PHOTOGRAPHIC_SENSITIVITY)
                        ?: exif.getAttribute(ExifInterface.TAG_ISO_SPEED_RATINGS)
                    iso?.trim()?.takeIf { it.isNotBlank() }?.let { details["iso"] = "ISO $it" }
                    val focal = exif.getAttributeDouble(ExifInterface.TAG_FOCAL_LENGTH, -1.0)
                    if (focal > 0.0) {
                        details["focal"] = decimal(focal, 1) + " mm"
                    }
                    val flash = exif.getAttributeInt(ExifInterface.TAG_FLASH, -1)
                    if (flash >= 0) {
                        details["flash"] = if (flash and 1 == 1) "Fired" else "Did not fire"
                    }
                    val latLong = exif.latLong
                    if (latLong != null && latLong.size == 2) {
                        details["latitude"] = decimal(latLong[0], 6)
                        details["longitude"] = decimal(latLong[1], 6)
                        val altitude = exif.getAltitude(Double.NaN)
                        if (!altitude.isNaN()) {
                            details["altitude"] = decimal(altitude, 0) + " m"
                        }
                    }
                }
            }
            val width = bounds.outWidth.coerceAtLeast(0)
            val height = bounds.outHeight.coerceAtLeast(0)
            return MediaMetadata(
                takenAt = takenAt,
                width = if (rotated) height else width,
                height = if (rotated) width else height,
                details = details
            )
        }
        if (mimeType.startsWith("video/")) {
            val retriever = MediaMetadataRetriever()
            return try {
                val mounted = runCatching {
                    resolver.openAssetFileDescriptor(uri, "r")?.use { descriptor ->
                        retriever.setDataSource(
                            descriptor.fileDescriptor,
                            descriptor.startOffset,
                            descriptor.length
                        )
                    } != null
                }.getOrDefault(false)
                if (!mounted) return MediaMetadata()
                fun number(key: Int): Long =
                    retriever.extractMetadata(key)?.toLongOrNull() ?: 0L
                fun text(key: Int): String =
                    retriever.extractMetadata(key)?.trim().orEmpty()

                val rotation = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_ROTATION)
                val rawWidth = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_WIDTH)
                val rawHeight = number(MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)
                val sideways = rotation == 90L || rotation == 270L
                val details = LinkedHashMap<String, String>()
                text(MediaMetadataRetriever.METADATA_KEY_MIMETYPE)
                    .takeIf { it.isNotBlank() }
                    ?.let { details["codec"] = it }
                val bitrate = number(MediaMetadataRetriever.METADATA_KEY_BITRATE)
                if (bitrate > 0L) {
                    details["bitrate"] = decimal(bitrate / 1_000_000.0, 1) + " Mbps"
                }
                retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_CAPTURE_FRAMERATE)
                    ?.toFloatOrNull()
                    ?.takeIf { it > 0f }
                    ?.let { details["frameRate"] = decimal(it.toDouble(), 0) + " fps" }
                text(MediaMetadataRetriever.METADATA_KEY_HAS_AUDIO)
                    .takeIf { it.isNotBlank() }
                    ?.let { details["audio"] = if (it.equals("yes", true)) "Yes" else "No" }
                val location = text(MediaMetadataRetriever.METADATA_KEY_LOCATION)
                parseVideoLocation(location)?.let { (lat, lon) ->
                    details["latitude"] = decimal(lat, 6)
                    details["longitude"] = decimal(lon, 6)
                }
                MediaMetadata(
                    takenAt = parseMediaDate(
                        retriever.extractMetadata(MediaMetadataRetriever.METADATA_KEY_DATE)
                    ),
                    width = (if (sideways) rawHeight else rawWidth).toInt().coerceAtLeast(0),
                    height = (if (sideways) rawWidth else rawHeight).toInt().coerceAtLeast(0),
                    durationMs = number(MediaMetadataRetriever.METADATA_KEY_DURATION),
                    details = details
                )
            } catch (_: Exception) {
                MediaMetadata()
            } finally {
                retriever.release()
            }
        }
        return MediaMetadata()
    }

    private fun decimal(value: Double, places: Int): String =
        String.format(java.util.Locale.US, "%.${places}f", value)

    /** MediaMetadataRetriever returns locations like "+12.3456+077.6543/". */
    private fun parseVideoLocation(raw: String): Pair<Double, Double>? {
        val body = raw.trim().removeSuffix("/").trim()
        if (body.length < 4) return null
        val match = Regex("""^([+-]?\d+(?:\.\d+)?)([+-]\d+(?:\.\d+)?)$""").find(body) ?: return null
        val lat = match.groupValues[1].toDoubleOrNull() ?: return null
        val lon = match.groupValues[2].toDoubleOrNull() ?: return null
        if (lat !in -90.0..90.0 || lon !in -180.0..180.0) return null
        return lat to lon
    }

    private fun parseExifDate(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        return runCatching {
            java.text.SimpleDateFormat("yyyy:MM:dd HH:mm:ss", java.util.Locale.US)
                .parse(value)?.time ?: 0L
        }.getOrDefault(0L)
    }

    private fun parseMediaDate(value: String?): Long {
        if (value.isNullOrBlank()) return 0L
        val patterns = listOf(
            "yyyyMMdd'T'HHmmss.SSS'Z'",
            "yyyyMMdd'T'HHmmss'Z'",
            "yyyy-MM-dd'T'HH:mm:ss"
        )
        patterns.forEach { pattern ->
            val parsed = runCatching {
                java.text.SimpleDateFormat(pattern, java.util.Locale.US).apply {
                    timeZone = java.util.TimeZone.getTimeZone("UTC")
                }.parse(value)?.time
            }.getOrNull()
            if (parsed != null && parsed > 0L) return parsed
        }
        return 0L
    }

    private fun applyExifRotation(uri: Uri, bitmap: Bitmap): Bitmap {        val orientation = runCatching {
            resolver.openInputStream(uri)?.use { input ->
                ExifInterface(input).getAttributeInt(
                    ExifInterface.TAG_ORIENTATION,
                    ExifInterface.ORIENTATION_NORMAL
                )
            }
        }.getOrNull() ?: ExifInterface.ORIENTATION_NORMAL
        val degrees = when (orientation) {
            ExifInterface.ORIENTATION_ROTATE_90 -> 90f
            ExifInterface.ORIENTATION_ROTATE_180 -> 180f
            ExifInterface.ORIENTATION_ROTATE_270 -> 270f
            else -> 0f
        }
        if (degrees == 0f) return bitmap
        val matrix = Matrix().apply { postRotate(degrees) }
        val rotated = Bitmap.createBitmap(bitmap, 0, 0, bitmap.width, bitmap.height, matrix, true)
        if (rotated !== bitmap) bitmap.recycle()
        return rotated
    }

    private fun scaleDown(bitmap: Bitmap, max: Int): Bitmap {
        val largest = maxOf(bitmap.width, bitmap.height)
        if (largest <= max) return bitmap
        val ratio = max.toFloat() / largest
        return Bitmap.createScaledBitmap(
            bitmap,
            (bitmap.width * ratio).toInt().coerceAtLeast(1),
            (bitmap.height * ratio).toInt().coerceAtLeast(1),
            true
        )
    }

    private fun nonce(prefix: ByteArray, index: Int): ByteArray =
        EncryptedFileFormat.nonce(prefix, index)

    private fun aad(itemId: String, index: Int, kind: Int): ByteArray =
        EncryptedFileFormat.aad(itemId, index, kind)

    private fun readFully(input: InputStream, buffer: ByteArray, offset: Int = 0, length: Int = buffer.size): Boolean {
        var read = 0
        while (read < length) {
            val r = input.read(buffer, offset + read, length - read)
            if (r < 0) return false
            read += r
        }
        return true
    }

    private fun safeFileName(name: String): String {
        val base = File(name).name.ifBlank { "Locker_file" }
        return base.replace(Regex("[^A-Za-z0-9._ -]"), "_").take(120)
    }

    private fun guessMime(name: String): String {
        val ext = name.substringAfterLast('.', "").lowercase()
        return when (ext) {
            "jpg", "jpeg" -> "image/jpeg"
            "png" -> "image/png"
            "webp" -> "image/webp"
            "gif" -> "image/gif"
            "heic", "heif" -> "image/heic"
            "pdf" -> "application/pdf"
            "txt", "md" -> "text/plain"
            "mp4", "mkv", "mov" -> "video/$ext"
            "mp3", "wav" -> "audio/$ext"
            "m4a" -> "audio/mp4"
            else -> "application/octet-stream"
        }
    }

    companion object {
        // Only authenticated chunks contribute to actualBytes. A valid empty
        // file body is allowed, but restoration must not accept an empty thumbnail.
        internal fun isDecryptedSizeValid(actualBytes: Long, expectedSize: Long, requireNonEmpty: Boolean): Boolean =
            (!requireNonEmpty || actualBytes > 0L) && (expectedSize < 0L || actualBytes == expectedSize)

        private val MAGIC = EncryptedFileFormat.MAGIC
        private const val VERSION: Int = EncryptedFileFormat.VERSION
        private const val CHUNK_SIZE = EncryptedFileFormat.CHUNK_SIZE
        private const val KIND_FILE = EncryptedFileFormat.KIND_FILE
        private const val KIND_THUMB = EncryptedFileFormat.KIND_THUMB
        private const val THUMB_MAX = 640
    }
}
