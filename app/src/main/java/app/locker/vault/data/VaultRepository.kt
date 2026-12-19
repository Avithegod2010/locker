package app.locker.vault.data

import android.content.Context
import android.net.Uri
import app.locker.vault.core.AppPreferences
import app.locker.vault.core.Crypto
import app.locker.vault.core.MetadataField
import app.locker.vault.core.SessionManager
import app.locker.vault.core.SessionState
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.util.UUID

/** Raised when the exact same bytes are already in this vault and duplicate skipping is on. */
class DuplicateMediaException : Exception("This item is already in your vault")

/**
 * Encrypts/decrypts domain objects and keeps a small in-memory projection for the UI.
 * Every read/write happens off the main thread.
 */
class VaultRepository(
    context: Context,
    private val db: VaultDb,
    private val files: EncryptedFileStore,
    private val session: SessionManager,
    private val preferences: AppPreferences
) {
    private val appContext = context.applicationContext
    private val writeMutex = Mutex()
    private val writeFence = VaultRepositoryWriteFence()

    private val _items = MutableStateFlow<List<VaultItem>>(emptyList())
    val items: StateFlow<List<VaultItem>> = _items.asStateFlow()

    private val _collections = MutableStateFlow<List<VaultCollection>>(emptyList())
    val collections: StateFlow<List<VaultCollection>> = _collections.asStateFlow()

    private val _legacyContacts = MutableStateFlow<List<LegacyContact>>(emptyList())
    val legacyContacts: StateFlow<List<LegacyContact>> = _legacyContacts.asStateFlow()

    private val _profile = MutableStateFlow(VaultProfile())
    val profile: StateFlow<VaultProfile> = _profile.asStateFlow()

    suspend fun refresh() = withContext(Dispatchers.IO) {
        val key = session.masterKeyOrNull() ?: return@withContext
        try {
            writeMutex.withLock {
                reload(key)
            }
        } finally {
            Crypto.wipe(key)
        }
    }

    /** Read only the autofill projection; never publish decrypted records to the UI cache. */
    internal suspend fun autofillSnapshot(
        canRead: () -> Boolean
    ): Pair<List<VaultItem>, List<VaultCollection>>? = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            if (!canRead()) return@withLock null
            val key = session.masterKeyOrNull() ?: return@withLock null
            try {
                val items = db.readItems()
                    .filter { it.type == VaultType.SECRET.name && it.deletedAt == null }
                    .map { decodeItem(it, key) ?: return@withLock null }
                // Omitting an unreadable collection could bypass its lock.
                val collections = db.readCollections().map { decodeCollection(it, key) ?: return@withLock null }
                if (canRead()) items to collections else null
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun seedDefaults() {
        val key = session.masterKeyOrNull() ?: return
        try {
            writeMutex.withLock {
                if (db.readCollections().isEmpty()) {
                    addCollectionLocked(key, "Documents", 0xFF57D9A3, "folder")
                    reload(key)
                }
            }
        } finally {
            Crypto.wipe(key)
        }
    }

    suspend fun createTextItem(
        type: VaultType,
        title: String,
        body: String = "",
        username: String = "",
        password: String = "",
        location: String = "",
        website: String = "",
        otpSecret: String = "",
        tags: List<String> = emptyList(),
        fields: List<CustomField> = emptyList(),
        collectionIds: List<String> = emptyList(),
        favorite: Boolean = false,
        parentId: String = "",
        expiresAt: Long = 0L,
        requireBiometric: Boolean = false,
        createdAt: Long = System.currentTimeMillis(),
        updatedAt: Long = createdAt,
        canCommit: () -> Boolean = { true }
    ): Result<VaultItem> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                val item = VaultItem(
                    id = UUID.randomUUID().toString(),
                    type = type,
                    title = title.trim().ifBlank { defaultTitle(type) },
                    body = body,
                    username = username,
                    password = password,
                    location = location,
                    website = website,
                    otpSecret = otpSecret.trim(),
                    tags = cleanTags(tags),
                    fields = cleanFields(fields),
                    favorite = favorite,
                    collectionIds = collectionIds.distinct(),
                    parentId = parentId,
                    createdAt = createdAt,
                    updatedAt = updatedAt,
                    expiresAt = expiresAt.coerceAtLeast(0L),
                    requireBiometric = requireBiometric
                )
                writeMutex.withLock {
                    upsertItemLocked(key, item, canCommit)
                    reload(key)
                }
                item
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    /**
     * Replaces an item's encrypted body (video trimming, metadata stripping). The new
     * ciphertext is staged under a fresh blob id, the database pointer is committed, and only
     * then is the old blob removed. A failure before the commit leaves the original blob and
     * its database row fully intact.
     */
    suspend fun replaceMediaFile(itemId: String, uri: Uri): Result<VaultItem> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    val row = db.readItems().firstOrNull { it.id == itemId }
                        ?: error("Item no longer exists")
                    val current = decodeItem(row, key) ?: error("Could not read the item")
                    val oldStorageId = ItemStorage.storageId(current.id, current.blobId)
                    val newBlobId = UUID.randomUUID().toString()
                    var updated: VaultItem? = null
                    val committed = BlobReplacement.commit(
                        stage = {
                            val info = files.describe(uri)
                            val imported = files.importFile(
                                uri = uri,
                                itemId = itemId,
                                mimeType = info.mimeType,
                                masterKey = key,
                                generateThumbnail = info.mimeType.startsWith("image/") ||
                                    info.mimeType.startsWith("video/"),
                                blobId = newBlobId
                            )
                            updated = current.copy(
                                type = if (info.mimeType.startsWith("video/")) {
                                    VaultType.VIDEO
                                } else {
                                    current.type
                                },
                                fileName = info.displayName,
                                mimeType = info.mimeType,
                                sizeBytes = imported.sizeBytes,
                                takenAt = imported.takenAt,
                                width = imported.width,
                                height = imported.height,
                                durationMs = imported.durationMs,
                                mediaDetails = imported.details,
                                wrappedFileKey = imported.wrappedFileKey,
                                blobId = newBlobId,
                                hasThumbnail = imported.hasThumbnail,
                                contentHash = imported.contentHash,
                                updatedAt = System.currentTimeMillis()
                            )
                        },
                        commit = {
                            val value = updated ?: error("The replacement file was not prepared")
                            upsertItemLocked(key, value)
                            value
                        },
                        cleanupStaged = { files.deleteBlobFiles(newBlobId) },
                        deleteOld = { files.deleteItemFiles(itemId, oldStorageId) }
                    )
                    // The pointer is committed before this refresh. If reload throws, the new
                    // blob must stay: it is now the live body.
                    reload(key)
                    committed
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    /** Upgrades old FILE items whose MIME type is video to the first-class VIDEO type. */
    suspend fun migrateLegacyVideoTypes(): Int {
        val legacy = _items.value.filter {
            it.type == VaultType.FILE && it.mimeType.startsWith("video/")
        }
        var migrated = 0
        legacy.forEach { item ->
            if (updateItem(item.copy(type = VaultType.VIDEO)).isSuccess) migrated++
        }
        return migrated
    }

    suspend fun updateItem(item: VaultItem, original: VaultItem? = null): Result<VaultItem> = runCatching {
        withCurrentWrite { key, canCommit ->
            val previous = currentItemLocked(item.id, key)
            // Editors can supply the exact row they opened. This also detects
            // restores whose row happens to carry the same timestamps.
            check(original == null || previous == original) { "Item changed. Reopen it before saving." }
            val now = System.currentTimeMillis()
            val edited = VaultRepositoryEdits.applyDraft(previous, item, now).copy(
                title = item.title.trim().ifBlank { defaultTitle(item.type) },
                tags = cleanTags(item.tags),
                fields = cleanFields(item.fields),
                collectionIds = item.collectionIds.distinct(),
                expiresAt = item.expiresAt.coerceAtLeast(0L)
            )
            val updated = withEditHistory(previous, edited, now)
            guardedTransaction(canCommit) { upsertItemLocked(key, updated, canCommit) }
            if (canCommit()) reload(key)
            updated
        }
    }

    /** A framework Save must belong to the generation in which its fill was offered. */
    internal fun autofillRestoreGeneration(): Long? = writeFence.stableEpoch()

    internal fun isAutofillRestoreGenerationCurrent(generation: Long): Boolean =
        writeFence.isCurrent(generation)

    /**
     * Match against fresh, private rows while repository writes (including
     * restore) are excluded. A null result deliberately leaves ambiguous
     * and protected matches alone; it does not fall through to creation.
     */
    internal suspend fun saveAutofillLogin(
        title: String,
        username: String,
        password: String,
        website: String,
        restoreGeneration: Long,
        canCommit: () -> Boolean,
        matches: (VaultItem) -> Boolean,
        isProtected: (VaultItem, List<VaultCollection>) -> Boolean
    ): Result<VaultItem?> = runCatching {
        withCurrentWrite(restoreGeneration) { key, currentLease ->
            val allowed = { currentLease() && canCommit() }
            check(allowed()) { "Autofill save is no longer allowed" }
            val logins = db.readItems().asSequence()
                .filter { it.type == VaultType.SECRET.name && it.deletedAt == null }
                // An unreadable login could be a match. Do not silently
                // interpret a failed read as permission to insert a duplicate.
                .map { decodeItem(it, key) ?: error("Could not read saved logins") }
                .toList()
            val collections = db.readCollections().map {
                decodeCollection(it, key) ?: error("Could not read collection protection")
            }
            val now = System.currentTimeMillis()
            val match = VaultRepositoryEdits.autofillTarget(logins, username, matches) {
                isProtected(it, collections)
            }
            val commitAllowed = {
                allowed() && (match !is AutofillSaveTarget.Update || !isProtected(match.item, collections))
            }
            val item = when (match) {
                AutofillSaveTarget.Skip -> return@withCurrentWrite null
                AutofillSaveTarget.Create -> VaultItem(
                    id = UUID.randomUUID().toString(),
                    type = VaultType.SECRET,
                    title = title.trim().ifBlank { defaultTitle(VaultType.SECRET) },
                    username = username,
                    password = password,
                    website = website,
                    createdAt = now,
                    updatedAt = now
                )
                is AutofillSaveTarget.Update -> {
                    val current = match.item
                    if (current.password == password) {
                        check(commitAllowed()) { "Autofill save is no longer allowed" }
                        return@withCurrentWrite current
                    }
                    withEditHistory(current, current.copy(
                        password = password,
                        updatedAt = VaultRepositoryEdits.nextEditTime(current.updatedAt, now)
                    ), now)
                }
            }
            guardedTransaction(commitAllowed) { upsertItemLocked(key, item, commitAllowed) }
            // Do not publish the whole decrypted vault after Autofill-only unlock.
            item
        }
    }

    private fun withEditHistory(previous: VaultItem, edited: VaultItem, now: Long): VaultItem {
        val passwordHistory = if (previous.password != edited.password && previous.password.isNotBlank()) {
            PasswordHistory.append(previous.passwordHistory, previous.password, now)
        } else {
            previous.passwordHistory
        }
        val history = if (ItemHistory.contentChanged(previous, edited)) {
            ItemHistory.append(previous.history, previous, now)
        } else {
            previous.history
        }
        return edited.copy(passwordHistory = passwordHistory, history = history)
    }

    /** Updates only collection membership, preserving any concurrent field edits. */
    suspend fun setCollections(itemId: String, collectionIds: List<String>): Result<Unit> =
        changeCurrentItems(listOf(itemId)) { current, changedAt ->
            current.copy(collectionIds = collectionIds.distinct(), updatedAt = changedAt)
        }

    suspend fun importFile(
        uri: Uri,
        type: VaultType,
        title: String,
        collectionIds: List<String>,
        favorite: Boolean = false,
        parentId: String = "",
        skipDuplicates: Boolean = false
    ): Result<VaultItem> = runCatching {
        withContext(Dispatchers.IO) {
            // OCR does not touch the vault. Prepare it before taking the write lock.
            val info = files.describe(uri)
            val ocrText = app.locker.vault.core.Ocr.recognize(appContext, uri, info.mimeType).orEmpty()
            writeMutex.withLock {
                val key = session.requireMasterKey()
                try {
                    val id = UUID.randomUUID().toString()
                    val imported = files.importFile(
                        uri = uri,
                        itemId = id,
                        mimeType = info.mimeType,
                        masterKey = key,
                        generateThumbnail = info.mimeType.startsWith("image/") ||
                            info.mimeType.startsWith("video/")
                    )
                    val duplicate = _items.value.firstOrNull {
                        it.deletedAt == null &&
                            it.id != id && it.contentHash.equals(imported.contentHash, ignoreCase = true) &&
                            imported.contentHash.isNotBlank()
                    }
                    if (duplicate != null && skipDuplicates) {
                        // The encrypted copy is already written; remove it before reporting the skip
                        // so nothing half-imported is left behind.
                        files.deleteItemFiles(id)
                        throw DuplicateMediaException()
                    }
                    val now = System.currentTimeMillis()
                    val item = VaultItem(
                        id = id,
                        type = type,
                        title = title.trim().ifBlank { info.displayName.ifBlank { defaultTitle(type) } },
                        fileName = info.displayName,
                        mimeType = info.mimeType,
                        sizeBytes = imported.sizeBytes,
                        takenAt = imported.takenAt,
                        width = imported.width,
                        height = imported.height,
                        durationMs = imported.durationMs,
                        mediaDetails = imported.details,
                        wrappedFileKey = imported.wrappedFileKey,
                        hasThumbnail = imported.hasThumbnail,
                        contentHash = imported.contentHash,
                        ocrText = ocrText,
                        favorite = favorite,
                        tags = buildList {
                            if (info.displayName.contains("screenshot", ignoreCase = true)) {
                                add("screenshot")
                            }
                            if (duplicate != null) add("duplicate")
                        },
                        collectionIds = collectionIds.distinct(),
                        parentId = parentId,
                        createdAt = now,
                        updatedAt = now
                    )
                    // Hold the same lock as restore from the first encrypted write through
                    // the metadata commit. A reload failure must not delete committed media.
                    try {
                        upsertItemLocked(key, item)
                    } catch (t: Throwable) {
                        files.deleteItemFiles(id)
                        throw t
                    }
                    reload(key)
                    item
                } finally {
                    Crypto.wipe(key)
                }
            }
        }
    }

    /**
     * Creates a vault copy of an existing file-backed item without decrypting it. Used by the
     * video trimmer's "replace original" flow so keeping a backup never needs a plaintext file.
     */
    suspend fun duplicateItem(item: VaultItem, title: String): Result<VaultItem> = runCatching {
        withContext(Dispatchers.IO) {
            writeMutex.withLock {
                val key = session.requireMasterKey()
                try {
                    // Resolve again under the lock: restore or media replacement may have
                    // changed the source between opening the UI and requesting the copy.
                    val row = db.readItems().firstOrNull { it.id == item.id }
                        ?: error("Item no longer exists")
                    val source = decodeItem(row, key) ?: error("Could not read the original item")
                    val id = UUID.randomUUID().toString()
                    val copied = files.duplicate(key, source, id)
                    val now = System.currentTimeMillis()
                    val copy = source.copy(
                        id = id,
                        title = title.trim().ifBlank { "${source.title} (copy)" },
                        wrappedFileKey = copied.wrappedFileKey,
                        blobId = "",
                        hasThumbnail = copied.hasThumbnail,
                        favorite = false,
                        archivedAt = null,
                        deletedAt = null,
                        expiresAt = 0L,
                        passwordHistory = emptyList(),
                        history = emptyList(),
                        createdAt = now,
                        updatedAt = now
                    )
                    try {
                        upsertItemLocked(key, copy)
                    } catch (t: Throwable) {
                        files.deleteItemFiles(id)
                        throw t
                    }
                    reload(key)
                    copy
                } finally {
                    Crypto.wipe(key)
                }
            }
        }
    }

    suspend fun toggleFavorite(item: VaultItem): Result<Unit> =
        changeCurrentItems(listOf(item.id)) { current, changedAt ->
            current.copy(favorite = !current.favorite, updatedAt = changedAt)
        }

    suspend fun bulkSetFavorite(items: List<VaultItem>, favorite: Boolean): Result<Unit> =
        changeCurrentItems(items.map { it.id }) { current, changedAt ->
            current.copy(favorite = favorite, updatedAt = changedAt)
        }

    suspend fun bulkMove(items: List<VaultItem>, collectionIds: List<String>): Result<Unit> =
        changeCurrentItems(items.map { it.id }) { current, changedAt ->
            current.copy(collectionIds = collectionIds.distinct(), updatedAt = changedAt)
        }

    suspend fun bulkDelete(items: List<VaultItem>): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    val all = allDecodedLocked(key)
                    val roots = items.map { it.id }
                    val ids = roots.toSet() + VaultTree.descendants(all.values, roots)
                    val now = System.currentTimeMillis()
                    db.transaction {
                        ids.forEach { id -> db.setItemDeleted(id, now) }
                    }
                    reload(key)
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun bulkAddTag(items: List<VaultItem>, tag: String): Result<Unit> {
        val cleaned = cleanTags(listOf(tag)).firstOrNull() ?: return Result.success(Unit)
        return changeCurrentItems(items.map { it.id }) { current, changedAt ->
            current.copy(
                tags = cleanTags(current.tags + cleaned),
                updatedAt = changedAt
            )
        }
    }

    suspend fun softDelete(item: VaultItem): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                var deletedIds: Set<String> = setOf(item.id)
                writeMutex.withLock {
                    val all = allDecodedLocked(key)
                    deletedIds = setOf(item.id) +
                        VaultTree.descendants(all.values, listOf(item.id))
                    val now = System.currentTimeMillis()
                    db.transaction {
                        deletedIds.forEach { id -> db.setItemDeleted(id, now) }
                    }
                    reload(key)
                }
                deletedIds.forEach { files.clearShareCacheFor(it) }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun archive(item: VaultItem): Result<Unit> =
        changeCurrentItems(listOf(item.id)) { current, changedAt ->
            current.copy(archivedAt = changedAt, updatedAt = changedAt)
        }

    suspend fun unarchive(item: VaultItem): Result<Unit> =
        changeCurrentItems(listOf(item.id)) { current, changedAt ->
            current.copy(archivedAt = null, updatedAt = changedAt)
        }

    suspend fun restore(item: VaultItem): Result<Unit> = runCatching {
        withCurrentWrite { key, canCommit ->
            val rows = db.readItems()
            val origin = rows.firstOrNull { it.id == item.id } ?: error("Item no longer exists")
            val current = decodeItem(origin, key) ?: error("Could not read the item")
            if (current.deletedAt == null) return@withCurrentWrite
            // Restrict the operation to currently deleted rows. Previously
            // visible descendants may have moved before the restore was queued.
            val deleted = rows.asSequence().filter { it.deletedAt != null && it.id != current.id }
                .map { decodeItem(it, key) ?: error("Could not read a deleted item") }
                .toList()
            val descendantIds = VaultTree.descendants(deleted, listOf(current.id))
            val children = deleted.filter { it.id in descendantIds }
            val now = System.currentTimeMillis()
            guardedTransaction(canCommit) {
                (listOf(current) + children).forEach { existing ->
                    upsertItemLocked(key, existing.copy(
                        deletedAt = null,
                        updatedAt = VaultRepositoryEdits.nextEditTime(existing.updatedAt, now)
                    ), canCommit)
                }
            }
            if (canCommit()) reload(key)
        }
    }

    suspend fun deleteForever(item: VaultItem): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    val rows = db.readItems().associateBy { it.id }
                    val all = allDecodedLocked(key)
                    val ids = setOf(item.id) +
                        VaultTree.descendants(all.values, listOf(item.id))
                    val storageIds = ids.associateWith { id ->
                        rows[id]?.let { ItemStorage.storageIdOf(it, key) }
                            ?: if (id == item.id) {
                                ItemStorage.storageId(item.id, item.blobId)
                            } else {
                                id
                            }
                    }
                    db.transaction {
                        ids.forEach { id -> db.deleteItem(id) }
                    }
                    ids.forEach { id ->
                        files.deleteItemFiles(id, storageIds[id] ?: id)
                    }
                    reload(key)
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    /** Permanently removes exactly the listed trashed ids (never hidden/not-yet-shown rows). */
    suspend fun emptyTrash(ids: Collection<String>): Result<Int> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    val wanted = ids.toSet()
                    val rows = db.readItems().filter { it.id in wanted && it.deletedAt != null }
                    val storageIds = rows.associate { it.id to ItemStorage.storageIdOf(it, key) }
                    db.transaction {
                        rows.forEach { db.deleteItem(it.id) }
                    }
                    rows.forEach { row ->
                        files.deleteItemFiles(row.id, storageIds[row.id] ?: row.id)
                    }
                    reload(key)
                    rows.size
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun purgeExpiredTrash(retentionDays: Int = 30): Int {
        if (!preferences.settings.value.autoPurgeTrash) return 0
        return withContext(Dispatchers.IO) {
            val key = session.masterKeyOrNull() ?: return@withContext 0
            try {
                writeMutex.withLock {
                    val cutoff = System.currentTimeMillis() - retentionDays * 24L * 60 * 60 * 1000
                    val rows = db.readItems()
                    val expiredIds = rows
                        .filter { (it.deletedAt ?: Long.MAX_VALUE) < cutoff }
                        .map { it.id }
                    if (expiredIds.isEmpty()) return@withLock 0
                    val all = allDecodedLocked(key)
                    val ids = expiredIds.toSet() +
                        VaultTree.descendants(all.values, expiredIds)
                    val rowsById = rows.associateBy { it.id }
                    val targets = ids.mapNotNull { rowsById[it] }
                    val storageIds = targets.associate {
                        it.id to ItemStorage.storageIdOf(it, key)
                    }
                    db.transaction {
                        targets.forEach { db.deleteItem(it.id) }
                    }
                    targets.forEach { row ->
                        files.deleteItemFiles(row.id, storageIds[row.id] ?: row.id)
                    }
                    reload(key)
                    targets.size
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun readThumbnail(item: VaultItem): ByteArray? {
        if (!item.hasThumbnail) return null
        // Decryption is CPU/IO bound; keep it off the main thread so fast scrolling never
        // stalls while thumbnails are unlocked.
        return withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                files.readBytes(key, item, thumbnail = true, maxBytes = 4L * 1024 * 1024)
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun readImage(item: VaultItem): ByteArray? {
        val key = session.requireMasterKey()
        return try {
            files.readBytes(key, item, thumbnail = false)
        } finally {
            Crypto.wipe(key)
        }
    }

    suspend fun decryptToShareCache(item: VaultItem): java.io.File? {
        val key = session.requireMasterKey()
        return try {
            files.decryptToShareCache(key, item)
        } finally {
            Crypto.wipe(key)
        }
    }

    /** Prepared share/open/export copy with the selected metadata categories removed. */
    suspend fun prepareShareCopy(
        item: VaultItem,
        remove: Set<MetadataField>
    ): java.io.File? {
        val key = session.requireMasterKey()
        return try {
            files.prepareForShare(key, item, remove)
        } finally {
            Crypto.wipe(key)
        }
    }

    /** Writes a share/export copy to an output stream, applying the selected metadata removal. */
    suspend fun exportShareCopy(
        item: VaultItem,
        remove: Set<MetadataField>,
        output: java.io.OutputStream
    ): Boolean {
        if (remove.isEmpty() || (!item.isImage && !item.isVideo)) {
            return exportFile(item, output)
        }
        val file = prepareShareCopy(item, remove) ?: return false
        return try {
            file.inputStream().use { input -> input.copyTo(output) }
            true
        } catch (_: Throwable) {
            false
        } finally {
            runCatching { file.delete() }
        }
    }

    /**
     * Removes the selected metadata categories from the stored copy of a photo or video.
     * The item keeps its id, title and collections; its file, hash, thumbnail and in-app
     * details are rebuilt from the stripped copy.
     */
    suspend fun stripItemMetadata(
        item: VaultItem,
        remove: Set<MetadataField>
    ): Result<VaultItem> = runCatching {
        require(remove.isNotEmpty()) { "Choose at least one detail to remove" }
        val source = decryptToShareCache(item) ?: error("Could not read this item")
        val extension = source.name.substringAfterLast('.', "")
        val stem = source.name.substringBeforeLast('.')
        val stripped = java.io.File(
            source.parentFile,
            if (extension.isEmpty()) "${stem}_stripped" else "${stem}_stripped.$extension"
        )
        try {
            if (!MediaMetadataStripper.strip(source, stripped, item.mimeType, remove)) {
                error("Could not remove those details from this file")
            }
            replaceMediaFile(item.id, Uri.fromFile(stripped)).getOrThrow()
        } finally {
            runCatching { source.delete() }
            runCatching { stripped.delete() }
        }
    }

    /**
     * Opens an authenticated, random-access reader for internal playback/viewing. The caller
     * closes it; the vault lock closes every live reader regardless.
     */
    fun openStreamingReader(item: VaultItem): EncryptedFileReader? =
        openStreamingReaderFor(item.id, item)

    fun openStreamingReader(itemId: String): EncryptedFileReader? {
        val item = _items.value.firstOrNull { it.id == itemId } ?: return null
        return openStreamingReaderFor(itemId, item)
    }

    private fun openStreamingReaderFor(itemId: String, item: VaultItem): EncryptedFileReader? {
        if (item.id != itemId) return null
        val key = try {
            session.requireMasterKey()
        } catch (_: IllegalStateException) {
            return null
        }
        return try {
            files.openReader(key, item)
        } catch (_: Exception) {
            null
        } finally {
            Crypto.wipe(key)
        }
    }

    /** Closes any streaming readers held by this vault space. */
    fun closeStreams() {
        files.closeActiveReaders()
    }

    suspend fun exportFile(item: VaultItem, output: java.io.OutputStream): Boolean {
        val key = session.requireMasterKey()
        return try {
            files.exportToStream(key, item, output)
        } finally {
            Crypto.wipe(key)
        }
    }

    suspend fun addCollection(
        name: String,
        color: Long,
        icon: String,
        parentId: String = "",
        requireLock: Boolean = false
    ): Result<VaultCollection> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    val collection = addCollectionLocked(
                        key, name.trim(), color, icon, parentId, requireLock
                    )
                    reload(key)
                    collection
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun updateCollection(collection: VaultCollection): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    db.insertCollection(
                        collection.id,
                        collection.createdAt,
                        Crypto.encrypt(key, encodeCollection(collection), collectionAad(collection.id))
                    )
                    reload(key)
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    /** Moves a collection under another one, refusing cycles. */
    suspend fun setCollectionParent(collectionId: String, parentId: String): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    val collections = _collections.value
                    val target = collections.firstOrNull { it.id == collectionId }
                        ?: error("Collection no longer exists")
                    val descendants = mutableSetOf<String>()
                    fun collect(id: String) {
                        collections.filter { it.parentId == id }.forEach { child ->
                            if (descendants.add(child.id)) collect(child.id)
                        }
                    }
                    collect(collectionId)
                    if (parentId == collectionId || parentId in descendants) {
                        error("A collection cannot be moved inside itself")
                    }
                    db.insertCollection(
                        collectionId,
                        target.createdAt,
                        Crypto.encrypt(
                            key,
                            encodeCollection(target.copy(parentId = parentId)),
                            collectionAad(collectionId)
                        )
                    )
                    reload(key)
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun deleteCollection(collectionId: String): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    val rows = db.readItems()
                    rows.forEach { row ->
                        val item = decodeItem(row, key) ?: return@forEach
                        if (collectionId in item.collectionIds) {
                            upsertItemLocked(
                                key,
                                item.copy(
                                    collectionIds = item.collectionIds - collectionId,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                    // Imported contacts may point at this collection; clear the link so no
                    // dangling collection id survives inside their encrypted payload.
                    _legacyContacts.value.forEach { contact ->
                        if (contact.collectionId == collectionId) {
                            upsertLegacyLocked(
                                key,
                                contact.copy(
                                    collectionId = null,
                                    updatedAt = System.currentTimeMillis()
                                )
                            )
                        }
                    }
                    db.deleteCollection(collectionId)
                    // Nested collections must not disappear with their parent.
                    val removed = _collections.value.firstOrNull { it.id == collectionId }
                    if (removed != null) {
                        _collections.value
                            .filter { it.parentId == collectionId }
                            .forEach { child ->
                                db.insertCollection(
                                    child.id,
                                    child.createdAt,
                                    Crypto.encrypt(
                                        key,
                                        encodeCollection(child.copy(parentId = removed.parentId)),
                                        collectionAad(child.id)
                                    )
                                )
                            }
                    }
                    reload(key)
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun addLegacyContact(
        name: String,
        relationship: String,
        contact: String,
        notes: String,
        avatarBase64: String? = null,
        collectionId: String? = null
    ): Result<LegacyContact> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                val now = System.currentTimeMillis()
                val entry = LegacyContact(
                    id = UUID.randomUUID().toString(),
                    name = name.trim(),
                    relationship = relationship.trim(),
                    contact = contact.trim(),
                    notes = notes.trim(),
                    avatarBase64 = avatarBase64?.takeIf { it.isNotBlank() },
                    collectionId = collectionId?.takeIf { it.isNotBlank() },
                    createdAt = now,
                    updatedAt = now
                )
                writeMutex.withLock {
                    upsertLegacyLocked(key, entry)
                    reload(key)
                }
                entry
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun updateLegacyContact(entry: LegacyContact): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                val updated = entry.copy(updatedAt = System.currentTimeMillis())
                writeMutex.withLock {
                    upsertLegacyLocked(key, updated)
                    reload(key)
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun deleteLegacyContact(id: String): Result<Unit> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                writeMutex.withLock {
                    db.deleteLegacyContact(id)
                    reload(key)
                }
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun saveProfile(
        name: String,
        email: String,
        avatarBase64: String? = null
    ): Result<VaultProfile> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                val profile = VaultProfile(
                    name = name.trim().ifBlank { "Locker" },
                    email = email.trim().ifBlank { "Local vault" },
                    avatarBase64 = avatarBase64?.takeIf { it.isNotBlank() }
                )
                writeMutex.withLock {
                    val json = JSONObject()
                        .put("name", profile.name)
                        .put("email", profile.email)
                    profile.avatarBase64?.let { json.put("avatar", it) }
                    db.saveProfile(
                        Crypto.encrypt(
                            key,
                            json.toString().toByteArray(Charsets.UTF_8),
                            "locker:profile:me".toByteArray()
                        )
                    )
                    reload(key)
                }
                profile
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    suspend fun wipeAllData() = withContext(Dispatchers.IO) {
        writeMutex.withLock {
            db.wipeAndClose()
            files.wipeAll()
            _items.value = emptyList()
            _collections.value = emptyList()
            _legacyContacts.value = emptyList()
            _profile.value = VaultProfile()
        }
    }

    fun clearInMemory() {
        _items.value = emptyList()
        _collections.value = emptyList()
        _legacyContacts.value = emptyList()
        _profile.value = VaultProfile()
    }

    fun childrenOf(parentId: String): List<VaultItem> =
        _items.value.filter { it.parentId == parentId }

    /**
     * Renames a tag everywhere, merging into an existing target tag when one already exists.
     * Returns the number of items changed.
     */
    suspend fun renameTag(from: String, to: String): Result<Int> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                val oldTag = cleanTags(listOf(from)).firstOrNull() ?: return@withContext 0
                val newTag = cleanTags(listOf(to)).firstOrNull() ?: return@withContext 0
                if (oldTag.equals(newTag, ignoreCase = true)) return@withContext 0
                var changed = 0
                writeMutex.withLock {
                    db.readItems().forEach { row ->
                        val item = decodeItem(row, key) ?: return@forEach
                        if (item.deletedAt != null) return@forEach
                        if (item.tags.none { it.equals(oldTag, ignoreCase = true) }) return@forEach
                        val tags = item.tags
                            .map { if (it.equals(oldTag, ignoreCase = true)) newTag else it }
                            .distinctBy { it.lowercase() }
                        upsertItemLocked(
                            key,
                            item.copy(tags = tags, updatedAt = System.currentTimeMillis())
                        )
                        changed++
                    }
                    reload(key)
                }
                changed
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    /** Removes a tag from every vault item. Returns the number of items changed. */
    suspend fun deleteTag(tag: String): Result<Int> = runCatching {
        withContext(Dispatchers.IO) {
            val key = session.requireMasterKey()
            try {
                val cleaned = cleanTags(listOf(tag)).firstOrNull() ?: return@withContext 0
                var changed = 0
                writeMutex.withLock {
                    db.readItems().forEach { row ->
                        val item = decodeItem(row, key) ?: return@forEach
                        if (item.deletedAt != null) return@forEach
                        if (item.tags.none { it.equals(cleaned, ignoreCase = true) }) return@forEach
                        upsertItemLocked(
                            key,
                            item.copy(
                                tags = item.tags.filterNot { it.equals(cleaned, ignoreCase = true) },
                                updatedAt = System.currentTimeMillis()
                            )
                        )
                        changed++
                    }
                    reload(key)
                }
                changed
            } finally {
                Crypto.wipe(key)
            }
        }
    }

    private fun cleanTags(tags: List<String>): List<String> = tags
        .map { it.trim().removePrefix("#") }
        .filter { it.isNotBlank() }
        .distinctBy { it.lowercase() }
        .take(50)

    private fun cleanFields(fields: List<CustomField>): List<CustomField> = fields
        .filter { it.label.isNotBlank() }
        .distinctBy { it.label.lowercase() }
        .take(100)

    private fun nextUpdatedAt(current: VaultItem): Long =
        maxOf(System.currentTimeMillis(), current.updatedAt + 1)

    private fun activeItemLocked(key: ByteArray, id: String): VaultItem {
        val row = db.readItems().firstOrNull { it.id == id }
            ?: error("Item no longer exists")
        val current = decodeItem(row, key) ?: error("Could not read the item")
        check(current.deletedAt == null) { "This item is in Trash" }
        return current
    }

    private fun allDecodedLocked(key: ByteArray): Map<String, VaultItem> =
        db.readItems().mapNotNull { row ->
            decodeItem(row, key)?.let { item -> item.id to item }
        }.toMap()

    private fun reload(key: ByteArray) {
        // An in-flight write may finish after the vault locks. Never repopulate the
        // decrypted in-memory projection while the app is on the lock screen.
        if (session.state.value == app.locker.vault.core.SessionState.LOCKED) return
        _items.value = db.readItems().mapNotNull { decodeItem(it, key) }
        _collections.value = db.readCollections().mapNotNull { decodeCollection(it, key) }
            .sortedBy { it.createdAt }
        _legacyContacts.value = db.readLegacyContacts().mapNotNull { decodeLegacy(it, key) }
            .sortedBy { it.createdAt }
        _profile.value = decodeProfile(db.readProfile(), key) ?: VaultProfile()
    }

    private fun decodeProfile(payload: ByteArray?, key: ByteArray): VaultProfile? {
        if (payload == null) return null
        return try {
            val plaintext = Crypto.decrypt(key, payload, "locker:profile:me".toByteArray()) ?: return null
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            VaultProfile(
                name = json.optString("name", "Locker"),
                email = json.optString("email", "Local vault"),
                avatarBase64 = json.optString("avatar", "").takeIf { it.isNotBlank() }
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun upsertItemLocked(key: ByteArray, item: VaultItem, canCommit: () -> Boolean = { true }) {
        val payload = Crypto.encrypt(
            key,
            encodeItem(item),
            itemAad(item.id, item.type)
        )
        // Check a deferred autofill lease at the commit boundary, after encryption.
        check(canCommit()) { "Vault changed. Reopen the item and try again." }
        db.upsertItem(
            id = item.id,
            type = item.type.name,
            createdAt = item.createdAt,
            updatedAt = item.updatedAt,
            deletedAt = item.deletedAt,
            payload = payload
        )
        if (item.deletedAt != null) {
            db.setItemDeleted(item.id, item.deletedAt)
        }
    }

    private fun addCollectionLocked(
        key: ByteArray,
        name: String,
        color: Long,
        icon: String,
        parentId: String = "",
        requireLock: Boolean = false
    ): VaultCollection {
        val collection = VaultCollection(
            id = UUID.randomUUID().toString(),
            name = name.ifBlank { "Collection" },
            color = color,
            icon = icon,
            parentId = parentId,
            requireLock = requireLock
        )
        db.insertCollection(
            collection.id,
            collection.createdAt,
            Crypto.encrypt(key, encodeCollection(collection), collectionAad(collection.id))
        )
        return collection
    }

    private fun upsertLegacyLocked(key: ByteArray, entry: LegacyContact) {
        db.upsertLegacyContact(
            entry.id,
            entry.createdAt,
            entry.updatedAt,
            Crypto.encrypt(key, encodeLegacy(entry), legacyAad(entry.id))
        )
    }

    private fun currentItemLocked(id: String, key: ByteArray): VaultItem {
        val row = db.readItems().firstOrNull { it.id == id } ?: error("Item no longer exists")
        return decodeItem(row, key) ?: error("Could not read the item")
    }

    private suspend fun <T> withCurrentWrite(
        requiredRestoreGeneration: Long? = null,
        block: (ByteArray, () -> Boolean) -> T
    ): T {
        // Normal edits snapshot before dispatch; framework saves retain the generation
        // from the original fill response, before any wait on either mutex.
        val restoreEpoch = requiredRestoreGeneration ?: writeFence.epoch()
        val sessionEpoch = session.autofillWriteEpoch()
        check(session.state.value == SessionState.UNLOCKED) { "Vault is locked" }
        val canCommit = {
            writeFence.isCurrent(restoreEpoch) && session.autofillWriteEpoch() == sessionEpoch &&
                session.state.value == SessionState.UNLOCKED
        }
        return withContext(Dispatchers.IO) {
            writeMutex.withLock {
                check(canCommit()) { "Vault changed. Reopen the item and try again." }
                val key = session.requireMasterKey()
                try {
                    check(canCommit()) { "Vault changed. Reopen the item and try again." }
                    block(key, canCommit)
                } finally {
                    Crypto.wipe(key)
                }
            }
        }
    }

    /**
     * Intent-only operations never write a full UI snapshot back. Read all
     * requested rows before mutating any; no insert for a missing item.
     */
    private suspend fun changeCurrentItems(
        ids: List<String>,
        change: (VaultItem, Long) -> VaultItem
    ): Result<Unit> = runCatching {
        withCurrentWrite { key, canCommit ->
            val idsToChange = ids.distinct()
            if (idsToChange.isEmpty()) return@withCurrentWrite
            val rows = db.readItems().associateBy { it.id }
            val edits = idsToChange.map { id ->
                val row = rows[id] ?: error("Item no longer exists")
                val current = decodeItem(row, key) ?: error("Could not read the item")
                check(current.deletedAt == null) { "Item is no longer in the vault" }
                change(current, VaultRepositoryEdits.nextEditTime(current.updatedAt, System.currentTimeMillis()))
            }
            guardedTransaction(canCommit) {
                edits.forEach { upsertItemLocked(key, it, canCommit) }
            }
            if (canCommit()) reload(key)
        }
    }

    /**
     * Called with writeMutex held. Transaction work is synchronous, on the
     * same IO thread as SQLite. Recheck after writes to roll back if a
     * session lock or collection seal was observed while writing.
     */
    private inline fun guardedTransaction(canCommit: () -> Boolean, write: () -> Unit) {
        check(canCommit()) { "Vault changed. Reopen the item and try again." }
        val database = db.writableDatabase
        database.beginTransactionNonExclusive()
        try {
            write()
            check(canCommit()) { "Vault changed. Reopen the item and try again." }
            database.setTransactionSuccessful()
        } finally {
            database.endTransaction()
        }
    }

    /** Same lock order as before; a restore boundary invalidates queued item writes. */
    internal suspend fun <T> withRestoreAccess(block: suspend () -> T): T =
        writeMutex.withLock {
            writeFence.enterRestore()
            try {
                block()
            } finally {
                writeFence.exitRestore()
            }
        }

    /** Only called inside [withRestoreAccess]. */
    internal fun refreshAfterRestoreLocked() {
        val key = session.masterKeyOrNull() ?: return
        try {
            reload(key)
        } finally {
            Crypto.wipe(key)
        }
    }

    internal fun decodeRestoreItem(row: ItemRow, key: ByteArray): VaultItem? = decodeItem(row, key)

    private fun decodeItem(row: ItemRow, key: ByteArray): VaultItem? {
        return try {
            val plaintext = Crypto.decrypt(
                key,
                row.payload,
                itemAad(row.id, VaultType.valueOf(row.type))
            ) ?: return null
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            val collections = mutableListOf<String>()
            json.optJSONArray("collections")?.let { array ->
                for (i in 0 until array.length()) {
                    collections += array.optString(i)
                }
            }
            val tags = mutableListOf<String>()
            json.optJSONArray("tags")?.let { array ->
                for (i in 0 until array.length()) {
                    array.optString(i).takeIf { it.isNotBlank() }?.let(tags::add)
                }
            }
            val fields = mutableListOf<CustomField>()
            json.optJSONArray("fields")?.let { array ->
                for (i in 0 until array.length()) {
                    val field = array.optJSONObject(i) ?: continue
                    val label = field.optString("label")
                    if (label.isNotBlank()) {
                        fields += CustomField(
                            label = label,
                            value = field.optString("value"),
                            sensitive = field.optBoolean("sensitive", false)
                        )
                    }
                }
            }
            val passwordHistory = mutableListOf<PasswordHistoryEntry>()
            json.optJSONArray("passwordHistory")?.let { array ->
                for (i in 0 until array.length()) {
                    val entry = array.optJSONObject(i) ?: continue
                    val password = entry.optString("password")
                    if (password.isNotBlank()) {
                        passwordHistory += PasswordHistoryEntry(
                            password = password,
                            changedAt = entry.optLong("changedAt", 0L)
                        )
                    }
                }
            }
            val itemHistory = mutableListOf<ItemHistoryEntry>()
            json.optJSONArray("history")?.let { array ->
                for (i in 0 until array.length()) {
                    val entry = array.optJSONObject(i) ?: continue
                    val fields = mutableListOf<CustomField>()
                    entry.optJSONArray("fields")?.let { fieldArray ->
                        for (fieldIndex in 0 until fieldArray.length()) {
                            val field = fieldArray.optJSONObject(fieldIndex) ?: continue
                            val label = field.optString("label")
                            if (label.isNotBlank()) {
                                fields += CustomField(
                                    label = label,
                                    value = field.optString("value"),
                                    sensitive = field.optBoolean("sensitive", false)
                                )
                            }
                        }
                    }
                    itemHistory += ItemHistoryEntry(
                        title = entry.optString("title"),
                        body = entry.optString("body"),
                        username = entry.optString("username"),
                        password = entry.optString("password"),
                        location = entry.optString("location"),
                        website = entry.optString("website"),
                        otpSecret = entry.optString("otpSecret"),
                        fields = fields,
                        changedAt = entry.optLong("changedAt", 0L)
                    )
                }
            }
            VaultItem(
                id = row.id,
                type = VaultType.valueOf(row.type),
                title = json.optString("title"),
                body = json.optString("body"),
                username = json.optString("username"),
                password = json.optString("password"),
                location = json.optString("location"),
                website = json.optString("website"),
                otpSecret = json.optString("otpSecret"),
                ocrText = json.optString("ocrText"),
                fileName = json.optString("fileName"),
                mimeType = json.optString("mimeType"),
                sizeBytes = json.optLong("sizeBytes", 0),
                takenAt = json.optLong("takenAt", 0L).coerceAtLeast(0L),
                width = json.optInt("width", 0).coerceAtLeast(0),
                height = json.optInt("height", 0).coerceAtLeast(0),
                durationMs = json.optLong("durationMs", 0L).coerceAtLeast(0L),
                mediaDetails = json.optJSONObject("mediaDetails")?.let { objectValue ->
                    buildMap {
                        objectValue.keys().forEach { key ->
                            put(key, objectValue.optString(key))
                        }
                    }
                } ?: emptyMap(),
                wrappedFileKey = json.optString("fileKey").takeIf { it.isNotBlank() },
                blobId = ItemStorage.normalizeBlobId(json.optString("blobId")),
                hasThumbnail = json.optBoolean("hasThumbnail", false),
                contentHash = json.optString("contentHash"),
                favorite = json.optBoolean("favorite", false),
                tags = tags,
                fields = fields,
                collectionIds = collections,
                parentId = json.optString("parentId"),
                createdAt = row.createdAt,
                updatedAt = row.updatedAt,
                archivedAt = json.optLong("archivedAt", 0L).takeIf { it > 0L },
                deletedAt = row.deletedAt,
                expiresAt = json.optLong("expiresAt", 0L).coerceAtLeast(0L),
                passwordHistory = passwordHistory,
                history = itemHistory,
                requireBiometric = json.optBoolean("requireBiometric", false)
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeCollection(row: NameRow, key: ByteArray): VaultCollection? {
        return try {
            val plaintext = Crypto.decrypt(key, row.payload, collectionAad(row.id)) ?: return null
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            VaultCollection(
                id = row.id,
                name = json.optString("name"),
                color = json.optLong("color", 0xFF5B9CFF),
                icon = json.optString("icon", "folder"),
                parentId = json.optString("parentId", ""),
                requireLock = json.optBoolean("requireLock", false),
                createdAt = row.createdAt
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun decodeLegacy(row: NameRow, key: ByteArray): LegacyContact? {
        return try {
            val plaintext = Crypto.decrypt(key, row.payload, legacyAad(row.id)) ?: return null
            val json = JSONObject(String(plaintext, Charsets.UTF_8))
            LegacyContact(
                id = row.id,
                name = json.optString("name"),
                relationship = json.optString("relationship"),
                contact = json.optString("contact"),
                notes = json.optString("notes"),
                avatarBase64 = json.optString("avatar", "").takeIf { it.isNotBlank() },
                collectionId = json.optString("collectionId", "").takeIf { it.isNotBlank() },
                createdAt = row.createdAt,
                updatedAt = row.updatedAt
            )
        } catch (_: Exception) {
            null
        }
    }

    private fun encodeItem(item: VaultItem): ByteArray {
        val json = JSONObject()
            .put("title", item.title)
            .put("body", item.body)
            .put("username", item.username)
            .put("password", item.password)
            .put("location", item.location)
            .put("website", item.website)
            .put("otpSecret", item.otpSecret)
            .put("ocrText", item.ocrText)
            .put("fileName", item.fileName)
            .put("mimeType", item.mimeType)
            .put("sizeBytes", item.sizeBytes)
            .put("takenAt", item.takenAt)
            .put("width", item.width)
            .put("height", item.height)
            .put("durationMs", item.durationMs)
            .put(
                "mediaDetails",
                JSONObject().apply {
                    item.mediaDetails.forEach { (key, value) -> put(key, value) }
                }
            )
            .put("fileKey", item.wrappedFileKey ?: "")
            .put("blobId", item.blobId)
            .put("hasThumbnail", item.hasThumbnail)
            .put("contentHash", item.contentHash)
            .put("favorite", item.favorite)
            .put("archivedAt", item.archivedAt ?: 0L)
            .put("expiresAt", item.expiresAt)
            .put("requireBiometric", item.requireBiometric)
            .put("tags", JSONArray(item.tags))
            .put("parentId", item.parentId)
            .put(
                "history",
                JSONArray().apply {
                    item.history.forEach { entry ->
                        put(
                            JSONObject()
                                .put("title", entry.title)
                                .put("body", entry.body)
                                .put("username", entry.username)
                                .put("password", entry.password)
                                .put("location", entry.location)
                                .put("website", entry.website)
                                .put("otpSecret", entry.otpSecret)
                                .put("changedAt", entry.changedAt)
                                .put(
                                    "fields",
                                    JSONArray().apply {
                                        entry.fields.forEach { field ->
                                            put(
                                                JSONObject()
                                                    .put("label", field.label)
                                                    .put("value", field.value)
                                                    .put("sensitive", field.sensitive)
                                            )
                                        }
                                    }
                                )
                        )
                    }
                }
            )
            .put(
                "passwordHistory",
                JSONArray().apply {
                    item.passwordHistory.forEach { entry ->
                        put(
                            JSONObject()
                                .put("password", entry.password)
                                .put("changedAt", entry.changedAt)
                        )
                    }
                }
            )
            .put(
                "fields",
                JSONArray().apply {
                    item.fields.forEach { field ->
                        put(
                            JSONObject()
                                .put("label", field.label)
                                .put("value", field.value)
                                .put("sensitive", field.sensitive)
                        )
                    }
                }
            )
            .put("collections", JSONArray(item.collectionIds))
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    private fun encodeCollection(collection: VaultCollection): ByteArray =
        JSONObject()
            .put("name", collection.name)
            .put("color", collection.color)
            .put("icon", collection.icon)
            .put("parentId", collection.parentId)
            .put("requireLock", collection.requireLock)
            .toString()
            .toByteArray(Charsets.UTF_8)

    private fun encodeLegacy(entry: LegacyContact): ByteArray {
        val json = JSONObject()
            .put("name", entry.name)
            .put("relationship", entry.relationship)
            .put("contact", entry.contact)
            .put("notes", entry.notes)
        entry.avatarBase64?.let { json.put("avatar", it) }
        entry.collectionId?.takeIf { it.isNotBlank() }?.let { json.put("collectionId", it) }
        return json.toString().toByteArray(Charsets.UTF_8)
    }

    private fun itemAad(id: String, type: VaultType): ByteArray =
        "locker:item:$id:${type.name}".toByteArray()

    private fun collectionAad(id: String): ByteArray = "locker:collection:$id".toByteArray()

    private fun legacyAad(id: String): ByteArray = "locker:legacy:$id".toByteArray()

    private fun defaultTitle(type: VaultType): String = when (type) {
        VaultType.SECRET -> "Untitled secret"
        VaultType.NOTE -> "Untitled note"
        VaultType.THING -> "Untitled thing"
        VaultType.FILE -> "Untitled file"
        VaultType.PHOTO -> "Untitled photo"
        VaultType.VIDEO -> "Untitled video"
    }
}
