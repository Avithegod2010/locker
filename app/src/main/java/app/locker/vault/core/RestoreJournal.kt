package app.locker.vault.core

import org.json.JSONObject

/**
 * Plain-text, non-sensitive journal for an in-progress restore. It records *where* a restore
 * stopped, never what it restored: no item ids, titles, passwords, paths or file contents.
 *
 * A restore is a swap of two directories and one SQLite file. Those are separate filesystem
 * operations, so a SQLite transaction alone cannot protect them. The journal lets the next
 * launch either finish a half-done swap or roll it back instead of silently leaving a mix of
 * old and new files.
 */
enum class RestorePhase(val value: String) {
    STAGED("staged"),
    DB_SWAPPED("db_swapped"),
    FILES_SWAPPED("files_swapped"),
    FRESH_KEY_PENDING("fresh_key_pending"),
    COMMITTED("committed");

    companion object {
        fun from(value: String?): RestorePhase? = values().firstOrNull { it.value == value }
    }
}

enum class RestoreRecoveryAction {
    CLEAN_STAGING,
    DELETE_STAGING,
    DISCARD_FRESH_INSTALL,
    VERIFY_FRESH_KEY,
    RESTORE_DB_BACKUP,
    RESTORE_FILE_BACKUP
}

/** Pure decision table for recovering from an interrupted or failed restore. */
object RestoreRecovery {
    fun actionFor(journal: RestoreJournal?): RestoreRecoveryAction {
        if (journal == null) return RestoreRecoveryAction.CLEAN_STAGING
        return when {
            journal.operation == "fresh_install" &&
                journal.phase in setOf(RestorePhase.FILES_SWAPPED, RestorePhase.FRESH_KEY_PENDING, RestorePhase.COMMITTED) ->
                RestoreRecoveryAction.VERIFY_FRESH_KEY
            journal.phase == RestorePhase.STAGED -> RestoreRecoveryAction.DELETE_STAGING
            !journal.needsRecovery -> RestoreRecoveryAction.DELETE_STAGING
            journal.operation == "fresh_install" -> RestoreRecoveryAction.DISCARD_FRESH_INSTALL
            journal.phase == RestorePhase.DB_SWAPPED -> RestoreRecoveryAction.RESTORE_DB_BACKUP
            journal.phase == RestorePhase.FILES_SWAPPED -> RestoreRecoveryAction.RESTORE_FILE_BACKUP
            else -> RestoreRecoveryAction.DELETE_STAGING
        }
    }

    /**
     * Recovery for the raw journal file. A journal that exists but cannot be parsed is an
     * unknown phase, not proof that no rollback copy is needed: if rollback copies are
     * present, restore them instead of deleting the only pre-restore database/files.
     */
    fun actionForRaw(
        raw: String?,
        journalPresent: Boolean,
        hasRollbackCopies: Boolean
    ): RestoreRecoveryAction {
        if (!journalPresent) return RestoreRecoveryAction.CLEAN_STAGING
        val parsed = RestoreJournal.fromJson(raw.orEmpty())
        if (parsed == null) {
            return if (hasRollbackCopies) {
                RestoreRecoveryAction.RESTORE_FILE_BACKUP
            } else {
                RestoreRecoveryAction.DELETE_STAGING
            }
        }
        return actionFor(parsed)
    }
}

/**
 * A coroutine cancellation is not a failed restore. Treating it as one is what caused fresh
 * installs to roll back and return to the welcome screen when the screen left composition.
 */
object RestoreFailurePolicy {
    fun shouldDiscardFreshInstall(failure: Throwable): Boolean =
        failure !is kotlinx.coroutines.CancellationException
}

data class RestoreJournal(
    val version: Int,
    val operation: String,
    val phase: RestorePhase,
    val createdAt: Long,
    /** Random non-secret receipt ID; never serializes the key, password or recovery code. */
    val freshKeyAttempt: String? = null
) {
    /** True when the original vault has been moved aside and must be restored on failure. */
    val needsRollback: Boolean
        get() = phase == RestorePhase.DB_SWAPPED || phase == RestorePhase.FILES_SWAPPED ||
            phase == RestorePhase.FRESH_KEY_PENDING

    /**
     * True when a crash could have left the live vault inconsistent. A staged-only journal is
     * harmless and can be discarded; anything past that point needs recovery.
     */
    val needsRecovery: Boolean get() = phase != RestorePhase.COMMITTED

    fun toJson(): String = JSONObject()
        .put("version", VERSION)
        .put("operation", operation)
        .put("phase", phase.value)
        .put("createdAt", createdAt)
        .put("freshKeyAttempt", freshKeyAttempt)
        .toString()

    companion object {
        const val VERSION = 1

        fun create(operation: String, now: Long = System.currentTimeMillis()): RestoreJournal =
            RestoreJournal(VERSION, operation, RestorePhase.STAGED, now)

        fun at(
            operation: String,
            phase: RestorePhase,
            now: Long = System.currentTimeMillis(),
            freshKeyAttempt: String? = null
        ): RestoreJournal = RestoreJournal(VERSION, operation, phase, now, freshKeyAttempt)

        fun fromJson(value: String): RestoreJournal? = try {
            val json = JSONObject(value)
            val version = json.optInt("version", -1)
            val phase = RestorePhase.from(json.optString("phase"))
            val operation = json.optString("operation")
            val attempt = json.optString("freshKeyAttempt").takeIf { it.isNotEmpty() }
            val validAttempt = when {
                attempt != null -> FreshRestoreKeyProof.isAttemptId(attempt) &&
                    operation == "fresh_install" &&
                    (phase == RestorePhase.FRESH_KEY_PENDING || phase == RestorePhase.COMMITTED)
                else -> phase != RestorePhase.FRESH_KEY_PENDING
            }
            if (version != VERSION || phase == null || operation.isBlank() || !validAttempt) null
            else RestoreJournal(version, operation, phase, json.optLong("createdAt", 0L), attempt)
        } catch (_: Exception) {
            null
        }
    }
}
