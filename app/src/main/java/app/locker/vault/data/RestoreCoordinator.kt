package app.locker.vault.data

import android.content.Context
import android.net.Uri
import app.locker.vault.core.AppPreferences
import app.locker.vault.core.Crypto
import app.locker.vault.core.KeyMaterialStore
import app.locker.vault.core.SettingsBackup
import app.locker.vault.core.RestoreFailurePolicy
import app.locker.vault.core.RestoreJournal
import app.locker.vault.core.RestorePhase
import app.locker.vault.core.RestoreRecovery
import app.locker.vault.core.RestoreRecoveryAction
import app.locker.vault.core.SessionManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.IOException
import java.io.InputStream

enum class RestoreKind {
    /** Same vault, add missing items and keep newer copies. Never deletes anything. */
    SAME_VAULT_MERGE,
    /** Same vault, replace the whole contents with the archive. Destructive and confirmed. */
    SAME_VAULT_REPLACE,
    /** Fresh install: adopt the archive's master key and wrap it under a new password. */
    FRESH_INSTALL
}

data class RestoreRequest(
    val uri: Uri,
    val backupPassword: CharArray,
    val kind: RestoreKind,
    val newVaultPassword: CharArray? = null,
    /** Explicit opt-in required before security/network preferences from the backup are used. */
    val applyDevicePreferences: Boolean = false
)

data class RestoreResult(
    val itemsRestored: Int,
    val collectionsRestored: Int,
    val filesRestored: Int,
    val newRecoveryCode: String? = null,
    val settingsRestored: Boolean = false,
    val biometricReEnrollNeeded: Boolean = false,
    val devicePreferencesApplied: Boolean = false
)

/**
 * Recoverable restore engine.
 *
 * A restore touches a SQLite file and a directory of encrypted blobs. Those cannot be protected
 * by one SQLite transaction, so every mutation is bracketed by a [RestoreJournal] and the old
 * vault is kept aside until the new one is in place. A crash or cancellation can therefore be
 * finished or rolled back on the next launch instead of leaving a half-restored vault.
 *
 * Same-vault merge, same-vault replace and fresh-install restoration are deliberately separate
 * operations. An archive from an unrelated vault is never mixed with the live one.
 */
class RestoreCoordinator(
    private val context: Context,
    private val db: VaultDb,
    private val files: EncryptedFileStore,
    private val repository: VaultRepository,
    private val session: SessionManager,
    private val keyMaterialStore: KeyMaterialStore,
    private val preferences: AppPreferences,
    private val operationMutex: Mutex,
    spaceId: String = "main"
) {
    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    // Each vault space has its own journal, rollback copies and staging database. Sharing
    // them let one space's startup recovery roll another space's database/files back.
    // The main space keeps the historical names so an upgrade can still recover a 1.17.0 journal.
    private val stagingSuffix = if (spaceId == "main") "" else "_${ItemStorage.fileStem(spaceId)}"
    private val staging = File(appContext.filesDir, "restore_staging$stagingSuffix")
    private val journalFile = File(staging, "journal.json")
    private val sourceCopy = File(staging, "source.locker")
    private val stagedFiles = File(staging, "files")
    private val newFiles = File(staging, "new_files")
    private val backupFiles = File(staging, "backup_files")
    private val backupDb = File(staging, "backup_vault.db")
    private val stagingDbName = "restore_staging_vault$stagingSuffix.db"
    private val stagingDbFile = File(db.databaseFile().parentFile, stagingDbName)

    suspend fun restore(request: RestoreRequest): Result<RestoreResult> =
        operationMutex.withLock {
            // The restore is a user-confirmed commit. It must not be cancelled by the screen
            // that launched it leaving composition (which previously rolled the whole fresh
            // restore back and returned the user to the welcome screen).
            withContext(NonCancellable + Dispatchers.IO) {
                // Capture this before recovery: if recovery itself fails unexpectedly, an
                // existing vault must still never be treated as an empty fresh install.
                val hadVaultAtStart = keyMaterialStore.hasVault()
                try {
                    recoverIfNeeded()
                    if (request.kind == RestoreKind.FRESH_INSTALL) {
                        check(!keyMaterialStore.hasVault()) {
                            "A vault already exists. Use \"Merge into this vault\" or " +
                                "\"Replace this vault\" in Settings."
                        }
                    }
                    prepareStaging()
                    // Copy once, then verify and extract from that same local file. A content
                    // provider that returned different bytes on a second open cannot swap a
                    // verified archive for a hostile one (TOCTOU).
                    val declaredSize = querySize(request.uri)
                    if (declaredSize > 0 &&
                        !BackupArchive.hasRoomFor(staging, declaredSize + 64L * 1024 * 1024)
                    ) {
                        error("Not enough free storage to hold this backup safely")
                    }
                    copy(request.uri, sourceCopy, MAX_SOURCE_BYTES)
                    // Read and derive the header once, verify the records, then reuse the same
                    // authenticated header for extraction instead of running Argon2 again.
                    val (restoreHeader, report) = java.io.FileInputStream(sourceCopy).use { stream ->
                        val data = DataInputStream(BufferedInputStream(stream))
                        val header = try {
                            BackupArchive.readHeader(data, request.backupPassword)
                        } catch (e: BackupArchive.ArchiveException) {
                            error("Backup verification failed: ${e.issue.userMessage()}")
                        } catch (_: IOException) {
                            error(
                                "Backup verification failed: " +
                                    BackupArchive.Issue.UNREADABLE_HEADER.userMessage()
                            )
                        }
                        try {
                            val value = BackupArchive.verifyBody(data, header)
                            if (!value.isHealthy) {
                                val issue = value.issues.firstOrNull()
                                error(
                                    "Backup verification failed: " +
                                        (issue?.userMessage() ?: "the archive is damaged")
                                )
                            }
                            header to value
                        } catch (t: Throwable) {
                            header.wipe()
                            throw t
                        }
                    }
                    try {
                        require(BackupArchive.hasRoomFor(
                            staging,
                            sourceCopy.length() + report.totalBytes * 3 + 64L * 1024 * 1024
                        )) {
                            "Not enough free storage to restore this backup safely"
                        }

                        val operation = when (request.kind) {
                            RestoreKind.SAME_VAULT_MERGE -> "same_vault_merge"
                            RestoreKind.SAME_VAULT_REPLACE -> "same_vault_replace"
                            RestoreKind.FRESH_INSTALL -> "fresh_install"
                        }
                        writeJournal(operation, RestorePhase.STAGED)

                        val extracted = extract(sourceCopy, restoreHeader, request.kind)
                        val restored = when (request.kind) {
                            RestoreKind.FRESH_INSTALL -> restoreFresh(
                                extracted,
                                request.newVaultPassword
                                    ?: error("Choose a password for the restored vault"),
                                request.applyDevicePreferences
                            )
                            else -> restoreSameVault(extracted, request.kind, request.applyDevicePreferences)
                        }
                        Result.success(restored)
                    } finally {
                        restoreHeader.wipe()
                    }
                } catch (t: Throwable) {
                    // The caller sees a clear error; sensitive state is cleaned up below only
                    // when no original vault was at risk. A cancelled coroutine is not a restore
                    // failure and must never delete a freshly adopted vault.
                    if (request.kind == RestoreKind.FRESH_INSTALL &&
                        !hadVaultAtStart &&
                        !keyMaterialStore.hasVault() &&
                        RestoreFailurePolicy.shouldDiscardFreshInstall(t)
                    ) {
                        withContext(NonCancellable) { runCatching { discardFreshInstall() } }
                    }
                    if (t is CancellationException) throw t
                    Result.failure(t)
                }
            }
        }

    /**
     * Called once at app startup for every configured vault space. Finishes or reverses an
     * interrupted restore before the UI reads any vault data.
     */
    suspend fun recoverIfNeeded(): Result<Unit> = withContext(Dispatchers.IO) {
        runCatching {
            val journalPresent = journalFile.exists()
            val rawJournal = if (journalPresent) {
                runCatching { journalFile.readText() }.getOrNull()
            } else {
                null
            }
            val hasRollbackCopies = backupDb.exists() || backupFiles.exists()
            when (RestoreRecovery.actionForRaw(rawJournal, journalPresent, hasRollbackCopies)) {
                RestoreRecoveryAction.CLEAN_STAGING -> deleteRecursively(staging)
                RestoreRecoveryAction.DELETE_STAGING -> deleteRecursively(staging)
                RestoreRecoveryAction.DISCARD_FRESH_INSTALL -> {
                    if (keyMaterialStore.hasVault()) {
                        // Key material was adopted just before a crash/phase write: the vault is
                        // committed and must be kept, only leftover staging is removed.
                        deleteRecursively(staging)
                    } else {
                        // No pre-existing user data can be lost here: a fresh install starts empty.
                        discardFreshInstall()
                    }
                }
                RestoreRecoveryAction.RESTORE_DB_BACKUP -> {
                    rollbackDatabaseFromBackup()
                    deleteRecursively(staging)
                    repository.refresh()
                }
                RestoreRecoveryAction.RESTORE_FILE_BACKUP -> {
                    // At FILES_SWAPPED the database has already been replaced with the new one,
                    // so rolling back files alone would leave new rows paired with old blobs.
                    // Restore both the database and the files when their copies are present.
                    rollbackDatabaseFromBackup()
                    rollbackFilesFromBackup()
                    deleteRecursively(staging)
                    repository.refresh()
                }
            }
        }
    }

    private fun rollbackDatabaseFromBackup() {
        if (!backupDb.exists()) return
        db.closeDatabase()
        DurableFiles.copyFileDurable(backupDb, db.databaseFile())
    }

    private fun rollbackFilesFromBackup() {
        if (!backupFiles.exists()) return
        files.closeActiveReaders()
        deleteRecursively(files.vaultDirectory())
        files.vaultDirectory().mkdirs()
        copyDirectory(backupFiles, files.vaultDirectory())
        DurableFiles.syncTree(files.vaultDirectory())
    }

    private fun prepareStaging() {
        if (staging.exists()) deleteRecursively(staging)
        staging.mkdirs()
        stagedFiles.mkdirs()
        newFiles.mkdirs()
    }

    private fun writeJournal(operation: String, phase: RestorePhase) {
        DurableFiles.writeAtomically(
            journalFile,
            RestoreJournal.at(operation, phase).toJson().toByteArray(Charsets.UTF_8)
        )
    }

    private fun advanceJournal(phase: RestorePhase) {
        val operation = journalFile.takeIf { it.exists() }?.readText()
            ?.let(RestoreJournal::fromJson)?.operation ?: "unknown"
        writeJournal(operation, phase)
    }

    private fun extract(
        source: File,
        header: BackupArchive.Header,
        kind: RestoreKind
    ): Extracted {
        val items = mutableListOf<ItemRow>()
        val collections = mutableListOf<NameRow>()
        val legacy = mutableListOf<NameRow>()
        var profile: ByteArray? = null
        var settings: JSONObject? = null
        val fileIds = mutableSetOf<String>()
        val thumbIds = mutableSetOf<String>()
        val sourceStream = FileInputStream(source)
        sourceStream.channel.position(header.headerBytes.toLong())
        return DataInputStream(BufferedInputStream(sourceStream)).use { data ->
                if (kind != RestoreKind.FRESH_INSTALL) {
                    val current = session.masterKeyOrNull()
                    val same = current?.let { Crypto.isEqual(it, header.masterKey) } ?: false
                    current?.let { Crypto.wipe(it) }
                    if (!same) {
                        error(
                            "This backup belongs to a different vault. " +
                                "Use “Restore a vault” from the welcome screen instead."
                        )
                    }
                }
                val reader = BackupArchive.RecordReader(data, header.backupKey, header.prefix)
                var verified = false
                while (true) {
                    val record = reader.readHeader()
                    // Ids become file names later; reject path separators and traversal before
                    // any staged blob is written.
                    if (record.type != BackupArchive.TYPE_END && !SAFE_ID.matches(record.id)) {
                        error("Invalid record id in backup")
                    }
                    when (record.type) {
                            BackupArchive.TYPE_ITEM -> items += ItemStorage.normalizeForRestore(
                                decodeItem(
                                    record.id,
                                    reader.readBytes(BackupArchive.MAX_METADATA)
                                ),
                                header.masterKey
                            )
                            BackupArchive.TYPE_COLLECTION -> collections += decodeName(
                                record.id,
                                reader.readBytes(BackupArchive.MAX_METADATA)
                            )
                            BackupArchive.TYPE_LEGACY -> legacy += decodeName(
                                record.id,
                                reader.readBytes(BackupArchive.MAX_METADATA)
                            )
                            BackupArchive.TYPE_PROFILE -> {
                                val json = JSONObject(String(reader.readBytes(BackupArchive.MAX_METADATA), Charsets.UTF_8))
                                profile = BackupArchive.decodeBase64(json.optString("payload"))
                            }
                            BackupArchive.TYPE_SETTINGS -> {
                                settings = runCatching {
                                    JSONObject(String(reader.readBytes(BackupArchive.MAX_METADATA), Charsets.UTF_8))
                                }.getOrNull()
                            }
                            BackupArchive.TYPE_FILE -> {
                                val target = File(stagedFiles, "${safeId(record.id)}.bin")
                                FileOutputStream(target).buffered().use { reader.readTo(it) }
                                fileIds += record.id
                            }
                            BackupArchive.TYPE_THUMB -> {
                                val target = File(stagedFiles, "${safeId(record.id)}.thumb")
                                FileOutputStream(target).buffered().use { reader.readTo(it) }
                                thumbIds += record.id
                            }
                            BackupArchive.TYPE_END -> {
                                val expected = reader.readBytes(256, trackDigest = false)
                                val actual = reader.digestHex().toByteArray(Charsets.UTF_8)
                                if (!Crypto.isEqual(expected, actual)) error("Backup checksum failed")
                                verified = true
                            }
                            else -> error("Unknown backup record")
                    }
                    if (verified) break
                }
                return@use Extracted(
                    items = items,
                    collections = collections,
                    legacy = legacy,
                    profile = profile,
                    settings = settings,
                    fileIds = fileIds,
                    thumbIds = thumbIds,
                    masterKey = header.masterKey.copyOf()
                )
        }
    }

    private data class Extracted(
        val items: List<ItemRow>,
        val collections: List<NameRow>,
        val legacy: List<NameRow>,
        val profile: ByteArray?,
        val settings: JSONObject?,
        val fileIds: Set<String>,
        val thumbIds: Set<String>,
        val masterKey: ByteArray
    )

    private suspend fun restoreFresh(
        extracted: Extracted,
        newPassword: CharArray,
        applyDevicePreferences: Boolean
    ): RestoreResult {
        check(!keyMaterialStore.hasVault()) {
            "A vault already exists. Use “Merge into this vault” or “Replace this vault” in Settings."
        }
        check(newPassword.size >= 10) { "Use at least 10 characters for the restored vault password" }

        advanceJournal(RestorePhase.DB_SWAPPED)
        db.clearAll()
        extracted.items.forEach(db::insertItemRow)
        extracted.collections.forEach(db::insertCollectionRow)
        extracted.legacy.forEach(db::insertLegacyRow)
        extracted.profile?.let(db::saveProfile)

        advanceJournal(RestorePhase.FILES_SWAPPED)
        files.wipeAll()
        installStagedFiles(extracted)
        val restoredSettings = SettingsBackup.apply(
            preferences, extracted.settings, applyDevicePreferences
        )

        val recoveryCode = keyMaterialStore.adoptMasterKey(extracted.masterKey, newPassword)
        newPassword.fill('\u0000')
        val adopted = session.adoptRestoredVault(extracted.masterKey, recoveryCode)
        check(adopted is app.locker.vault.core.UnlockResult.Success) { "Could not open the restored vault" }
        repository.refresh()
        advanceJournal(RestorePhase.COMMITTED)
        cleanupAfterCommit()

        // Publish the recovery-code screen only after every byte is committed. If anything
        // above failed, the session stays at SETUP and the restore screen shows the error.
        val entered = session.enterRestoredVaultRecovery()
        check(entered is app.locker.vault.core.UnlockResult.Success) { "Could not open the restored vault" }
        return RestoreResult(
            itemsRestored = extracted.items.size,
            collectionsRestored = extracted.collections.size,
            filesRestored = extracted.fileIds.size + extracted.thumbIds.size,
            newRecoveryCode = recoveryCode,
            settingsRestored = restoredSettings.applied,
            biometricReEnrollNeeded = restoredSettings.biometricReEnrollNeeded,
            devicePreferencesApplied = applyDevicePreferences && restoredSettings.applied
        )
    }

    private suspend fun restoreSameVault(
        extracted: Extracted,
        kind: RestoreKind,
        applyDevicePreferences: Boolean
    ): RestoreResult {
        val sessionKey = session.masterKeyOrNull() ?: error("Unlock the vault first")
        val existingItems: Map<String, ItemRow>
        val existingStorageIds: Map<String, String>
        val existingCollections: Map<String, NameRow>
        val existingLegacy: Map<String, NameRow>
        try {
            existingItems = db.readItems().associateBy { it.id }
            existingStorageIds = existingItems.mapValues { (_, row) ->
                ItemStorage.storageIdOf(row, sessionKey)
            }
            existingCollections = db.readCollections().associateBy { it.id }
            existingLegacy = db.readLegacyContacts().associateBy { it.id }
        } finally {
            Crypto.wipe(sessionKey)
        }

        val replace = kind == RestoreKind.SAME_VAULT_REPLACE
        val archiveUpdatedAt = extracted.items.associate { it.id to it.updatedAt }
        val existingUpdatedAt = existingItems.mapValues { it.value.updatedAt }
        val finalItems = if (replace) {
            extracted.items
        } else {
            val merged = existingItems.toMutableMap()
            extracted.items.forEach { row ->
                val current = merged[row.id]
                if (current == null || row.updatedAt > current.updatedAt) merged[row.id] = row
            }
            merged.values.toList()
        }
        val finalCollections = if (replace) {
            extracted.collections
        } else {
            (existingCollections + extracted.collections.associateBy { it.id }).values.toList()
        }
        val finalLegacy = if (replace) {
            extracted.legacy
        } else {
            (existingLegacy + extracted.legacy.associateBy { it.id }).values.toList()
        }

        context.deleteDatabase(stagingDbName)
        val stagingDb = VaultDb(context, stagingDbName)
        try {
            finalItems.forEach(stagingDb::insertItemRow)
            finalCollections.forEach(stagingDb::insertCollectionRow)
            finalLegacy.forEach(stagingDb::insertLegacyRow)
            val profileToRestore = RestoreFilePlanner.restoredProfile(
                replace = replace,
                current = db.readProfile(),
                archive = extracted.profile
            )
            profileToRestore?.let(stagingDb::saveProfile)
            stagingDb.checkpoint()
        } finally {
            stagingDb.closeDatabase()
        }

        val live = files.vaultDirectory()
        live.mkdirs()
        val plan = RestoreFilePlanner.plan(
            replace = replace,
            existingUpdatedAt = existingUpdatedAt,
            existingStorageIds = existingStorageIds,
            archiveUpdatedAt = archiveUpdatedAt,
            archiveFileIds = extracted.fileIds,
            archiveThumbIds = extracted.thumbIds,
            liveFilenames = live.listFiles()?.map { it.name }?.toSet().orEmpty()
        )
        RestoreFilePlanner.materialize(live, stagedFiles, newFiles, plan)

        // Build both rollback copies BEFORE the journal says a swap has started. A crash while
        // copying them then leaves the live vault untouched and the journal at STAGED, which is
        // safely discarded on the next launch.
        db.checkpoint()
        db.closeDatabase()
        deleteRecursively(backupDb)
        DurableFiles.copyFileDurable(db.databaseFile(), backupDb)
        DurableFiles.syncDirectory(staging)

        val backupFilesTemp = File(staging, "backup_files_tmp")
        deleteRecursively(backupFilesTemp)
        files.vaultDirectory().takeIf { it.exists() }?.let { copyDirectory(it, backupFilesTemp) }
        DurableFiles.syncTree(backupFilesTemp)
        deleteRecursively(backupFiles)
        check(backupFilesTemp.renameTo(backupFiles)) { "Could not stage the rollback files" }
        DurableFiles.syncDirectory(staging)

        advanceJournal(RestorePhase.DB_SWAPPED)
        db.databaseFile().delete()
        stagingDbFile.copyTo(db.databaseFile(), overwrite = true)
        DurableFiles.syncFile(db.databaseFile())

        advanceJournal(RestorePhase.FILES_SWAPPED)
        deleteRecursively(files.vaultDirectory())
        files.vaultDirectory().mkdirs()
        copyDirectory(newFiles, files.vaultDirectory())
        DurableFiles.syncTree(files.vaultDirectory())

        repository.refresh()
        val restoredSettings = SettingsBackup.apply(
            preferences, extracted.settings, applyDevicePreferences
        )
        advanceJournal(RestorePhase.COMMITTED)
        cleanupAfterCommit()
        return RestoreResult(
            itemsRestored = extracted.items.size,
            collectionsRestored = extracted.collections.size,
            filesRestored = extracted.fileIds.size + extracted.thumbIds.size,
            settingsRestored = restoredSettings.applied,
            biometricReEnrollNeeded = restoredSettings.biometricReEnrollNeeded,
            devicePreferencesApplied = applyDevicePreferences && restoredSettings.applied
        )
    }

    /** Removes staged rollback copies first and the journal last, so commit cleanup is retryable. */
    private fun cleanupAfterCommit() {
        staging.listFiles()?.forEach { child ->
            if (child != journalFile) {
                if (child.isDirectory) deleteRecursively(child) else child.delete()
            }
        }
        journalFile.delete()
        deleteRecursively(staging)
    }

    private fun installStagedFiles(extracted: Extracted) {
        stagedFiles.listFiles()?.forEach { file ->
            val target = File(files.vaultDirectory(), file.name)
            copyFile(file, target)
        }
    }

    private fun discardFreshInstall() {
        runCatching {
            if (journalFile.exists()) {
                val operation = journalFile.readText().let(RestoreJournal::fromJson)?.operation
                if (operation != null && operation != "fresh_install") return@runCatching
            }
            db.clearAll()
            files.wipeAll()
            keyMaterialStore.wipe()
            session.resetToSetup()
            deleteRecursively(staging)
            repository.clearInMemory()
        }
    }

    private fun safeId(id: String): String = id.replace(Regex("[^A-Za-z0-9_-]"), "_")

    private fun decodeItem(id: String, bytes: ByteArray): ItemRow {
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        return ItemRow(
            id = id,
            type = json.getString("type"),
            createdAt = json.getLong("createdAt"),
            updatedAt = json.getLong("updatedAt"),
            deletedAt = if (json.isNull("deletedAt")) null else json.getLong("deletedAt"),
            payload = BackupArchive.decodeBase64(json.getString("payload"))
                ?: error("Corrupt item payload")
        )
    }

    private fun decodeName(id: String, bytes: ByteArray): NameRow {
        val json = JSONObject(String(bytes, Charsets.UTF_8))
        return NameRow(
            id = id,
            createdAt = json.getLong("createdAt"),
            updatedAt = json.optLong("updatedAt", json.getLong("createdAt")),
            payload = BackupArchive.decodeBase64(json.getString("payload"))
                ?: error("Corrupt record payload")
        )
    }

    private fun querySize(uri: Uri): Long = try {
        resolver.query(
            uri, arrayOf(android.provider.OpenableColumns.SIZE), null, null, null
        )?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.SIZE)
            if (index >= 0 && cursor.moveToFirst() && !cursor.isNull(index)) cursor.getLong(index) else -1L
        } ?: -1L
    } catch (_: Exception) {
        -1L
    }

    private fun copy(source: Uri, target: File, maxBytes: Long = Long.MAX_VALUE) {
        resolver.openInputStream(source)?.buffered()?.use { input: InputStream ->
            val output = java.io.FileOutputStream(target)
            val buffer = ByteArray(128 * 1024)
            var total = 0L
            try {
                while (true) {
                    val count = input.read(buffer)
                    if (count <= 0) break
                    total += count
                    if (total > maxBytes) error("The selected backup is too large to restore")
                    output.write(buffer, 0, count)
                }
            } finally {
                output.close()
            }
        } ?: error("Could not read the selected backup")
    }

    private fun copyFile(source: File, target: File) = FileInputStream(source).use { copyFile(it, target) }

    private fun copyFile(input: InputStream, target: File) {
        target.parentFile?.mkdirs()
        FileOutputStream(target).use { output ->
            val buffer = ByteArray(128 * 1024)
            while (true) {
                val count = input.read(buffer)
                if (count <= 0) break
                output.write(buffer, 0, count)
            }
        }
    }

    private fun copyDirectory(source: File, target: File) {
        if (!source.exists()) return
        target.mkdirs()
        source.listFiles()?.forEach { file ->
            if (file.isDirectory) copyDirectory(file, File(target, file.name))
            else copyFile(file, File(target, file.name))
        }
    }

    private fun deleteRecursively(directory: File) {
        if (directory.exists()) directory.deleteRecursively()
    }

    companion object {
        /** Hard cap on a staged archive copy so a hostile provider cannot fill the device. */
        private const val MAX_SOURCE_BYTES = 16L * 1024 * 1024 * 1024

        private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,512}")
    }
}
