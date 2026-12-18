package app.locker.vault.autofill

import android.app.PendingIntent
import android.content.Intent
import android.os.Build
import android.os.CancellationSignal
import android.os.Parcelable
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import android.view.autofill.AutofillId
import app.locker.vault.LockerApp
import app.locker.vault.core.AutofillAssociations
import app.locker.vault.core.AutofillCandidate
import app.locker.vault.core.AutofillFieldEvidence
import app.locker.vault.core.AutofillFieldHeuristics
import app.locker.vault.core.AutofillFieldRole
import app.locker.vault.core.AutofillMatching
import app.locker.vault.core.SessionState
import app.locker.vault.core.CollectionLocks
import app.locker.vault.data.VaultType
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Offline autofill. Datasets are built only while the vault is unlocked; the service
 * does not use network access and never stores credentials anywhere except the vault.
 */
class LockerAutofillService : AutofillService() {
    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        try {
        val container = (application as LockerApp).container
        // Some browsers put the web origin on a child node, and the last fill context is not
        // always the form. Scan contexts and nodes for the first real password form.
        var structure: android.app.assist.AssistStructure? = null
        var fields: AutofillFields? = null
        for (index in request.fillContexts.indices.reversed()) {
            val candidate = request.fillContexts[index].structure
            val parsed = parseFields(candidate)
            if (parsed.passwordId != null) {
                structure = candidate
                fields = parsed
                break
            }
            if (fields == null && parsed.usernameId != null) {
                structure = candidate
                fields = parsed
            }
        }
        val activeStructure = structure
        val activeFields = fields
        if (activeStructure == null || activeFields == null ||
            (activeFields.usernameId == null && activeFields.passwordId == null)
        ) {
            callback.onSuccess(null)
            return
        }
        val packageName = activeStructure.activityComponent?.packageName
            ?: request.fillContexts.firstOrNull()?.structure?.activityComponent?.packageName.orEmpty()
        val inlineSpecs = AutofillInlinePresentation.specsFor(request)
        val inlineRequest = AutofillInlinePresentation.inlineRequestFor(request)
        // Never borrow a web origin from a different fill context: a cross-origin frame with
        // no origin of its own must not be treated as the page that happens to carry a domain.
        val domain = findWebDomain(activeStructure)
        if (container.isSampleOnly || container.session.state.value != SessionState.UNLOCKED) {
            // A locked vault does not silently return "no suggestions". It offers one
            // explicit unlock action; the activity authenticates and builds any dataset
            // only after the real vault key is in memory. Nothing here holds item data.
            callback.onSuccess(
                unlockResponse(
                    activeFields, packageName, domain, cancellationSignal, inlineSpecs, inlineRequest
                )
            )
            return
        }
        val collections = container.repository.collections.value
        val unlockedCollections = container.unlockedCollections.value
        val candidates = container.repository.items.value.map { item ->
            AutofillCandidate(
                id = item.id,
                title = item.title,
                username = item.username,
                password = item.password,
                website = item.website,
                deleted = item.deletedAt != null,
                archived = item.archivedAt != null,
                biometricProtected = item.requireBiometric,
                collectionHidden = CollectionLocks.isItemHidden(
                    item,
                    collections,
                    unlockedCollections
                )
            )
        }
        callback.onSuccess(
            AutofillResponseFactory.build(
                targets = AutofillTargets(activeFields.usernameId, activeFields.passwordId),
                candidates = candidates,
                packageName = packageName,
                webDomain = domain,
                approvedWebsites = approvedWebsites(packageName),
                contextPackage = applicationContext.packageName,
                inlineSpecs = inlineSpecs,
                context = applicationContext
            )
        )
        } catch (_: Throwable) {
            // A malformed AssistStructure must never leave the system waiting for a callback.
            runCatching { callback.onSuccess(null) }
        }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val container = (application as LockerApp).container
        if (container.session.state.value != SessionState.UNLOCKED || container.isSampleOnly) {
            callback.onSuccess()
            return
        }
        val structures = request.fillContexts.asReversed().map { it.structure }
        val structure = structures.firstOrNull { parseFields(it).passwordId != null }
            ?: structures.firstOrNull { parseFields(it).usernameId != null }
            ?: structures.firstOrNull()
            ?: run {
                callback.onSuccess()
                return
            }
        val fields = parseFields(structure)
        val username = (fields.usernameNode?.text?.toString()
            ?: fields.usernameNode?.autofillValue?.textValue?.toString()).orEmpty()
        val password = (fields.passwordNode?.text?.toString()
            ?: fields.passwordNode?.autofillValue?.textValue?.toString()).orEmpty()
        if (password.isBlank()) {
            callback.onSuccess()
            return
        }
        // Save only under the origin of the structure that actually owns the fields.
        val domain = findWebDomain(structure)
        val packageName = structure.activityComponent?.packageName
            ?: request.fillContexts.firstOrNull()?.structure?.activityComponent?.packageName.orEmpty()
        val title = domain.ifBlank { packageName }.ifBlank { "Autofilled login" }
        container.appScope.launch {
            val existing = container.repository.items.value.firstOrNull { item ->
                item.type == VaultType.SECRET &&
                    item.deletedAt == null &&
                    !item.requireBiometric &&
                    item.username.equals(username, ignoreCase = true) &&
                    if (domain.isNotBlank()) {
                        AutofillMatching.matchesDomain(item.website, domain)
                    } else {
                        AutofillMatching.matches(item.website, packageName)
                    }
            }
            if (existing != null) {
                container.repository.updateItem(
                    existing.copy(password = password, updatedAt = System.currentTimeMillis())
                )
            } else {
                container.repository.createTextItem(
                    type = VaultType.SECRET,
                    title = title,
                    username = username,
                    password = password,
                    website = domain.ifBlank { packageName },
                    collectionIds = emptyList()
                )
            }
        }
        callback.onSuccess()
    }

    private data class AutofillFields(
        val usernameId: AutofillId?,
        val passwordId: AutofillId?,
        val usernameNode: android.app.assist.AssistStructure.ViewNode?,
        val passwordNode: android.app.assist.AssistStructure.ViewNode?
    )

    private fun parseFields(structure: android.app.assist.AssistStructure): AutofillFields {
        var usernameId: AutofillId? = null
        var passwordId: AutofillId? = null
        var usernameNode: android.app.assist.AssistStructure.ViewNode? = null
        var passwordNode: android.app.assist.AssistStructure.ViewNode? = null

        fun walk(node: android.app.assist.AssistStructure.ViewNode) {
            if (node.visibility != View.VISIBLE) {
                // Still descend: a visible child can live under an invisible wrapper.
                for (index in 0 until node.childCount) walk(node.getChildAt(index))
                return
            }
            val hints = node.autofillHints?.map { it.lowercase(Locale.US) }.orEmpty()
            val inputType = node.inputType
            val hintText = node.hint?.lowercase(Locale.US).orEmpty()
            val idText = node.idEntry?.lowercase(Locale.US).orEmpty()
            var tagName = ""
            var attributes: Map<String, String> = emptyMap()
            runCatching {
                val htmlInfo = node.htmlInfo
                if (htmlInfo != null) {
                    tagName = htmlInfo.tag.orEmpty()
                    attributes = htmlInfo.attributes.orEmpty()
                        .mapNotNull { pair ->
                            val key = pair.first ?: return@mapNotNull null
                            val value = pair.second ?: return@mapNotNull null
                            key to value
                        }
                        .toMap()
                }
            }
            val role = AutofillFieldHeuristics.role(
                AutofillFieldEvidence(
                    hints = hints,
                    hintText = hintText,
                    idEntry = idText,
                    inputType = inputType,
                    tagName = tagName,
                    attributes = attributes
                )
            )
            if (node.autofillId != null) {
                if (role == AutofillFieldRole.PASSWORD && passwordId == null) {
                    passwordId = node.autofillId
                    passwordNode = node
                } else if (role == AutofillFieldRole.USERNAME && usernameId == null) {
                    usernameId = node.autofillId
                    usernameNode = node
                }
            }
            for (index in 0 until node.childCount) {
                walk(node.getChildAt(index))
            }
        }
        if (structure.windowNodeCount <= 0) {
            return AutofillFields(null, null, null, null)
        }
        for (window in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(window).rootViewNode)
        }
        return AutofillFields(usernameId, passwordId, usernameNode, passwordNode)
    }

    /**
     * Websites this app may receive only because the user approved the association while
     * checking the app's signing certificate. The fingerprint is re-read here so an update or
     * reinstall under a different key silently loses the association.
     */
    private fun approvedWebsites(packageName: String): List<String> {
        if (packageName.isBlank()) return emptyList()
        val fingerprint = AppSigningIdentity.fingerprint(packageName, packageManager)
            ?: return emptyList()
        val json = (application as LockerApp).container.preferences.settings.value
            .autofillAssociationsJson
        return AutofillAssociations.parse(json)
            .filter {
                it.packageName.equals(packageName, ignoreCase = true) &&
                    it.signingSha256.equals(fingerprint, ignoreCase = true)
            }
            .map { it.website }
    }

    /**
     * Offers a single, non-secret unlock action when the vault is locked. The PendingIntent is
     * created by this app and can only be launched through the system's autofill flow; the
     * activity re-checks the lock state and rebuilds the response after authentication.
     */
    private fun unlockResponse(
        fields: AutofillFields,
        packageName: String,
        domain: String,
        cancellationSignal: CancellationSignal,
        inlineSpecs: List<*> = emptyList<Any>(),
        inlineRequest: Parcelable? = null
    ): FillResponse? {
        val ids = listOfNotNull(fields.usernameId, fields.passwordId).toTypedArray()
        if (ids.isEmpty() || cancellationSignal.isCanceled) return null
        val intent = Intent(applicationContext, AutofillAuthActivity::class.java).apply {
            putExtra(AutofillAuthActivity.EXTRA_USERNAME_ID, fields.usernameId)
            putExtra(AutofillAuthActivity.EXTRA_PASSWORD_ID, fields.passwordId)
            putExtra(AutofillAuthActivity.EXTRA_PACKAGE_NAME, packageName)
            putExtra(AutofillAuthActivity.EXTRA_WEB_DOMAIN, domain)
        }
        // Some OEMs do not inject EXTRA_INLINE_SUGGESTIONS_REQUEST into a dataset-auth intent,
        // so carry the IME's request in our own PendingIntent to guarantee the post-unlock strip.
        if (inlineRequest != null) {
            intent.putExtra(AutofillAuthActivity.EXTRA_INLINE_REQUEST, inlineRequest)
        }
        val flags = AutofillAuthIntentFlags.forSdk(Build.VERSION.SDK_INT)
        val sender = PendingIntent.getActivity(applicationContext, 0, intent, flags)
        // The same sender is used by the response-level auth and the inline unlock chip so both
        // paths land in this activity with the identical field ids and origin.
        val response = FillResponse.Builder().setAuthentication(
            ids,
            sender.intentSender,
            AutofillResponseFactory.unlockPresentation(applicationContext.packageName)
        )
        AutofillResponseFactory.unlockDataset(
            AutofillTargets(fields.usernameId, fields.passwordId),
            applicationContext,
            sender,
            inlineSpecs
        )?.let(response::addDataset)
        return response.build()
    }

    /**
     * Finds the visited web origin anywhere in the structure. Browsers are not consistent:
     * some set it on the root node, others on the WebView child.
     */
    private fun findWebDomain(structure: android.app.assist.AssistStructure): String {
        fun walk(node: android.app.assist.AssistStructure.ViewNode): String? {
            if (!node.webDomain.isNullOrBlank()) return node.webDomain
            for (index in 0 until node.childCount) {
                walk(node.getChildAt(index))?.let { return it }
            }
            return null
        }
        for (window in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(window).rootViewNode)?.let { return it }
        }
        return ""
    }

}
