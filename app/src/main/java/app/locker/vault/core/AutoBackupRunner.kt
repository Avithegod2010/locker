package app.locker.vault.core

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.locker.vault.data.BackupArchive
import app.locker.vault.data.BackupManager
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.currentCoroutineContext
import kotlinx.coroutines.ensureActive
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs one automatic encrypted snapshot per day into a folder the user picked. The snapshot
 * uses the vault password the user just typed, so it can be restored with the same password.
 * The password copy is held only until the backup finishes and is wiped afterwards.
 *
 * Retention only considers fully verified main-vault snapshots whose observed document
 * identity still matches the receipt in the currently chosen folder.
 */
class AutoBackupRunner(
    context: Context,
    private val preferences: AppPreferences,
    private val backupManager: BackupManager,
    private val session: SessionManager,
    private val allowRetention: Boolean
) {
    private val appContext = context.applicationContext

    private companion object {
        // Vault spaces share backup preferences; don't allow concurrent runners to record
        // receipts or rotate files against stale settings.
        val runMutex = Mutex()
    }

    suspend fun maybeRun() = runMutex.withLock {
        withContext(Dispatchers.IO) { runSnapshot() }
    }

    private suspend fun runSnapshot() {
        val settings = preferences.settings.value
        if (!settings.autoBackupEnabled) return
        val treeUri = settings.autoBackupTreeUri.takeIf { it.isNotBlank() } ?: return
        val now = System.currentTimeMillis()
        val interval = 24L * 60L * 60L * 1000L
        if (now - settings.autoBackupLastAt < interval) return
        val password = session.takeUnlockPasswordForBackup() ?: return
        try {
            val tree = DocumentFile.fromTreeUri(appContext, Uri.parse(treeUri))
            if (tree == null || !tree.canWrite()) {
                preferences.recordBackupFailure("Backup folder is unavailable")
                return
            }
            val name = "Locker-backup-" +
                SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now)) +
                ".locker"
            val target = tree.createFile("application/octet-stream", name)
            if (target == null) {
                preferences.recordBackupFailure("Could not create a backup file")
                return
            }
            val verifyPassword = password.copyOf()
            val (report, beforeVerification) = try {
                val created = backupManager.createBackup(target.uri, password)
                if (created.isFailure) {
                    val failure = created.exceptionOrNull()
                    if (failure is CancellationException) throw failure
                    target.delete()
                    preferences.recordBackupFailure("Backup creation failed")
                    return
                }

                // Full verification, not just a header inspection. Missing provider
                // metadata does not invalidate the backup, only its eligibility for pruning.
                val before = if (allowRetention) target.retentionDocument() else null
                val result = try {
                    backupManager.verify(target.uri, verifyPassword).getOrThrow()
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    null
                }
                result to before
            } finally {
                verifyPassword.fill('\u0000')
            }
            if (report == null || !report.isHealthy) {
                target.delete()
                preferences.recordBackupFailure("Backup failed full verification")
                return
            }

            val size = backupManager.sizeOf(target.uri)
                .takeIf { it > 0 }
                ?: (report.totalBytes + 64L * 1024 * 1024)
            if (!isSelectedFolder(treeUri)) return
            val latest = beforeVerification?.takeIf { target.retentionDocument() == it }
            val receipt = latest?.receipt(treeUri)
            currentCoroutineContext().ensureActive()
            val persisted = preferences.recordVerifiedBackup(treeUri, receipt, size, now)
            if (persisted && latest != null && receipt != null) prune(tree, treeUri, target, latest)
        } finally {
            password.fill('\u0000')
        }
    }

    private fun isSelectedFolder(treeUri: String): Boolean = preferences.settings.value.let {
        it.autoBackupEnabled && it.autoBackupTreeUri == treeUri
    }

    private fun DocumentFile.retentionDocument(): AutoBackupDocument? = runCatching {
        if (!isFile) return null
        AutoBackupDocument(uri.toString(), name.orEmpty(), length(), lastModified())
    }.getOrNull()

    private suspend fun prune(
        tree: DocumentFile,
        treeUri: String,
        newest: DocumentFile,
        latest: AutoBackupDocument,
    ) {
        if (!isSelectedFolder(treeUri)) return
        val settings = preferences.settings.value
        val files = runCatching { tree.listFiles() }.getOrNull() ?: return
        val listed = files.mapNotNull { file -> file.retentionDocument()?.let { it to file } }
        val candidates = AutoBackupRetention.candidates(
            treeUri, latest, settings.autoBackupVerifiedNames, listed.map { it.first }, settings.autoBackupKeep
        )
        if (candidates.isEmpty()) return
        val tracked = listed.groupBy { it.first.uri }.values.mapNotNull { it.singleOrNull() }
            .filter { (snapshot, _) -> snapshot.receipt(treeUri) in settings.autoBackupVerifiedNames }
            .toMap()
        for (candidate in candidates) {
            currentCoroutineContext().ensureActive()
            val current = preferences.settings.value
            if (!current.autoBackupEnabled || current.autoBackupTreeUri != treeUri) return

            // Recheck the copies we count as retained, not only the deletion target.
            // A removed or changed document must not count toward the keep minimum.
            val stillMatches = tracked.filter { (snapshot, file) -> file.retentionDocument() == snapshot }
            if (candidate !in AutoBackupRetention.candidates(
                    treeUri, latest, current.autoBackupVerifiedNames, stillMatches.keys.toList(), current.autoBackupKeep
                )
            ) continue

            val file = stillMatches[candidate] ?: continue
            val receipt = candidate.receipt(treeUri) ?: continue
            if (newest.retentionDocument() != latest) return
            if (file.retentionDocument() != candidate) continue
            val beforeDelete = preferences.settings.value
            if (!beforeDelete.autoBackupEnabled || beforeDelete.autoBackupTreeUri != treeUri ||
                beforeDelete.autoBackupKeep > current.autoBackupKeep
            ) return
            currentCoroutineContext().ensureActive()
            if (runCatching { file.delete() }.getOrDefault(false)) {
                preferences.forgetVerifiedBackup(receipt)
            }
        }
    }

    /** Human-readable status labels for the Backup & Recovery Centre. No vault contents. */
    data class Status(
        val enabled: Boolean,
        val lastBackupAt: Long,
        val lastVerifiedAt: Long,
        val lastSizeBytes: Long,
        val failureCount: Int,
        val lastError: String,
        val destination: String
    )

    fun status(): Status {
        val settings = preferences.settings.value
        return Status(
            enabled = settings.autoBackupEnabled,
            lastBackupAt = settings.autoBackupLastAt,
            lastVerifiedAt = settings.autoBackupLastVerifiedAt,
            lastSizeBytes = settings.autoBackupLastSizeBytes,
            failureCount = settings.autoBackupFailureCount,
            lastError = settings.autoBackupLastError,
            destination = if (settings.autoBackupTreeUri.isBlank()) "Not configured" else "Selected folder"
        )
    }

    /** True when the newest snapshot is older than two days or no verified copy exists. */
    fun needsAttention(now: Long = System.currentTimeMillis()): Boolean {
        val settings = preferences.settings.value
        if (!settings.autoBackupEnabled) return false
        return settings.autoBackupLastVerifiedAt == 0L ||
            now - settings.autoBackupLastVerifiedAt > 2L * 24L * 60L * 60L * 1000L ||
            settings.autoBackupFailureCount >= 3
    }

    /** Generic message for a failed *manual* verification. No item or file details. */
    fun messageFor(issue: BackupArchive.Issue): String = when (issue) {
        BackupArchive.Issue.WRONG_PASSWORD -> "Incorrect backup password"
        BackupArchive.Issue.BAD_MAGIC -> "This is not a Locker backup"
        BackupArchive.Issue.UNSUPPORTED_FORMAT -> "This backup was made by an unsupported version"
        BackupArchive.Issue.UNSUPPORTED_KDF -> "This backup uses an unsupported KDF version"
        BackupArchive.Issue.CHECKSUM_MISMATCH,
        BackupArchive.Issue.UNEXPECTED_END_OF_FILE,
        BackupArchive.Issue.MISSING_END_RECORD -> "The backup is truncated or damaged"
        else -> "The backup failed integrity checks"
    }
}
