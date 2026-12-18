package app.locker.vault.data

import java.util.concurrent.atomic.AtomicLong

/** Even generations are writable; entry and exit invalidate queued work. */
internal class VaultRepositoryWriteFence {
    private val generation = AtomicLong()

    fun epoch(): Long = generation.get()

    fun stableEpoch(): Long? = epoch().takeIf { it % 2 == 0L }

    fun isCurrent(epoch: Long): Boolean = epoch % 2 == 0L && epoch == generation.get()

    fun enterRestore() { generation.incrementAndGet() }

    fun exitRestore() { generation.incrementAndGet() }
}

internal sealed interface AutofillSaveTarget {
    data object Skip : AutofillSaveTarget
    data object Create : AutofillSaveTarget
    data class Update(val item: VaultItem) : AutofillSaveTarget
}

/** Deterministic edit rules. The repository supplies rows read under its mutex. */
internal object VaultRepositoryEdits {
    fun nextEditTime(previous: Long, now: Long): Long =
        maxOf(now, if (previous == Long.MAX_VALUE) previous else previous + 1L)

    fun applyDraft(current: VaultItem, draft: VaultItem, now: Long): VaultItem {
        check(
            current.id == draft.id && current.createdAt == draft.createdAt &&
                current.updatedAt == draft.updatedAt && current.deletedAt == null &&
                current.archivedAt == draft.archivedAt
        ) { "Item changed. Reopen it before saving." }
        val upgradedVideo = current.type == VaultType.FILE && draft.type == VaultType.VIDEO &&
            current.mimeType.startsWith("video/")
        check(current.type == draft.type || upgradedVideo) { "Item type changed. Reopen it before saving." }
        // Only editable fields come from the draft. In particular, ciphertext
        // keys, hashes, thumbnails and history always come from the DB row.
        return current.copy(
            type = draft.type,
            title = draft.title,
            body = draft.body,
            username = draft.username,
            password = draft.password,
            location = draft.location,
            website = draft.website,
            otpSecret = draft.otpSecret,
            ocrText = draft.ocrText,
            favorite = draft.favorite,
            tags = draft.tags,
            fields = draft.fields,
            collectionIds = draft.collectionIds,
            expiresAt = draft.expiresAt,
            requireBiometric = draft.requireBiometric,
            updatedAt = nextEditTime(current.updatedAt, now)
        )
    }

    fun autofillTarget(
        current: List<VaultItem>,
        username: String,
        matches: (VaultItem) -> Boolean,
        isProtected: (VaultItem) -> Boolean
    ): AutofillSaveTarget {
        val matching = current.asSequence()
            .filter { it.type == VaultType.SECRET && it.deletedAt == null }
            .filter { it.username.equals(username, ignoreCase = true) && matches(it) }
            .take(2)
            .toList()
        if (matching.isEmpty()) return AutofillSaveTarget.Create
        val item = matching.singleOrNull() ?: return AutofillSaveTarget.Skip
        return if (isProtected(item)) AutofillSaveTarget.Skip else AutofillSaveTarget.Update(item)
    }
}
