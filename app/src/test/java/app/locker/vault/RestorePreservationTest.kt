package app.locker.vault.data

import app.locker.vault.core.Crypto
import app.locker.vault.core.RestoreJournal
import app.locker.vault.core.RestorePhase
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertSame
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder
import java.io.ByteArrayOutputStream
import java.io.File
import java.io.IOException

class RestorePreservationTest {
    @get:Rule val temp = TemporaryFolder()

    @Test
    fun `winner keeps both encrypted files from its own version with live winning a tie`() {
        val aad = "dummy same-id content".toByteArray()
        val oldKey = Crypto.randomBytes(32)
        val newKey = Crypto.randomBytes(32)
        val oldBody = Crypto.encrypt(oldKey, "old media".toByteArray(), aad)
        val newBody = Crypto.encrypt(newKey, "new media".toByteArray(), aad)
        val oldThumb = Crypto.encrypt(oldKey, "old thumb".toByteArray(), aad)
        val newThumb = Crypto.encrypt(newKey, "new thumb".toByteArray(), aad)
        val old = ItemRow("same-id", "PHOTO", 0L, 1L, null, oldKey)
        val new = ItemRow("same-id", "PHOTO", 0L, 2L, null, newKey)

        fun verifyPair(live: ItemRow, archived: ItemRow, expected: RestoreItemSource, liveNewer: Boolean) {
            val selected = selectRestoreItems(listOf(live), listOf(archived), merge = true).single()
            val liveBlobs = if (liveNewer) newBody to newThumb else oldBody to oldThumb
            val archiveBlobs = if (liveNewer) oldBody to oldThumb else newBody to newThumb
            val (body, thumb) = if (selected.source == RestoreItemSource.LIVE) liveBlobs else archiveBlobs
            assertEquals(expected, selected.source)
            assertEquals("new media", String(requireNotNull(Crypto.decrypt(selected.row.payload, body, aad))))
            assertEquals("new thumb", String(requireNotNull(Crypto.decrypt(selected.row.payload, thumb, aad))))
            assertNull(Crypto.decrypt(selected.row.payload, oldBody, aad))
            assertNull(Crypto.decrypt(selected.row.payload, oldThumb, aad))
        }
        verifyPair(new, old, RestoreItemSource.LIVE, liveNewer = true)
        verifyPair(old, new, RestoreItemSource.ARCHIVE, liveNewer = false)
        assertEquals(RestoreItemSource.LIVE, selectRestoreItems(listOf(new), listOf(old.copy(updatedAt = 2L)), true).single().source)
        assertEquals(RestoreItemSource.ARCHIVE, selectRestoreItems(listOf(new), listOf(old), merge = false).single().source)
    }

    @Test
    fun `summary counts only successfully staged archive media, not retained live files`() {
        val liveNewer = ItemRow("same-id", "PHOTO", 0L, 3L, null, byteArrayOf(1))
        val archiveOlder = liveNewer.copy(updatedAt = 1L)
        val archiveOnly = archiveOlder.copy(id = "different-id")
        val selected = selectRestoreItems(listOf(liveNewer), listOf(archiveOlder, archiveOnly), merge = true)
        val staged = mutableListOf<Pair<RestoreItemSource, Boolean>>()
        val count = selected.sumOf { (_, source) ->
            stageRestoreBlobs(source, hasBody = true, hasThumbnail = true) { staged += source to it }
        }
        assertEquals(2, count)
        assertEquals(
            listOf(
                RestoreItemSource.LIVE to false, RestoreItemSource.LIVE to true,
                RestoreItemSource.ARCHIVE to false, RestoreItemSource.ARCHIVE to true
            ),
            staged
        )
        assertEquals(0, stageRestoreBlobs(RestoreItemSource.ARCHIVE, false, false) {
            error("An item without media should not stage a blob")
        })
    }

    @Test
    fun `cleanup retries a committed stage without treating it as a new restore`() {
        val stage = temp.newFolder("committed")
        val unfinished = File(stage, "source.locker").apply { writeText("synthetic staging bytes") }
        val installed = temp.newFile("installed").apply { writeText("synthetic live bytes") }
        val journalFile = File(stage, "journal.json")
        val journal = RestoreJournal.at("same_vault_replace", RestorePhase.COMMITTED, 20L)
        RestoreFileOps.writeJournal(journalFile, journal)

        val pending = RestoreFileOps.committedCleanupPending {
            RestoreFileOps.clearStaging(stage, journalFile) { child ->
                if (child == unfinished) false else child.deleteRecursively()
            }
        }
        assertTrue(pending)
        assertEquals(journal, RestoreFileOps.readJournal(journalFile, rollbackCopiesExist = false))
        assertTrue(unfinished.exists())
        assertEquals("synthetic live bytes", installed.readText())

        assertFalse(RestoreFileOps.committedCleanupPending { RestoreFileOps.clearStaging(stage, journalFile) })
        assertTrue(stage.listFiles()!!.isEmpty())
        assertEquals("synthetic live bytes", installed.readText())
    }

    @Test
    fun `cleanup failure preserves the original validation error as the cause`() {
        val validation = IllegalArgumentException("Backup did not pass validation")
        val cleanup = IOException("Cannot clear temporary files")
        val reported = restoreFailureWithRecoveryError(validation, cleanup)
        assertSame(validation, reported.cause)
        assertSame(cleanup, reported.suppressed.single())
    }

    @Test
    fun `only merge falls back to live encrypted profile for old archives`() {
        val live = byteArrayOf(1, 2)
        val archived = byteArrayOf(3, 4)
        assertArrayEquals(live, selectRestoreProfile(null, live, merge = true))
        assertArrayEquals(archived, selectRestoreProfile(archived, live, merge = true))
        assertNull(selectRestoreProfile(null, live, merge = false))
    }

    @Test
    fun `missing or malformed journal preserves rollback data and blocks new restore`() {
        val staging = temp.newFolder("staging")
        val backup = File(staging, "backup_vault.db").apply { writeText("dummy old database") }
        val journal = File(staging, "journal.json")
        assertNull(RestoreFileOps.readJournal(journal, rollbackCopiesExist = false))
        assertTrue(runCatching { RestoreFileOps.readJournal(journal, rollbackCopiesExist = true) }.exceptionOrNull() is RestoreRecoveryRequired)
        journal.writeText("damaged journal")
        assertTrue(runCatching { RestoreFileOps.readJournal(journal, rollbackCopiesExist = true) }.exceptionOrNull() is RestoreRecoveryRequired)
        assertEquals("dummy old database", backup.readText())

        val good = RestoreJournal.at("same_vault_merge", RestorePhase.FILES_SWAPPED, 10L)
        RestoreFileOps.writeJournal(journal, good)
        assertEquals(good, RestoreFileOps.readJournal(journal, rollbackCopiesExist = true))
    }

    @Test
    fun `legacy swapped journals are blocked without deleting any backup`() {
        val legacy = temp.newFolder("legacy")
        val backup = File(legacy, "backup_vault.db").apply { writeText("possibly another vault") }
        val journal = File(legacy, "journal.json")
        val old = RestoreJournal.at("same_vault_replace", RestorePhase.DB_SWAPPED, 20L)
        RestoreFileOps.writeJournal(journal, old)
        assertTrue(runCatching { RestoreFileOps.requireSafeLegacyStage(legacy) }.exceptionOrNull() is RestoreRecoveryRequired)
        assertEquals("possibly another vault", backup.readText())
        assertEquals(old, RestoreFileOps.readJournal(journal, rollbackCopiesExist = true))

        // A committed legacy journal requires no guessing or rollback, but is still not deleted.
        RestoreFileOps.writeJournal(journal, old.copy(phase = RestorePhase.COMMITTED))
        RestoreFileOps.requireSafeLegacyStage(legacy)
        assertTrue(backup.exists())
    }

    @Test
    fun `failed commit promotion does not clean the verified archive copy`() {
        val stage = temp.newFolder("fresh-pending")
        val source = File(stage, "source.locker").apply { writeText("synthetic encrypted archive bytes") }
        val journalFile = File(stage, "journal.json")
        val pending = RestoreJournal.at(
            "fresh_install", RestorePhase.FRESH_KEY_PENDING,
            freshKeyAttempt = "a72e7b88-c7fb-4ec6-a556-7317b0b5b337" // gitleaks:allow (synthetic UUID fixture)
        )
        RestoreFileOps.writeJournal(journalFile, pending)
        var cleanupCalled = false
        fun finish(promote: () -> Unit) = RestoreFileOps.committedCleanupPending {
            promote()
            cleanupCalled = true
            RestoreFileOps.clearStaging(stage, journalFile)
        }
        assertTrue(finish { throw IOException("fake journal fsync failure") })
        assertFalse(cleanupCalled)
        assertEquals(pending, RestoreFileOps.readJournal(journalFile, rollbackCopiesExist = false))
        assertTrue(source.isFile)
        assertFalse(finish { RestoreFileOps.writeJournal(journalFile, pending.copy(phase = RestorePhase.COMMITTED)) })
        assertTrue(cleanupCalled)
        assertFalse(source.exists())
    }

    @Test
    fun `old fresh marker without receipt is preserved even at committed phase`() {
        val stage = temp.newFolder("legacy-fresh-committed")
        val source = File(stage, "source.locker").apply { writeText("synthetic encrypted archive bytes") }
        val journal = RestoreJournal.at("fresh_install", RestorePhase.COMMITTED)
        val journalFile = File(stage, "journal.json")
        RestoreFileOps.writeJournal(journalFile, journal)
        assertTrue(runCatching { RestoreFileOps.requireSafeLegacyStage(stage) }.exceptionOrNull() is RestoreRecoveryRequired)
        assertTrue(source.isFile)
        assertEquals(journal, RestoreFileOps.readJournal(journalFile, rollbackCopiesExist = false))
    }

    @Test
    fun `failed publish restores displaced live directory and keeps prepared copy for retry`() {
        val live = temp.newFolder("live")
        val candidate = temp.newFolder("candidate")
        val displaced = File(temp.root, "displaced")
        File(live, "media.bin").writeText("original")
        File(candidate, "media.bin").writeText("replacement")
        val failure = runCatching {
            RestoreFileOps.replaceDirectory(candidate, live, displaced) { from, to ->
                if (from == candidate) throw IOException("synthetic disk error")
                RestoreFileOps.atomicReplace(from, to)
            }
        }.exceptionOrNull()
        assertTrue(failure is IOException)
        assertEquals("original", File(live, "media.bin").readText())
        assertEquals("replacement", File(candidate, "media.bin").readText())
        assertFalse(displaced.exists())
    }

    @Test
    fun `failed recovery attempt retains displaced and prepared copies`() {
        val live = temp.newFolder("live")
        val candidate = temp.newFolder("candidate")
        val displaced = File(temp.root, "displaced")
        File(live, "media.bin").writeText("original")
        File(candidate, "media.bin").writeText("replacement")
        assertTrue(runCatching {
            RestoreFileOps.replaceDirectory(candidate, live, displaced) { from, to ->
                if (from != live) throw IOException("synthetic second disk error")
                RestoreFileOps.atomicReplace(from, to)
            }
        }.isFailure)
        assertEquals("original", File(displaced, "media.bin").readText())
        assertEquals("replacement", File(candidate, "media.bin").readText())
    }

    @Test
    fun `wire size bounds check exact cap and reject next byte on read and write`() {
        assertArrayEquals(byteArrayOf(1, 2), ArchiveSizePolicy.input(byteArrayOf(1, 2).inputStream(), 2).readBytes())
        assertTrue(runCatching {
            ArchiveSizePolicy.input(byteArrayOf(1, 2, 3).inputStream(), 2).readBytes()
        }.exceptionOrNull() is ArchiveSizeExceeded)
        val destination = ByteArrayOutputStream()
        val bounded = ArchiveSizePolicy.output(destination, 2)
        bounded.write(byteArrayOf(1, 2))
        assertTrue(runCatching { bounded.write(3) }.exceptionOrNull() is ArchiveSizeExceeded)
        assertArrayEquals(byteArrayOf(1, 2), destination.toByteArray())
    }
}
