package app.locker.vault.core

/**
 * Guardrails for a trial vault that still holds only sample data.
 *
 * Sample-only mode is deliberately restrictive: no private data, imports, sharing, or autofill
 * until the owner has set a personal password and confirmed a recovery code. The flags here are
 * advisory UI gates, not a second key — the vault stays readable with the public sample password
 * for as long as that password is in force.
 *
 * Nothing in this object deletes data. Warnings and prompts only inform the user; leaving a trial
 * untouched or "expired" never wipes its contents, and neither does declining a migration prompt.
 * Pure by design so the safety rules are unit tested instead of being tuned in the UI.
 */
object TrialSafety {
    /**
     * True only while the vault is still a trial and no personal password has been set.
     * Once the owner sets their own password the vault is no longer sample-only, even if the
     * trial banner or countdown is still visible.
     */
    fun isSampleOnly(isTrialVault: Boolean, hasPersonalPassword: Boolean): Boolean =
        isTrialVault && !hasPersonalPassword

    /** Real (private) data may be stored only after secure setup completes. */
    fun canStoreRealData(sampleOnly: Boolean): Boolean = !sampleOnly

    /** Imports are blocked in sample-only mode. */
    fun canImport(sampleOnly: Boolean): Boolean = !sampleOnly

    /** Sharing/export is blocked in sample-only mode. */
    fun canShare(sampleOnly: Boolean): Boolean = !sampleOnly

    /** Autofill is blocked in sample-only mode. */
    fun canAutofill(sampleOnly: Boolean): Boolean = !sampleOnly

    /**
     * Plain-language warning for any backup or export made while the vault still uses the public
     * sample password. Returns null once the vault is secured.
     */
    fun publicPasswordBackupWarning(sampleOnly: Boolean): String? {
        if (!sampleOnly) return null
        return "This vault still uses the public sample password, so any backup or copy made " +
            "right now is not protected: anyone who knows that password can open it. Delete " +
            "those backups, or set your own password and make new protected ones."
    }

    /**
     * Next-step prompt shown in sample-only mode. Returns null once the vault is secured.
     */
    fun migrationPrompt(sampleOnly: Boolean): String? {
        if (!sampleOnly) return null
        return "Set your own password and confirm your recovery code before saving private data."
    }
}
