package app.locker.vault.data

/**
 * Orders a media replacement so the live blob is never the failure point:
 * stage a brand-new blob, commit the database pointer to it, then delete the old blob.
 * Any failure before the commit removes only the staged blob; the old ciphertext stays
 * untouched and decryptable.
 */
internal object BlobReplacement {
    suspend fun <T> commit(
        stage: suspend () -> Unit,
        commit: suspend () -> T,
        cleanupStaged: () -> Unit,
        deleteOld: () -> Unit
    ): T {
        try {
            stage()
        } catch (t: Throwable) {
            runCatching { cleanupStaged() }
            throw t
        }
        val result = try {
            commit()
        } catch (t: Throwable) {
            runCatching { cleanupStaged() }
            throw t
        }
        // The new pointer is durable. A stale old blob is an orphan, never live data, so a
        // cleanup failure must not turn a successful replacement into a reported failure.
        runCatching { deleteOld() }
        return result
    }
}
