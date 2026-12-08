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
    COMMITTED("committed");

    companion object {
        fun from(value: String?): RestorePhase? = values().firstOrNull { it.value == value }
    }
}

data class RestoreJournal(
    val version: Int,
    val operation: String,
    val phase: RestorePhase,
    val createdAt: Long
) {
    /** True when the original vault has been moved aside and must be restored on failure. */
    val needsRollback: Boolean
        get() = phase == RestorePhase.DB_SWAPPED || phase == RestorePhase.FILES_SWAPPED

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
        .toString()

    companion object {
        const val VERSION = 1

        fun create(operation: String, now: Long = System.currentTimeMillis()): RestoreJournal =
            RestoreJournal(VERSION, operation, RestorePhase.STAGED, now)

        fun at(operation: String, phase: RestorePhase, now: Long = System.currentTimeMillis()): RestoreJournal =
            RestoreJournal(VERSION, operation, phase, now)

        fun fromJson(value: String): RestoreJournal? = try {
            val json = JSONObject(value)
            val version = json.optInt("version", -1)
            val phase = RestorePhase.from(json.optString("phase"))
            val operation = json.optString("operation")
            if (version != VERSION || phase == null || operation.isBlank()) null
            else RestoreJournal(version, operation, phase, json.optLong("createdAt", 0L))
        } catch (_: Exception) {
            null
        }
    }
}
