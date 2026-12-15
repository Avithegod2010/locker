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

    @Test
    fun `security and network preferences need explicit consent`() {
        val json = SettingsBackup.encode(AppSettings(networkEnabled = true, autoBackupEnabled = true))
        listOf(
            "networkEnabled", "autoBackupEnabled", "autoBackupKeep", "blockScreenshots",
            "autoLockSeconds", "clipboardClearSeconds", "autoPurgeTrash"
        ).forEach { key ->
            assertTrue("$key is present in the backup", json.has(key))
            assertTrue("$key must require consent", SettingsBackup.requiresConsent(key))
        }
        listOf("themeId", "themeMode", "accentId", "dynamicColor", "sortMode").forEach { key ->
            assertFalse("$key is cosmetic and needs no consent", SettingsBackup.requiresConsent(key))
        }
    }

    @Test
    fun `theme state including custom themes is portable`() {
        val custom = """[{"id":"custom-blue","name":"Light blue","isDark":false,"background":4294967291,"surface":4294967295,"accent":4286623071,"text":4291547165}]"""
        val json = SettingsBackup.encode(
            AppSettings(
                themeId = "custom-blue",
                themeMode = ThemeMode.LIGHT,
                followSystem = true,
                lightThemeId = "custom-blue",
                darkThemeId = "midnight",
                customThemesJson = custom,
                dynamicColor = true,
                accentId = "mint",
                trueBlack = true
            )
        )
        assertEquals("custom-blue", json.getString("themeId"))
        assertTrue(json.getBoolean("followSystem"))
        assertEquals("custom-blue", json.getString("lightThemeId"))
        assertTrue(json.getBoolean("dynamicColor"))
        assertEquals("mint", json.getString("accentId"))
        assertEquals(
            "custom-blue",
            app.locker.vault.core.CustomThemes.parse(json.getString("customThemesJson"))
                .first().id
        )
    }
}