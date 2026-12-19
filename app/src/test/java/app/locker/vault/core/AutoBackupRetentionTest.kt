package app.locker.vault.core

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertNull
import org.junit.Test

class AutoBackupRetentionTest {
    private val folder = "content://fixture/tree/old"

    private fun document(n: Int) = AutoBackupDocument(
        "content://fixture/document/$n", "Locker-backup-$n.locker", bytes = 100L + n, modifiedAt = n.toLong()
    )

    private fun receipts(vararg documents: AutoBackupDocument) =
        documents.map { checkNotNull(it.receipt(folder)) }.toSet()

    @Test
    fun `rotation keeps the just verified snapshot even if provider time is older`() {
        val latest = document(1)
        val olderCopy = document(2)
        val newestTimestamp = document(3)
        assertEquals(listOf(olderCopy), AutoBackupRetention.candidates(
            folder, latest, receipts(latest, olderCopy, newestTimestamp),
            listOf(newestTimestamp, olderCopy, latest), keep = 2
        ))
    }

    @Test
    fun `same display name in another folder is not a verified receipt`() {
        val newFolder = "content://fixture/tree/new"
        val latest = document(4)
        val retained = document(3)
        val sameName = document(1)
        val tracked = receipts(sameName) + setOf(latest.receipt(newFolder)!!, retained.receipt(newFolder)!!)
        assertEquals(emptyList<AutoBackupDocument>(), AutoBackupRetention.candidates(
            newFolder, latest, tracked, listOf(sameName, retained, latest), keep = 2
        ))
    }

    @Test
    fun `legacy display names and copied documents are left alone`() {
        val latest = document(4)
        val kept = document(3)
        val older = document(2)
        val sameNameCopy = older.copy(uri = "content://fixture/document/copy")
        val legacy = document(1)
        assertEquals(listOf(older), AutoBackupRetention.candidates(
            folder, latest, receipts(latest, kept, older) + legacy.name,
            listOf(latest, legacy, older, sameNameCopy, kept), keep = 2
        ))
    }

    @Test
    fun `changed metadata can't authorize a prior deletion receipt`() {
        val latest = document(4)
        val kept = document(3)
        val older = document(1)
        val tracked = receipts(latest, kept, older)
        val mutations = listOf(older.copy(bytes = 0), older.copy(bytes = 999), older.copy(modifiedAt = 99))
        for (changed in mutations) {
            assertEquals(emptyList<AutoBackupDocument>(), AutoBackupRetention.candidates(
                folder, latest, tracked, listOf(latest, kept, changed), keep = 2
            ))
        }
    }

    @Test
    fun `missing fresh identity or provider listing prevents all pruning`() {
        val latest = document(4)
        val older = listOf(document(3), document(2), document(1))
        val prior = receipts(*older.toTypedArray())
        assertEquals(emptyList<AutoBackupDocument>(), AutoBackupRetention.candidates(
            folder, latest, prior, older + latest, keep = 2
        ))
        assertEquals(emptyList<AutoBackupDocument>(), AutoBackupRetention.candidates(
            folder, latest, prior + receipts(latest), older, keep = 2
        ))
        assertEquals(emptyList<AutoBackupDocument>(), AutoBackupRetention.candidates(
            folder, latest.copy(modifiedAt = 0), prior + receipts(latest), older + latest, keep = 2
        ))
    }

    @Test
    fun `duplicate provider rows cannot count toward the keep minimum`() {
        val latest = document(3)
        val duplicate = document(2)
        val older = document(1)
        assertEquals(emptyList<AutoBackupDocument>(), AutoBackupRetention.candidates(
            folder, latest, receipts(latest, duplicate, older), listOf(latest, duplicate, duplicate, older), keep = 2
        ))
    }

    @Test
    fun `an unavailable retained snapshot or higher keep limit makes planned deletion ineligible`() {
        val latest = document(3)
        val retained = document(2)
        val older = document(1)
        val all = listOf(latest, retained, older)
        val tracked = receipts(latest, retained, older)
        assertEquals(listOf(older), AutoBackupRetention.candidates(folder, latest, tracked, all, keep = 2))
        assertFalse(older in AutoBackupRetention.candidates(folder, latest, tracked, all - retained, keep = 2))
        assertFalse(older in AutoBackupRetention.candidates(folder, latest, tracked, all, keep = 3))
    }

    @Test
    fun `receipt requires real size modification time and identity`() {
        val valid = document(1)
        assertNull(valid.copy(uri = "").receipt(folder))
        assertNull(valid.copy(bytes = -1).receipt(folder))
        assertNull(valid.copy(modifiedAt = 0).receipt(folder))
        assertNull(valid.copy(name = "manually-exported.locker").receipt(folder))
        assertNull(valid.receipt(""))
        assertNotEquals(valid.receipt(folder), valid.copy(uri = "content://fixture/document/2").receipt(folder))
    }
}
