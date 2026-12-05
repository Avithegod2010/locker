package app.locker.vault.core

/**
 * Release notes shown once after an upgrade. Entries are data, not UI code, so the flow can
 * reuse the same screen for future versions. The list is deliberately short and user-focused:
 * extensive technical detail stays in CHANGELOG.md and docs/.
 */
data class WhatsNewRelease(
    val versionName: String,
    val versionCode: Int,
    val title: String,
    val intro: String,
    val highlights: List<String>,
    val improvements: List<String>,
    val fixes: List<String>,
    val security: List<String>
)

object WhatsNew {
    private val entries = listOf(
        WhatsNewRelease(
            versionName = "1.12.0",
            versionCode = 14,
            title = "Recovery & reliability",
            intro = "This update focuses on getting your vault back when you need it, and on making backups you can actually trust.",
            highlights = listOf(
                "Restore a vault from the welcome screen after changing phone or reinstalling",
                "Full backup verification: every record is checked before you restore",
                "Restores are staged and recoverable if the app is interrupted"
            ),
            improvements = listOf(
                "Backup & recovery status shows your last backup, last verification and size",
                "Automatic snapshots are only trusted after a complete check",
                "Demo mode is now clearly marked and keeps sample data separate"
            ),
            fixes = listOf(
                "Restoring into a freshly created vault no longer fails on a master-key mismatch",
                "A damaged or truncated backup is reported instead of being partly restored",
                "Lock-screen guesses through the decoy and hidden vaults are counted correctly"
            ),
            security = listOf(
                "Password verifiers are compared in constant time",
                "Autofill uses strict domain matching and no longer guesses from package names",
                "Unverified app-to-website associations no longer receive credentials"
            )
        )
    )

    /**
     * Notes for a user moving from [previousVersionCode] to [currentVersionCode].
     * A fresh install (previous 0) shows nothing: there was no earlier version to update from.
     */
    fun forUpgrade(previousVersionCode: Int, currentVersionCode: Int): List<WhatsNewRelease> {
        if (previousVersionCode <= 0 || previousVersionCode >= currentVersionCode) return emptyList()
        return entries.filter { it.versionCode in (previousVersionCode + 1)..currentVersionCode }
            .ifEmpty {
                listOf(
                    WhatsNewRelease(
                        versionName = "",
                        versionCode = currentVersionCode,
                        title = "What's new",
                        intro = "This update brings reliability and security improvements. Full details are in the changelog.",
                        highlights = emptyList(),
                        improvements = emptyList(),
                        fixes = emptyList(),
                        security = emptyList()
                    )
                )
            }
    }

    fun all(): List<WhatsNewRelease> = entries
}
