package app.locker.vault.autofill

import android.app.PendingIntent
import android.app.assist.AssistStructure
import android.content.Intent
import android.net.Uri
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
import kotlinx.coroutines.CancellationException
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
        val container = (application as LockerApp).container
        container.appScope.launch {
            val response = try {
                fillResponse(request, cancellationSignal)
            } catch (e: CancellationException) {
                throw e
            } catch (_: Exception) {
                null
            }
            callback.onSuccess(response.takeUnless { cancellationSignal.isCanceled })
        }
    }

    private suspend fun fillResponse(
        request: FillRequest,
        cancellationSignal: CancellationSignal
    ): FillResponse? {
        val container = (application as LockerApp).container
        val main = container.mainForAutofill(requireUnlocked = false) ?: return null
        if (cancellationSignal.isCanceled) return null
        val inlineSpecs = AutofillInlinePresentation.specsFor(request)
        val inlineRequest = AutofillInlinePresentation.inlineRequestFor(request)

        // Do not recover missing destination or field attribution from an earlier context.
        val structure = request.fillContexts.lastOrNull()?.structure ?: return null
        val form = parseFields(structure) ?: return null
        val destination = destination(structure, form.origin) ?: return null
        val targets = targets(form)
        val approved = container.approvedAutofillWebsites(destination.packageName, destination.signingFingerprint)
        val needsWebConfirmation = destination.origin.kind == AutofillOrigin.Kind.WEB &&
            (destination.origin.scheme != "https" || approved.none {
                AutofillMatching.normalizeHost(it) == AutofillMatching.normalizeHost(destination.origin.host)
            })
        if (container.mainForAutofill() !== main || needsWebConfirmation) {
            return authenticationResponse(targets, destination, inlineSpecs, inlineRequest).takeIf {
                container.mainForAutofill(requireUnlocked = false) === main && destination.sameSigner(packageManager)
            }
        }

        val epoch = main.session.autofillWriteEpoch()
        val restoreGeneration = main.repository.autofillRestoreGeneration() ?: return null
        val unlockedCollections = main.unlockedCollections.value
        val stillAllowed = {
            !cancellationSignal.isCanceled && container.mainForAutofill() === main &&
                main.session.autofillWriteEpoch() == epoch &&
                main.repository.isAutofillRestoreGenerationCurrent(restoreGeneration) &&
                main.unlockedCollections.value == unlockedCollections && destination.sameSigner(packageManager)
        }
        val candidates = main.privateAutofillCandidates(unlockedCollections, stillAllowed) ?: return null
        return AutofillResponseFactory.build(
            targets, candidates, destination, epoch, restoreGeneration, approved, applicationContext.packageName,
            inlineSpecs = inlineSpecs, context = applicationContext
        ).takeIf { stillAllowed() }
    }

    override fun onSaveRequest(request: SaveRequest, callback: SaveCallback) {
        val container = (application as LockerApp).container
        val main = container.mainForAutofill() ?: run {
            callback.onSuccess()
            return
        }
        val lease = main.session.autofillWriteEpoch()
        val restoreGeneration = main.repository.autofillRestoreGeneration() ?: run {
            callback.onSuccess()
            return
        }
        val unlockedCollections = main.unlockedCollections.value
        val pending = runCatching {
            val structure = request.fillContexts.lastOrNull()?.structure ?: return@runCatching null
            val form = parseFields(structure) ?: return@runCatching null
            val destination = destination(structure, form.origin) ?: return@runCatching null
            if (!destination.matchesSaveState(request.clientState, targets(form), lease, restoreGeneration)) {
                return@runCatching null
            }
            val username = form.username?.let(::fieldText).orEmpty()
            val password = form.password?.let(::fieldText).orEmpty()
            if (username.isBlank() || password.isBlank()) return@runCatching null
            SaveLogin(destination, username, password)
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
                        main.repository.isAutofillRestoreGenerationCurrent(restoreGeneration) &&
                        main.unlockedCollections.value == unlockedCollections &&
                        pending.destination.sameSigner(packageManager)
                }
                if (!stillAllowed()) {
                    callback.onSuccess()
                    return@withLock
                }
                val origin = pending.destination.origin
                val packageName = pending.destination.packageName
                val site = origin.host.ifBlank { packageName }
                val result = main.repository.saveAutofillLogin(
                    title = site,
                    username = pending.username,
                    password = pending.password,
                    website = site,
                    restoreGeneration = restoreGeneration,
                    canCommit = stillAllowed,
                    matches = { item ->
                        if (origin.kind == AutofillOrigin.Kind.WEB) {
                            AutofillMatching.sameSaveHost(item.website, site)
                        } else {
                            item.website.equals(packageName, ignoreCase = true)
                        }
                    },
                    isProtected = { item, collections ->
                        item.requireBiometric || item.archivedAt != null ||
                            CollectionLocks.isItemHidden(item, collections, unlockedCollections)
                    }
                )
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
        val fingerprint = AppSigningIdentity.fingerprint(pkg, packageManager) ?: return null
        return AutofillDestination(pkg, origin, fingerprint)
    }

    private fun targets(form: AutofillForm<AssistStructure.ViewNode>) =
        AutofillTargets(form.username?.autofillId, form.password?.autofillId)

    private fun parseFields(structure: AssistStructure): AutofillForm<AssistStructure.ViewNode>? {
        val fields = mutableListOf<AutofillFieldTarget<AssistStructure.ViewNode>>()

        var nodeSequence = 0

        fun walk(
            node: AssistStructure.ViewNode,
            parent: AutofillOrigin,
            window: Int,
            parentScope: Int?,
            htmlFormScope: Int?,
            root: Boolean = false
        ) {
            val nodeScope = ++nodeSequence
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
            val formScope = when {
                tag == "form" -> nodeScope
                boundary || origin != parent -> null
                else -> htmlFormScope
            }
            val credentialScope = if (origin.kind == AutofillOrigin.Kind.NATIVE) parentScope else formScope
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
                    fields += AutofillFieldTarget(node, role, origin, window, node.isFocused, credentialScope)
                }
            }
            for (index in 0 until node.childCount) {
                walk(node.getChildAt(index), origin, window, nodeScope.takeUnless { root }, formScope)
            }
        }

        for (window in 0 until structure.windowNodeCount) {
            walk(structure.getWindowNodeAt(window).rootViewNode, AutofillOrigin.NATIVE, window, null, null, root = true)
        }
        return AutofillRequestPolicy.select(fields)
    }

    /** Each request gets its own immutable, one-shot identity and keeps its own field ids. */
    private fun authenticationResponse(
        targets: AutofillTargets,
        destination: AutofillDestination,
        inlineSpecs: List<*> = emptyList<Any>(),
        inlineRequest: Parcelable? = null
    ): FillResponse? {
        val ids = listOfNotNull(targets.usernameId, targets.passwordId).toTypedArray()
        if (ids.isEmpty() || ids.toSet().size != ids.size) return null
        val intent = Intent(applicationContext, AutofillAuthActivity::class.java).apply {
            data = Uri.Builder().scheme("locker-autofill").authority("request")
                .appendPath(UUID.randomUUID().toString()).build()
            putExtras(destination.saveState(targets))
            if (inlineRequest != null) putExtra(AutofillAuthActivity.EXTRA_INLINE_REQUEST, inlineRequest)
        }
        val flags = AutofillAuthIntentFlags.forSdk(Build.VERSION.SDK_INT) or PendingIntent.FLAG_ONE_SHOT
        val sender = PendingIntent.getActivity(applicationContext, 0, intent, flags)
        val response = FillResponse.Builder().setAuthentication(
            ids,
            sender.intentSender,
            AutofillResponseFactory.unlockPresentation(applicationContext.packageName)
        )
        AutofillResponseFactory.unlockDataset(
            targets, applicationContext, sender, inlineSpecs
        )?.let(response::addDataset)
        return response.build()
    }
}
