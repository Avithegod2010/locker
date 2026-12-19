package app.locker.vault.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertThrows
import org.junit.Assert.assertTrue
import org.junit.Test

class VaultRepositoryEditsTest {
    private val current = VaultItem(
        id = "fixture",
        type = VaultType.FILE,
        title = "Synthetic media",
        mimeType = "video/mp4",
        wrappedFileKey = "current-key-marker",
        contentHash = "current-hash-marker",
        hasThumbnail = true,
        createdAt = 100L,
        updatedAt = 300L
    )

    @Test fun rejectsOlderDraftAndDoesNotReopenDeletedItem() {
        assertThrows(IllegalStateException::class.java) {
            VaultRepositoryEdits.applyDraft(current, current.copy(updatedAt = 299L), 310L)
        }
        assertThrows(IllegalStateException::class.java) {
            VaultRepositoryEdits.applyDraft(current.copy(deletedAt = 305L), current, 310L)
        }
    }

    @Test fun editableDraftNeverReplacesCurrentMediaFacts() {
        val draft = current.copy(
            title = "New title",
            wrappedFileKey = "old-key-marker",
            contentHash = "old-hash-marker",
            mimeType = "old-type",
            hasThumbnail = false
        )
        val edited = VaultRepositoryEdits.applyDraft(current, draft, current.updatedAt)
        assertEquals("New title", edited.title)
        assertEquals(current.wrappedFileKey, edited.wrappedFileKey)
        assertEquals(current.contentHash, edited.contentHash)
        assertEquals(current.mimeType, edited.mimeType)
        assertTrue(edited.hasThumbnail)
        assertEquals(301L, edited.updatedAt)
    }

    @Test fun restoreInvalidatesWorkQueuedBeforeAndDuringIt() {
        val fence = VaultRepositoryWriteFence()
        val earlier = fence.epoch()
        assertTrue(fence.isCurrent(earlier))
        fence.enterRestore()
        val during = fence.epoch()
        assertFalse(fence.isCurrent(earlier))
        assertFalse(fence.isCurrent(during))
        fence.exitRestore()
        assertFalse(fence.isCurrent(earlier))
        assertFalse(fence.isCurrent(during))
        assertTrue(fence.isCurrent(fence.epoch()))
    }

    @Test fun autofillSaveOfferKeepsOriginalGenerationAcrossRestore() {
        val fence = VaultRepositoryWriteFence()
        val originalOffer = checkNotNull(fence.stableEpoch())
        assertTrue(fence.isCurrent(originalOffer))

        fence.enterRestore()
        assertNull(fence.stableEpoch())
        assertFalse(fence.isCurrent(originalOffer))
        fence.exitRestore()

        // Keep the generation from the offer rather than refreshing it after a wait.
        assertFalse(fence.isCurrent(originalOffer))
        val freshOffer = checkNotNull(fence.stableEpoch())
        assertTrue(fence.isCurrent(freshOffer))
    }

    @Test fun autofillUpdatesUniqueLiveLoginButNeverAmbiguousOrProtected() {
        val login = VaultItem(
            id = "synthetic-login",
            type = VaultType.SECRET,
            title = "Dummy",
            username = "Example",
            website = "example.test"
        )
        val unrelated = login.copy(id = "other-login", website = "other.test")
        val deleted = login.copy(id = "deleted-login", deletedAt = 1L)
        val sameSite = { item: VaultItem -> item.website == "example.test" }
        val notProtected = { _: VaultItem -> false }
        assertEquals(AutofillSaveTarget.Update(login), VaultRepositoryEdits.autofillTarget(
            listOf(unrelated, deleted, login), "example", sameSite, notProtected
        ))
        assertEquals(AutofillSaveTarget.Skip, VaultRepositoryEdits.autofillTarget(
            listOf(login, login.copy(id = "duplicate")), "example", sameSite, notProtected
        ))
        val protected = login.copy(requireBiometric = true)
        assertEquals(AutofillSaveTarget.Skip, VaultRepositoryEdits.autofillTarget(
            listOf(protected), "example", sameSite
        ) { it.requireBiometric })
        assertEquals(AutofillSaveTarget.Create, VaultRepositoryEdits.autofillTarget(
            listOf(unrelated, deleted), "example", sameSite, notProtected
        ))
    }
}
