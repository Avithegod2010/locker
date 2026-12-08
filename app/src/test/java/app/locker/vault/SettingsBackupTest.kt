package app.locker.vault

import app.locker.vault.core.AppSettings
import app.locker.vault.core.SettingsBackup
import app.locker.vault.core.SortMode
import app.locker.vault.core.ThemeMode
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class SettingsBackupTest {
    @Test
    fun encodesPortableSettings() {
        val json = SettingsBackup.encode(
            AppSettings(
                themeMode = ThemeMode.LIGHT,
                trueBlack = true,
                sortMode = SortMode.NAME,
                autoLockSeconds = 120,
                networkEnabled = true,
                homeFolderOnly = true
            )
        )
        assertEquals(1, json.getInt("version"))
        assertEquals("light", json.getString("themeMode"))
        assertEquals("name", json.getString("sortMode"))
        assertEquals(120, json.getInt("autoLockSeconds"))
        assertTrue(json.getBoolean("trueBlack"))
        assertTrue(json.getBoolean("networkEnabled"))
        assertTrue(json.getBoolean("homeFolderOnly"))
    }

    @Test
    fun neverEncodesSecretsOrDeviceMaterial() {
        val json = SettingsBackup.encode(AppSettings(duressVerifier = "secret", hiddenVerifier = "secret"))
        listOf(
            "duressSalt", "duressVerifier", "hiddenSalt", "hiddenVerifier",
            "calculatorCodeHash", "savedSearchesJson", "biometricPayload",
            "wrappedMaster", "recovery", "failedAttempts", "autoBackupTreeUri"
        ).forEach { key ->
            assertFalse("$key must not be exported", json.has(key))
        }
    }

    @Test
    fun biometricFlagIsInformationalOnly() {
        val json = SettingsBackup.encode(AppSettings(biometricEnabled = true))
        assertTrue(json.getBoolean("biometricEnabled"))
        // The apply path never calls setBiometricEnabled(true); it reports re-enrollment.
    }
}
