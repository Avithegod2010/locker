package app.locker.vault.core

import org.json.JSONObject

/**
 * Portable, non-secret settings that may travel inside an encrypted `.locker` backup.
 *
 * Deliberately excluded: vault/duress/hidden verifiers, calculator passcodes, saved searches,
 * trial state, failed-attempt counters, tamper flags, backup tree URIs (device-specific), and
 * any key material. Biometric keys are device-bound and are never exported; a backup only
 * records that biometrics *were* enabled so the user can re-enroll on the new device.
 */
data class RestoredSettings(
    val applied: Boolean,
    val biometricReEnrollNeeded: Boolean,
    val notes: List<String>
)

object SettingsBackup {
    const val VERSION = 1

    fun encode(settings: AppSettings): JSONObject = JSONObject()
        .put("version", VERSION)
        .put("themeMode", settings.themeMode.storageValue)
        .put("themeId", settings.themeId)
        .put("followSystem", settings.followSystem)
        .put("lightThemeId", settings.lightThemeId)
        .put("darkThemeId", settings.darkThemeId)
        .put("customThemesJson", settings.customThemesJson)
        .put("dynamicColor", settings.dynamicColor)
        .put("accentId", settings.accentId)
        .put("trueBlack", settings.trueBlack)
        .put("blockScreenshots", settings.blockScreenshots)
        .put("autoLockSeconds", settings.autoLockSeconds)
        .put("clipboardClearSeconds", settings.clipboardClearSeconds)
        .put("sortMode", settings.sortMode.storageValue)
        .put("haptics", settings.haptics)
        .put("autoPurgeTrash", settings.autoPurgeTrash)
        .put("generatorLength", settings.generatorLength)
        .put("generatorDigits", settings.generatorDigits)
        .put("generatorSymbols", settings.generatorSymbols)
        .put("generatorNoAmbiguous", settings.generatorNoAmbiguous)
        .put("autoBackupEnabled", settings.autoBackupEnabled)
        .put("autoBackupKeep", settings.autoBackupKeep)
        .put("networkEnabled", settings.networkEnabled)
        .put("homeFolderOnly", settings.homeFolderOnly)
        .put("photosInList", settings.photosInList)
        .put("blurPhotoPreviews", settings.blurPhotoPreviews)
        // Informational only: never enables biometrics without a fresh enrollment.
        .put("biometricEnabled", settings.biometricEnabled)

    fun encodeBytes(settings: AppSettings): ByteArray =
        encode(settings).toString().toByteArray(Charsets.UTF_8)


    /**
     * Security and connectivity preferences are deliberately NOT applied unless the user opted
     * in for this specific restore. Restoring `networkEnabled` or `autoBackupEnabled` silently
     * would turn on connectivity/backup on a device the user never configured; restoring a weaker
     * screenshot or auto-lock policy would downgrade a device that was deliberately hardened.
     */
    val DEVICE_PREFERENCE_KEYS = setOf(
        "blockScreenshots", "autoLockSeconds", "clipboardClearSeconds",
        "autoPurgeTrash", "autoBackupEnabled", "autoBackupKeep", "networkEnabled"
    )

    fun requiresConsent(key: String): Boolean = key in DEVICE_PREFERENCE_KEYS

    /**
     * Applies a decoded settings record. Unknown/missing keys are ignored so backups from
     * older or newer versions remain safe. Values are clamped to the ranges the UI accepts.
     */
    fun apply(
        preferences: AppPreferences,
        json: JSONObject?,
        applyDevicePreferences: Boolean = false
    ): RestoredSettings {
        if (json == null || json.optInt("version", -1) != VERSION) {
            return RestoredSettings(false, false, emptyList())
        }
        val notes = mutableListOf<String>()
        val deviceConsent = applyDevicePreferences
        if (!deviceConsent && DEVICE_PREFERENCE_KEYS.any(json::has)) {
            notes += "Security and network preferences from the backup were not applied."
        }
        runCatching {
            if (json.has("themeMode")) {
                preferences.setThemeMode(ThemeMode.from(json.optString("themeMode")))
            }
            if (json.has("themeId") || json.has("customThemesJson")) {
                val current = preferences.settings.value
                preferences.restoreThemeState(
                    themeId = json.optString("themeId", current.themeId),
                    followSystem = json.optBoolean("followSystem", current.followSystem),
                    lightThemeId = json.optString("lightThemeId", current.lightThemeId),
                    darkThemeId = json.optString("darkThemeId", current.darkThemeId),
                    customThemesJson = json.optString(
                        "customThemesJson",
                        current.customThemesJson
                    )
                )
            }
            if (json.has("dynamicColor")) {
                preferences.setDynamicColor(json.optBoolean("dynamicColor"))
            }
            if (json.has("accentId")) {
                preferences.setAccent(json.optString("accentId", Accent.ID_DEFAULT))
            }
            if (json.has("trueBlack")) {
                preferences.setTrueBlack(json.optBoolean("trueBlack"))
            }
            if (deviceConsent && json.has("blockScreenshots")) {
                preferences.setBlockScreenshots(json.optBoolean("blockScreenshots", true))
            }
            if (deviceConsent && json.has("autoLockSeconds")) {
                preferences.setAutoLockSeconds(json.optInt("autoLockSeconds", 60).coerceIn(0, 3600))
            }
            if (deviceConsent && json.has("clipboardClearSeconds")) {
                preferences.setClipboardClearSeconds(
                    json.optInt("clipboardClearSeconds", 30).coerceIn(5, 300)
                )
            }
            if (json.has("sortMode")) {
                preferences.setSortMode(SortMode.from(json.optString("sortMode")))
            }
            if (json.has("haptics")) {
                preferences.setHaptics(json.optBoolean("haptics", true))
            }
            if (deviceConsent && json.has("autoPurgeTrash")) {
                preferences.setAutoPurgeTrash(json.optBoolean("autoPurgeTrash", true))
            }
            if (json.has("generatorLength")) {
                preferences.setGeneratorLength(json.optInt("generatorLength", 22))
            }
            if (json.has("generatorDigits")) {
                preferences.setGeneratorDigits(json.optBoolean("generatorDigits", true))
            }
            if (json.has("generatorSymbols")) {
                preferences.setGeneratorSymbols(json.optBoolean("generatorSymbols", true))
            }
            if (json.has("generatorNoAmbiguous")) {
                preferences.setGeneratorNoAmbiguous(json.optBoolean("generatorNoAmbiguous", true))
            }
            if (deviceConsent && json.has("autoBackupEnabled")) {
                // The destination is device-specific; leave it unset so the user can pick again.
                preferences.setAutoBackupEnabled(json.optBoolean("autoBackupEnabled", false))
                if (json.optBoolean("autoBackupEnabled", false) &&
                    preferences.settings.value.autoBackupTreeUri.isBlank()
                ) {
                    preferences.setAutoBackupEnabled(false)
                    notes += "Automatic backup stayed off until a folder is chosen on this device."
                }
            }
            if (deviceConsent && json.has("autoBackupKeep")) {
                preferences.setAutoBackupKeep(json.optInt("autoBackupKeep", 5))
            }
            if (deviceConsent && json.has("networkEnabled")) {
                preferences.setNetworkEnabled(json.optBoolean("networkEnabled", false))
            }
            if (json.has("homeFolderOnly")) {
                preferences.setHomeFolderOnly(json.optBoolean("homeFolderOnly", false))
            }
            if (json.has("photosInList")) {
                preferences.setPhotosInList(json.optBoolean("photosInList", false))
            }
            if (json.has("blurPhotoPreviews")) {
                preferences.setBlurPhotoPreviews(json.optBoolean("blurPhotoPreviews", false))
            }
        }
        // Never import the destructive wipe threshold from a backup.
        val biometricNeeded = json.optBoolean("biometricEnabled", false)
        if (biometricNeeded) {
            notes += "Biometric unlock must be enrolled again on this device."
        }
        return RestoredSettings(
            applied = true,
            biometricReEnrollNeeded = biometricNeeded && !preferences.settings.value.biometricEnabled,
            notes = notes
        )
    }
}
