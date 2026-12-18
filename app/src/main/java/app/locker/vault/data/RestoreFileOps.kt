package app.locker.vault.data

import app.locker.vault.core.RestoreJournal
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.file.Files
import java.nio.file.StandardCopyOption

internal enum class RestoreItemSource { LIVE, ARCHIVE }

internal data class RestoreItemChoice(val row: ItemRow, val source: RestoreItemSource)

internal fun selectRestoreItems(
    live: List<ItemRow>,
    archive: List<ItemRow>,
    merge: Boolean
): List<RestoreItemChoice> {
    val selected = linkedMapOf<String, RestoreItemChoice>()
    if (merge) live.forEach { selected[it.id] = RestoreItemChoice(it, RestoreItemSource.LIVE) }
    archive.forEach { row ->
        val current = selected[row.id]
        if (current == null || row.updatedAt > current.row.updatedAt) {
            selected[row.id] = RestoreItemChoice(row, RestoreItemSource.ARCHIVE)
        }
    }
    return selected.values.toList()
}

internal fun selectRestoreProfile(archive: ByteArray?, live: ByteArray?, merge: Boolean): ByteArray? =
    archive ?: if (merge) live else null

/** Recovery files are deliberately retained when an operation cannot prove it is safe. */
internal class RestoreRecoveryRequired(cause: Throwable? = null) :
    IOException("Vault recovery is still required. Your recovery files were kept. Free storage if needed and retry recovery.", cause)

internal object RestoreFileOps {
    private val operations = setOf("fresh_install", "same_vault_merge", "same_vault_replace")

    fun readJournal(file: File, rollbackCopiesExist: Boolean): RestoreJournal? {
        if (!file.exists() && !rollbackCopiesExist) return null
        return try {
            RestoreJournal.fromJson(file.readText())
                ?.takeIf { it.operation in operations } ?: throw RestoreRecoveryRequired()
        } catch (e: RestoreRecoveryRequired) {
            throw e
        } catch (e: Exception) {
            throw RestoreRecoveryRequired(e)
        }
    }

    /**
     * Older coordinators shared one directory and did not record the owning space.
     * Never apply their rollback copies to any live vault or delete the originals.
     */
    fun requireSafeLegacyStage(directory: File) {
        if (!directory.exists()) return
        val children = directory.listFiles() ?: throw RestoreRecoveryRequired()
        val hasRollbackCopies = children.any {
            it.name.startsWith("backup_") || it.name.startsWith("displaced_") || it.name == "old_files"
        }
        val journal = readJournal(File(directory, "journal.json"), hasRollbackCopies)
        if (journal?.needsRollback == true) throw RestoreRecoveryRequired()
    }

    fun writeJournal(file: File, journal: RestoreJournal) {
        val temp = File.createTempFile(".journal-", ".tmp", file.parentFile)
        try {
            FileOutputStream(temp).use { out ->
                out.write(journal.toJson().toByteArray(Charsets.UTF_8))
                out.fd.sync()
            }
            atomicReplace(temp, file)
        } finally {
            temp.delete()
        }
    }

    fun atomicReplace(source: File, target: File) {
        Files.move(source.toPath(), target.toPath(), StandardCopyOption.ATOMIC_MOVE, StandardCopyOption.REPLACE_EXISTING)
    }

    /** Validate/stage the replacement before calling this. Keep the displaced copy until commit. */
    fun replaceDirectory(
        source: File,
        target: File,
        displaced: File,
        move: (File, File) -> Unit = ::atomicReplace
    ) {
        check(source.isDirectory && !displaced.exists()) { "Missing prepared restore files" }
        if (target.exists()) move(target, displaced)
        try {
            move(source, target)
        } catch (failure: Exception) {
            // Best effort only. If this also fails, the enclosing journal and rollback copies
            // remain for a later recovery attempt.
            if (!target.exists() && displaced.exists()) {
                try {
                    move(displaced, target)
                } catch (rollback: Exception) {
                    failure.addSuppressed(rollback)
                }
            }
            throw failure
        }
    }
}
