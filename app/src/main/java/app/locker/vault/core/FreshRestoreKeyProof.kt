package app.locker.vault.core

import java.util.concurrent.ConcurrentHashMap

/** Receipt is written in the same synchronous transaction as the wrapped key material. */
internal class FreshRestoreKeyProof {
    // A failed SharedPreferences commit can still update its process-wide in-memory cache.
    // Do not accept a matching value from that cache after a false result or an exception.
    private val uncertainWrites = ConcurrentHashMap.newKeySet<String>()

    fun persist(attempt: String, commit: () -> Boolean) {
        require(isAttemptId(attempt))
        check(uncertainWrites.add(attempt)) { "Restored vault key storage was not confirmed" }
        check(commit()) { "Could not confirm that the restored vault key was saved" }
        uncertainWrites.remove(attempt)
    }

    fun accepts(attempt: String, storedAttempt: String?, hasCompleteMaterial: Boolean): Boolean =
        isAttemptId(attempt) && attempt == storedAttempt &&
            attempt !in uncertainWrites && hasCompleteMaterial

    companion object {
        private val attemptPattern = Regex("[0-9a-f]{8}-[0-9a-f]{4}-4[0-9a-f]{3}-[89ab][0-9a-f]{3}-[0-9a-f]{12}")

        fun isAttemptId(attempt: String): Boolean = attemptPattern.matches(attempt)
    }
}
