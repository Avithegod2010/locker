package app.locker.vault.core

/** Media kinds that have metadata choices. */
enum class MediaKind { PHOTO, VIDEO, OTHER }

/** Field lists, labels and saved defaults for the Privacy > Sharing settings. */
object ShareMetadata {
    val photoFields = listOf(
        MetadataField.LOCATION,
        MetadataField.DEVICE,
        MetadataField.DATE,
        MetadataField.SOFTWARE,
        MetadataField.OTHER
    )
    val videoFields = listOf(
        MetadataField.LOCATION,
        MetadataField.DATE,
        MetadataField.DEVICE,
        MetadataField.OTHER
    )

    fun kindFor(mimeType: String, isImage: Boolean, isVideo: Boolean): MediaKind = when {
        isImage || mimeType.startsWith("image/") -> MediaKind.PHOTO
        isVideo || mimeType.startsWith("video/") -> MediaKind.VIDEO
        else -> MediaKind.OTHER
    }

    fun fieldsFor(kind: MediaKind): List<MetadataField> = when (kind) {
        MediaKind.PHOTO -> photoFields
        MediaKind.VIDEO -> videoFields
        MediaKind.OTHER -> emptyList()
    }

    fun label(kind: MediaKind, field: MetadataField): String = when (kind) {
        MediaKind.PHOTO -> when (field) {
            MetadataField.LOCATION -> "Location (GPS)"
            MetadataField.DEVICE -> "Camera and device"
            MetadataField.DATE -> "Date and time"
            MetadataField.SOFTWARE -> "Editing app"
            MetadataField.OTHER -> "Other details"
        }
        MediaKind.VIDEO -> when (field) {
            MetadataField.LOCATION -> "Location (GPS)"
            MetadataField.DATE -> "Creation date"
            MetadataField.DEVICE -> "Device and app"
            MetadataField.OTHER -> "Title and other tags"
            MetadataField.SOFTWARE -> "Software"
        }
        MediaKind.OTHER -> field.name
    }

    fun photoDefaults(settings: AppSettings): Set<MetadataField> = buildSet {
        if (settings.sharePhotoLocation) add(MetadataField.LOCATION)
        if (settings.sharePhotoDevice) add(MetadataField.DEVICE)
        if (settings.sharePhotoDate) add(MetadataField.DATE)
        if (settings.sharePhotoSoftware) add(MetadataField.SOFTWARE)
        if (settings.sharePhotoOther) add(MetadataField.OTHER)
    }

    fun videoDefaults(settings: AppSettings): Set<MetadataField> = buildSet {
        if (settings.shareVideoLocation) add(MetadataField.LOCATION)
        if (settings.shareVideoDate) add(MetadataField.DATE)
        if (settings.shareVideoDevice) add(MetadataField.DEVICE)
        if (settings.shareVideoTags) add(MetadataField.OTHER)
    }

    fun asks(settings: AppSettings, kind: MediaKind): Boolean = when (kind) {
        MediaKind.PHOTO -> settings.sharePhotoAsk
        MediaKind.VIDEO -> settings.shareVideoAsk
        MediaKind.OTHER -> false
    }

    fun defaults(settings: AppSettings, kind: MediaKind): Set<MetadataField> = when (kind) {
        MediaKind.PHOTO -> photoDefaults(settings)
        MediaKind.VIDEO -> videoDefaults(settings)
        MediaKind.OTHER -> emptySet()
    }

    fun allFields(kind: MediaKind): Set<MetadataField> = fieldsFor(kind).toSet()

    fun remember(preferences: AppPreferences, kind: MediaKind, fields: Set<MetadataField>) {
        when (kind) {
            MediaKind.PHOTO -> preferences.setSharePhotoDefaults(false, fields)
            MediaKind.VIDEO -> preferences.setShareVideoDefaults(false, fields)
            MediaKind.OTHER -> Unit
        }
    }
}
