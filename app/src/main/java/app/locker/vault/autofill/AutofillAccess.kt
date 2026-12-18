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
import kotlinx.coroutines.sync.withLock
import java.util.UUID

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

private fun autofillCandidates(
    items: List<VaultItem>,
    collections: List<VaultCollection>,
    unlocked: Set<String>
): List<AutofillCandidate> {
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

/** Use a fresh, unshared snapshot even if the vault UI has never projected decrypted items. */
internal suspend fun VaultSpace.privateAutofillCandidates(
    unlockedCollections: Set<String>,
    stillAllowed: () -> Boolean
): List<AutofillCandidate>? =
    restoreMutex.withLock {
        if (!stillAllowed()) return@withLock null
        val snapshot = repository.autofillSnapshot(stillAllowed) ?: return@withLock null
        if (!stillAllowed()) null else autofillCandidates(snapshot.first, snapshot.second, unlockedCollections)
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
        !signingFingerprint.isNullOrBlank() &&
            signingFingerprint == AppSigningIdentity.fingerprint(packageName, packageManager)

    fun saveState(targets: AutofillTargets): Bundle = Bundle().apply {
        putString("package", packageName)
        putString("domain", origin.host)
        putString("scheme", origin.scheme)
        putString("signer", signingFingerprint)
        putParcelable("username", targets.usernameId)
        putParcelable("password", targets.passwordId)
    }

    fun saveClientState(targets: AutofillTargets, epoch: Int, restoreGeneration: Long): Bundle? {
        if (signingFingerprint.isNullOrBlank() || targets.usernameId == null ||
            targets.passwordId == null || targets.usernameId == targets.passwordId
        ) return null
        return saveState(targets).apply {
            putString("save_process", saveProcess)
            putInt("save_epoch", epoch)
            putLong("save_restore_generation", restoreGeneration)
        }
    }

    fun matchesSaveState(
        state: Bundle?,
        targets: AutofillTargets,
        epoch: Int,
        restoreGeneration: Long
    ): Boolean =
        state != null &&
            !signingFingerprint.isNullOrBlank() &&
            targets.usernameId != null && targets.passwordId != null && targets.usernameId != targets.passwordId &&
            state.getString("save_process") == saveProcess &&
            state.getInt("save_epoch", -1) == epoch &&
            state.getLong("save_restore_generation", -1L) == restoreGeneration &&
            packageName == state.getString("package") &&
            origin.host == state.getString("domain") &&
            origin.scheme == state.getString("scheme") &&
            signingFingerprint == state.getString("signer") &&
            targets.usernameId == state.readAutofillId("username") &&
            targets.passwordId == state.readAutofillId("password")

    companion object {
        // A delayed framework save from a previous app process must not inherit a new lease.
        private val saveProcess = UUID.randomUUID().toString()
    }
}

internal fun Bundle.readAutofillId(key: String): AutofillId? =
    if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
        getParcelable(key, AutofillId::class.java)
    } else {
        @Suppress("DEPRECATION")
        getParcelable(key)
    }
