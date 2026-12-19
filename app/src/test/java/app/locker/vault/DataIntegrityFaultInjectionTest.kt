package app.locker.vault

import app.locker.vault.core.Crypto
import app.locker.vault.core.RestoreJournal
import app.locker.vault.core.RestorePhase
import app.locker.vault.core.RestoreRecovery
import app.locker.vault.core.RestoreRecoveryAction
import app.locker.vault.data.BlobReplacement
import app.locker.vault.data.DurableFiles
import app.locker.vault.data.ItemRow
import app.locker.vault.data.ItemStorage
import app.locker.vault.data.VaultItem
import app.locker.vault.data.VaultTree
import app.locker.vault.data.VaultType
import app.locker.vault.data.RestoreFilePlan
import app.locker.vault.data.RestoreFilePlanner
import java.io.File
import kotlinx.coroutines.runBlocking
import org.json.JSONObject
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.rules.TemporaryFolder

/** Fault-injection regressions for DATA-1, BACKUP-1 and BACKUP-2. */
class DataIntegrityFaultInjectionTest {
    @get:Rule val temp = TemporaryFolder()

    // ---------------- DATA-1: failed media replacement never deletes the live blob ----------------

    @Test
    fun `failed pointer commit removes only the staged blob and keeps original bytes`() = runBlocking {
        val dir = temp.newFolder("replace-fail")
        val oldBlob = File(dir, "old-item.bin").apply { writeText("original ciphertext") }
        val newBlob = File(dir, "fresh-blob.bin")
        val deleted = mutableListOf<String>()

        val failure = runCatching {
            BlobReplacement.commit(
                stage = { newBlob.writeText("new ciphertext") },
                commit = { error("database write failed") },
                cleanupStaged = { newBlob.delete(); deleted += "new" },
                deleteOld = { oldBlob.delete(); deleted += "old" }
            )
        }.exceptionOrNull()

        assertTrue(failure != null)
        assertTrue(oldBlob.exists())
        assertEquals("original ciphertext", oldBlob.readText())
        assertFalse(newBlob.exists())
        assertEquals(listOf("new"), deleted)
    }

    @Test
    fun `successful replacement commits new pointer before deleting old blob`() = runBlocking {
        val dir = temp.newFolder("replace-ok")
        val oldBlob = File(dir, "old-item.bin").apply { writeText("old") }
        val newBlob = File(dir, "fresh-blob.bin")
        val order = mutableListOf<String>()

        val result = BlobReplacement.commit(
            stage = { newBlob.writeText("new"); order += "stage" },
            commit = { order += "commit"; "ok" },
            cleanupStaged = { newBlob.delete(); order += "cleanup" },
            deleteOld = { oldBlob.delete(); order += "delete-old" }
        )

        assertEquals("ok", result)
        assertEquals(listOf("stage", "commit", "delete-old"), order)
        assertFalse(oldBlob.exists())
        assertEquals("new", newBlob.readText())
    }

    @Test
    fun `stage failure leaves old blob untouched`() = runBlocking {
        val dir = temp.newFolder("replace-stage-fail")
        val oldBlob = File(dir, "old-item.bin").apply { writeText("live") }
        val newBlob = File(dir, "fresh-blob.bin")
        var oldDeleted = false

        val failure = runCatching {
            BlobReplacement.commit(
                stage = { newBlob.writeText("partial"); error("disk full") },
                commit = { "never" },
                cleanupStaged = { newBlob.delete() },
                deleteOld = { oldDeleted = true; oldBlob.delete() }
            )
        }.exceptionOrNull()

        assertTrue(failure != null)
        assertTrue(oldBlob.exists())
        assertEquals("live", oldBlob.readText())
        assertFalse(newBlob.exists())
        assertFalse(oldDeleted)
    }

    @Test
    fun `old blob cleanup failure does not undo a committed replacement`() = runBlocking {
        val dir = temp.newFolder("replace-cleanup-fail")
        val newBlob = File(dir, "fresh-blob.bin").apply { writeText("new") }

        val result = BlobReplacement.commit(
            stage = { newBlob.writeText("new") },
            commit = { "committed" },
            cleanupStaged = { newBlob.delete() },
            deleteOld = { error("old blob is locked") }
        )

        assertEquals("committed", result)
        assertTrue(newBlob.exists())
    }

    @Test
    fun `replaced item keeps a fresh blob pointer and restore normalization renames it back`() {
        val master = Crypto.randomBytes(32)
        val originalPayload = JSONObject()
            .put("title", "Holiday")
            .put("blobId", "fresh-blob-123")
            .put("fileKey", "wrapped")
            .toString().toByteArray()
        val row = ItemRow(
            id = "item-1",
            type = "VIDEO",
            createdAt = 10,
            updatedAt = 20,
            deletedAt = null,
            payload = Crypto.encrypt(master, originalPayload, ItemStorage.itemAad("item-1", "VIDEO"))
        )

        assertEquals("fresh-blob-123", ItemStorage.storageIdOf(row, master))

        val normalized = ItemStorage.normalizeForRestore(row, master)
        assertEquals("item-1", ItemStorage.storageIdOf(normalized, master))
        val plain = Crypto.decrypt(master, normalized.payload, ItemStorage.itemAad("item-1", "VIDEO"))
        val json = JSONObject(String(plain!!, Charsets.UTF_8))
        assertEquals("Holiday", json.getString("title"))
        assertEquals("", json.getString("blobId"))
        assertEquals("wrapped", json.getString("fileKey"))
        assertNotEquals("fresh-blob-123", ItemStorage.storageId("item-1", json.getString("blobId")))

        assertEquals("item-1", ItemStorage.storageId("item-1", "../escape"))
        assertEquals("item-1", ItemStorage.storageId("item-1", "a/b"))
    }

    // ---------------- BACKUP-1: merge files follow the item row winner ----------------

    @Test
    fun `merge keeps live attachment when existing item row is newer than archive`() {
        val root = temp.newFolder("merge-existing-wins")
        val live = File(root, "live").apply { mkdirs() }
        val staged = File(root, "staged").apply { mkdirs() }
        val target = File(root, "target")
        val oldLive = File(live, "old-blob.bin").apply { writeText("newer live bytes") }
        File(staged, "item-1.bin").writeText("older archive bytes")

        val plan = RestoreFilePlanner.plan(
            replace = false,
            existingUpdatedAt = mapOf("item-1" to 200L),
            existingStorageIds = mapOf("item-1" to "old-blob"),
            archiveUpdatedAt = mapOf("item-1" to 100L),
            archiveFileIds = setOf("item-1"),
            archiveThumbIds = emptySet(),
            liveFilenames = setOf("old-blob.bin")
        )
        RestoreFilePlanner.materialize(live, staged, target, plan)

        assertTrue(plan.archiveWonItemIds.isEmpty())
        assertTrue(File(target, "old-blob.bin").exists())
        assertFalse(File(target, "item-1.bin").exists())
        assertEquals("newer live bytes", File(target, "old-blob.bin").readText())
        assertEquals("newer live bytes", oldLive.readText())
    }

    @Test
    fun `merge takes archive attachment only for items whose archive row wins`() {
        val root = temp.newFolder("merge-mixed")
        val live = File(root, "live").apply { mkdirs() }
        val staged = File(root, "staged").apply { mkdirs() }
        val target = File(root, "target")
        File(live, "old-a.bin").writeText("live A")
        File(live, "old-a.thumb").writeText("live A thumb")
        File(live, "old-b.bin").writeText("live B")
        File(live, "old-c.bin").writeText("live C")
        File(staged, "item-a.bin").writeText("archive older A")
        File(staged, "item-b.bin").writeText("archive newer B")
        File(staged, "item-b.thumb").writeText("archive newer B thumb")
        File(staged, "item-c.bin").writeText("archive older C")

        val plan = RestoreFilePlanner.plan(
            replace = false,
            existingUpdatedAt = mapOf("item-a" to 300L, "item-b" to 100L, "item-c" to 300L),
            existingStorageIds = mapOf(
                "item-a" to "old-a",
                "item-b" to "old-b",
                "item-c" to "old-c"
            ),
            archiveUpdatedAt = mapOf("item-a" to 200L, "item-b" to 400L, "item-c" to 200L),
            archiveFileIds = setOf("item-a", "item-b", "item-c"),
            archiveThumbIds = setOf("item-b"),
            liveFilenames = setOf(
                "old-a.bin", "old-a.thumb", "old-b.bin", "old-c.bin"
            )
        )
        RestoreFilePlanner.materialize(live, staged, target, plan)

        assertEquals(setOf("item-b"), plan.archiveWonItemIds)
        assertEquals("live A", File(target, "old-a.bin").readText())
        assertEquals("live A thumb", File(target, "old-a.thumb").readText())
        assertEquals("live C", File(target, "old-c.bin").readText())
        assertEquals("archive newer B", File(target, "item-b.bin").readText())
        assertEquals("archive newer B thumb", File(target, "item-b.thumb").readText())
        assertFalse(File(target, "old-b.bin").exists())
        assertFalse(File(target, "item-a.bin").exists())
        assertFalse(File(target, "item-c.bin").exists())
    }

    @Test
    fun `new archive item is added on merge alongside kept live attachments`() {
        val plan = RestoreFilePlanner.plan(
            replace = false,
            existingUpdatedAt = mapOf("live-item" to 500L),
            existingStorageIds = mapOf("live-item" to "live-item"),
            archiveUpdatedAt = mapOf("live-item" to 100L, "archived-item" to 50L),
            archiveFileIds = setOf("live-item", "archived-item"),
            archiveThumbIds = emptySet(),
            liveFilenames = setOf("live-item.bin")
        )
        assertEquals(setOf("archived-item"), plan.archiveWonItemIds)
        assertEquals(setOf("live-item.bin"), plan.keepLiveFilenames)
        assertEquals(setOf("archived-item.bin"), plan.takeArchiveFilenames)
    }

    @Test
    fun `replace restore takes only archive files`() {
        val plan = RestoreFilePlanner.plan(
            replace = true,
            existingUpdatedAt = mapOf("item-1" to 999L),
            existingStorageIds = mapOf("item-1" to "old-blob"),
            archiveUpdatedAt = mapOf("item-1" to 1L),
            archiveFileIds = setOf("item-1"),
            archiveThumbIds = emptySet(),
            liveFilenames = setOf("old-blob.bin")
        )
        assertTrue(plan.keepLiveFilenames.isEmpty())
        assertEquals(setOf("item-1.bin"), plan.takeArchiveFilenames)
    }

    @Test
    fun `missing staged archive file fails before touching live files`() {
        val root = temp.newFolder("merge-missing")
        val live = File(root, "live").apply { mkdirs() }
        val staged = File(root, "staged").apply { mkdirs() }
        val target = File(root, "target")
        File(live, "old-b.bin").writeText("live B")
        val plan = RestoreFilePlan(
            archiveWonItemIds = setOf("item-b"),
            keepLiveFilenames = emptySet(),
            takeArchiveFilenames = setOf("item-b.bin")
        )

        val failed = runCatching {
            RestoreFilePlanner.materialize(live, staged, target, plan)
        }.isFailure

        assertTrue(failed)
        assertTrue(File(live, "old-b.bin").exists())
        assertEquals("live B", File(live, "old-b.bin").readText())
    }

    @Test
    fun `merge profile keeps current bytes and only fills it when absent`() {
        val current = "current-profile".toByteArray()
        val archive = "archive-profile".toByteArray()
        assertArrayEquals(current, RestoreFilePlanner.restoredProfile(false, current, archive))
        assertArrayEquals(archive, RestoreFilePlanner.restoredProfile(false, null, archive))
        assertEquals(null, RestoreFilePlanner.restoredProfile(false, null, null))
        assertArrayEquals(archive, RestoreFilePlanner.restoredProfile(true, current, archive))
        assertEquals(null, RestoreFilePlanner.restoredProfile(true, current, null))
    }

    // ---------------- BACKUP-2: durable journal and conservative corrupt-journal recovery ----------------

    @Test
    fun `journal write failure before replace leaves the previous journal intact`() {
        val dir = temp.newFolder("journal")
        val journal = File(dir, "journal.json")
        val old = RestoreJournal.at("same_vault_merge", RestorePhase.DB_SWAPPED).toJson()
        DurableFiles.writeAtomically(journal, old.toByteArray())

        val failed = runCatching {
            DurableFiles.writeAtomically(
                journal,
                RestoreJournal.at("same_vault_merge", RestorePhase.FILES_SWAPPED)
                    .toJson().toByteArray(),
                beforeReplace = { error("power loss before rename") }
            )
        }.isFailure

        assertTrue(failed)
        assertEquals(old, journal.readText())
        val leftovers = dir.listFiles()?.filter { it.name.endsWith(".tmp") }.orEmpty()
        assertTrue(leftovers.isEmpty())
    }

    @Test
    fun `journal write replaces atomically and leaves no temp file`() {
        val dir = temp.newFolder("journal-ok")
        val journal = File(dir, "journal.json")
        DurableFiles.writeAtomically(journal, "first".toByteArray())

        var stagedBytes = ""
        DurableFiles.writeAtomically(journal, "second".toByteArray()) { temp ->
            stagedBytes = temp.readText()
            assertEquals("first", journal.readText())
        }

        assertEquals("second", stagedBytes)
        assertEquals("second", journal.readText())
        assertTrue(dir.listFiles()?.none { it.name.endsWith(".tmp") } == true)
    }

    @Test
    fun `corrupt journal with rollback copies restores them instead of discarding`() {
        assertEquals(
            RestoreRecoveryAction.RESTORE_FILE_BACKUP,
            RestoreRecovery.actionForRaw("{\"version\":1,\"phase\":", true, true)
        )
        assertEquals(
            RestoreRecoveryAction.RESTORE_FILE_BACKUP,
            RestoreRecovery.actionForRaw("", true, true)
        )
        assertEquals(
            RestoreRecoveryAction.DELETE_STAGING,
            RestoreRecovery.actionForRaw("not json", true, false)
        )
        assertEquals(
            RestoreRecoveryAction.CLEAN_STAGING,
            RestoreRecovery.actionForRaw(null, false, false)
        )
    }

    @Test
    fun `committed journal never rolls back even if cleanup left rollback copies`() {
        val raw = RestoreJournal.at("same_vault_replace", RestorePhase.COMMITTED).toJson()
        assertEquals(
            RestoreRecoveryAction.DELETE_STAGING,
            RestoreRecovery.actionForRaw(raw, true, true)
        )
    }

    @Test
    fun `every interrupted restore phase has a deterministic recovery action`() {
        val expected = mapOf(
            RestorePhase.STAGED to RestoreRecoveryAction.DELETE_STAGING,
            RestorePhase.DB_SWAPPED to RestoreRecoveryAction.RESTORE_DB_BACKUP,
            RestorePhase.FILES_SWAPPED to RestoreRecoveryAction.RESTORE_FILE_BACKUP,
            RestorePhase.COMMITTED to RestoreRecoveryAction.DELETE_STAGING
        )
        expected.forEach { (phase, action) ->
            val raw = RestoreJournal.at("same_vault_merge", phase).toJson()
            assertEquals(action, RestoreRecovery.actionForRaw(raw, true, true))
        }
    }

    @Test
    fun `vault tree descendants are recursive and cycle safe`() {
        fun item(id: String, parent: String) = VaultItem(
            id = id,
            type = VaultType.NOTE,
            title = id,
            parentId = parent
        )
        val items = listOf(
            item("root", ""),
            item("child", "root"),
            item("grand", "child"),
            item("other", ""),
            item("cycle", "cycle")
        )
        assertEquals(setOf("child", "grand"), VaultTree.descendants(items, listOf("root")))
        assertEquals(setOf("grand"), VaultTree.descendants(items, listOf("child")))
        assertTrue(VaultTree.descendants(items, listOf("missing")).isEmpty())
        assertEquals(setOf("cycle"), VaultTree.descendants(items, listOf("cycle")))
    }
}
