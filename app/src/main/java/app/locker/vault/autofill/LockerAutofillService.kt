package app.locker.vault.autofill

import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.Dataset
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveInfo
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.text.InputType
import android.view.View
import android.view.autofill.AutofillId
import android.view.autofill.AutofillValue
import android.widget.RemoteViews
import app.locker.vault.LockerApp
import app.locker.vault.R
import app.locker.vault.core.AutofillMatching
import app.locker.vault.core.SessionState
import app.locker.vault.core.CollectionLocks
import app.locker.vault.data.VaultType
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * Offline autofill. Datasets are built only while the vault is unlocked; the service
 * never has a network permission and never stores credentials anywhere except the vault.
 */
class LockerAutofillService : AutofillService() {
    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        try {
        val container = (application as LockerApp).container
        if (container.session.state.value != SessionState.UNLOCKED || container.isSampleOnly) {
            callback.onSuccess(null)
            return
        }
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
        val packageName = activeStructure.activityComponent?.packageName.orEmpty()
        val domain = findWebDomain(activeStructure)
        val collections = container.repository.collections.value
        val unlocked = container.unlockedCollections.value
        val all = container.repository.items.value.filter {
            it.type == VaultType.SECRET &&
                it.deletedAt == null &&
                it.archivedAt == null &&
                !it.requireBiometric &&
                // Items in a locked collection are never offered, even as a suggestion.
                !CollectionLocks.isItemHidden(it, collections, unlocked)
        }
        // A browser/WebView supplies the visited origin. Compare the saved site with that
        // origin, never with the browser's package name. Native apps fall back to a package
        // association because Android exposes no web origin there.
        val matching = if (domain.isNotBlank()) {
            all.filter { item -> AutofillMatching.matchesDomain(item.website, domain) }
        } else {
            all.filter { item -> AutofillMatching.matches(item.website, packageName) }
        }

        val datasets = matching.mapNotNull { item ->
            val presentation = RemoteViews(applicationContext.packageName, R.layout.autofill_dataset).apply {
                setTextViewText(R.id.autofill_title, item.title)
                setTextViewText(
                    R.id.autofill_subtitle,
                    item.username.ifBlank { item.website.ifBlank { "Locker password" } }
                )
            }
            val builder = Dataset.Builder(presentation)
            var hasValue = false
            activeFields.usernameId?.let { id ->
                if (item.username.isNotBlank()) {
                    builder.setValue(id, AutofillValue.forText(item.username))
                    hasValue = true
                }
            }
            activeFields.passwordId?.let { id ->
                if (item.password.isNotBlank()) {
                    builder.setValue(id, AutofillValue.forText(item.password))
                    hasValue = true
                }
            }
            if (hasValue) builder.build() else null
        }
        callback.onSuccess(
            if (datasets.isEmpty()) null
            else FillResponse.Builder().apply {
                datasets.forEach { addDataset(it) }
                // Let the platform offer to save a submitted login back into Locker.
                activeFields.passwordId?.let { passwordId ->
                    val ids = listOfNotNull(passwordId, activeFields.usernameId).toTypedArray()
                    setSaveInfo(
                        SaveInfo.Builder(SaveInfo.SAVE_DATA_TYPE_PASSWORD, ids).build()
                    )
                }
            }.build()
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
        val structure = request.fillContexts.lastOrNull()?.structure ?: run {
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
        val domain = findWebDomain(structure)
        val packageName = structure.activityComponent?.packageName.orEmpty()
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
            val variation = inputType and InputType.TYPE_MASK_VARIATION
            val hintText = node.hint?.lowercase(Locale.US).orEmpty()
            val idText = node.idEntry?.lowercase(Locale.US).orEmpty()
            val passwordLike = hints.any { it.contains("password") || it.contains("passcode") } ||
                hintText.contains("password") || hintText.contains("passcode") ||
                idText.contains("password") || idText.contains("passwd") ||
                variation == InputType.TYPE_TEXT_VARIATION_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_VISIBLE_PASSWORD ||
                variation == InputType.TYPE_TEXT_VARIATION_WEB_PASSWORD
            val usernameLike = hints.any {
                it.contains("username") || it.contains("email") ||
                    it == View.AUTOFILL_HINT_EMAIL_ADDRESS
            } || idText.contains("user") || idText.contains("email") ||
                idText.contains("login") || idText.contains("phone") ||
                hintText.contains("user") || hintText.contains("email") ||
                hintText.contains("login") || hintText.contains("phone")
            if (node.autofillId != null) {
                if (passwordLike && passwordId == null) {
                    passwordId = node.autofillId
                    passwordNode = node
                } else if (usernameLike && usernameId == null) {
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
