package app.locker.vault.core

import android.content.Context
import android.net.Uri
import androidx.documentfile.provider.DocumentFile
import app.locker.vault.data.BackupArchive
import app.locker.vault.data.BackupManager
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

/**
 * Runs one automatic encrypted snapshot per day into a folder the user picked. The snapshot
 * uses the vault password the user just typed, so it can be restored with the same password.
 * The password copy is held only until the backup finishes and is wiped afterwards.
 *
 * A snapshot is trusted only after a *full* read-only verification. Retention never deletes a
 * file that was not verified for this vault, so backups belonging to another vault in the same
 * folder are left alone.
 */
class AutoBackupRunner(
    context: Context,
    private val preferences: AppPreferences,
    private val backupManager: BackupManager,
    private val session: SessionManager
) {
    private val appContext = context.applicationContext

    suspend fun maybeRun() = withContext(Dispatchers.IO) {
        val settings = preferences.settings.value
        if (!settings.autoBackupEnabled) return@withContext
        val treeUri = settings.autoBackupTreeUri.takeIf { it.isNotBlank() } ?: return@withContext
        val now = System.currentTimeMillis()
        val interval = 24L * 60L * 60L * 1000L
        if (now - settings.autoBackupLastAt < interval) return@withContext
        val password = session.takeUnlockPasswordForBackup() ?: return@withContext
        try {
            val tree = DocumentFile.fromTreeUri(appContext, Uri.parse(treeUri))
            if (tree == null || !tree.canWrite()) {
                preferences.recordBackupFailure("Backup folder is unavailable")
                return@withContext
            }
            val name = "Locker-backup-" +
                SimpleDateFormat("yyyyMMdd-HHmmss", Locale.US).format(Date(now)) +
                ".locker"
            val target = tree.createFile("application/octet-stream", name)
            if (target == null) {
                preferences.recordBackupFailure("Could not create a backup file")
                return@withContext
            }
            val verifyPassword = password.copyOf()
            val created = backupManager.createBackup(target.uri, password)
            if (created.isFailure) {
                verifyPassword.fill('\u0000')
                runCatching { preferences.forgetVerifiedBackup(name) }
                target.delete()
                preferences.recordBackupFailure("Backup creation failed")
                return@withContext
            }

            // Full verification, not just a header inspection. A damaged snapshot is deleted
            // immediately and the last known-good copy is kept by retention.
            val report: BackupArchive.VerificationReport? = runCatching {
                backupManager.verify(target.uri, verifyPassword).getOrThrow()
            }.getOrNull()
            verifyPassword.fill('\u0000')
            if (report == null || !report.isHealthy) {
                runCatching { preferences.forgetVerifiedBackup(name) }
                target.delete()
                preferences.recordBackupFailure("Backup failed full verification")
                return@withContext
            }

            val size = backupManager.sizeOf(target.uri)
                .takeIf { it > 0 }
                ?: (report.totalBytes + 64L * 1024 * 1024)
            preferences.recordVerifiedBackup(name, size, now)
            preferences.setAutoBackupLastAt(now)
            prune(tree, preferences.settings.value.autoBackupKeep)
        } finally {
            password.fill('\u0000')
        }
    }

    /** Deletes only snapshots previously verified for this vault, never unrelated files. */
    private fun prune(tree: DocumentFile, keep: Int) {
        val verifiedNames = preferences.settings.value.autoBackupVerifiedNames
        val files = tree.listFiles()
            .filter { file ->
                file.isFile &&
                    file.name?.startsWith("Locker-backup-") == true &&
                    file.name in verifiedNames
            }
            .sortedByDescending { it.name.orEmpty() }
        files.drop(keep.coerceAtLeast(2)).forEach { file ->
            val name = file.name
            if (file.delete() && name != null) preferences.forgetVerifiedBackup(name)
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
            destination = if (settings.autoBackupTreeUri.isBlank()) "Not configured" else "Device storage"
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
