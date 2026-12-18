package app.locker.vault.autofill

import android.content.Intent
import android.os.Bundle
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
import app.locker.vault.core.AutofillOrigin
import app.locker.vault.core.UnlockResult
import app.locker.vault.ui.components.BiometricPromptHelper
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.theme.LockerTheme
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Receives the immutable, one-shot destination from [LockerAutofillService]. When the
 * app/site relationship cannot be verified offline, the user confirms the destination
 * before credentials are returned. No credential or saved item title appears beforehand.
 */
class AutofillAuthActivity : FragmentActivity() {

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        val bound = intent.extras
        val targets = AutofillTargets(
            bound?.readAutofillId("username"),
            bound?.readAutofillId("password")
        )
        val packageName = bound?.getString("package").orEmpty()
        val origin = AutofillOrigin.fromBoundRequest(
            bound?.getString("domain").orEmpty(),
            bound?.getString("scheme").orEmpty()
        )
        val destination = AutofillDestination(packageName, origin, bound?.getString("signer"))
        val container = (application as LockerApp).container
        val main = container.mainForAutofill(requireUnlocked = false)
        if (main == null || packageName.isBlank() || packageName == applicationContext.packageName ||
            (origin.kind != AutofillOrigin.Kind.NATIVE && origin.kind != AutofillOrigin.Kind.WEB) ||
            (targets.usernameId == null && targets.passwordId == null) ||
            !destination.sameSigner(packageManager)
        ) {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val epoch = main.session.autofillWriteEpoch()
        val restoreGeneration = main.repository.autofillRestoreGeneration() ?: run {
            setResult(RESULT_CANCELED)
            finish()
            return
        }
        val wasUnlocked = container.mainForAutofill() === main
        val canUseBiometric = !wasUnlocked && container.preferences.settings.value.biometricEnabled &&
            main.session.hasBiometricPayload()

        setContent {
            LockerTheme(container.preferences.settings.value) {
                SecureWindow()
                var password by remember { mutableStateOf("") }
                var error by remember { mutableStateOf<String?>(null) }
                var busy by remember { mutableStateOf(false) }
                val scope = rememberCoroutineScope()

                suspend fun returnResponse() {
                    if (isFinishing || isDestroyed) return
                    val unlockedCollections = main.unlockedCollections.value
                    val stillAllowed = {
                        container.mainForAutofill() === main &&
                            main.session.autofillWriteEpoch() == epoch &&
                            main.repository.isAutofillRestoreGenerationCurrent(restoreGeneration) &&
                            main.unlockedCollections.value == unlockedCollections &&
                            destination.sameSigner(packageManager)
                    }
                    val candidates = try {
                        main.privateAutofillCandidates(unlockedCollections, stillAllowed)
                    } catch (e: CancellationException) {
                        throw e
                    } catch (_: Exception) {
                        null
                    }
                    if (isFinishing || isDestroyed) return
                    if (candidates == null || !stillAllowed()) {
                        setResult(RESULT_CANCELED)
                        finish()
                        return
                    }
                    val response = AutofillResponseFactory.build(
                        targets,
                        candidates,
                        destination,
                        epoch,
                        restoreGeneration,
                        container.approvedAutofillWebsites(packageName, destination.signingFingerprint),
                        applicationContext.packageName
                    )
                    if (response == null || !stillAllowed()) {
                        setResult(RESULT_CANCELED)
                    } else {
                        setResult(
                            RESULT_OK,
                            Intent().putExtra(AutofillManager.EXTRA_AUTHENTICATION_RESULT, response)
                        )
                    }
                    finish()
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
                    Text(if (wasUnlocked) "Confirm autofill" else "Unlock Locker", style = MaterialTheme.typography.headlineSmall)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (origin.kind == AutofillOrigin.Kind.WEB) {
                            "Fill a saved login for ${origin.host} in $packageName? Locker cannot independently verify the site in this app. Continue only if you recognize both."
                        } else {
                            "Continue only if you recognize this app: $packageName."
                        },
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(24.dp))
                    if (wasUnlocked) {
                        PrimaryButton(
                            text = "Fill this destination",
                            enabled = !busy,
                            onClick = {
                                busy = true
                                scope.launch { returnResponse() }
                            }
                        )
                        OutlinedButton(onClick = { finish() }) { Text("Cancel") }
                        return@Column
                    }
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
                            if (container.mainForAutofill(requireUnlocked = false) !== main) {
                                finish()
                                return@PrimaryButton
                            }
                            busy = true
                            error = null
                            val chars = password.toCharArray()
                            scope.launch {
                                val result = try {
                                    withContext(Dispatchers.Default) { main.session.unlockWithPassword(chars) }
                                } finally {
                                    chars.fill('\u0000')
                                }
                                password = ""
                                if (result is UnlockResult.Success) {
                                    returnResponse()
                                } else {
                                    busy = false
                                    error = "Could not unlock. Check the vault password."
                                }
                            }
                        }
                    )
                    if (canUseBiometric) {
                        Spacer(Modifier.height(10.dp))
                        OutlinedButton(
                            enabled = !busy,
                            onClick = {
                                if (container.mainForAutofill(requireUnlocked = false) !== main) {
                                    finish()
                                    return@OutlinedButton
                                }
                                val cipher = main.session.prepareBiometricUnlockCipher()
                                if (cipher == null) {
                                    error = "Biometric unlock is no longer available. Use your password."
                                    return@OutlinedButton
                                }
                                BiometricPromptHelper.authenticate(
                                    activity = this@AutofillAuthActivity,
                                    cipher = cipher,
                                    onSuccess = { authenticated ->
                                        if (container.mainForAutofill(requireUnlocked = false) !== main) {
                                            finish()
                                            return@authenticate
                                        }
                                        val result = main.session.unlockWithBiometricCipher(authenticated)
                                        if (result is UnlockResult.Success) {
                                            busy = true
                                            scope.launch { returnResponse() }
                                        } else {
                                            error = "Biometric unlock failed. Use your password."
                                        }
                                    },
                                    onFailure = { message -> error = message }
                                )
                            },
                            modifier = Modifier.fillMaxWidth()
                        ) { Text("Use biometrics") }
                    }
                }
            }
        }
    }

}
