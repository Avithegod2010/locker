package app.locker.vault.data

import android.content.Context
import android.database.sqlite.SQLiteDatabase
import android.net.Uri
import android.system.Os
import android.system.OsConstants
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
import app.locker.vault.core.UnlockResult
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.DataInputStream
import java.io.File
import java.io.FileInputStream
import java.io.FileOutputStream
import java.io.InputStream
import java.io.RandomAccessFile
import java.util.UUID

enum class RestoreKind {
    /** Same vault, add missing items and keep newer copies. Never deletes anything. */
    SAME_VAULT_MERGE,
    /** Same vault, replace the whole contents with the archive. Destructive and confirmed. */
    SAME_VAULT_REPLACE,
    /** Fresh install: adopt the archive's master key and wrap it under a new password. */
    FRESH_INSTALL
}

enum class VaultRecoveryState { CHECKING, READY, REQUIRED }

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
    val devicePreferencesApplied: Boolean = false,
    val cleanupPending: Boolean = false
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
    private val spaceId: String,
    private val db: VaultDb,
    private val files: EncryptedFileStore,
    private val repository: VaultRepository,
    private val session: SessionManager,
    private val keyMaterialStore: KeyMaterialStore,
    private val preferences: AppPreferences,
    private val operationMutex: Mutex
) {
    private val _recoveryState = MutableStateFlow(VaultRecoveryState.CHECKING)
    val recoveryState = _recoveryState.asStateFlow()
    private val _cleanupPending = MutableStateFlow(false)
    val cleanupPending = _cleanupPending.asStateFlow()

    private val appContext = context.applicationContext
    private val resolver = appContext.contentResolver
    val supportsRestore: Boolean get() = spaceId == "main"
    private val legacyStaging = File(appContext.filesDir, "restore_staging")
    private val staging = File(appContext.filesDir, "restore_staging_v2_${spaceId}")
    private val journalFile = File(staging, "journal.json")
    private val sourceCopy = File(staging, "source.locker")
    private val stagedFiles = File(staging, "files")
    private val newFiles = File(staging, "new_files")
    private val backupFiles = File(staging, "backup_files")
    private val backupDb = File(staging, "backup_vault.db")
    private val stagingDbName = "restore_staging_v2_${spaceId}.db"
    private val stagingDbFile = File(db.databaseFile().parentFile, stagingDbName)

    suspend fun restore(request: RestoreRequest): Result<RestoreResult> =
        operationMutex.withLock {
            if (!supportsRestore) {
                return@withLock Result.failure(IllegalStateException("Restore is unavailable in this vault"))
            }
            // The restore is a user-confirmed commit. It must not be cancelled by the screen
            // that launched it leaving composition (which previously rolled the whole fresh
            // restore back and returned the user to the welcome screen).
            withContext(NonCancellable + Dispatchers.IO) {
                repository.withRestoreAccess {
                    // Capture this before recovery: if recovery itself fails unexpectedly, an
                    // existing vault must still never be treated as an empty fresh install.
                    val hadVaultAtStart = keyMaterialStore.hasVault()
                    var prepared = false
                    try {
                        recoverLocked().getOrThrow()
                        check(!_cleanupPending.value) {
                            "A previous restore finished, but its temporary files still need cleanup. " +
                                "Free storage if needed and reopen Locker before starting another restore."
                        }
                        if (request.kind == RestoreKind.FRESH_INSTALL) {
                            check(!keyMaterialStore.hasVault()) {
                                "A vault already exists. Use \"Merge into this vault\" or " +
                                    "\"Replace this vault\" in Settings."
                            }
                        }
                        prepareStaging()
                        prepared = true
                        // Copy once, then verify and extract from that same local file. A content
                        // provider that returned different bytes on a second open cannot swap a
                        // verified archive for a hostile one (TOCTOU).
                        val declaredSize = querySize(request.uri)
                        ArchiveSizePolicy.requireSize(declaredSize)
                        if (declaredSize > 0 &&
                            !BackupArchive.hasRoomFor(staging, declaredSize + 64L * 1024 * 1024)
                        ) {
                            error("Not enough free storage to hold this backup safely")
                        }
                        copy(request.uri, sourceCopy)
                        val report = java.io.FileInputStream(sourceCopy).use { stream ->
                            val value = BackupArchive.verify(stream, request.backupPassword)
                            if (!value.isHealthy) {
                                val issue = value.issues.firstOrNull()
                                error(
                                    "Backup verification failed: " +
                                        (issue?.userMessage() ?: "the archive is damaged")
                                )
                            }
                            value
                        }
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

                        val extracted = extract(sourceCopy, request.backupPassword, request.kind)
                        val restored = try {
                            when (request.kind) {
                                RestoreKind.FRESH_INSTALL -> restoreFresh(
                                    extracted,
                                    request.newVaultPassword
                                        ?: error("Choose a password for the restored vault"),
                                    request.applyDevicePreferences
                                )
                                else -> restoreSameVault(extracted, request.kind, request.applyDevicePreferences)
                            }
                        } finally {
                            Crypto.wipe(extracted.masterKey)
                        }
                        Result.success(restored)
                    } catch (t: Throwable) {
                        // The caller sees a clear error; sensitive state is cleaned up below only
                        // when no original vault was at risk. A cancelled coroutine is not a restore
                        // failure and must never delete a freshly adopted vault.
                        if (prepared && request.kind == RestoreKind.FRESH_INSTALL &&
                            !hadVaultAtStart && RestoreFailurePolicy.shouldDiscardFreshInstall(t)
                        ) {
                            // Consult the journal even if SharedPreferences now reports a key:
                            // a failed commit can still make that in-memory answer true. Neither
                            // the staged source nor installed data is safe to delete in this case.
                            val recoveryFailure = recoverLocked().exceptionOrNull()
                            if (recoveryFailure != null) {
                                return@withRestoreAccess Result.failure(
                                    restoreFailureWithRecoveryError(t, recoveryFailure)
                                )
                            }
                        }
                        if (t is CancellationException) throw t
                        // Complete a same-vault rollback before the UI can use the vault again.
                        if (prepared && request.kind != RestoreKind.FRESH_INSTALL) {
                            val recoveryFailure = recoverLocked().exceptionOrNull()
                            if (recoveryFailure != null) {
                                return@withRestoreAccess Result.failure(
                                    restoreFailureWithRecoveryError(t, recoveryFailure)
                                )
                            }
                        }
                        Result.failure(t)
                    }
                }
            }
        }

    /**
     * Called once at app startup for the main space. Finishes or reverses an interrupted
     * restore before the UI reads any vault data.
     */
    suspend fun recoverIfNeeded(markReady: Boolean = true): Result<Unit> = withContext(Dispatchers.IO) {
        repository.withRestoreAccess { recoverLocked(markReady) }
    }

    internal fun markRecoveryReady() {
        _recoveryState.value = VaultRecoveryState.READY
    }

    private fun recoverLocked(markReady: Boolean = true): Result<Unit> {
        return try {
            check(supportsRestore) { "Restore is unavailable in this vault" }
            RestoreFileOps.requireSafeLegacyStage(legacyStaging)
            val rollbackCopiesExist = staging.listFiles()?.any {
                it.name.startsWith("backup_") || it.name.startsWith("displaced_") ||
                    it.name == "old_files"
            } ?: false
            val journal = RestoreFileOps.readJournal(journalFile, rollbackCopiesExist)
            when (RestoreRecovery.actionFor(journal)) {
                RestoreRecoveryAction.CLEAN_STAGING,
                RestoreRecoveryAction.DELETE_STAGING -> {
                    if (journal?.phase == RestorePhase.COMMITTED) {
                        cleanupCommittedStaging()
                    } else {
                        clearStaging()
                        _cleanupPending.value = false
                    }
                }
                RestoreRecoveryAction.DISCARD_FRESH_INSTALL -> {
                    // Only DB_SWAPPED reaches this action for fresh restore. The attempt
                    // cannot have reached key storage, but still refuse any existing key.
                    discardFreshInstall()
                    _cleanupPending.value = false
                }
                RestoreRecoveryAction.VERIFY_FRESH_KEY -> {
                    checkNotNull(journal)
                    val attempt = checkNotNull(journal.freshKeyAttempt) {
                        "This interrupted fresh restore has no durable key receipt"
                    }
                    check(keyMaterialStore.hasConfirmedFreshRestoreKey(attempt)) {
                        "Could not confirm the restored vault key was saved"
                    }
                    validateDb(db.databaseFile())
                    check(files.vaultDirectory().isDirectory) { "Missing restored media directory" }
                    finishFreshCommit(journal.phase, attempt)
                }
                RestoreRecoveryAction.RESTORE_DB_BACKUP,
                RestoreRecoveryAction.RESTORE_FILE_BACKUP -> {
                    checkNotNull(journal)
                    restoreRollbackCopies(journal.phase == RestorePhase.FILES_SWAPPED)
                    repository.refreshAfterRestoreLocked()
                    // Keep the rollback copies until the database and files are in place.
                    writeJournal(journal.operation, RestorePhase.COMMITTED)
                    cleanupCommittedStaging()
                }
            }
            if (markReady) markRecoveryReady()
            Result.success(Unit)
        } catch (e: CancellationException) {
            throw e
        } catch (e: Exception) {
            _recoveryState.value = VaultRecoveryState.REQUIRED
            Result.failure(if (e is RestoreRecoveryRequired) e else RestoreRecoveryRequired(e))
        }
    }

    private fun restoreRollbackCopies(restoreFiles: Boolean) {
        validateDb(backupDb)
        val candidateDb = File.createTempFile("restore-rollback-", ".db", db.databaseFile().parentFile)
        var candidateFiles: File? = null
        try {
            copyFile(backupDb, candidateDb)
            validateDb(candidateDb)
            // Stage both valid copies before touching the live database or files.
            if (restoreFiles) {
                check(backupFiles.isDirectory) { "Missing rollback files" }
                val preparedFiles = File(staging, "rollback_candidate_${UUID.randomUUID()}")
                candidateFiles = preparedFiles
                copyDirectory(backupFiles, preparedFiles)
            }

            files.closeActiveReaders()
            db.close()
            replaceLiveDatabase(candidateDb)
            candidateFiles?.let {
                RestoreFileOps.replaceDirectory(it, files.vaultDirectory(), displaced("vault_files"))
            }
            validateDb(db.databaseFile())
        } finally {
            // Only these disposable copies can be removed on failure. The original rollback
            // inputs and anything displaced remain until the journal commits.
            candidateDb.delete()
            candidateFiles?.deleteRecursively()
        }
    }

    private fun replaceLiveDatabase(candidate: File) {
        val live = db.databaseFile()
        // A WAL from the displaced database must never be replayed on the new file. Preserve
        // sidecars, rather than deleting them, until the transaction commits or rolls back.
        for (suffix in listOf("-wal", "-shm", "-journal")) {
            val sidecar = File(live.path + suffix)
            if (sidecar.exists()) RestoreFileOps.atomicReplace(sidecar, displaced("db$suffix"))
        }
        RestoreFileOps.atomicReplace(candidate, live)
    }

    private fun validateDb(file: File) {
        check(file.isFile && file.length() > 0) { "Missing restore database" }
        SQLiteDatabase.openDatabase(file.path, null, SQLiteDatabase.OPEN_READONLY).use { checked ->
            checked.rawQuery("PRAGMA quick_check", null).use { cursor ->
                check(cursor.moveToFirst() && cursor.getString(0) == "ok" && !cursor.moveToNext()) {
                    "Restore database did not pass its integrity check"
                }
            }
        }
    }

    private fun displaced(label: String): File =
        File(staging, "displaced_${label}_${UUID.randomUUID()}")

    private fun clearStaging() = RestoreFileOps.clearStaging(staging, journalFile)

    private fun cleanupCommittedStaging(beforeCleanup: () -> Unit = {}): Boolean {
        val pending = RestoreFileOps.committedCleanupPending {
            beforeCleanup()
            clearStaging()
        }
        _cleanupPending.value = pending
        return pending
    }

    private fun finishFreshCommit(phase: RestorePhase, attempt: String): Boolean =
        cleanupCommittedStaging {
            if (phase != RestorePhase.COMMITTED) {
                writeJournal("fresh_install", RestorePhase.COMMITTED, attempt)
            }
            // If promotion or its directory sync fails, retain the stage and retry later.
            // Retrying COMMITTED also syncs it before removing any staged files.
            syncDirectory(staging)
        }

    private fun syncDirectory(directory: File) {
        val fd = Os.open(directory.path, OsConstants.O_RDONLY, 0)
        try {
            check(OsConstants.S_ISDIR(Os.fstat(fd).st_mode)) { "Cannot sync restore directory" }
            Os.fsync(fd)
        } finally {
            Os.close(fd)
        }
    }

    private fun prepareStaging() {
        // The directory itself can stay empty; deleting the journal is the last cleanup step.
        check(staging.isDirectory || staging.mkdirs()) { "Cannot prepare restore staging" }
        check(staging.list()?.isEmpty() == true) { "Cannot prepare nonempty restore staging" }
        check(stagedFiles.mkdirs() && newFiles.mkdirs()) { "Cannot prepare restore staging" }
    }

    private fun writeJournal(operation: String, phase: RestorePhase, freshKeyAttempt: String? = null) {
        RestoreFileOps.writeJournal(journalFile, RestoreJournal.at(operation, phase, freshKeyAttempt = freshKeyAttempt))
    }

    private fun advanceJournal(phase: RestorePhase) {
        val operation = checkNotNull(RestoreFileOps.readJournal(journalFile, rollbackCopiesExist = true)).operation
        writeJournal(operation, phase)
    }

    private fun extract(source: File, password: CharArray, kind: RestoreKind): Extracted {
        val items = mutableListOf<ItemRow>()
        val collections = mutableListOf<NameRow>()
        val legacy = mutableListOf<NameRow>()
        var profile: ByteArray? = null
        var settings: JSONObject? = null
        return DataInputStream(BufferedInputStream(FileInputStream(source))).use { data ->
            val header = BackupArchive.readHeader(data, password)
            try {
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
                                profile = BackupArchive.decodeBase64(json.getString("payload"))
                                    ?: error("Corrupt profile record")
                            }
                            BackupArchive.TYPE_SETTINGS -> {
                                settings = runCatching {
                                    JSONObject(String(reader.readBytes(BackupArchive.MAX_METADATA), Charsets.UTF_8))
                                }.getOrNull()
                            }
                            BackupArchive.TYPE_FILE -> {
                                val target = File(stagedFiles, "${safeId(record.id)}.bin")
                                FileOutputStream(target).buffered().use { reader.readTo(it) }
                            }
                            BackupArchive.TYPE_THUMB -> {
                                val target = File(stagedFiles, "${safeId(record.id)}.thumb")
                                FileOutputStream(target).buffered().use { reader.readTo(it) }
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
                    masterKey = header.masterKey.copyOf()
                )
            } finally {
                header.wipe()
            }
        }
    }

    private data class Extracted(
        val items: List<ItemRow>,
        val collections: List<NameRow>,
        val legacy: List<NameRow>,
        val profile: ByteArray?,
        val settings: JSONObject?,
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

        val filesRestored = stageSelectedBlobs(
            selectRestoreItems(emptyList(), extracted.items, merge = false), extracted.masterKey
        )
        advanceJournal(RestorePhase.DB_SWAPPED)
        db.clearAll()
        extracted.items.forEach(db::insertItemRow)
        extracted.collections.forEach(db::insertCollectionRow)
        extracted.legacy.forEach(db::insertLegacyRow)
        extracted.profile?.let(db::saveProfile)

        advanceJournal(RestorePhase.FILES_SWAPPED)
        files.wipeAll()
        copyDirectory(newFiles, files.vaultDirectory())
        val restoredSettings = SettingsBackup.apply(
            preferences, extracted.settings, applyDevicePreferences
        )

        // Validate and sync the installed storage before the master key can be saved.
        db.checkpointForRestore()
        db.close()
        val liveDb = db.databaseFile()
        validateDb(liveDb)
        RandomAccessFile(liveDb, "rw").use { it.fd.sync() }
        syncDirectory(checkNotNull(liveDb.parentFile))
        val liveFiles = files.vaultDirectory()
        // copyDirectory() syncs each file. The restored encrypted files are flat here.
        syncDirectory(liveFiles)
        syncDirectory(checkNotNull(liveFiles.parentFile))

        val attempt = UUID.randomUUID().toString()
        writeJournal("fresh_install", RestorePhase.FRESH_KEY_PENDING, attempt)
        syncDirectory(staging)
        syncDirectory(checkNotNull(staging.parentFile))
        val recoveryCode = try {
            keyMaterialStore.adoptMasterKey(extracted.masterKey, newPassword, attempt)
        } finally {
            newPassword.fill('\u0000')
        }

        // A successful synchronous receipt is the commit boundary. Session takes its
        // own copy; neither a later journal failure nor a projection reload may roll
        // back the data or prevent the recovery-code screen from opening.
        val adopted = session.adoptRestoredVault(extracted.masterKey.copyOf(), recoveryCode)
        check(adopted is UnlockResult.Success) { "Could not open the restored vault" }
        val entered = session.enterRestoredVaultRecovery()
        check(entered is UnlockResult.Success) { "Could not open the restored vault" }
        val pendingCleanup = finishFreshCommit(RestorePhase.FRESH_KEY_PENDING, attempt)
        return RestoreResult(
            itemsRestored = extracted.items.size,
            collectionsRestored = extracted.collections.size,
            filesRestored = filesRestored,
            newRecoveryCode = recoveryCode,
            settingsRestored = restoredSettings.applied,
            biometricReEnrollNeeded = restoredSettings.biometricReEnrollNeeded,
            devicePreferencesApplied = applyDevicePreferences && restoredSettings.applied,
            cleanupPending = pendingCleanup
        )
    }

    private suspend fun restoreSameVault(
        extracted: Extracted,
        kind: RestoreKind,
        applyDevicePreferences: Boolean
    ): RestoreResult {
        val currentKey = session.masterKeyOrNull() ?: error("Unlock the vault first")
        Crypto.wipe(currentKey)
        val merge = kind == RestoreKind.SAME_VAULT_MERGE
        val existingCollections = db.readCollections().associateBy { it.id }
        val existingLegacy = db.readLegacyContacts().associateBy { it.id }
        val selected = selectRestoreItems(
            if (merge) db.readItems() else emptyList(), extracted.items, merge
        )
        val filesRestored = stageSelectedBlobs(selected, extracted.masterKey)
        // Live winning rows are copied to canonical item-id filenames below, so clear any
        // replacement blob pointer before writing those rows to the restored database.
        val normalizedSelected = selected.map { choice ->
            if (choice.source == RestoreItemSource.LIVE) {
                choice.copy(row = ItemStorage.normalizeForRestore(choice.row, extracted.masterKey))
            } else choice
        }
        val profile = selectRestoreProfile(extracted.profile, if (merge) db.readProfile() else null, merge)
        val finalCollections = if (kind == RestoreKind.SAME_VAULT_REPLACE) {
            extracted.collections
        } else {
            (existingCollections + extracted.collections.associateBy { it.id }).values.toList()
        }
        val finalLegacy = if (kind == RestoreKind.SAME_VAULT_REPLACE) {
            extracted.legacy
        } else {
            (existingLegacy + extracted.legacy.associateBy { it.id }).values.toList()
        }

        context.deleteDatabase(stagingDbName)
        val stagingDb = VaultDb(context, stagingDbName)
        try {
            normalizedSelected.forEach { stagingDb.insertItemRow(it.row) }
            finalCollections.forEach(stagingDb::insertCollectionRow)
            finalLegacy.forEach(stagingDb::insertLegacyRow)
            profile?.let(stagingDb::saveProfile)
            stagingDb.checkpointForRestore()
        } finally {
            stagingDb.close()
        }

        validateDb(stagingDbFile)

        // Complete and validate rollback copies before recording that any swap started.
        db.checkpointForRestore()
        db.close()
        val backupDbTemp = File(staging, "backup_vault.db.tmp")
        copyFile(db.databaseFile(), backupDbTemp)
        validateDb(backupDbTemp)
        RestoreFileOps.atomicReplace(backupDbTemp, backupDb)

        val backupFilesTemp = File(staging, "backup_files_tmp")
        val liveFiles = files.vaultDirectory()
        if (liveFiles.exists()) copyDirectory(liveFiles, backupFilesTemp)
        else check(backupFilesTemp.mkdirs()) { "Cannot prepare empty rollback directory" }
        RestoreFileOps.atomicReplace(backupFilesTemp, backupFiles)

        files.closeActiveReaders()
        advanceJournal(RestorePhase.DB_SWAPPED)
        replaceLiveDatabase(stagingDbFile)

        advanceJournal(RestorePhase.FILES_SWAPPED)
        RestoreFileOps.replaceDirectory(newFiles, liveFiles, displaced("vault_files"))
        validateDb(db.databaseFile())

        repository.refreshAfterRestoreLocked()
        val restoredSettings = SettingsBackup.apply(
            preferences, extracted.settings, applyDevicePreferences
        )
        advanceJournal(RestorePhase.COMMITTED)
        val pendingCleanup = cleanupCommittedStaging()
        return RestoreResult(
            itemsRestored = extracted.items.size,
            collectionsRestored = extracted.collections.size,
            filesRestored = filesRestored,
            settingsRestored = restoredSettings.applied,
            biometricReEnrollNeeded = restoredSettings.biometricReEnrollNeeded,
            devicePreferencesApplied = applyDevicePreferences && restoredSettings.applied,
            cleanupPending = pendingCleanup
        )
    }

    private fun stageSelectedBlobs(selected: List<RestoreItemChoice>, masterKey: ByteArray): Int =
        selected.sumOf { (row, source) ->
            val item = repository.decodeRestoreItem(row, masterKey)
                ?: error("Could not authenticate an item selected for restore")
            stageRestoreBlobs(source, !item.wrappedFileKey.isNullOrBlank(), item.hasThumbnail) { thumbnail ->
                val suffix = if (thumbnail) "thumb" else "bin"
                val name = "${safeId(row.id)}.$suffix"
                val sourceFile = when {
                    source == RestoreItemSource.ARCHIVE -> File(stagedFiles, name)
                    thumbnail -> files.rawThumbnail(row.id, item.blobId)
                    else -> files.rawFile(row.id, item.blobId)
                }
                stageValidatedBlob(sourceFile, File(newFiles, name), masterKey, item, thumbnail)
            }
        }

    private fun stageValidatedBlob(source: File, target: File, masterKey: ByteArray, item: VaultItem, thumbnail: Boolean) {
        require(source.isFile) { "An item selected for restore is missing required media" }
        copyFile(source, target)
        check(files.validateRestoreBlob(target, masterKey, item, thumbnail)) {
            "Media for an item selected for restore did not pass verification"
        }
    }

    private fun discardFreshInstall() {
        check(!keyMaterialStore.hasVault()) { "Cannot discard an existing vault" }
        val journal = checkNotNull(RestoreFileOps.readJournal(journalFile, rollbackCopiesExist = false))
        check(journal.operation == "fresh_install" && journal.phase == RestorePhase.DB_SWAPPED) {
            "Cannot discard a restore that may have reached key storage"
        }
        db.clearAll()
        files.wipeAll()
        keyMaterialStore.wipe()
        session.resetToSetup()
        clearStaging()
        repository.clearInMemory()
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

    private fun copy(source: Uri, target: File) {
        resolver.openInputStream(source)?.use { input ->
            copyFile(ArchiveSizePolicy.input(input), target)
        } ?: error("Could not read the selected backup")
    }

    private fun copyFile(source: File, target: File) {
        check(source.isFile) { "Missing restore input file" }
        val expectedSize = source.length()
        FileInputStream(source).use { copyFile(it, target) }
        check(target.length() == expectedSize) { "Incomplete restore file copy" }
    }

    private fun copyFile(input: InputStream, target: File) {
        FileOutputStream(target).use { output ->
            input.copyTo(output, bufferSize = 128 * 1024)
            output.fd.sync()
        }
    }

    private fun copyDirectory(source: File, target: File) {
        check(source.isDirectory && (target.isDirectory || target.mkdirs())) {
            "Cannot stage restore files"
        }
        requireNotNull(source.listFiles()) { "Cannot inspect restore files" }.forEach { file ->
            check(!java.nio.file.Files.isSymbolicLink(file.toPath())) { "Unexpected link in restore files" }
            if (file.isDirectory) copyDirectory(file, File(target, file.name))
            else copyFile(file, File(target, file.name))
        }
    }

    companion object {
        private val SAFE_ID = Regex("[A-Za-z0-9_-]{1,512}")
    }
}
