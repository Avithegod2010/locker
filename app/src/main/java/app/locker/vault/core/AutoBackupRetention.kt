package app.locker.vault.core

/** The provider's observed document identity, not the name Locker requested at creation. */
internal data class AutoBackupDocument(
    val uri: String,
    val name: String,
    val bytes: Long,
    val modifiedAt: Long,
) {
    /** Missing provider metadata is not enough evidence to permit automatic deletion. */
    fun receipt(folderUri: String): String? {
        if (bytes <= 0 || modifiedAt <= 0 || !name.startsWith("Locker-backup-")) return null
        if (!folderUri.startsWith("content://") || !uri.startsWith("content://")) return null
        val parts = listOf(folderUri, uri, name, bytes.toString(), modifiedAt.toString())
        if (parts.any { it.any(Char::isISOControl) }) return null
        // Length-prefix fields because document IDs and names may contain separators.
        return parts.joinToString(separator = "", prefix = "v2:") { "${it.length}:$it" }
    }
}

/**
 * Retention can use only receipts from fully verified snapshots in this exact folder.
 * Old name-only records never authorize pruning; the user can review those files manually.
 */
internal object AutoBackupRetention {
    fun candidates(
        folderUri: String,
        latest: AutoBackupDocument,
        verifiedReceipts: Set<String>,
        listed: List<AutoBackupDocument>,
        keep: Int,
    ): List<AutoBackupDocument> {
        val current = latest.receipt(folderUri) ?: return emptyList()
        if (current !in verifiedReceipts) return emptyList()
        val unique = listed.groupBy { it.uri }.values.mapNotNull { it.singleOrNull() }
        // Do not rotate out known-good copies when the provider can't confirm the new copy.
        if (latest !in unique) return emptyList()
        return unique.asSequence()
            .filter { it.uri != latest.uri && it.receipt(folderUri) in verifiedReceipts }
            .sortedWith(compareByDescending<AutoBackupDocument> { it.modifiedAt }.thenByDescending { it.name })
            .drop(keep.coerceAtLeast(2) - 1) // Always count the just-verified snapshot as kept.
            .toList()
    }
}
