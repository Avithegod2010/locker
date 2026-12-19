package app.locker.vault.data

import java.io.File

internal data class RestoreFilePlan(
    val archiveWonItemIds: Set<String>,
    val keepLiveFilenames: Set<String>,
    val takeArchiveFilenames: Set<String>
)

/**
 * Pure file-selection logic for same-vault restore. File bodies are chosen from the same
 * per-item winner map that decides which metadata row is kept. A merge must never pair a
 * newer live row (and its live file key) with an older backup attachment.
 */
internal object RestoreFilePlanner {
    fun archiveWinners(
        existingUpdatedAt: Map<String, Long>,
        archiveUpdatedAt: Map<String, Long>,
        replace: Boolean
    ): Set<String> {
        if (replace) return archiveUpdatedAt.keys
        return archiveUpdatedAt.filter { (id, updatedAt) ->
            val current = existingUpdatedAt[id]
            current == null || updatedAt > current
        }.keys
    }

    /** Merge keeps the current profile (the staging DB starts empty, so it must be copied);
     *  only an archived profile is used when this vault has none. Replace uses the archive. */
    fun restoredProfile(
        replace: Boolean,
        current: ByteArray?,
        archive: ByteArray?
    ): ByteArray? = if (replace) archive else current ?: archive

    fun plan(
        replace: Boolean,
        existingUpdatedAt: Map<String, Long>,
        existingStorageIds: Map<String, String>,
        archiveUpdatedAt: Map<String, Long>,
        archiveFileIds: Set<String>,
        archiveThumbIds: Set<String>,
        liveFilenames: Set<String>
    ): RestoreFilePlan {
        val winners = archiveWinners(existingUpdatedAt, archiveUpdatedAt, replace)
        val keepLive = if (replace) {
            emptySet()
        } else {
            existingUpdatedAt.keys
                .asSequence()
                .filter { it !in winners }
                .mapNotNull { existingStorageIds[it] }
                .flatMap { storageId ->
                    sequenceOf(
                        ItemStorage.fileName(storageId, "bin"),
                        ItemStorage.fileName(storageId, "thumb")
                    )
                }
                .filter { it in liveFilenames }
                .toSet()
        }
        val takeArchive = winners.asSequence().flatMap { id ->
            buildList {
                if (id in archiveFileIds) add(ItemStorage.fileName(id, "bin"))
                if (id in archiveThumbIds) add(ItemStorage.fileName(id, "thumb"))
            }.asSequence()
        }.toSet()
        return RestoreFilePlan(winners, keepLive, takeArchive)
    }

    /**
     * Builds the replacement vault directory from the selected sources. The live directory
     * is only read; a failure leaves it untouched and cleanup is the caller's existing
     * staged-only rollback.
     */
    fun materialize(
        liveDir: File,
        stagedDir: File,
        targetDir: File,
        plan: RestoreFilePlan
    ) {
        if (targetDir.exists()) targetDir.deleteRecursively()
        targetDir.mkdirs()
        plan.keepLiveFilenames.forEach { name ->
            val source = File(liveDir, name)
            if (source.exists()) copyFile(source, File(targetDir, name))
        }
        plan.takeArchiveFilenames.forEach { name ->
            val source = File(stagedDir, name)
            check(source.exists()) { "A file attached to this backup is missing" }
            copyFile(source, File(targetDir, name))
        }
    }

    private fun copyFile(source: File, target: File) {
        target.parentFile?.mkdirs()
        source.inputStream().use { input ->
            target.outputStream().use { output -> input.copyTo(output) }
        }
    }
}
