package app.locker.vault.ui.screens.onboarding

import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material3.Checkbox
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import app.locker.vault.R
import app.locker.vault.core.Formatting
import app.locker.vault.data.BackupArchive
import app.locker.vault.data.BackupManager
import app.locker.vault.data.RestoreKind
import app.locker.vault.data.RestoreRequest
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.LockerCard
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import kotlinx.coroutines.launch
import java.io.File

/**
 * Fresh-install restoration. This is deliberately separate from the in-app merge/replace
 * actions: the archive's original master key is adopted, never replaced, so every encrypted
 * record remains readable. The user chooses a *new* vault password and receives a *new*
 * recovery code after the restore commits.
 */
@Composable
fun RestoreVaultScreen(onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()

    var uri by remember { mutableStateOf<Uri?>(null) }
    var backupPassword by remember { mutableStateOf("") }
    var newPassword by remember { mutableStateOf("") }
    var confirmPassword by remember { mutableStateOf("") }
    var report by remember { mutableStateOf<BackupArchive.VerificationReport?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var busy by remember { mutableStateOf(false) }
    var applySecurityPreferences by remember { mutableStateOf(false) }

    val pick = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { picked ->
        if (picked != null) {
            uri = picked
            report = null
            error = null
        }
    }

    fun verify() {
        val selected = uri ?: run { error = "Choose a .locker backup first"; return }
        if (backupPassword.length < 10) {
            error = "Enter the backup password (at least 10 characters)"
            return
        }
        busy = true
        error = null
        scope.launch {
            val password = backupPassword.toCharArray()
            val result = app.backupManager.verify(selected, password)
            password.fill('\u0000')
            result.onSuccess { value ->
                report = value
                error = if (value.isHealthy) null else {
                    "This backup failed verification: " +
                        (value.issues.firstOrNull()?.userMessage() ?: "the archive is damaged") +
                        ". Do not restore it."
                }
            }.onFailure { t ->
                error = t.message ?: "Could not read this backup"
            }
            busy = false
        }
    }

    fun restore() {
        val selected = uri
        val verified = report
        when {
            selected == null -> { error = "Choose a .locker backup first"; return }
            verified == null || !verified.isHealthy -> { error = "Verify the backup before restoring"; return }
            newPassword.length < 10 -> { error = "Choose a new vault password of at least 10 characters"; return }
            newPassword != confirmPassword -> { error = "The new passwords do not match"; return }
            else -> {
                busy = true
                error = null
                val required = verified.totalBytes * 3 + 64L * 1024 * 1024
                if (!BackupArchive.hasRoomFor(File(context.filesDir, "restore_staging"), required)) {
                    error = "Not enough free storage to restore this backup safely"
                    busy = false
                    return
                }
                // Run on the application scope, not the composition scope: a successful restore
                // switches the session to recovery-code setup, which disposes this screen. The
                // restore must survive that disposal and show any real failure on this screen.
                app.appScope.launch {
                    val backup = backupPassword.toCharArray()
                    val fresh = newPassword.toCharArray()
                    val result = try {
                        app.restoreCoordinator.restore(
                            RestoreRequest(
                                selected,
                                backup,
                                RestoreKind.FRESH_INSTALL,
                                fresh,
                                applyDevicePreferences = applySecurityPreferences
                            )
                        )
                    } finally {
                        backup.fill('\u0000')
                        fresh.fill('\u0000')
                    }
                    result.onFailure { t -> error = t.message ?: "Restoration failed" }
                    // On success the session enters recovery-code setup and this screen is replaced.
                    busy = false
                }
            }
        }
    }

    SecureWindow()
    Column(
        modifier = Modifier
            .fillMaxSize()
                .statusBarsPadding()
                .navigationBarsPadding()
                .verticalScroll(rememberScrollState())
                .padding(horizontal = 24.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Spacer(Modifier.height(24.dp))
            Icon(Icons.Rounded.Restore, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.loc_onboard_restore_title), style = MaterialTheme.typography.headlineMedium)
            Spacer(Modifier.height(8.dp))
            Text(
                stringResource(R.string.loc_onboard_restore_description),
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(20.dp))

            LockerCard(modifier = Modifier.fillMaxWidth()) {
                Text(stringResource(R.string.loc_onboard_restore_step_choose), style = MaterialTheme.typography.titleMedium)
                Spacer(Modifier.height(8.dp))
                Text(
                    uri?.lastPathSegment ?: stringResource(R.string.loc_onboard_restore_no_file),
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                OutlinedButton(
                    onClick = { pick.launch(arrayOf("*/*")) },
                    modifier = Modifier.fillMaxWidth()
                ) { Text(stringResource(R.string.loc_onboard_restore_choose_file)) }

                Spacer(Modifier.height(16.dp))
                LockerTextField(
                    value = backupPassword,
                    onValueChange = { backupPassword = it; error = null },
                    placeholder = stringResource(R.string.loc_onboard_restore_backup_password),
                    label = stringResource(R.string.loc_onboard_restore_step_backup_password),
                    isSensitive = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(
                        keyboardType = KeyboardType.Password,
                        imeAction = ImeAction.Next
                    )
                )
                Spacer(Modifier.height(10.dp))
                PrimaryButton(text = stringResource(R.string.loc_onboard_restore_verify), onClick = { verify() }, enabled = !busy)

                report?.let { value ->
                    Spacer(Modifier.height(16.dp))
                    Text(stringResource(R.string.loc_onboard_restore_step_verification), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        if (value.isHealthy) stringResource(R.string.loc_onboard_restore_verified)
                        else "FAILED · ${value.issues.size} problem(s) found",
                        style = MaterialTheme.typography.bodyMedium,
                        color = if (value.isHealthy) MaterialTheme.colorScheme.primary
                        else MaterialTheme.colorScheme.error
                    )
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${value.itemCount} items · ${value.collectionCount} collections · " +
                            "${value.fileCount + value.thumbCount} file records · " +
                            Formatting.bytes(value.totalBytes),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Text(
                        "Backup format v${value.formatVersion} · key derivation v${value.kdfVersion}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            if (report?.isHealthy == true) {
                Spacer(Modifier.height(16.dp))
                LockerCard(modifier = Modifier.fillMaxWidth()) {
                    Text(stringResource(R.string.loc_onboard_restore_step_credentials), style = MaterialTheme.typography.titleMedium)
                    Spacer(Modifier.height(8.dp))
                    Text(
                        stringResource(R.string.loc_onboard_restore_new_credentials_description),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(12.dp))
                    LockerTextField(
                        value = newPassword,
                        onValueChange = { newPassword = it },
                        placeholder = stringResource(R.string.loc_onboard_restore_new_password),
                        isSensitive = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    Spacer(Modifier.height(10.dp))
                    LockerTextField(
                        value = confirmPassword,
                        onValueChange = { confirmPassword = it },
                        placeholder = stringResource(R.string.loc_onboard_restore_confirm_new_password),
                        isSensitive = true,
                        visualTransformation = PasswordVisualTransformation(),
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                    )
                    Spacer(Modifier.height(14.dp))
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Checkbox(
                            checked = applySecurityPreferences,
                            onCheckedChange = { applySecurityPreferences = it }
                        )
                        Text(
                            stringResource(R.string.loc_onboard_restore_security_settings),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Text(
                        stringResource(R.string.loc_onboard_restore_settings_warning),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(14.dp))
                    PrimaryButton(text = stringResource(R.string.loc_onboard_restore_action), onClick = { restore() }, enabled = !busy)
                }
            }

            if (error != null) {
                Spacer(Modifier.height(12.dp))
                Text(
                    error ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            Spacer(Modifier.height(12.dp))
            TextButton(onClick = onBack, enabled = !busy) { Text(stringResource(R.string.loc_onboard_back)) }
        Spacer(Modifier.height(24.dp))
    }
}
