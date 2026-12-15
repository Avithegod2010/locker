package app.locker.vault.data

import androidx.exifinterface.media.ExifInterface
import app.locker.vault.core.MetadataField
import java.io.File

/**
 * Removes chosen groups of metadata from a plaintext photo or video file into a new file.
 * Photos are edited losslessly with [ExifInterface] (pixels and orientation are untouched);
 * videos use [VideoMetadataEditor]. Unknown media types are copied unchanged.
 */
object MediaMetadataStripper {

    private val LOCATION_TAGS = listOf(
        ExifInterface.TAG_GPS_LATITUDE,
        ExifInterface.TAG_GPS_LATITUDE_REF,
        ExifInterface.TAG_GPS_LONGITUDE,
        ExifInterface.TAG_GPS_LONGITUDE_REF,
        ExifInterface.TAG_GPS_ALTITUDE,
        ExifInterface.TAG_GPS_ALTITUDE_REF,
        ExifInterface.TAG_GPS_TIMESTAMP,
        ExifInterface.TAG_GPS_DATESTAMP,
        ExifInterface.TAG_GPS_PROCESSING_METHOD,
        ExifInterface.TAG_GPS_SPEED,
        ExifInterface.TAG_GPS_SPEED_REF,
        ExifInterface.TAG_GPS_TRACK,
        ExifInterface.TAG_GPS_TRACK_REF,
        ExifInterface.TAG_GPS_IMG_DIRECTION,
        ExifInterface.TAG_GPS_IMG_DIRECTION_REF,
        ExifInterface.TAG_GPS_DEST_LATITUDE,
        ExifInterface.TAG_GPS_DEST_LATITUDE_REF,
        ExifInterface.TAG_GPS_DEST_LONGITUDE,
        ExifInterface.TAG_GPS_DEST_LONGITUDE_REF,
        ExifInterface.TAG_GPS_DEST_BEARING,
        ExifInterface.TAG_GPS_DEST_BEARING_REF,
        ExifInterface.TAG_GPS_DEST_DISTANCE,
        ExifInterface.TAG_GPS_DEST_DISTANCE_REF,
        // XMP can carry its own GPS coordinates, so location removal clears it as well.
        ExifInterface.TAG_XMP
    )

    private val DEVICE_TAGS = listOf(
        ExifInterface.TAG_MAKE,
        ExifInterface.TAG_MODEL,
        ExifInterface.TAG_LENS_MAKE,
        ExifInterface.TAG_LENS_MODEL,
        ExifInterface.TAG_LENS_SPECIFICATION,
        ExifInterface.TAG_LENS_SERIAL_NUMBER,
        ExifInterface.TAG_BODY_SERIAL_NUMBER,
        ExifInterface.TAG_CAMERA_OWNER_NAME,
        ExifInterface.TAG_IMAGE_UNIQUE_ID,
        ExifInterface.TAG_MAKER_NOTE,
        "SerialNumber",
        // Exposure and capture settings are camera details too; without these, aperture,
        // shutter, ISO and focal length survived a "Camera and device" or full removal.
        "FNumber",
        "ApertureValue",
        "MaxApertureValue",
        "ExposureTime",
        "ShutterSpeedValue",
        "BrightnessValue",
        "ExposureBiasValue",
        "PhotographicSensitivity",
        "ISOSpeedRatings",
        "StandardOutputSensitivity",
        "RecommendedExposureIndex",
        "SensitivityType",
        "FocalLength",
        "FocalLengthIn35mmFilm",
        "ExposureProgram",
        "ExposureMode",
        "MeteringMode",
        "LightSource",
        "Flash",
        "WhiteBalance",
        "SceneCaptureType",
        "SceneType",
        "FileSource",
        "CustomRendered",
        "DigitalZoomRatio",
        "Contrast",
        "Saturation",
        "Sharpness",
        "SubjectDistance",
        "SubjectDistanceRange",
        "SensingMethod",
        "CFAPattern",
        "ExposureIndex"
    )

    private val DATE_TAGS = listOf(
        ExifInterface.TAG_DATETIME,
        ExifInterface.TAG_DATETIME_ORIGINAL,
        ExifInterface.TAG_DATETIME_DIGITIZED,
        ExifInterface.TAG_OFFSET_TIME,
        ExifInterface.TAG_OFFSET_TIME_ORIGINAL,
        ExifInterface.TAG_OFFSET_TIME_DIGITIZED,
        ExifInterface.TAG_SUBSEC_TIME,
        ExifInterface.TAG_SUBSEC_TIME_ORIGINAL,
        ExifInterface.TAG_SUBSEC_TIME_DIGITIZED
    )

    private val SOFTWARE_TAGS = listOf(
        ExifInterface.TAG_SOFTWARE
    )

    private val OTHER_TAGS = listOf(
        ExifInterface.TAG_IMAGE_DESCRIPTION,
        ExifInterface.TAG_ARTIST,
        ExifInterface.TAG_COPYRIGHT,
        ExifInterface.TAG_USER_COMMENT,
        ExifInterface.TAG_XMP,
        "XPAuthor",
        "XPComment",
        "XPKeywords",
        "XPSubject",
        "XPTitle"
    )

    fun strip(
        input: File,
        output: File,
        mimeType: String,
        remove: Set<MetadataField>
    ): Boolean {
        if (remove.isEmpty()) {
            return runCatching {
                input.copyTo(output, overwrite = true)
                true
            }.getOrDefault(false)
        }
        return when {
            mimeType.startsWith("image/") -> stripPhoto(input, output, remove)
            mimeType.startsWith("video/") -> VideoMetadataEditor.strip(input, output, remove)
            else -> runCatching {
                input.copyTo(output, overwrite = true)
                true
            }.getOrDefault(false)
        }
    }

    private fun stripPhoto(input: File, output: File, remove: Set<MetadataField>): Boolean {
        return try {
            input.copyTo(output, overwrite = true)
            val exif = ExifInterface(output.absolutePath)
            val tags = LinkedHashSet<String>()
            if (MetadataField.LOCATION in remove) tags += LOCATION_TAGS
            if (MetadataField.DEVICE in remove) tags += DEVICE_TAGS
            if (MetadataField.DATE in remove) tags += DATE_TAGS
            if (MetadataField.SOFTWARE in remove) tags += SOFTWARE_TAGS
            if (MetadataField.OTHER in remove) tags += OTHER_TAGS
            tags.forEach { tag ->
                runCatching { exif.setAttribute(tag, null) }
            }
            exif.saveAttributes()
            true
        } catch (_: Throwable) {
            runCatching { output.delete() }
            false
        }
    }
}
