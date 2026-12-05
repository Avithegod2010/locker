package app.locker.vault

import app.locker.vault.core.TrialSafety
import app.locker.vault.core.TrialVault
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TrialSafetyTest {
    private val warning = TrialSafety.publicPasswordBackupWarning(sampleOnly = true)
    private val prompt = TrialSafety.migrationPrompt(sampleOnly = true)

    @Test
    fun sampleOnlyRequiresTrialWithoutPersonalPassword() {
        assertTrue(TrialSafety.isSampleOnly(isTrialVault = true, hasPersonalPassword = false))
        assertFalse(TrialSafety.isSampleOnly(isTrialVault = true, hasPersonalPassword = true))
        assertFalse(TrialSafety.isSampleOnly(isTrialVault = false, hasPersonalPassword = false))
        assertFalse(TrialSafety.isSampleOnly(isTrialVault = false, hasPersonalPassword = true))
    }

    @Test
    fun allCapabilitiesAreBlockedInSampleOnlyMode() {
        assertFalse(TrialSafety.canStoreRealData(sampleOnly = true))
        assertFalse(TrialSafety.canImport(sampleOnly = true))
        assertFalse(TrialSafety.canShare(sampleOnly = true))
        assertFalse(TrialSafety.canAutofill(sampleOnly = true))
    }

    @Test
    fun allCapabilitiesAreAllowedAfterPersonalPassword() {
        assertFalse(TrialSafety.isSampleOnly(isTrialVault = true, hasPersonalPassword = true))
        assertTrue(TrialSafety.canStoreRealData(sampleOnly = false))
        assertTrue(TrialSafety.canImport(sampleOnly = false))
        assertTrue(TrialSafety.canShare(sampleOnly = false))
        assertTrue(TrialSafety.canAutofill(sampleOnly = false))
    }

    @Test
    fun warningsAppearOnlyInSampleOnlyMode() {
        assertNotNull(warning)
        assertNotNull(prompt)
        assertNull(TrialSafety.publicPasswordBackupWarning(sampleOnly = false))
        assertNull(TrialSafety.migrationPrompt(sampleOnly = false))
    }

    @Test
    fun backupWarningMentionsThePublicPasswordRisk() {
        val text = warning!!.lowercase()
        assertTrue(text.contains("password"))
        assertTrue(text.contains("not protected"))
        assertTrue(text.contains("delete"))
        assertTrue(text.contains("backup"))
    }

    @Test
    fun migrationPromptAsksForPasswordAndRecoveryCode() {
        val text = prompt!!.lowercase()
        assertTrue(text.contains("password"))
        assertTrue(text.contains("recovery code"))
        assertTrue(text.contains("private data"))
    }

    @Test
    fun noWarningLeaksAPasswordOrRecoveryCode() {
        val texts = listOf(warning!!, prompt!!)
        val recoveryCodePattern = Regex("""\d{5}(?:[ -]?\d{5}){4}|\d{10,}""")
        texts.forEach { text ->
            assertFalse(text.contains(TrialVault.DEFAULT_PASSWORD))
            assertFalse(recoveryCodePattern.containsMatchIn(text))
        }
        // Prove the detectors are not vacuous: a text carrying the real values is flagged.
        val fabricated = "Use ${TrialVault.DEFAULT_PASSWORD} or 11023 42914 88210 57331 00672"
        assertTrue(fabricated.contains(TrialVault.DEFAULT_PASSWORD))
        assertTrue(recoveryCodePattern.containsMatchIn(fabricated))
    }
}
