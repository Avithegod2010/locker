package app.locker.vault.data

import app.locker.vault.core.Crypto
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.ByteArrayInputStream
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.nio.ByteBuffer
import java.security.MessageDigest
import java.util.Base64

/**
 * Synthetic `.locker` archives built with the same primitives as production. No real backup or
 * user data is used. These tests prove that full verification actually reads every record, not
 * just the header.
 */
class BackupArchiveVerificationTest {
    @Test
    fun wireLimitIncludesFramingAndRejectsOversizeWithoutLargeFixtures() {
        val archive = build()
        val exact = BackupArchive.verify(archive.inputStream(), password, BackupArchive.Limits(maxArchiveBytes = archive.size.toLong()))
        assertTrue(exact.isHealthy)
        val over = BackupArchive.verify(archive.inputStream(), password, BackupArchive.Limits(maxArchiveBytes = archive.size.toLong() - 1))
        assertFalse(over.isHealthy)
        assertTrue(BackupArchive.Issue.LIMIT_EXCEEDED in over.issues)
    }

    private val password = "correct backup password".toCharArray()
    private val master = Crypto.randomBytes(Crypto.MASTER_KEY_BYTES)

    private data class FixtureOptions(
        val declaredItems: Int? = null,
        val duplicateItemIds: Boolean = false,
        val fileWithoutItem: Boolean = false,
        val missingCollection: Boolean = false,
        val badChecksum: Boolean = false,
        val truncateBytes: Int = 0
    )

    private data class Item(
        val id: String,
        val type: String = "NOTE",
        val collectionIds: List<String> = emptyList(),
        val parentId: String = "",
        val hasFile: Boolean = false
    )

    private fun build(
        options: FixtureOptions = FixtureOptions(),
        items: List<Item> = listOf(Item("item-1"), Item("item-2")),
        collections: List<String> = listOf("col-1"),
        fileIds: List<String> = listOf("item-1")
    ): ByteArray {
        val salt = Crypto.randomBytes(Crypto.SALT_BYTES)
        val params = Crypto.paramsFor(1)!! // v1 keeps the fixture derivation fast
        val backupKey = Crypto.deriveKey(password, salt, params)
        val prefix = Crypto.randomBytes(4)
        val wrappedMaster = Crypto.encrypt(backupKey, master, "locker:backup:master:v1".toByteArray())
        val ids = items.map { it.id } + if (options.fileWithoutItem) listOf("orphan-file") else emptyList()
        val declaredFileCount = if (options.fileWithoutItem) fileIds.size + 1 else fileIds.size
        val manifest = org.json.JSONObject()
            .put("format", BackupArchive.FORMAT_VERSION)
            .put("createdAt", 1_700_000_000_000L)
            .put("itemCount", options.declaredItems ?: items.size)
            .put("collectionCount", collections.size)
            .put("legacyCount", 0)
            .put("fileCount", declaredFileCount)
            .put("thumbCount", 0)
            .put("totalBytes", fileIds.sumOf { 32L })
            .put("vaultName", "Fixture")
            .toString()
        val manifestBlob = Crypto.encrypt(
            backupKey, manifest.toByteArray(Charsets.UTF_8),
            "locker:backup:manifest:v1".toByteArray()
        )
        val bytes = ByteArrayOutputStream()
        val out = DataOutputStream(bytes)
        out.write(BackupArchive.MAGIC)
        out.writeInt(BackupArchive.FORMAT_VERSION)
        out.writeInt(1)
        out.writeInt(salt.size)
        out.write(salt)
        out.writeInt(wrappedMaster.size)
        out.write(wrappedMaster)
        out.writeInt(manifestBlob.size)
        out.write(manifestBlob)
        out.write(prefix)
        out.writeLong(1_700_000_000_000L)

        var counter = 0
        val digest = MessageDigest.getInstance("SHA-256")
        fun writeRecord(type: Int, id: String, plain: ByteArray) {
            val idBytes = id.toByteArray(Charsets.UTF_8)
            out.writeByte(type)
            out.writeShort(idBytes.size)
            out.write(idBytes)
            out.writeLong(plain.size.toLong())
            var offset = 0
            var index = 0
            while (offset < plain.size) {
                val length = minOf(BackupArchive.CHUNK_SIZE, plain.size - offset)
                val nonce = prefix + ByteBuffer.allocate(8).putInt(counter).putInt(index).array()
                val aad = "locker:backup:record:v1:$type:$id:$counter:$index".toByteArray(Charsets.UTF_8)
                val ciphertext = Crypto.encryptStreamChunk(
                    backupKey, nonce, plain.copyOfRange(offset, offset + length), length, aad
                )
                digest.update(plain, offset, length)
                out.writeInt(ciphertext.size)
                out.write(ciphertext)
                offset += length
                index++
            }
            counter++
        }

        fun itemRow(item: Item): ByteArray {
            val payload = org.json.JSONObject()
                .put("title", "Sample ${item.id}")
                .put("collectionIds", org.json.JSONArray(item.collectionIds))
                .put("parentId", item.parentId)
                .put("hasThumbnail", false)
                .put("fileKey", if (item.hasFile) "wrapped" else "")
                .toString()
            val encrypted = Crypto.encrypt(
                master, payload.toByteArray(Charsets.UTF_8),
                "locker:item:${item.id}:${item.type}".toByteArray(Charsets.UTF_8)
            )
            return org.json.JSONObject()
                .put("type", item.type)
                .put("createdAt", 1L)
                .put("updatedAt", 2L)
                .put("deletedAt", org.json.JSONObject.NULL)
                .put("payload", Base64.getEncoder().encodeToString(encrypted))
                .toString().toByteArray(Charsets.UTF_8)
        }

        collections.forEach { id ->
            val payload = Crypto.encrypt(master, "{\"name\":\"Fixture\"}".toByteArray(), "col".toByteArray())
            writeRecord(
                BackupArchive.TYPE_COLLECTION, id,
                org.json.JSONObject()
                    .put("createdAt", 1L)
                    .put("payload", Base64.getEncoder().encodeToString(payload))
                    .toString().toByteArray(Charsets.UTF_8)
            )
        }
        items.forEach { item -> writeRecord(BackupArchive.TYPE_ITEM, item.id, itemRow(item)) }
        if (options.duplicateItemIds) {
            writeRecord(BackupArchive.TYPE_ITEM, items.first().id, itemRow(items.first()))
        }
        fileIds.forEach { id ->
            val body = ByteArray(32) { it.toByte() }
            writeRecord(BackupArchive.TYPE_FILE, id, body)
        }
        if (options.fileWithoutItem) {
            writeRecord(BackupArchive.TYPE_FILE, "orphan-file", ByteArray(32))
        }

        val hex = digest.digest().joinToString("") { "%02x".format(it) }
        val endPlain = (if (options.badChecksum) "00".repeat(32) else hex).toByteArray(Charsets.UTF_8)
        writeRecord(BackupArchive.TYPE_END, "", endPlain)
        out.flush()
        val result = bytes.toByteArray()
        Crypto.wipe(backupKey)
        return if (options.truncateBytes > 0) {
            result.copyOf(result.size - options.truncateBytes)
        } else result
    }

    private fun verify(archive: ByteArray, limits: BackupArchive.Limits = BackupArchive.Limits()) =
        BackupArchive.verify(ByteArrayInputStream(archive), password, limits)

    @Test
    fun validArchiveIsFullyVerified() {
        val report = verify(build())
        assertTrue(report.issues.toString(), report.isHealthy)
        assertEquals(2, report.itemCount)
        assertEquals(1, report.collectionCount)
        assertEquals(1, report.fileCount)
        assertEquals(32L, report.totalBytes)
        assertEquals(1_700_000_000_000L, report.createdAt)
    }

    @Test
    fun wrongPasswordIsDetected() {
        val report = BackupArchive.verify(
            ByteArrayInputStream(build()), "a completely different password".toCharArray()
        )
        assertFalse(report.isHealthy)
        assertTrue(report.issues.contains(BackupArchive.Issue.WRONG_PASSWORD))
    }

    @Test
    fun authenticationFailureIsDetected() {
        val archive = build()
        // Flip a byte inside the first encrypted record body, after the header.
        val headerEnd = archive.indexOf(1.toByte()).coerceAtLeast(0)
        archive[headerEnd + 40] = (archive[headerEnd + 40].toInt() xor 1).toByte()
        val report = verify(archive)
        assertFalse(report.isHealthy)
    }

    @Test
    fun truncatedArchiveIsDetected() {
        val report = verify(build(FixtureOptions(truncateBytes = 64)))
        assertFalse(report.isHealthy)
        assertTrue(
            report.issues.toString(),
            report.issues.any {
                it == BackupArchive.Issue.UNEXPECTED_END_OF_FILE ||
                    it == BackupArchive.Issue.MISSING_END_RECORD ||
                    it == BackupArchive.Issue.MALFORMED_RECORD_CHUNK
            }
        )
    }

    @Test
    fun checksumMismatchIsDetected() {
        val report = verify(build(FixtureOptions(badChecksum = true)))
        assertFalse(report.isHealthy)
        assertTrue(report.issues.contains(BackupArchive.Issue.CHECKSUM_MISMATCH))
    }

    @Test
    fun duplicateIdsAreDetected() {
        val report = verify(build(FixtureOptions(duplicateItemIds = true)))
        assertFalse(report.isHealthy)
        assertTrue(report.issues.contains(BackupArchive.Issue.DUPLICATE_ID))
    }

    @Test
    fun manifestCountMismatchIsDetected() {
        val report = verify(build(FixtureOptions(declaredItems = 9)))
        assertFalse(report.isHealthy)
        assertTrue(report.issues.contains(BackupArchive.Issue.MANIFEST_COUNT_MISMATCH))
    }

    @Test
    fun fileWithoutItemIsDetected() {
        val report = verify(build(FixtureOptions(fileWithoutItem = true)))
        assertFalse(report.isHealthy)
        assertTrue(report.issues.contains(BackupArchive.Issue.FILE_WITHOUT_ITEM))
    }

    @Test
    fun unknownCollectionReferenceIsDetected() {
        val report = verify(
            build(items = listOf(Item("item-1", collectionIds = listOf("missing"))), fileIds = emptyList())
        )
        assertFalse(report.isHealthy)
        assertTrue(report.issues.contains(BackupArchive.Issue.UNKNOWN_COLLECTION_REFERENCE))
    }

    @Test
    fun resourceLimitsAreEnforced() {
        val report = verify(build(), BackupArchive.Limits(maxItems = 1))
        assertFalse(report.isHealthy)
        assertTrue(report.issues.contains(BackupArchive.Issue.LIMIT_EXCEEDED))
    }

    @Test
    fun successfulRestoreFixtureVerifiesEveryRecordAndKeepsLegacyShape() {
        // The fixture is the v1 archive shape (no settings record), matching backups created
        // before portable settings existed. Full verification decrypts every item and file.
        val archive = build()
        val report = verify(archive)
        assertTrue(report.issues.toString(), report.isHealthy)
        assertEquals(2, report.itemCount)
        assertEquals(32L, report.totalBytes)
        assertEquals(1_700_000_000_000L, report.createdAt)
    }

    @Test
    fun wrongPasswordReportsClearNonSecretMessage() {
        val report = BackupArchive.verify(
            ByteArrayInputStream(build()), "another wrong password".toCharArray()
        )
        assertFalse(report.isHealthy)
        val issue = report.issues.first()
        assertEquals(BackupArchive.Issue.WRONG_PASSWORD, issue)
        assertEquals("Incorrect backup password", issue.userMessage())
    }

    @Test
    fun corruptedBackupReportsClearNonSecretMessage() {
        val report = verify(build(FixtureOptions(truncateBytes = 64)))
        assertFalse(report.isHealthy)
        assertTrue(report.issues.isNotEmpty())
        val message = report.issues.first().userMessage()
        assertTrue(message.isNotBlank())
        assertFalse(message.contains("item-1"))
        assertFalse(message.contains("password", ignoreCase = true) &&
            !message.equals("Incorrect backup password", ignoreCase = true))
    }

    @Test
    fun headerBytesMatchesStreamPositionAndVerifyBodyMatchesVerify() {
        val archive = build()
        val source = ByteArrayInputStream(archive)
        val data = java.io.DataInputStream(source)
        val header = BackupArchive.readHeader(data, password)
        try {
            val consumed = archive.size - source.available()
            assertEquals(consumed, header.headerBytes)
            val bodyReport = BackupArchive.verifyBody(data, header)
            val directReport = BackupArchive.verify(ByteArrayInputStream(archive), password)
            assertTrue(bodyReport.isHealthy)
            assertEquals(directReport, bodyReport)
        } finally {
            header.wipe()
        }
    }
}
