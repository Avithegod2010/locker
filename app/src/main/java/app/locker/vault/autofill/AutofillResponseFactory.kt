package app.locker.vault.autofill

import android.app.PendingIntent
import android.content.Context
import android.os.Build
import android.service.autofill.Dataset
import android.service.autofill.FillResponse
import android.service.autofill.InlinePresentation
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
        contextPackage: String = "app.locker.vault",
        inlineSpecs: List<*> = emptyList<Any>(),
        context: Context? = null
    ): FillResponse? {
        if (targets.usernameId == null && targets.passwordId == null) return null
        if (targets.usernameId != null && targets.usernameId == targets.passwordId) return null
        val datasets = AutofillCandidates.eligible(
            candidates, destination.packageName, destination.origin.host, approvedWebsites
        )
            .mapIndexedNotNull { index, item ->
                val presentation = presentation(contextPackage, item.title, item.username, item.website)
                val builder = Dataset.Builder(presentation)
                var hasValue = false
                val inline = if (context != null && inlineSpecs.isNotEmpty()) {
                    val spec = inlineSpecs.getOrNull(index) ?: inlineSpecs.lastOrNull()
                    AutofillInlinePresentation.presentation(
                        context,
                        spec,
                        item.title,
                        item.username.ifBlank { item.website }
                    )
                } else null
                fun applyValue(id: AutofillId, value: String) {
                    if (inline != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                        builder.setValue(
                            id,
                            AutofillValue.forText(value),
                            presentation,
                            inline as InlinePresentation
                        )
                    } else {
                        builder.setValue(id, AutofillValue.forText(value))
                    }
                    hasValue = true
                }
                targets.usernameId?.let { id ->
                    if (item.username.isNotBlank()) applyValue(id, item.username)
                }
                targets.passwordId?.let { id ->
                    if (item.password.isNotBlank()) applyValue(id, item.password)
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

    /**
     * Keyboard chip for the locked state. The placeholder values are empty: selecting it only
     * launches the authentication PendingIntent, which returns the real datasets afterwards.
     */
    fun unlockDataset(
        targets: AutofillTargets,
        context: Context,
        sender: PendingIntent,
        inlineSpecs: List<*>
    ): Dataset? {
        val ids = listOfNotNull(targets.usernameId, targets.passwordId)
        if (ids.isEmpty()) return null
        val presentation = unlockPresentation(context.packageName)
        val builder = Dataset.Builder(presentation).setAuthentication(sender.intentSender)
        val inline = if (inlineSpecs.isNotEmpty()) {
            AutofillInlinePresentation.presentation(
                context,
                inlineSpecs.firstOrNull() ?: inlineSpecs.lastOrNull(),
                "Unlock Locker",
                "Authenticate to fill saved logins",
                sender,
                // The field may already contain text; an unpinned empty-value chip is filtered
                // out by the IME's prefix match, leaving no way to start authentication.
                pinned = true
            )
        } else null
        ids.forEach { id ->
            if (inline != null && Build.VERSION.SDK_INT >= Build.VERSION_CODES.R) {
                builder.setValue(
                    id,
                    AutofillValue.forText(""),
                    presentation,
                    inline as InlinePresentation
                )
            } else {
                builder.setValue(id, AutofillValue.forText(""))
            }
        }
        return builder.build()
    }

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