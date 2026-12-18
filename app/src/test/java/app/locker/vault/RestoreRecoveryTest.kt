package app.locker.vault

import app.locker.vault.core.RestoreFailurePolicy
import app.locker.vault.core.RestoreJournal
import app.locker.vault.core.RestorePhase
import app.locker.vault.core.RestoreRecovery
import app.locker.vault.core.RestoreRecoveryAction
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.NonCancellable
import kotlinx.coroutines.cancelAndJoin
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withContext
import kotlinx.coroutines.yield
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/** Regression tests for interrupted/failed/cancelled restore handling. */
class RestoreRecoveryTest {

    @Test
    fun `missing journal just cleans staging`() {
        assertEquals(RestoreRecoveryAction.CLEAN_STAGING, RestoreRecovery.actionFor(null))
    }

    @Test
    fun `interrupted fresh install discards only known pre-key DB writes`() {
        fun action(phase: RestorePhase) = RestoreRecovery.actionFor(RestoreJournal.at("fresh_install", phase))
        assertEquals(RestoreRecoveryAction.DELETE_STAGING, action(RestorePhase.STAGED))
        assertEquals(RestoreRecoveryAction.DISCARD_FRESH_INSTALL, action(RestorePhase.DB_SWAPPED))
        for (phase in listOf(RestorePhase.FILES_SWAPPED, RestorePhase.FRESH_KEY_PENDING, RestorePhase.COMMITTED)) {
            assertEquals(RestoreRecoveryAction.VERIFY_FRESH_KEY, action(phase))
        }
    }

    @Test
    fun `interrupted same-vault restore rolls back the right copy`() {
        assertEquals(
            RestoreRecoveryAction.DELETE_STAGING,
            RestoreRecovery.actionFor(RestoreJournal.at("same_vault_merge", RestorePhase.STAGED))
        )
        assertEquals(
            RestoreRecoveryAction.RESTORE_DB_BACKUP,
            RestoreRecovery.actionFor(RestoreJournal.at("same_vault_replace", RestorePhase.DB_SWAPPED))
        )
        assertEquals(
            RestoreRecoveryAction.RESTORE_FILE_BACKUP,
            RestoreRecovery.actionFor(RestoreJournal.at("same_vault_merge", RestorePhase.FILES_SWAPPED))
        )
        assertEquals(
            RestoreRecoveryAction.DELETE_STAGING,
            RestoreRecovery.actionFor(RestoreJournal.at("same_vault_merge", RestorePhase.COMMITTED))
        )
    }

    @Test
    fun `failed restore rolls back fresh install but cancellation does not`() {
        assertTrue(RestoreFailurePolicy.shouldDiscardFreshInstall(IllegalStateException("disk full")))
        assertFalse(RestoreFailurePolicy.shouldDiscardFreshInstall(CancellationException("screen left")))
    }

    @Test
    fun `cancelling the caller during commit does not roll back a committed restore`() = runBlocking {
        var rolledBack = false
        var committed = false
        val job = launch {
            try {
                // Mirrors RestoreCoordinator.restore: the commit runs under NonCancellable.
                withContext(NonCancellable) {
                    delay(40)
                    committed = true
                }
            } catch (t: Throwable) {
                if (RestoreFailurePolicy.shouldDiscardFreshInstall(t)) {
                    rolledBack = true
                }
            }
        }
        yield()
        job.cancelAndJoin()
        assertTrue("commit should finish even after caller cancellation", committed)
        assertFalse("cancellation must never discard an adopted vault", rolledBack)
    }
}
