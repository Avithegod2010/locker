package app.locker.vault.autofill

import android.content.Intent
import android.os.Build
import android.os.Bundle
import android.view.autofill.AutofillId
import android.view.autofill.AutofillManager
import androidx.activity.compose.setContent
import androidx.fragment.app.FragmentActivity
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.locker.vault.LockerApp
import app.locker.vault.core.AutofillAssociations
import app.locker.vault.core.AutofillCandidate
import app.locker.vault.core.CollectionLocks
import app.locker.vault.core.SessionState
import app.locker.vault.core.UnlockResult
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.BiometricPromptHelper
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.theme.LockerTheme
import kotlinx.coroutines.launch

/**
 * Launched only through the PendingIntent handed to the autofill framework by
 * [LockerAutofillService]. It authenticates against the real vault, then returns a filled
 * response as an authentication result. Until that point no dataset, item title or credential
 * has ever left the vault: the pre-auth response contains a single static "Unlock" presentation.
 *
 * The activity is not exported. It is started with a PendingIntent created by this app, so
 * another app cannot launch it directly or smuggle in different field ids.
 */
class AutofillAuthActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val targets = AutofillTargets(
            readId(EXTRA_USERNAME_ID),
            readId(EXTRA_PASSWORD_ID)
        )
        val packageName = intent.getStringExtra(EXTRA_PACKAGE_NAME).orEmpty()
        val webDomain = intent.getStringExtra(EXTRA_WEB_DOMAIN).orEmpty()
        // The service carries the keyboard's inline request in our own PendingIntent; the
        // framework-injected extra is a fallback. Both let the post-unlock response populate
        // the same suggestion strip.
        val inlineSpecs = AutofillInlinePresentation.specsFromAuthIntent(
            intent, EXTRA_INLINE_REQUEST
        ).ifEmpty { AutofillInlinePresentation.specsFromAuthIntent(intent) }
        val container = (application as LockerApp).container
        val canUseBiometric = container.preferences.settings.value.biometricEnabled &&
            container.mainSpace.session.hasBiometricPayload()

        setContent {
            LockerTheme(container.preferences.settings.value) {
                // SecureWindow and other shared components read LocalAppContainer.
                CompositionLocalProvider(LocalAppContainer provides container) {
                SecureWindow()
                var password by remember { mutableStateOf("") }
                var error by remember { mutableStateOf<String?>(null) }
                var busy by remember { mutableStateOf(false) }
                var biometricPromptShown by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                fun returnResponse() {
                    if (isFinishing || isDestroyed) return
                    if (container.session.state.value != SessionState.UNLOCKED ||
                        container.isSampleOnly || container.isDecoyActive || container.isHiddenActive
                    ) {
                        setResult(RESULT_CANCELED)
                        finish()
                        return
                    }
                    val collections = container.repository.collections.value
                    val unlocked = container.unlockedCollections.value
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
                            collectionHidden = CollectionLocks.isItemHidden(item, collections, unlocked)
                        )
                    }
                    val response = AutofillResponseFactory.build(
                        targets = targets,
                        candidates = candidates,
                        packageName = packageName,
                        webDomain = webDomain,
                        approvedWebsites = approvedWebsites(packageName),
                        contextPackage = applicationContext.packageName,
                        inlineSpecs = inlineSpecs,
                        context = applicationContext
                    )
                    if (response == null) {
                        setResult(RESULT_CANCELED)
                    } else {
                        setResult(
                            RESULT_OK,
                            Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response)
                        )
                    }
                    finish()
                }

                fun startBiometricUnlock() {
                    if (busy) return
                    busy = true
                    error = null
                    val cipher = container.mainSpace.session.prepareBiometricUnlockCipher()
                    if (cipher == null) {
                        busy = false
                        error = "Biometric unlock is no longer available. Use your password."
                        return
                    }
                    BiometricPromptHelper.authenticate(
                        activity = this@AutofillAuthActivity,
                        cipher = cipher,
                        onSuccess = { authenticated ->
                            val result = container.mainSpace.session
                                .unlockWithBiometricCipher(authenticated)
                            if (result is UnlockResult.Success) {
                                container.activateMainAfterUnlock()
                                scope.launch {
                                    val refresh = runCatching { container.repository.refresh() }
                                    val failure = refresh.exceptionOrNull()
                                    if (failure is kotlinx.coroutines.CancellationException) {
                                        busy = false
                                        throw failure
                                    }
                                    if (failure != null) {
                                        busy = false
                                        error = failure.message
                                            ?: "Could not load vault items. Try again."
                                        return@launch
                                    }
                                    busy = false
                                    returnResponse()
                                }
                            } else {
                                busy = false
                                error = "Biometric unlock failed. Use your password."
                            }
                        },
                        onFailure = { message ->
                            busy = false
                            error = message
                        },
                        onCancelled = {
                            busy = false
                            error = null
                        }
                    )
                }

                LaunchedEffect(canUseBiometric) {
                    if (canUseBiometric && !biometricPromptShown) {
                        biometricPromptShown = true
                        kotlinx.coroutines.delay(650)
                        startBiometricUnlock()
                    }
                }

                Column(
                    modifier = Modifier
                        .fillMaxSize()
                        .statusBarsPadding()
                        .navigationBarsPadding()
                        .padding(24.dp),
                    horizontalAlignment = Alignment.CenterHorizontally
                ) {
                    Spacer(Modifier.height(36.dp))
                    Text("Unlock Locker", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        "Authentication is required before Locker can fill a saved login here.",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))
                    LockerTextField(
                        value = password,
                        onValueChange = { password = it },
                        placeholder = "Vault password",
                        label = "Vault password",
                        isSensitive = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    error?.let {
                        Spacer(Modifier.height(8.dp))
                        Text(it, color = MaterialTheme.colorScheme.error, style = MaterialTheme.typography.bodySmall)
                    }
                    Spacer(Modifier.height(16.dp))
                    PrimaryButton(
                        text = "Unlock and fill",
                        enabled = !busy && password.isNotEmpty(),
                        onClick = {
                            busy = true
                            error = null
                            val chars = password.toCharArray()
                            scope.launch {
                                val result = container.unlockForAutofill(chars)
                                chars.fill('\u0000')
                                password = ""
                                busy = false
                                if (result is UnlockResult.Success) {
                                    container.activateMainAfterUnlock()
                                    returnResponse()
                                } else {
                                    error = (result as? app.locker.vault.core.UnlockResult.Failure)?.message
                                        ?: "Could not unlock. Check the vault password."
                                }
                            }
                        }
                    )
                    if (canUseBiometric) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            onClick = { startBiometricUnlock() },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Use biometrics") }
                    }
                }
                }
            }
        }
    }

    /** Same signing-bound association check as the service; no approval, no dataset. */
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

    private fun readId(key: String): AutofillId? =
        if (Build.VERSION.SDK_INT >= Build.VERSION_CODES.TIRAMISU) {
            intent.getParcelableExtra(key, AutofillId::class.java)
        } else {
            @Suppress("DEPRECATION")
            intent.getParcelableExtra(key)
        }

    companion object {
        const val EXTRA_USERNAME_ID = "app.locker.vault.autofill.username_id"
        const val EXTRA_PASSWORD_ID = "app.locker.vault.autofill.password_id"
        const val EXTRA_PACKAGE_NAME = "app.locker.vault.autofill.package_name"
        const val EXTRA_WEB_DOMAIN = "app.locker.vault.autofill.web_domain"
        const val EXTRA_INLINE_REQUEST = "app.locker.vault.autofill.inline_request"
    }
}