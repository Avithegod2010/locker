package app.locker.vault.autofill

import android.content.pm.PackageManager
import android.os.Build
import android.os.Bundle
import android.view.autofill.AutofillId
import app.locker.vault.AppContainer
import app.locker.vault.VaultSpace
import app.locker.vault.core.AutofillAssociations
import app.locker.vault.core.AutofillCandidate
import app.locker.vault.core.AutofillOrigin
import app.locker.vault.core.AutofillRequestPolicy
import app.locker.vault.core.CollectionLocks
import app.locker.vault.data.VaultCollection
import app.locker.vault.data.VaultItem
import app.locker.vault.data.VaultRecoveryState
import app.locker.vault.data.VaultType

/** Shared by direct fill, deferred save, and the authentication activity. */
internal fun AppContainer.mainForAutofill(requireUnlocked: Boolean = true): VaultSpace? =
    mainSpace.takeIf { main ->
        vaultRecoveryState.value == VaultRecoveryState.READY && AutofillRequestPolicy.canAccessMain(
            mainIsActive = activeSpace.value === main,
            sampleOnly = isSampleOnly,
            state = main.session.state.value,
            requireUnlocked = requireUnlocked
        )
    }

internal fun VaultSpace.autofillCandidates(
    items: List<VaultItem> = repository.items.value,
    collections: List<VaultCollection> = repository.collections.value
): List<AutofillCandidate> {
    val unlocked = unlockedCollections.value
    return items.filter { it.type == VaultType.SECRET }.map { item ->
        AutofillCandidate(
            id = item.id,
            title = item.title,
            username = item.username,
            password = item.password,
            website = item.website,
            deleted = item.deletedAt != null,
            archived = item.archivedAt != null,
            biometricProtected = item.requireBiometric,
            collectionHidden = CollectionLocks.isItemHidden(item, collections, unlocked)
        )
    }
}

internal fun AppContainer.approvedAutofillWebsites(packageName: String, fingerprint: String?): List<String> {
    if (fingerprint.isNullOrBlank()) return emptyList()
    return AutofillAssociations.parse(preferences.settings.value.autofillAssociationsJson)
        .filter { it.packageName == packageName && it.signingSha256.equals(fingerprint, ignoreCase = true) }
        .map { it.website }
}

/**
 * Save callback context must name the same package, signer, origin and field ids that
 * Locker originally accepted. Never derive a missing identity from an older context.
 */
internal data class AutofillDestination(
    val packageName: String,
    val origin: AutofillOrigin,
    val signingFingerprint: String?
) {
    fun sameSigner(packageManager: PackageManager): Boolean =
        signingFingerprint == AppSigningIdentity.fingerprint(packageName, packageManager)

    fun saveState(targets: AutofillTargets): Bundle = Bundle().apply {
        putString("package", packageName)
        putString("domain", origin.host)
        putString("scheme", origin.scheme)
        putString("signer", signingFingerprint)
        putParcelable("username", targets.usernameId)
        putParcelable("password", targets.passwordId)
    }

    fun matchesSaveState(state: Bundle?, targets: AutofillTargets): Boolean =
        state != null &&
            packageName == state.getString("package") &&
            origin.host == state.getString("domain") &&
            origin.scheme == state.getString("scheme") &&
            signingFingerprint == state.getString("signer") &&
            targets.usernameId == state.readAutofillId("username") &&
            targets.passwordId == state.readAutofillId("password")
}

internal fun Bundle.readAutofillId(key: String): AutofillId? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelable(key, AutofillId::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelable(key)
    }
