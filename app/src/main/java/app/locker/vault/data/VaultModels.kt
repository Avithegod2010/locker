package app.locker.vault.data

enum class VaultType {
    SECRET, NOTE, THING, FILE, PHOTO, VIDEO;

    val label: String
        get() = when (this) {
            SECRET -> "Secret"
            NOTE -> "Note"
            THING -> "Thing"
            FILE -> "File"
            PHOTO -> "Photo"
            VIDEO -> "Video"
        }
}

data class CustomField(
    val label: String,
    val value: String,
    val sensitive: Boolean = false
)

/** A previous password, kept encrypted as part of the item payload. Newest first. */
data class PasswordHistoryEntry(
    val password: String,
    val changedAt: Long
)

/** A previous version of a secret or note, kept encrypted with the item. Newest first. */
data class ItemHistoryEntry(
    val title: String,
    val body: String,
    val username: String,
    val password: String,
    val location: String,
    val website: String,
    val otpSecret: String,
    val fields: List<CustomField>,
    val changedAt: Long
)

data class VaultItem(
    val id: String,
    val type: VaultType,
    val title: String,
    val body: String = "",
    val username: String = "",
    val password: String = "",
    val location: String = "",
    val website: String = "",
    val otpSecret: String = "",
    val ocrText: String = "",
    val fileName: String = "",
    val mimeType: String = "",
    val sizeBytes: Long = 0L,
    /** When the photo or video was actually taken; 0 falls back to [createdAt]. */
    val takenAt: Long = 0L,
    /** Pixel dimensions of the original media, when known. */
    val width: Int = 0,
    val height: Int = 0,
    /** Runtime of a video in milliseconds; 0 for photos and unknown files. */
    val durationMs: Long = 0L,
    /** Extra media facts kept encrypted with the item: camera, exposure, GPS and codec. */
    val mediaDetails: Map<String, String> = emptyMap(),
    val wrappedFileKey: String? = null,
    /** Fresh blob name after a media replacement; blank keeps the historical item-id name. */
    val blobId: String = "",
    val hasThumbnail: Boolean = false,
    val contentHash: String = "",
    val favorite: Boolean = false,
    val tags: List<String> = emptyList(),
    val fields: List<CustomField> = emptyList(),
    val collectionIds: List<String> = emptyList(),
    val parentId: String = "",
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis(),
    val archivedAt: Long? = null,
    val deletedAt: Long? = null,
    /** Epoch millis for the expiry date, or 0 when the item does not expire. */
    val expiresAt: Long = 0L,
    val passwordHistory: List<PasswordHistoryEntry> = emptyList(),
    /** Previous title/notes/login versions, newest first. */
    val history: List<ItemHistoryEntry> = emptyList(),
    /** Require a fresh biometric confirmation before revealing this item's contents. */
    val requireBiometric: Boolean = false
) {
    val isImage: Boolean
        get() = mimeType.startsWith("image/") || (type == VaultType.PHOTO && mimeType.isBlank())

    val isVideo: Boolean
        get() = type == VaultType.VIDEO || mimeType.startsWith("video/")

    val isAudio: Boolean
        get() = mimeType.startsWith("audio/")

    val isPdf: Boolean
        get() = mimeType.equals("application/pdf", ignoreCase = true) ||
            fileName.endsWith(".pdf", ignoreCase = true)

    val isFileBacked: Boolean
        get() = type == VaultType.PHOTO || type == VaultType.FILE || type == VaultType.VIDEO

    /** Photo or video, so the gallery and the item list can split the same collection. */
    val isMedia: Boolean
        get() = isImage || isVideo

    /** Timeline instant used by the gallery: real capture date when known. */
    val capturedAt: Long
        get() = if (takenAt > 0L) takenAt else createdAt

    val subtitle: String
        get() = when (type) {
            VaultType.SECRET -> website.ifBlank { username.ifBlank { "Password" } }
            VaultType.NOTE -> body.lineSequence().firstOrNull { it.isNotBlank() }?.trim().orEmpty()
            VaultType.THING -> location.ifBlank { "Saved thing" }
            VaultType.FILE, VaultType.PHOTO, VaultType.VIDEO -> buildString {
                if (isVideo) append("VIDEO")
                else if (mimeType.isNotBlank()) append(mimeType.substringAfter('/').uppercase())
                if (sizeBytes > 0) {
                    if (isNotEmpty()) append(" · ")
                    append(app.locker.vault.core.Formatting.bytes(sizeBytes))
                }
            }
        }
}

data class VaultCollection(
    val id: String,
    val name: String,
    val color: Long,
    val icon: String,
    val parentId: String = "",
    /**
     * When true the collection's contents are withheld until the owner unlocks it for this
     * session. The flag lives inside the encrypted payload, so it never leaks a hint that a
     * collection is protected. Absent in older payloads, which decode as unlocked.
     */
    val requireLock: Boolean = false,
    val createdAt: Long = System.currentTimeMillis()
)

data class LegacyContact(
    val id: String,
    val name: String,
    val relationship: String,
    val contact: String,
    val notes: String,
    /** Base64 JPEG chosen by the person. Encrypted with the rest of the contact. */
    val avatarBase64: String? = null,
    /** Optional destination collection for imported contacts. Absent in older payloads. */
    val collectionId: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
    val updatedAt: Long = System.currentTimeMillis()
)

/** Encrypted, local-only profile. Never written to preferences in the clear. */
data class VaultProfile(
    val name: String = "Locker",
    val email: String = "Local vault",
    /** Base64 JPEG of the optional profile photo. Stored encrypted with the profile. */
    val avatarBase64: String? = null
)
