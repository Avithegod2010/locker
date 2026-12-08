package app.locker.vault

import app.locker.vault.core.RestoreJournal
import app.locker.vault.core.RestorePhase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RestoreJournalTest {
    @Test
    fun stagedJournalIsDiscardableNotRollback() {
        val journal = RestoreJournal.create("fresh_install", 100L)
        assertEquals(RestorePhase.STAGED, journal.phase)
        assertTrue(journal.needsRecovery)
        assertFalse(journal.needsRollback)
    }

    @Test
    fun swappedPhasesRequireRollback() {
        assertTrue(RestoreJournal.at("same_vault_merge", RestorePhase.DB_SWAPPED).needsRollback)
        assertTrue(RestoreJournal.at("same_vault_replace", RestorePhase.FILES_SWAPPED).needsRollback)
        assertFalse(RestoreJournal.at("same_vault_merge", RestorePhase.COMMITTED).needsRollback)
    }

    @Test
    fun committedJournalNeedsNoRecovery() {
        val journal = RestoreJournal.at("same_vault_replace", RestorePhase.COMMITTED)
        assertFalse(journal.needsRecovery)
    }

    @Test
    fun journalRoundTrips() {
        val original = RestoreJournal.at("same_vault_merge", RestorePhase.DB_SWAPPED, 1234L)
        val parsed = RestoreJournal.fromJson(original.toJson())
        assertEquals(original, parsed)
    }

    @Test
    fun malformedJournalIsRejected() {
        assertNull(RestoreJournal.fromJson("not json"))
        assertNull(RestoreJournal.fromJson("""{"version":99,"operation":"x","phase":"staged"}"""))
        assertNull(RestoreJournal.fromJson("""{"version":1,"operation":"x","phase":"bogus"}"""))
    }

    @Test
    fun journalNeverContainsVaultContent() {
        val json = RestoreJournal.at("fresh_install", RestorePhase.FILES_SWAPPED).toJson()
        assertFalse(json.contains("password", ignoreCase = true))
        assertFalse(json.contains("recovery", ignoreCase = true))
        assertFalse(json.contains("/data/"))
    }
}
