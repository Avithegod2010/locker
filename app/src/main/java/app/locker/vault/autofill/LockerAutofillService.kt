package app.locker.vault.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.net.Uri
import android.os.Build
import android.os.CancellationSignal
import android.service.autofill.AutofillService
import android.service.autofill.FillCallback
import android.service.autofill.FillRequest
import android.service.autofill.FillResponse
import android.service.autofill.SaveCallback
import android.service.autofill.SaveRequest
import android.view.View
import app.locker.vault.LockerApp
import app.locker.vault.core.AutofillFieldEvidence
import app.locker.vault.core.AutofillFieldHeuristics
import app.locker.vault.core.AutofillFieldRole
import app.locker.vault.core.AutofillFieldTarget
import app.locker.vault.core.AutofillForm
import app.locker.vault.core.AutofillMatching
import app.locker.vault.core.AutofillOrigin
import app.locker.vault.core.AutofillRequestPolicy
import app.locker.vault.core.CollectionLocks
import app.locker.vault.data.VaultType
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.withLock
import java.util.Locale
import java.util.UUID

/** Offline autofill, restricted to the main vault and one attributed credential form. */
class LockerAutofillService : AutofillService() {
    override fun onFillRequest(
        request: FillRequest,
        cancellationSignal: CancellationSignal,
        callback: FillCallback
    ) {
        val response = runCatching {
            val container = (application as LockerApp).container
            val main = container.mainForAutofill(requireUnlocked = false) ?: return@runCatching null
            if (cancellationSignal.isCanceled) return@runCatching null

            // The last context belongs to the current request. Historical contexts are not a
            // fallback for a missing destination or a field in the current structure.
            val structure = request.fillContexts.lastOrNull()?.structure ?: return@runCatching null
            val form = parseFields(structure) ?: return@runCatching null
            val destination = destination(structure, form.origin) ?: return@runCatching null
            val targets = targets(form)
            val approved = container.approvedAutofillWebsites(destination.packageName, destination.signingFingerprint)
            val needsWebConfirmation = destination.origin.kind == AutofillOrigin.Kind.WEB &&
                (destination.origin.scheme != "https" || approved.none {
                    AutofillMatching.normalizeHost(it) == AutofillMatching.normalizeHost(destination.origin.host)
                })
            if (container.mainForAutofill() !== main || needsWebConfirmation) {
                return@runCatching authenticationResponse(targets, destination)
            }

            val epoch = main.session.autofillWriteEpoch()
            val built = AutofillResponseFactory.build(
                targets, main.autofillCandidates(), destination, approved, applicationContext.packageName
            )
            built.takeIf {
                container.mainForAutofill() === main && main.session.autofillWriteEpoch() == epoch &&
                    destination.sameSigner(packageManager)
            }
        }.getOrNull()
        callback.onSuccess(response.takeUnless { cancellationSignal.isCanceled })
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val container = (application as LockerApp).container
        val main = container.mainForAutofill() ?: run {
            callback.onSuccess()
            return
        }
        val lease = main.session.autofillWriteEpoch()
        val pending = runCatching {
            val structure = request.fillContexts.lastOrNull()?.structure ?: return@runCatching null
            val form = parseFields(structure) ?: return@runCatching null
            val destination = destination(structure, form.origin) ?: return@runCatching null
            if (!destination.matchesSaveState(request.clientState, targets(form))) return@runCatching null
            val password = form.password?.let(::fieldText).orEmpty()
            if (password.isBlank()) return@runCatching null
            SaveLogin(
                destination = destination,
                username = form.username?.let(::fieldText).orEmpty(),
                password = password
            )
        }.getOrNull() ?: run {
            callback.onSuccess()
            return
        }
        container.appScope.launch {
            main.restoreMutex.withLock {
                // Recheck after dispatch and close over the *main* repository, not a delegate
                // that could switch to another space before this suspended write completes.
                val stillAllowed = {
                    container.mainForAutofill() === main &&
                        main.session.autofillWriteEpoch() == lease &&
                        pending.destination.sameSigner(packageManager)
                }
                if (!stillAllowed()) {
                    callback.onSuccess()
                    return@withLock
                }
                val origin = pending.destination.origin
                val packageName = pending.destination.packageName
                val site = origin.host.ifBlank { packageName }
                fun matchingItems() = main.repository.items.value.filter { item ->
                    item.type == VaultType.SECRET && item.deletedAt == null &&
                        item.username.equals(pending.username, ignoreCase = true) &&
                        if (origin.kind == AutofillOrigin.Kind.WEB) {
                            // A save may update the exact host only, not another site's row.
                            AutofillMatching.normalizeHost(item.website) == AutofillMatching.normalizeHost(site)
                        } else {
                            item.website.equals(packageName, ignoreCase = true)
                        }
                }
                fun locked(item: app.locker.vault.data.VaultItem): Boolean =
                    item.requireBiometric || item.archivedAt != null ||
                        CollectionLocks.isItemHidden(item, main.repository.collections.value, main.unlockedCollections.value)
                val matching = matchingItems()
                val existing = matching.singleOrNull()
                if (matching.size > 1 || existing?.let(::locked) == true) {
                    callback.onSuccess()
                    return@withLock
                }

                val canCommit = {
                    stillAllowed() && matchingItems() == matching && existing?.let(::locked) != true
                }
                val result = if (existing != null) {
                    main.repository.updateItemGuarded(existing.copy(password = pending.password), canCommit)
                } else {
                    main.repository.createTextItem(
                        type = VaultType.SECRET,
                        title = site,
                        username = pending.username,
                        password = pending.password,
                        website = site,
                        canCommit = canCommit
                    )
                }
                if (result.isSuccess || !stillAllowed()) callback.onSuccess()
                else callback.onFailure("Could not save the login.")
            }
        }
    }

    private data class SaveLogin(val destination: AutofillDestination, val username: String, val password: String)

    private fun fieldText(node: AssistStructure.ViewNode): String =
        node.autofillValue?.takeIf { it.isText }?.textValue?.toString()
            ?: node.text?.toString().orEmpty()

    private fun destination(structure: AssistStructure, origin: AutofillOrigin): AutofillDestination? {
        val pkg = structure.activityComponent?.packageName?.takeIf { it.isNotBlank() } ?: return null
        if (pkg == applicationContext.packageName) return null
        return AutofillDestination(pkg, origin, AppSigningIdentity.fingerprint(pkg, packageManager))
    }

    private fun targets(form: AutofillForm<AssistStructure.ViewNode>) =
        AutofillTargets(form.username?.autofillId, form.password?.autofillId)

    private fun parseFields(structure: AssistStructure): AutofillForm<AssistStructure.ViewNode>? {
        val fields = mutableListOf<AutofillFieldTarget<AssistStructure.ViewNode>>()

        fun walk(node: AssistStructure.ViewNode, parent: AutofillOrigin, window: Int) {
            val html = node.htmlInfo
            val tag = html?.tag.orEmpty().lowercase(Locale.US)
            val className = node.className.orEmpty()
            val boundary = tag in setOf("frame", "iframe", "webview") || className.endsWith("WebView")
            val origin = parent.descend(
                rawDomain = node.webDomain,
                rawScheme = if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.P) node.webScheme else null,
                webBoundary = boundary,
                webEvidence = html != null
            )
            if (node.visibility == View.VISIBLE && node.autofillId != null) {
                val attributes = html?.attributes.orEmpty().mapNotNull { pair ->
                    val key = pair.first ?: return@mapNotNull null
                    val value = pair.second ?: return@mapNotNull null
                    key to value
                }.toMap()
                val role = AutofillFieldHeuristics.role(
                    AutofillFieldEvidence(
                        hints = node.autofillHints?.map { it.lowercase(Locale.US) }.orEmpty(),
                        hintText = node.hint?.lowercase(Locale.US).orEmpty(),
                        idEntry = node.idEntry?.lowercase(Locale.US).orEmpty(),
                        inputType = node.inputType,
                        tagName = tag,
                        attributes = attributes
                    )
                )
                if (role == AutofillFieldRole.USERNAME || role == AutofillFieldRole.PASSWORD) {
                    fields += AutofillFieldTarget(node, role, origin, window, node.isFocused)
                }
            }
            for (index in 0 until node.childCount) walk(node.getChildAt(index), origin, window)
        }

        for (window in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(window).rootViewNode, AutofillOrigin.NATIVE, window)
        }
        return AutofillRequestPolicy.select(fields)
    }

    /** Each request gets its own immutable, one-shot identity and keeps its own field ids. */
    private fun authenticationResponse(targets: AutofillTargets, destination: AutofillDestination): FillResponse? {
        val ids = listOfNotNull(targets.usernameId, targets.passwordId).toTypedArray()
        if (ids.isEmpty()) return null
        val intent = Intent(applicationContext, AutofillAuthActivity::class.java).apply {
            data = Uri.Builder().scheme("locker-autofill").authority("request")
                .appendPath(UUID.randomUUID().toString()).build()
            putExtras(destination.saveState(targets))
        }
        val sender = PendingIntent.getActivity(
            applicationContext, 0, intent,
            PendingIntent.FLAG_ONE_SHOT or PendingIntent.FLAG_IMMUTABLE
        ).intentSender
        return FillResponse.Builder()
            .setAuthentication(ids, sender, AutofillResponseFactory.unlockPresentation(applicationContext.packageName))
            .build()
    }
}
