package app.locker.vault.core

/**
 * Pure candidate filtering for autofill. Kept free of Android types so the security rules can
 * be unit tested on the JVM and reused by both the autofill service and its unlock activity.
 *
 * Nothing here releases a credential: a candidate only becomes a dataset after the caller has
 * verified the requesting app/domain and the vault is unlocked.
 */
data class AutofillCandidate(
    val id: String,
    val title: String,
    val username: String,
    val password: String,
    val website: String,
    val deleted: Boolean,
    val archived: Boolean,
    val biometricProtected: Boolean,
    val collectionHidden: Boolean
)

object AutofillCandidates {
    /** Items that may be offered, in priority order, for the given requester. */
    fun eligible(
        candidates: List<AutofillCandidate>,
        packageName: String,
        webDomain: String,
        approvedWebsites: List<String> = emptyList()
    ): List<AutofillCandidate> {
        val usable = candidates.filter {
            !it.deleted && !it.archived && !it.biometricProtected &&
                !it.collectionHidden && it.password.isNotBlank()
        }
        val domain = webDomain.trim()
        return if (domain.isNotEmpty()) {
            // A browser/WebView reports the visited origin. The browser's own package name
            // says nothing about which site is open, so it is never used as a fallback here.
            usable.filter { AutofillMatching.matchesDomain(it.website, domain) }
        } else {
            // A user-approved association is the only way a native app can receive a login for
            // a website whose name merely resembles its package. It is supplied by the caller
            // only after the app's signing fingerprint has been verified.
            val approvedHosts = approvedWebsites.mapNotNull(AutofillMatching::normalizeHost).toSet()
            usable.filter {
                AutofillMatching.matches(it.website, packageName) ||
                    approvedHosts.any { host -> AutofillMatching.normalizeHost(it.website) == host }
            }
        }
    }
}
