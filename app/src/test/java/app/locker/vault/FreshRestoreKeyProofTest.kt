package app.locker.vault

import app.locker.vault.core.FreshRestoreKeyProof
import app.locker.vault.core.RestoreJournal
import app.locker.vault.core.RestorePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.IOException

class FreshRestoreKeyProofTest {
    private val attempt = "a72e7b88-c7fb-4ec6-a556-7317b0b5b337"
    private val otherAttempt = "53e11747-04ef-49e9-b1d1-07bd523a5943"

    @Test
    fun `successful commit proves only a matching receipt with complete key material`() {
        val proof = FreshRestoreKeyProof()
        proof.persist(attempt) { true }
        assertTrue(proof.accepts(attempt, attempt, true))
        assertFalse(proof.accepts(attempt, attempt, false))
        assertFalse(proof.accepts(attempt, otherAttempt, true))
        assertFalse(proof.accepts(attempt, null, true))
    }

    @Test
    fun `false result cannot be proven by a matching in-memory receipt`() {
        val proof = FreshRestoreKeyProof()
        var cachedReceipt: String? = null
        assertTrue(runCatching {
            proof.persist(attempt) {
                cachedReceipt = attempt
                false
            }
        }.isFailure)
        assertFalse(proof.accepts(attempt, cachedReceipt, true))
        assertTrue(runCatching { proof.persist(attempt) { error("Cannot retry cached state") } }.isFailure)
        // A fresh process may prove ownership only by actually reading this receipt and
        // all wrapped material from the recovered preferences file.
        val afterRestart = FreshRestoreKeyProof()
        assertFalse(afterRestart.accepts(attempt, null, true))
        assertTrue(afterRestart.accepts(attempt, cachedReceipt, true))
    }

    @Test
    fun `thrown commit is unconfirmed until a fresh disk observation`() {
        val proof = FreshRestoreKeyProof()
        assertTrue(runCatching { proof.persist(attempt) { throw IOException("fake I/O error") } }.isFailure)
        assertFalse(proof.accepts(attempt, attempt, true))
        assertFalse(proof.accepts(attempt, null, false))
    }

    @Test
    fun `pending journal binds only a fresh operation to a well-formed receipt`() {
        val journal = RestoreJournal.at("fresh_install", RestorePhase.FRESH_KEY_PENDING, freshKeyAttempt = attempt)
        assertEquals(journal, RestoreJournal.fromJson(journal.toJson()))
        assertNull(RestoreJournal.fromJson(journal.copy(operation = "same_vault_replace").toJson()))
        assertNull(RestoreJournal.fromJson(journal.copy(freshKeyAttempt = null).toJson()))
        assertNull(RestoreJournal.fromJson(journal.copy(freshKeyAttempt = "not an opaque id").toJson()))
        val committed = journal.copy(phase = RestorePhase.COMMITTED)
        assertEquals(committed, RestoreJournal.fromJson(committed.toJson()))
    }
}
