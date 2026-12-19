package app.locker.vault.core

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

enum class ThemeMode(val storageValue: String) {
    SYSTEM("system"), LIGHT("light"), DARK("dark");

    companion object {
        fun from(value: String?): ThemeMode =
            entries.firstOrNull { it.storageValue == value } ?: DARK
    }
}

enum class SortMode(val storageValue: String) {
    NEWEST("newest"), OLDEST("oldest"), NAME("name");

    companion object {
        fun from(value: String?): SortMode =
            entries.firstOrNull { it.storageValue == value } ?: NEWEST
    }
}

data class AppSettings(
    val onboardingComplete: Boolean = false,
    /** Legacy field kept for backup compatibility; [themeId] is authoritative. */
    val themeMode: ThemeMode = ThemeMode.DARK,
    /** Built-in palette id such as "midnight", "paper", or a "custom-…" id. */
    val themeId: String = ThemeIds.MIDNIGHT,
    /** Follow the system light/dark setting and use the last theme of that family. */
    val followSystem: Boolean = false,
    val lightThemeId: String = ThemeIds.DAYLIGHT,
    val darkThemeId: String = ThemeIds.MIDNIGHT,
    val customThemesJson: String = "[]",
    val dynamicColor: Boolean = false,
    val accentId: String = Accent.ID_DEFAULT,
    val trueBlack: Boolean = false,
    val blockScreenshots: Boolean = true,
    val autoLockSeconds: Int = 60,
    val clipboardClearSeconds: Int = 30,
    val biometricEnabled: Boolean = false,
    val sortMode: SortMode = SortMode.NEWEST,
    val haptics: Boolean = true,
    val autoPurgeTrash: Boolean = true,
    val wipeAfterAttempts: Int = 0,
    val recoveryUsed: Boolean = false,
    val disguiseMode: String = DisguiseManager.ID_NONE,
    val generatorLength: Int = 22,
    val generatorDigits: Boolean = true,
    val generatorSymbols: Boolean = true,
    val generatorNoAmbiguous: Boolean = true,
    val calculatorCodeHash: String = "",
    val savedSearchesJson: String = "[]",
    val autoBackupEnabled: Boolean = false,
    val autoBackupTreeUri: String = "",
    val autoBackupKeep: Int = 5,
    val autoBackupLastAt: Long = 0L,
    /** Last backup that passed *full* verification, not just a header read. */
    val autoBackupLastVerifiedAt: Long = 0L,
    val autoBackupLastSizeBytes: Long = 0L,
    /** Generic failure category only; never a path, item title, password or recovery code. */
    val autoBackupLastError: String = "",
    val autoBackupFailureCount: Int = 0,
    /** Retention receipts for verified snapshots plus legacy display names (never auto-pruned). */
    val autoBackupVerifiedNames: Set<String> = emptySet(),
    /** True while the sample-only trial vault is still protected by the public password. */
    val trialSampleOnly: Boolean = false,
    val duressSalt: String = "",
    val duressVerifier: String = "",
    val duressFastVerifier: Boolean = false,
    val hiddenSalt: String = "",
    val hiddenVerifier: String = "",
    val hiddenFastVerifier: Boolean = false,
    val trialVault: Boolean = false,
    /** Epoch millis when the trial vault was created; 0 when there is no trial. */
    val trialStartedAt: Long = 0L,
    /** True once the first-run tour inside a trial vault has been dismissed. */
    val trialTourSeen: Boolean = false,
    val tamperDetected: Boolean = false,
    val legacyVideosMigrated: Boolean = false,
    /**
     * versionCode the user has already been shown in the post-update notes. The default is the
     * last release before this feature existed, so upgrading from 1.11.0 shows the 1.12.0 notes.
     */
    val lastSeenVersionCode: Int = 13,
    /** Epoch millis until which home-screen warnings are temporarily hidden. */
    val warningSnoozedUntil: Long = 0L,
    /** App-level network switch. Every network feature checks this before running. */
    val networkEnabled: Boolean = false,
    /** Show folders (collections) instead of individual items on the home screen. */
    val homeFolderOnly: Boolean = false,
    /** Show photos and videos in the ordinary item list as well as in the gallery. */
    val photosInList: Boolean = false,
    /** Blur photo and video thumbnails in the gallery until they are opened. */
    val blurPhotoPreviews: Boolean = false,
    /** The welcome guide has been completed (or skipped) once. */
    val onboardingGuideSeen: Boolean = false,
    /** Explicitly approved native-app autofill associations, bound to a signing certificate. */
    val autofillAssociationsJson: String = "[]",
    /** Real launcher icon style: blue (default) or dark. */
    val appIconStyle: String = AppIconStyle.ID_BLUE,
    /** Ask before sharing/opening/exporting a photo instead of using the defaults below. */
    val sharePhotoAsk: Boolean = true,
    val sharePhotoLocation: Boolean = true,
    val sharePhotoDevice: Boolean = true,
    val sharePhotoDate: Boolean = true,
    val sharePhotoSoftware: Boolean = true,
    val sharePhotoOther: Boolean = true,
    /** Ask before sharing/opening/exporting a video instead of using the defaults below. */
    val shareVideoAsk: Boolean = true,
    val shareVideoLocation: Boolean = true,
    val shareVideoDate: Boolean = true,
    val shareVideoDevice: Boolean = true,
    val shareVideoTags: Boolean = true
)

/** Launcher disguise chosen by the user; see [DisguiseManager]. */
object Disguise {
    const val ID_NONE = "none"
    const val ID_CALCULATOR = "calculator"
    const val ID_CALENDAR = "calendar"
    const val ID_NOTES = "notes"
    const val ID_DEFAULT = ID_NONE
}

object AppIconStyle {
    const val ID_BLUE = "blue"
    const val ID_DARK = "dark"
    const val ID_DEFAULT = ID_BLUE

    fun normalize(value: String?): String = if (value == ID_DARK) ID_DARK else ID_BLUE
}

object Accent {
    const val ID_DEFAULT = "blue"
}

object ThemeIds {
    const val DAYLIGHT = "daylight"
    const val MIDNIGHT = "midnight"
}

/**
 * Non-secret preferences. Secret material lives in [KeyMaterialStore] and is always wrapped.
 */
class AppPreferences(
    context: Context,
    prefsName: String = "locker_settings"
) {
    private val prefs = context.getSharedPreferences(prefsName, Context.MODE_PRIVATE)

    init {
        // One-time migration. Existing installs already know the app, so only a fresh install
        // (where onboarding is not complete yet) gets the new welcome guide. A user who already
        // finished onboarding can still replay it from General → Show welcome guide.
        if (!prefs.contains("onboarding_guide_seen")) {
            prefs.edit()
                .putBoolean(
                    "onboarding_guide_seen",
                    prefs.getBoolean("onboarding_complete", false)
                )
                .apply()
        }
    }

    private val _settings = MutableStateFlow(read())
    val settings: StateFlow<AppSettings> = _settings.asStateFlow()

    private fun read(): AppSettings {
        val legacyMode = ThemeMode.from(prefs.getString("theme_mode", null))
        return AppSettings(
        onboardingComplete = prefs.getBoolean("onboarding_complete", false),
        themeMode = legacyMode,
        themeId = prefs.getString("theme_id", null)
            ?: if (legacyMode == ThemeMode.LIGHT) ThemeIds.DAYLIGHT else ThemeIds.MIDNIGHT,
        followSystem = prefs.getBoolean("follow_system", legacyMode == ThemeMode.SYSTEM),
        lightThemeId = prefs.getString("light_theme_id", null) ?: ThemeIds.DAYLIGHT,
        darkThemeId = prefs.getString("dark_theme_id", null) ?: ThemeIds.MIDNIGHT,
        customThemesJson = prefs.getString("custom_themes", null) ?: "[]",
        dynamicColor = prefs.getBoolean("dynamic_color", false),
        accentId = prefs.getString("accent_id", null) ?: Accent.ID_DEFAULT,
        trueBlack = prefs.getBoolean("true_black", false),
        blockScreenshots = prefs.getBoolean("block_screenshots", true),
        autoLockSeconds = prefs.getInt("auto_lock_seconds", 60),
        clipboardClearSeconds = prefs.getInt("clipboard_clear_seconds", 30),
        biometricEnabled = prefs.getBoolean("biometric_enabled", false),
        sortMode = SortMode.from(prefs.getString("sort_mode", null)),
        haptics = prefs.getBoolean("haptics", true),
        autoPurgeTrash = prefs.getBoolean("auto_purge_trash", true),
        wipeAfterAttempts = prefs.getInt("wipe_after_attempts", 0),
        recoveryUsed = prefs.getBoolean("recovery_used", false),
        disguiseMode = prefs.getString("disguise_mode", null) ?: Disguise.ID_DEFAULT,
        generatorLength = prefs.getInt("generator_length", 22),
        generatorDigits = prefs.getBoolean("generator_digits", true),
        generatorSymbols = prefs.getBoolean("generator_symbols", true),
        generatorNoAmbiguous = prefs.getBoolean("generator_no_ambiguous", true),
        calculatorCodeHash = prefs.getString("calculator_code_hash", null).orEmpty(),
        savedSearchesJson = prefs.getString("saved_searches", null) ?: "[]",
        autoBackupEnabled = prefs.getBoolean("auto_backup_enabled", false),
        autoBackupTreeUri = prefs.getString("auto_backup_tree", null).orEmpty(),
        autoBackupKeep = prefs.getInt("auto_backup_keep", 5),
        autoBackupLastAt = prefs.getLong("auto_backup_last_at", 0L),
        autoBackupLastVerifiedAt = prefs.getLong("auto_backup_last_verified_at", 0L),
        autoBackupLastSizeBytes = prefs.getLong("auto_backup_last_size", 0L),
        autoBackupLastError = prefs.getString("auto_backup_last_error", null).orEmpty(),
        autoBackupFailureCount = prefs.getInt("auto_backup_failure_count", 0),
        autoBackupVerifiedNames = prefs.getStringSet("auto_backup_verified_names", emptySet())
            ?: emptySet(),
        trialSampleOnly = prefs.getBoolean("trial_sample_only", false),
        duressSalt = prefs.getString("duress_salt", null).orEmpty(),
        duressVerifier = prefs.getString("duress_verifier", null).orEmpty(),
        duressFastVerifier = prefs.getBoolean("duress_fast_verifier", false),
        hiddenSalt = prefs.getString("hidden_salt", null).orEmpty(),
        hiddenVerifier = prefs.getString("hidden_verifier", null).orEmpty(),
        hiddenFastVerifier = prefs.getBoolean("hidden_fast_verifier", false),
        trialVault = prefs.getBoolean("trial_vault", false),
        trialStartedAt = prefs.getLong("trial_started_at", 0L),
        trialTourSeen = prefs.getBoolean("trial_tour_seen", false),
        tamperDetected = prefs.getBoolean("tamper_detected", false),
        legacyVideosMigrated = prefs.getBoolean("legacy_videos_migrated", false),
        lastSeenVersionCode = prefs.getInt("last_seen_version_code", 13),
        warningSnoozedUntil = prefs.getLong("warning_snoozed_until", 0L),
        networkEnabled = prefs.getBoolean("network_enabled", false),
        homeFolderOnly = prefs.getBoolean("home_folder_only", false),
        photosInList = prefs.getBoolean("photos_in_list", false),
        blurPhotoPreviews = prefs.getBoolean("blur_photo_previews", false),
        onboardingGuideSeen = prefs.getBoolean("onboarding_guide_seen", false),
        autofillAssociationsJson = prefs.getString("autofill_associations", null) ?: "[]",
        appIconStyle = AppIconStyle.normalize(prefs.getString("app_icon_style", null)),
        sharePhotoAsk = prefs.getBoolean("share_photo_ask", true),
        sharePhotoLocation = prefs.getBoolean("share_photo_location", true),
        sharePhotoDevice = prefs.getBoolean("share_photo_device", true),
        sharePhotoDate = prefs.getBoolean("share_photo_date", true),
        sharePhotoSoftware = prefs.getBoolean("share_photo_software", true),
        sharePhotoOther = prefs.getBoolean("share_photo_other", true),
        shareVideoAsk = prefs.getBoolean("share_video_ask", true),
        shareVideoLocation = prefs.getBoolean("share_video_location", true),
        shareVideoDate = prefs.getBoolean("share_video_date", true),
        shareVideoDevice = prefs.getBoolean("share_video_device", true),
        shareVideoTags = prefs.getBoolean("share_video_tags", true)
        )
    }

    private fun update(block: android.content.SharedPreferences.Editor.() -> Unit) {
        prefs.edit().apply(block).apply()
        _settings.value = read()
    }

    fun setOnboardingComplete(value: Boolean) = update { putBoolean("onboarding_complete", value) }
    fun setThemeMode(mode: ThemeMode) = update {
        putString("theme_mode", mode.storageValue)
        when (mode) {
            ThemeMode.LIGHT -> {
                putString("theme_id", ThemeIds.DAYLIGHT)
                putBoolean("follow_system", false)
            }
            ThemeMode.DARK -> {
                putString("theme_id", ThemeIds.MIDNIGHT)
                putBoolean("follow_system", false)
            }
            ThemeMode.SYSTEM -> putBoolean("follow_system", true)
        }
    }

    fun selectTheme(id: String, isDark: Boolean) = update {
        putString("theme_id", id)
        putBoolean("follow_system", false)
        if (isDark) {
            putString("dark_theme_id", id)
            putString("theme_mode", ThemeMode.DARK.storageValue)
        } else {
            putString("light_theme_id", id)
            putString("theme_mode", ThemeMode.LIGHT.storageValue)
        }
    }

    fun setFollowSystem(value: Boolean) = update { putBoolean("follow_system", value) }

    fun setCustomThemesJson(json: String) = update { putString("custom_themes", json) }

    /** Restores a complete theme state without rewriting the light/dark history. */
    fun restoreThemeState(
        themeId: String,
        followSystem: Boolean,
        lightThemeId: String,
        darkThemeId: String,
        customThemesJson: String
    ) = update {
        putString("theme_id", themeId)
        putBoolean("follow_system", followSystem)
        putString("light_theme_id", lightThemeId)
        putString("dark_theme_id", darkThemeId)
        putString("custom_themes", customThemesJson)
    }

    fun setDynamicColor(value: Boolean) = update { putBoolean("dynamic_color", value) }
    fun setBlockScreenshots(value: Boolean) = update { putBoolean("block_screenshots", value) }
    fun setAutoLockSeconds(value: Int) = update { putInt("auto_lock_seconds", value) }
    fun setClipboardClearSeconds(value: Int) = update { putInt("clipboard_clear_seconds", value) }
    fun setBiometricEnabled(value: Boolean) = update { putBoolean("biometric_enabled", value) }
    fun setSortMode(mode: SortMode) = update { putString("sort_mode", mode.storageValue) }
    fun setHaptics(value: Boolean) = update { putBoolean("haptics", value) }
    fun setAutoPurgeTrash(value: Boolean) = update { putBoolean("auto_purge_trash", value) }
    fun setAccent(value: String) = update { putString("accent_id", value) }
    fun setTrueBlack(value: Boolean) = update { putBoolean("true_black", value) }
    fun setDisguiseMode(value: String) = update { putString("disguise_mode", value) }
    fun setGeneratorLength(value: Int) = update { putInt("generator_length", value.coerceIn(10, 64)) }
    fun setGeneratorDigits(value: Boolean) = update { putBoolean("generator_digits", value) }
    fun setGeneratorSymbols(value: Boolean) = update { putBoolean("generator_symbols", value) }
    fun setGeneratorNoAmbiguous(value: Boolean) = update { putBoolean("generator_no_ambiguous", value) }
    fun setWipeAfterAttempts(value: Int) = update { putInt("wipe_after_attempts", value) }
    fun setRecoveryUsed(value: Boolean) = update { putBoolean("recovery_used", value) }

    fun setCalculatorCode(code: String) =
        update { putString("calculator_code_hash", hashCalculatorCode(code)) }

    fun hasCustomCalculatorCode(): Boolean = settings.value.calculatorCodeHash.isNotBlank()

    fun calculatorCodeMatches(candidate: String): Boolean {
        val stored = settings.value.calculatorCodeHash
            .ifBlank { hashCalculatorCode(DEFAULT_CALCULATOR_CODE) }
        return stored == hashCalculatorCode(candidate)
    }

    fun setSavedSearchesJson(json: String) = update { putString("saved_searches", json) }

    fun setAutoBackupEnabled(value: Boolean) = update { putBoolean("auto_backup_enabled", value) }
    fun setAutoBackupTreeUri(value: String) = update { putString("auto_backup_tree", value) }
    fun setAutoBackupKeep(value: Int) = update { putInt("auto_backup_keep", value.coerceIn(2, 20)) }

    /** Called on the backup IO dispatcher. A failed commit must not authorize retention. */
    internal fun recordVerifiedBackup(folderUri: String, receipt: String?, sizeBytes: Long, at: Long): Boolean {
        if (!prefs.getBoolean("auto_backup_enabled", false) ||
            prefs.getString("auto_backup_tree", null) != folderUri
        ) return false

        val current = HashSet(prefs.getStringSet("auto_backup_verified_names", emptySet()) ?: emptySet())
        if (receipt != null) current.add(receipt)
        val persisted = prefs.edit()
            .putLong("auto_backup_last_at", at)
            .putLong("auto_backup_last_verified_at", at)
            .putLong("auto_backup_last_size", sizeBytes)
            .putString("auto_backup_last_error", "")
            .putInt("auto_backup_failure_count", 0)
            .putStringSet("auto_backup_verified_names", current)
            .commit()
        _settings.value = read()
        return persisted
    }

    fun recordBackupFailure(genericError: String) {
        val count = prefs.getInt("auto_backup_failure_count", 0) + 1
        update {
            putString("auto_backup_last_error", genericError.take(160))
            putInt("auto_backup_failure_count", count)
        }
    }

    fun forgetVerifiedBackup(receipt: String) {
        val current = HashSet(prefs.getStringSet("auto_backup_verified_names", emptySet()) ?: emptySet())
        current.remove(receipt)
        update { putStringSet("auto_backup_verified_names", current) }
    }

    fun setTrialSampleOnly(value: Boolean) = update { putBoolean("trial_sample_only", value) }

    fun setDuressCredentials(salt: String, verifier: String) = update {
        putString("duress_salt", salt)
        putString("duress_verifier", verifier)
    }

    fun setDuressFastVerifier(value: Boolean) =
        update { putBoolean("duress_fast_verifier", value) }

    fun setTamperDetected(value: Boolean) =
        update { putBoolean("tamper_detected", value) }

    fun setTrialVault(value: Boolean) =
        update { putBoolean("trial_vault", value) }

    /**
     * Starts the trial countdown. Kept separate from [setTrialVault] so an older install that
     * only has the boolean keeps working: a missing start time simply shows no countdown.
     */
    fun startTrialClock(startedAt: Long = System.currentTimeMillis()) =
        update { putLong("trial_started_at", startedAt) }

    fun setTrialTourSeen(value: Boolean) =
        update { putBoolean("trial_tour_seen", value) }

    /** Clears every trial flag once the vault has a real password. */
    fun clearTrialState() = update {
        putBoolean("trial_vault", false)
        putLong("trial_started_at", 0L)
        putBoolean("trial_tour_seen", false)
        putBoolean("trial_sample_only", false)
    }

    fun setLegacyVideosMigrated(value: Boolean) =
        update { putBoolean("legacy_videos_migrated", value) }

    /** Called only after the user has seen both the notes and the support page. */
    fun markVersionSeen(versionCode: Int) =
        update { putInt("last_seen_version_code", versionCode) }

    /** Hides home-screen warnings for one hour without dismissing their underlying state. */
    fun snoozeWarningsForOneHour(now: Long = System.currentTimeMillis()) =
        update { putLong("warning_snoozed_until", now + 60L * 60L * 1000L) }

    fun clearWarningSnooze() = update { putLong("warning_snoozed_until", 0L) }

    fun setNetworkEnabled(value: Boolean) =
        update { putBoolean("network_enabled", value) }

    fun setHomeFolderOnly(value: Boolean) =
        update { putBoolean("home_folder_only", value) }

    fun setPhotosInList(value: Boolean) =
        update { putBoolean("photos_in_list", value) }

    fun setBlurPhotoPreviews(value: Boolean) =
        update { putBoolean("blur_photo_previews", value) }

    fun setOnboardingGuideSeen(value: Boolean) =
        update { putBoolean("onboarding_guide_seen", value) }

    fun setAutofillAssociationsJson(json: String) =
        update { putString("autofill_associations", json) }

    fun setAppIconStyle(value: String) =
        update { putString("app_icon_style", AppIconStyle.normalize(value)) }

    fun setSharePhotoAsk(value: Boolean) = update { putBoolean("share_photo_ask", value) }

    fun setSharePhotoField(field: MetadataField, value: Boolean) = update {
        val key = when (field) {
            MetadataField.LOCATION -> "share_photo_location"
            MetadataField.DEVICE -> "share_photo_device"
            MetadataField.DATE -> "share_photo_date"
            MetadataField.SOFTWARE -> "share_photo_software"
            MetadataField.OTHER -> "share_photo_other"
        }
        putBoolean(key, value)
    }

    fun setSharePhotoDefaults(ask: Boolean, fields: Set<MetadataField>) = update {
        putBoolean("share_photo_ask", ask)
        putBoolean("share_photo_location", MetadataField.LOCATION in fields)
        putBoolean("share_photo_device", MetadataField.DEVICE in fields)
        putBoolean("share_photo_date", MetadataField.DATE in fields)
        putBoolean("share_photo_software", MetadataField.SOFTWARE in fields)
        putBoolean("share_photo_other", MetadataField.OTHER in fields)
    }

    fun setShareVideoAsk(value: Boolean) = update { putBoolean("share_video_ask", value) }

    fun setShareVideoField(field: MetadataField, value: Boolean) = update {
        val key = when (field) {
            MetadataField.LOCATION -> "share_video_location"
            MetadataField.DATE -> "share_video_date"
            MetadataField.DEVICE -> "share_video_device"
            else -> "share_video_tags"
        }
        putBoolean(key, value)
    }

    fun setShareVideoDefaults(ask: Boolean, fields: Set<MetadataField>) = update {
        putBoolean("share_video_ask", ask)
        putBoolean("share_video_location", MetadataField.LOCATION in fields)
        putBoolean("share_video_date", MetadataField.DATE in fields)
        putBoolean("share_video_device", MetadataField.DEVICE in fields)
        putBoolean("share_video_tags", MetadataField.OTHER in fields)
    }

    fun clearDuressCredentials() = update {
        remove("duress_salt")
        remove("duress_verifier")
        remove("duress_fast_verifier")
    }

    fun setHiddenCredentials(salt: String, verifier: String) = update {
        putString("hidden_salt", salt)
        putString("hidden_verifier", verifier)
    }

    fun setHiddenFastVerifier(value: Boolean) =
        update { putBoolean("hidden_fast_verifier", value) }

    fun clearHiddenCredentials() = update {
        remove("hidden_salt")
        remove("hidden_verifier")
        remove("hidden_fast_verifier")
    }

    private fun hashCalculatorCode(value: String): String =
        Crypto.sha256(value.toByteArray(Charsets.UTF_8))
            .joinToString("") { "%02x".format(it) }

    fun failedAttempts(scope: String = "main"): Int {
        val key = if (scope == "main") "failed_attempts" else "failed_attempts_$scope"
        return prefs.getInt(key, 0)
    }

    /**
     * commit() is deliberate: a wrong-password counter must survive an immediate process kill,
     * otherwise force-stopping the app could bypass the erase-after-N-attempts protection.
     */
    fun setFailedAttempts(value: Int, scope: String = "main") {
        val key = if (scope == "main") "failed_attempts" else "failed_attempts_$scope"
        prefs.edit().putInt(key, value).commit()
        _settings.value = read()
    }

    /**
     * commit() for the same reason as [setFailedAttempts]: a main guess made through an
     * alternate lock screen is committed before the password test, so killing the process
     * mid-handoff cannot erase the rejection. A space that accepts the password clears it.
     */
    fun setPendingMainAttempt(value: Boolean) {
        prefs.edit().putBoolean("pending_main_attempt", value).commit()
    }

    fun pendingMainAttempt(): Boolean = prefs.getBoolean("pending_main_attempt", false)

    fun reset() {
        prefs.edit().clear().apply()
        _settings.value = read()
    }

    companion object {
        const val DEFAULT_CALCULATOR_CODE = "1234"
    }
}
