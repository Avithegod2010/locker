package app.locker.vault.data

import app.locker.vault.core.Crypto
import org.json.JSONObject
import java.io.ByteArrayOutputStream
import java.io.DataInputStream
import java.io.EOFException
import java.io.File
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64

/**
 * Format v1 of the `.locker` archive, shared by backup creation, preview, full verification,
 * and restoration. Keeping all parsing in one place means a backup that passes verification is
 * decoded by exactly the same code that restores it.
 *
 * Nothing in this object writes to the vault. It only reads an [InputStream] and reports what
 * it found. That makes the format testable on the JVM with synthetic fixtures.
 *
 * Header: magic | format | KDF version | salt | wrapped master key | encrypted manifest |
 *         record nonce prefix | creation time
 * Body:   authenticated records | authenticated end hash
 */
object BackupArchive {
    val MAGIC = byteArrayOf(
        'L'.code.toByte(), 'K'.code.toByte(), 'R'.code.toByte(), 'B'.code.toByte(),
        'A'.code.toByte(), 'K'.code.toByte(), '0'.code.toByte(), '1'.code.toByte()
    )
    const val FORMAT_VERSION = 1
    const val CHUNK_SIZE = 128 * 1024
    const val MAX_METADATA = 16 * 1024 * 1024
    const val MAX_RECORD_BYTES = 64L * 1024 * 1024 * 1024
    private const val MAX_WIRED_HEADER = 4096
    private const val MAX_ID_BYTES = 512
    private const val TAG_BYTES = Crypto.TAG_BITS / 8

    const val TYPE_ITEM = 1
    const val TYPE_COLLECTION = 2
    const val TYPE_LEGACY = 3
    const val TYPE_PROFILE = 4
    const val TYPE_FILE = 5
    const val TYPE_THUMB = 6
    const val TYPE_END = 7
    /** Optional portable settings record. Absent in backups made before 1.12.0. */
    const val TYPE_SETTINGS = 8

    private val FILE_BACKED_TYPES = setOf(
        VaultType.FILE.name, VaultType.PHOTO.name, VaultType.VIDEO.name
    )

    private val AAD_BACKUP_MASTER = "locker:backup:master:v1".toByteArray()
    private val AAD_BACKUP_MANIFEST = "locker:backup:manifest:v1".toByteArray()

    /** Bounds that stop a hostile archive from exhausting memory or disk. */
    data class Limits(
        val maxItems: Int = 200_000,
        val maxCollections: Int = 20_000,
        val maxLegacy: Int = 200_000,
        val maxRecords: Int = 1_000_000,
        val maxTotalBytes: Long = 512L * 1024 * 1024 * 1024,
        val maxSingleFileBytes: Long = 8L * 1024 * 1024 * 1024,
        val maxArchiveBytes: Long = ArchiveSizePolicy.MAX_WIRE_BYTES
    )

    data class Header(
        val masterKey: ByteArray,
        val backupKey: ByteArray,
        val manifest: JSONObject,
        val prefix: ByteArray,
        val kdfVersion: Int,
        /** Exact byte length of the header, so a later pass can skip it without re-deriving. */
        val headerBytes: Int
    ) {
        fun wipe() {
            Crypto.wipe(masterKey, backupKey, prefix)
        }
    }

    /** Generic, non-sensitive status codes. Never include item titles, ids or file contents. */
    enum class Issue {
        UNREADABLE_HEADER,
        BAD_MAGIC,
        UNSUPPORTED_FORMAT,
        UNSUPPORTED_KDF,
        MALFORMED_HEADER,
        WRONG_PASSWORD,
        DAMAGED_MANIFEST,
        MANIFEST_COUNT_MISMATCH,
        MANIFEST_SIZE_MISMATCH,
        INVALID_RECORD_TYPE,
        INVALID_RECORD_ID,
        DUPLICATE_ID,
        MALFORMED_RECORD_LENGTH,
        MALFORMED_RECORD_CHUNK,
        RECORD_AUTHENTICATION_FAILED,
        UNEXPECTED_END_OF_FILE,
        CHECKSUM_MISMATCH,
        MISSING_END_RECORD,
        BAD_ITEM_PAYLOAD,
        UNKNOWN_COLLECTION_REFERENCE,
        UNKNOWN_PARENT_ITEM,
        MISSING_FILE_BODY,
        MISSING_THUMBNAIL,
        FILE_BEFORE_METADATA,
        FILE_WITHOUT_ITEM,
        LIMIT_EXCEEDED;

        /** Short user-facing explanation containing no backup contents or secrets. */
        fun userMessage(): String = when (this) {
            UNREADABLE_HEADER -> "The backup is empty or its header could not be read"
            BAD_MAGIC -> "This is not a Locker backup"
            UNSUPPORTED_FORMAT -> "This backup was made by an unsupported Locker version"
            UNSUPPORTED_KDF -> "This backup uses an unsupported key-derivation version"
            MALFORMED_HEADER -> "The backup header is damaged"
            WRONG_PASSWORD -> "Incorrect backup password"
            DAMAGED_MANIFEST -> "The backup manifest is damaged"
            MANIFEST_COUNT_MISMATCH, MANIFEST_SIZE_MISMATCH ->
                "The backup manifest does not match its contents"
            INVALID_RECORD_TYPE, INVALID_RECORD_ID, MALFORMED_RECORD_LENGTH,
            MALFORMED_RECORD_CHUNK -> "The backup is damaged or corrupted"
            DUPLICATE_ID -> "The backup contains duplicate records"
            RECORD_AUTHENTICATION_FAILED ->
                "A record failed authentication; the backup was altered or is damaged"
            UNEXPECTED_END_OF_FILE, CHECKSUM_MISMATCH, MISSING_END_RECORD ->
                "The backup is truncated or damaged"
            BAD_ITEM_PAYLOAD -> "An item in the backup could not be authenticated"
            UNKNOWN_COLLECTION_REFERENCE, UNKNOWN_PARENT_ITEM ->
                "The backup references records that are missing"
            MISSING_FILE_BODY, MISSING_THUMBNAIL ->
                "A file attached to an item is missing from the backup"
            FILE_BEFORE_METADATA, FILE_WITHOUT_ITEM ->
                "The backup contains an invalid file record"
            LIMIT_EXCEEDED -> "The backup exceeds this device's safe restore limits"
        }
    }

    data class VerificationReport(
        val formatVersion: Int,
        val kdfVersion: Int,
        val itemCount: Int,
        val collectionCount: Int,
        val legacyCount: Int,
        val fileCount: Int,
        val thumbCount: Int,
        val totalBytes: Long,
        val createdAt: Long,
        val checksumOk: Boolean,
        val issues: List<Issue>
    ) {
        val isHealthy: Boolean get() = checksumOk && issues.isEmpty()
    }

    /** Decoded metadata kept in memory while an archive is staged. Payloads stay encrypted. */
    data class StagedItem(
        val id: String,
        val row: ItemRow,
        val hasFile: Boolean = false,
        val hasThumbnail: Boolean = false
    )

    data class ArchiveContents(
        val items: List<ItemRow>,
        val collections: List<NameRow>,
        val legacy: List<NameRow>,
        val profile: ByteArray?,
        val fileIds: Set<String>,
        val thumbIds: Set<String>,
        val actualBytes: Long
    )

    class ArchiveException(val issue: Issue, message: String) : IOException(message)

    private fun readBytesCompat(input: DataInputStream, max: Int): ByteArray {
        val length = input.readInt()
        if (length < 0 || length > max) throw ArchiveException(Issue.MALFORMED_HEADER, "Bad header length")
        val bytes = ByteArray(length)
        input.readFully(bytes)
        return bytes
    }

    fun readHeader(input: DataInputStream, password: CharArray): Header {
        val passwordCopy = password.copyOf()
        try {
            val magic = ByteArray(MAGIC.size)
            try {
                input.readFully(magic)
            } catch (_: EOFException) {
                throw ArchiveException(Issue.UNREADABLE_HEADER, "Backup is empty")
            }
            if (!magic.contentEquals(MAGIC)) throw ArchiveException(Issue.BAD_MAGIC, "Not a Locker backup")
            val format = input.readInt()
            if (format != FORMAT_VERSION) throw ArchiveException(Issue.UNSUPPORTED_FORMAT, "Unsupported backup version")
            val kdfVersion = input.readInt()
            val params = Crypto.paramsFor(kdfVersion)
                ?: throw ArchiveException(Issue.UNSUPPORTED_KDF, "Unsupported KDF version")
            val salt = readBytesCompat(input, Crypto.SALT_BYTES + 64)
            if (salt.size != Crypto.SALT_BYTES) {
                throw ArchiveException(Issue.MALFORMED_HEADER, "Bad salt length")
            }
            val wrappedMaster = readBytesCompat(input, MAX_WIRED_HEADER)
            val manifestBlob = readBytesCompat(input, MAX_METADATA)
            val prefix = ByteArray(4)
            input.readFully(prefix)
            input.readLong() // creation time; the authoritative value lives in the manifest

            val derived = try {
                Crypto.deriveKey(passwordCopy, salt, params)
            } finally {
                passwordCopy.fill('\u0000')
            }
            try {
                val master = Crypto.decrypt(derived, wrappedMaster, AAD_BACKUP_MASTER)
                    ?: throw ArchiveException(Issue.WRONG_PASSWORD, "Incorrect backup password")
                val manifestBytes = Crypto.decrypt(derived, manifestBlob, AAD_BACKUP_MANIFEST)
                    ?: throw ArchiveException(Issue.DAMAGED_MANIFEST, "Backup manifest is damaged")
                val manifest = try {
                    JSONObject(String(manifestBytes, Charsets.UTF_8))
                } catch (_: Exception) {
                    throw ArchiveException(Issue.DAMAGED_MANIFEST, "Backup manifest is damaged")
                }
                val headerBytes = MAGIC.size + 4 + 4 + 4 + salt.size + 4 + wrappedMaster.size +
                    4 + manifestBlob.size + 4 + 8
                return Header(master, derived, manifest, prefix, kdfVersion, headerBytes)
            } catch (t: Throwable) {
                Crypto.wipe(derived)
                throw t
            }
        } finally {
            passwordCopy.fill('\u0000')
        }
    }

    /** Reads one record body and verifies every authenticated chunk. */
    class RecordReader(
        private val input: DataInputStream,
        private val key: ByteArray,
        private val prefix: ByteArray
    ) {
        data class Record(val type: Int, val id: String, val size: Long)

        private var counter = 0
        private val digest = MessageDigest.getInstance("SHA-256")
        private var current: Record? = null

        val recordsSeen: Int get() = counter

        fun readHeader(): Record {
            val type = input.readUnsignedByte()
            val idLength = input.readUnsignedShort()
            if (idLength > MAX_ID_BYTES) throw ArchiveException(Issue.INVALID_RECORD_ID, "Corrupt record id")
            val idBytes = ByteArray(idLength)
            input.readFully(idBytes)
            val size = input.readLong()
            if (size < 0 || size > MAX_RECORD_BYTES) {
                throw ArchiveException(Issue.MALFORMED_RECORD_LENGTH, "Corrupt record size")
            }
            return Record(type, String(idBytes, Charsets.UTF_8), size).also { current = it }
        }

        fun readBytes(maxBytes: Int, trackDigest: Boolean = true): ByteArray {
            val out = ByteArrayOutputStream()
            readCurrent(out, maxBytes.toLong(), trackDigest)
            return out.toByteArray()
        }

        fun readTo(output: OutputStream) {
            readCurrent(output, MAX_RECORD_BYTES, trackDigest = true)
        }

        fun digestHex(): String = digest.digest().joinToString("") { "%02x".format(it) }

        private fun readCurrent(output: OutputStream, limit: Long, trackDigest: Boolean) {
            val record = current ?: error("Record header missing")
            current = null
            var remaining = record.size
            var written = 0L
            var index = 0
            while (remaining > 0L) {
                val ciphertextLength = input.readInt()
                if (ciphertextLength <= TAG_BYTES || ciphertextLength > CHUNK_SIZE + TAG_BYTES) {
                    throw ArchiveException(Issue.MALFORMED_RECORD_CHUNK, "Corrupt record chunk")
                }
                val ciphertext = ByteArray(ciphertextLength)
                input.readFully(ciphertext)
                val plaintext = Crypto.decryptStreamChunk(
                    key,
                    nonce(prefix, counter, index),
                    ciphertext,
                    recordAad(record.type, record.id, counter, index)
                ) ?: throw ArchiveException(Issue.RECORD_AUTHENTICATION_FAILED, "Backup record authentication failed")
                if (plaintext.size > remaining) {
                    throw ArchiveException(Issue.MALFORMED_RECORD_LENGTH, "Corrupt record length")
                }
                written += plaintext.size
                if (written > limit) throw ArchiveException(Issue.LIMIT_EXCEEDED, "Record is too large")
                if (trackDigest) digest.update(plaintext)
                output.write(plaintext)
                remaining -= plaintext.size
                index++
            }
            counter++
        }
    }

    private fun nonce(prefix: ByteArray, counter: Int, chunk: Int): ByteArray =
        prefix + ByteBuffer.allocate(8).putInt(counter).putInt(chunk).array()

    private fun recordAad(type: Int, id: String, counter: Int, chunk: Int): ByteArray =
        "locker:backup:record:v1:$type:$id:$counter:$chunk".toByteArray(Charsets.UTF_8)

    fun decodeBase64(value: String): ByteArray? = try {
        Base64.getDecoder().decode(value)
    } catch (_: Exception) {
        null
    }

    private fun itemTypeKnown(type: String): Boolean =
        runCatching { VaultType.valueOf(type) }.getOrNull() != null

    /**
     * Full, read-only verification. Every record is decrypted and authenticated, the end hash
     * is checked, and payload-level references are validated. No vault data is touched and no
     * files are staged. A header-only check is deliberately not called verification.
     */
    fun verify(input: InputStream, password: CharArray, limits: Limits = Limits()): VerificationReport {
        val data = DataInputStream(ArchiveSizePolicy.input(input, limits.maxArchiveBytes))
        val header = try {
            readHeader(data, password)
        } catch (e: ArchiveException) {
            return VerificationReport(0, 0, 0, 0, 0, 0, 0, 0, 0L, false, listOf(e.issue))
        } catch (_: ArchiveSizeExceeded) {
            return VerificationReport(0, 0, 0, 0, 0, 0, 0, 0, 0L, false, listOf(Issue.LIMIT_EXCEEDED))
        } catch (_: IOException) {
            return VerificationReport(0, 0, 0, 0, 0, 0, 0, 0, 0L, false, listOf(Issue.UNREADABLE_HEADER))
        }
        try {
            return verifyBody(data, header, limits)
        } finally {
            header.wipe()
        }
    }

    /**
     * Verifies every record after a header was already read and authenticated. The caller owns
     * [header] and must wipe it; [data] must be positioned immediately after the header bytes.
     */
    fun verifyBody(
        data: DataInputStream,
        header: Header,
        limits: Limits = Limits()
    ): VerificationReport {
        val issues = mutableListOf<Issue>()
            val manifest = header.manifest
            if (manifest.optInt("format", -1) != FORMAT_VERSION) issues += Issue.UNSUPPORTED_FORMAT
            val declaredItems = manifest.optInt("itemCount", -1)
            val declaredCollections = manifest.optInt("collectionCount", -1)
            val declaredLegacy = manifest.optInt("legacyCount", -1)
            val declaredFiles = manifest.optInt("fileCount", -1)
            val declaredThumbs = manifest.optInt("thumbCount", -1)
            val declaredBytes = manifest.optLong("totalBytes", -1L)
            if (declaredItems < 0 || declaredCollections < 0 || declaredLegacy < 0 ||
                declaredFiles < 0 || declaredThumbs < 0 || declaredBytes < 0
            ) {
                issues += Issue.DAMAGED_MANIFEST
            }
            if (declaredItems > limits.maxItems || declaredCollections > limits.maxCollections ||
                declaredLegacy > limits.maxLegacy || declaredFiles > limits.maxItems ||
                declaredThumbs > limits.maxItems || declaredBytes > limits.maxTotalBytes
            ) {
                issues += Issue.LIMIT_EXCEEDED
            }

            val reader = RecordReader(data, header.backupKey, header.prefix)
            val itemIds = HashSet<String>()
            val collectionIds = HashSet<String>()
            val legacyIds = HashSet<String>()
            val fileIds = HashSet<String>()
            val thumbIds = HashSet<String>()
            val referencedCollections = HashSet<String>()
            val referencedParents = HashSet<String>()
            val fileBackedItems = HashSet<String>()
            val thumbBackedItems = HashSet<String>()
            var itemsSeen = 0
            var collectionsSeen = 0
            var legacySeen = 0
            var actualBytes = 0L
            var sawFileRecord = false
            var missingEnd = true
            var checksumOk = false
            var badRecord = false

            try {
                while (true) {
                    if (reader.recordsSeen > limits.maxRecords) {
                        issues += Issue.LIMIT_EXCEEDED
                        break
                    }
                    val record = reader.readHeader()
                    // The end record intentionally carries an empty id; every other record
                    // must identify itself.
                    if (record.type != TYPE_END &&
                        (record.id.isBlank() || record.id.length > MAX_ID_BYTES ||
                            record.id.any { it.isISOControl() })
                    ) {
                        issues += Issue.INVALID_RECORD_ID
                    }
                    when (record.type) {
                        TYPE_ITEM -> {
                            if (sawFileRecord) issues += Issue.FILE_BEFORE_METADATA
                            if (!itemIds.add(record.id)) issues += Issue.DUPLICATE_ID
                            itemsSeen++
                            val bytes = reader.readBytes(MAX_METADATA)
                            try {
                                val json = JSONObject(String(bytes, Charsets.UTF_8))
                                val type = json.getString("type")
                                if (!itemTypeKnown(type)) issues += Issue.BAD_ITEM_PAYLOAD
                                val payload = decodeBase64(json.getString("payload"))
                                if (payload == null || payload.size <= Crypto.NONCE_BYTES + 16) {
                                    issues += Issue.BAD_ITEM_PAYLOAD
                                } else {
                                    val plaintext = Crypto.decrypt(header.masterKey, payload, itemAad(record.id, type))
                                        ?: run {
                                            issues += Issue.RECORD_AUTHENTICATION_FAILED
                                            null
                                        }
                                    if (plaintext != null) {
                                        val content = JSONObject(String(plaintext, Charsets.UTF_8))
                                        content.optJSONArray("collectionIds")?.let { array ->
                                            for (i in 0 until array.length()) {
                                                referencedCollections += array.optString(i)
                                            }
                                        }
                                        val parent = content.optString("parentId").orEmpty()
                                        if (parent.isNotBlank()) referencedParents += parent
                                        if (content.optBoolean("hasThumbnail")) thumbBackedItems += record.id
                                        if (type in FILE_BACKED_TYPES &&
                                            (content.optString("fileKey").isNotBlank() ||
                                                content.optString("wrappedFileKey").isNotBlank())
                                        ) {
                                            fileBackedItems += record.id
                                        }
                                    }
                                }
                            } catch (_: Exception) {
                                issues += Issue.BAD_ITEM_PAYLOAD
                            }
                        }
                        TYPE_COLLECTION -> {
                            if (sawFileRecord) issues += Issue.FILE_BEFORE_METADATA
                            if (!collectionIds.add(record.id)) issues += Issue.DUPLICATE_ID
                            collectionsSeen++
                            reader.readBytes(MAX_METADATA)
                        }
                        TYPE_LEGACY -> {
                            if (sawFileRecord) issues += Issue.FILE_BEFORE_METADATA
                            if (!legacyIds.add(record.id)) issues += Issue.DUPLICATE_ID
                            legacySeen++
                            reader.readBytes(MAX_METADATA)
                        }
                        TYPE_PROFILE -> {
                            if (record.id != "profile") issues += Issue.INVALID_RECORD_ID
                            reader.readBytes(MAX_METADATA)
                        }
                        TYPE_SETTINGS -> {
                            if (record.id != "settings") issues += Issue.INVALID_RECORD_ID
                            reader.readBytes(MAX_METADATA)
                        }
                        TYPE_FILE -> {
                            sawFileRecord = true
                            if (record.size > limits.maxSingleFileBytes) {
                                issues += Issue.LIMIT_EXCEEDED
                                break
                            }
                            if (!fileIds.add(record.id)) issues += Issue.DUPLICATE_ID
                            actualBytes += record.size
                            if (actualBytes > limits.maxTotalBytes) {
                                issues += Issue.LIMIT_EXCEEDED
                                break
                            }
                            reader.readTo(discardOutput)
                        }
                        TYPE_THUMB -> {
                            sawFileRecord = true
                            if (!thumbIds.add(record.id)) issues += Issue.DUPLICATE_ID
                            actualBytes += record.size
                            if (actualBytes > limits.maxTotalBytes) {
                                issues += Issue.LIMIT_EXCEEDED
                                break
                            }
                            reader.readTo(discardOutput)
                        }
                        TYPE_END -> {
                            val expected = reader.readBytes(256, trackDigest = false)
                            val actual = reader.digestHex().toByteArray(Charsets.UTF_8)
                            checksumOk = Crypto.isEqual(expected, actual)
                            if (!checksumOk) issues += Issue.CHECKSUM_MISMATCH
                            missingEnd = false
                            if (data.read() != -1) issues += Issue.MALFORMED_RECORD_LENGTH
                            break
                        }
                        else -> {
                            issues += Issue.INVALID_RECORD_TYPE
                            badRecord = true
                        }
                    }
                    if (badRecord) break
                }
            } catch (e: ArchiveException) {
                issues += e.issue
            } catch (_: ArchiveSizeExceeded) {
                issues += Issue.LIMIT_EXCEEDED
            } catch (_: EOFException) {
                issues += Issue.UNEXPECTED_END_OF_FILE
            } catch (_: IOException) {
                issues += Issue.UNREADABLE_HEADER
            }

            if (missingEnd) issues += Issue.MISSING_END_RECORD
            if (declaredItems >= 0 && itemsSeen != declaredItems) issues += Issue.MANIFEST_COUNT_MISMATCH
            if (declaredCollections >= 0 && collectionsSeen != declaredCollections) issues += Issue.MANIFEST_COUNT_MISMATCH
            if (declaredLegacy >= 0 && legacySeen != declaredLegacy) issues += Issue.MANIFEST_COUNT_MISMATCH
            if (declaredFiles >= 0 && fileIds.size != declaredFiles) issues += Issue.MANIFEST_COUNT_MISMATCH
            if (declaredThumbs >= 0 && thumbIds.size != declaredThumbs) issues += Issue.MANIFEST_COUNT_MISMATCH
            if (declaredBytes >= 0 && actualBytes != declaredBytes) issues += Issue.MANIFEST_SIZE_MISMATCH
            if (fileIds.any { it !in itemIds }) issues += Issue.FILE_WITHOUT_ITEM
            if (thumbIds.any { it !in itemIds }) issues += Issue.FILE_WITHOUT_ITEM
            if (referencedCollections.any { it !in collectionIds }) issues += Issue.UNKNOWN_COLLECTION_REFERENCE
            if (referencedParents.any { it !in itemIds }) issues += Issue.UNKNOWN_PARENT_ITEM
            if (fileBackedItems.any { it !in fileIds }) issues += Issue.MISSING_FILE_BODY
            if (thumbBackedItems.any { it !in thumbIds }) issues += Issue.MISSING_THUMBNAIL

        return VerificationReport(
            formatVersion = FORMAT_VERSION,
            kdfVersion = header.kdfVersion,
            itemCount = itemsSeen,
            collectionCount = collectionsSeen,
            legacyCount = legacySeen,
            fileCount = fileIds.size,
            thumbCount = thumbIds.size,
            totalBytes = actualBytes,
            createdAt = manifest.optLong("createdAt", 0L),
            checksumOk = checksumOk,
            issues = issues.distinct()
        )
    }

    private val discardOutput = object : OutputStream() {
        override fun write(b: Int) = Unit
        override fun write(b: ByteArray, off: Int, len: Int) = Unit
    }

    private fun itemAad(id: String, type: String): ByteArray =
        "locker:item:$id:$type".toByteArray(Charsets.UTF_8)

    /** Fails early with a clear error when the destination cannot hold a staged restore. */
    fun hasRoomFor(directory: File, requiredBytes: Long): Boolean {
        if (!directory.exists() && !directory.mkdirs()) return false
        // Copies, SQLite indexes and WAL pages all need headroom; a fixed 64 MiB floor
        // keeps small backups from failing on a nearly full device.
        val needed = requiredBytes + (requiredBytes / 4).coerceAtMost(256L * 1024 * 1024) + 64L * 1024 * 1024
        return directory.usableSpace >= needed
    }
}
