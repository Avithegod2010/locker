package app.locker.vault.autofill

import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import app.locker.vault.R
import app.locker.vault.core.AutofillCandidate
import app.locker.vault.core.AutofillCandidates

/** Only the field ids are needed to fill a response; nodes are used by the service for Save. */
data class AutofillTargets(val usernameId: AutofillId?, val passwordId: AutofillId?)

/**
 * Builds the *unlocked* response. Shared by the autofill service and the unlock activity so
 * both apply exactly the same identity and item restrictions. No credential appears in any
 * response until the caller has confirmed the vault is unlocked.
 */
object AutofillResponseFactory {
    internal fun build(
        targets: AutofillTargets,
        candidates: List<AutofillCandidate>,
        destination: AutofillDestination,
        epoch: Int,
        restoreGeneration: Long,
        approvedWebsites: List<String> = emptyList(),
        contextPackage: String = "app.locker.vault"
    ): FillResponse? {
        if (targets.usernameId == null && targets.passwordId == null) return null
        if (targets.usernameId != null && targets.usernameId == targets.passwordId) return null
        val datasets = AutofillCandidates.eligible(
            candidates, destination.packageName, destination.origin.host, approvedWebsites
        )
            .mapNotNull { item ->
                val presentation = presentation(contextPackage, item.title, item.username, item.website)
                val builder = Dataset.Builder(presentation)
                var hasValue = false
                targets.usernameId?.let { id ->
                    if (item.username.isNotBlank()) {
                        builder.setValue(id, AutofillValue.forText(item.username))
                        hasValue = true
                    }
                }
                targets.passwordId?.let { id ->
                    if (item.password.isNotBlank()) {
                        builder.setValue(id, AutofillValue.forText(item.password))
                        hasValue = true
                    }
                }
                if (hasValue) builder.build() else null
            }
        if (datasets.isEmpty()) return null
        return FillResponse.Builder().apply {
            datasets.forEach { dataset -> addDataset(dataset) }
            destination.saveClientState(targets, epoch, restoreGeneration)?.let { state ->
                setClientState(state)
                val ids = listOfNotNull(targets.passwordId, targets.usernameId).toTypedArray()
                setSaveInfo(SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD, ids).build())
            }
        }.build()
    }

    /** Non-secret presentation shown before authentication; contains no item data. */
    fun unlockPresentation(contextPackage: String): RemoteViews =
        presentation(contextPackage, "Unlock Locker", "Authenticate to fill saved logins", "")

    private fun presentation(
        contextPackage: String,
        title: String,
        subtitle: String,
        website: String
    ): RemoteViews = RemoteViews(contextPackage, R.layout.autofill_dataset).apply {
            setTextViewText(R.id.autofill_title, title)
            setTextViewText(
                R.id.autofill_subtitle,
                subtitle.ifBlank { website.ifBlank { "Locker password" } }
            )
        }
}