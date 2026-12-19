package app.locker.vault.ui.screens.settings

import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AddCircle
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.CheckCircle
import androidx.compose.material.icons.rounded.CloudOff
import androidx.compose.material.icons.rounded.RemoveCircle
import androidx.compose.material.icons.rounded.Restore
import androidx.compose.material.icons.rounded.SwapHoriz
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.documentfile.provider.DocumentFile
import app.locker.vault.R
import app.locker.vault.core.Formatting
import app.locker.vault.core.TrialSafety
import app.locker.vault.data.BackupItemChange
import app.locker.vault.data.BackupSummary
import app.locker.vault.data.RestoreDiff
import app.locker.vault.data.RestoreKind
import app.locker.vault.data.RestoreMode
import app.locker.vault.data.RestorePreview
import app.locker.vault.data.RestoreRequest
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet
import kotlinx.coroutines.launch
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale

private fun lastBackupLabel(timestamp: Long): String {
    if (timestamp <= 0L) return "No automatic snapshot yet"
    val format = SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault())
    return "Last snapshot: ${format.format(Date(timestamp))}"
}

@Composable
fun BackupScreen(onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    SecureWindow()

    var progress by remember { mutableStateOf<Float?>(null) }
    var progressTitle by remember { mutableStateOf("Working") }
    var error by remember { mutableStateOf<String?>(null) }
    var status by remember { mutableStateOf<String?>(null) }
    var showCreateDialog by remember { mutableStateOf(false) }
    var createPassword by remember { mutableStateOf("") }
    var createConfirm by remember { mutableStateOf("") }
    var pendingCreatePassword by remember { mutableStateOf("") }
    var showRestorePassword by remember { mutableStateOf(false) }
    var restorePassword by remember { mutableStateOf("") }
    var restoreUri by remember { mutableStateOf<android.net.Uri?>(null) }
    var preview by remember { mutableStateOf<RestorePreview?>(null) }
    var restoreMode by remember { mutableStateOf(RestoreMode.MERGE) }
    var showRestoreReview by remember { mutableStateOf(false) }
    var applySecurityPreferences by remember { mutableStateOf(false) }
    var lastSummary by remember { mutableStateOf<BackupSummary?>(null) }
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    var showKeep by remember { mutableStateOf(false) }
    var showVerifyBackup by remember { mutableStateOf(false) }
    var verifyBackupPassword by remember { mutableStateOf("") }
    var verifyingBackup by remember { mutableStateOf(false) }
    var verifyAnyUri by remember { mutableStateOf<Uri?>(null) }
    var showCloudPassword by remember { mutableStateOf(false) }
    var cloudPassword by remember { mutableStateOf("") }
    var cloudConfirm by remember { mutableStateOf("") }

    val createLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/octet-stream")
    ) { uri ->
        app.session.endExternalActivity()
        if (uri == null) {
            pendingCreatePassword = ""
            return@rememberLauncherForActivityResult
        }
        val password = pendingCreatePassword
        pendingCreatePassword = ""
        if (password.length < 10) return@rememberLauncherForActivityResult
        progressTitle = "Encrypting backup"
        progress = 0f
        error = null
        status = null
        scope.launch {
            val result = app.backupManager.createBackup(
                uri = uri,
                password = password.toCharArray(),
                onProgress = { progress = it }
            )
            progress = null
            result.onSuccess { info ->
                status = "Backup created · ${info.itemCount} items · ${Formatting.bytes(info.totalBytes)}"
            }.onFailure { error = it.message ?: "Could not create backup" }
        }
    }

    val openLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        app.session.endExternalActivity()
        if (uri == null) return@rememberLauncherForActivityResult
        error = null
        lastSummary = null
        restoreUri = uri
        restorePassword = ""
        showRestorePassword = true
    }

    val verifyAnyLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri ->
        app.session.endExternalActivity()
        if (uri != null) {
            verifyAnyUri = uri
            verifyBackupPassword = ""
            showVerifyBackup = true
        }
    }

    val treeLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocumentTree()
    ) { uri ->
        app.session.endExternalActivity()
        if (uri == null) return@rememberLauncherForActivityResult
        runCatching {
            context.contentResolver.takePersistableUriPermission(
                uri,
                Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION
            )
        }
        app.preferences.setAutoBackupTreeUri(uri.toString())
        app.preferences.setAutoBackupEnabled(true)
    }

    SettingsScaffold(title = stringResource(R.string.loc_backup_backup_restore), onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        Text(
            stringResource(R.string.loc_backup_encrypted_locker_archives_written_only_where_you_choose),
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )

        SettingsSectionTitle(stringResource(R.string.loc_backup_status))
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandMint,
                title = stringResource(R.string.loc_backup_last_successful_backup),
                subtitle = lastBackupLabel(settings.autoBackupLastAt),
                value = if (settings.autoBackupLastSizeBytes > 0) {
                    Formatting.bytes(settings.autoBackupLastSizeBytes)
                } else "—",
                onClick = {}
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandMint,
                title = stringResource(R.string.loc_backup_last_full_verification),
                subtitle = if (settings.autoBackupLastVerifiedAt <= 0) {
                    "None yet"
                } else {
                    "Verified ${SimpleDateFormat("d MMM yyyy, HH:mm", Locale.getDefault()).format(Date(settings.autoBackupLastVerifiedAt))}"
                },
                value = if (settings.autoBackupLastVerifiedAt > 0) "OK" else "—",
                onClick = {}
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.CloudOff,
                tint = BrandBlue,
                title = stringResource(R.string.loc_backup_backup_destination),
                subtitle = stringResource(R.string.loc_backup_automatic_snapshots_stay_on_this_device),
                value = if (settings.autoBackupTreeUri.isBlank()) "Not configured" else "Selected",
                onClick = {}
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandViolet,
                title = stringResource(R.string.loc_backup_verify_any_locker_backup),
                subtitle = stringResource(R.string.loc_backup_full_read_only_check_tags_checksum_records_and_files),
                value = stringResource(R.string.loc_backup_run),
                onClick = {
                    app.session.beginExternalActivity()
                    verifyAnyLauncher.launch(arrayOf("*/*"))
                }
            )
        }
        if (settings.autoBackupLastError.isNotBlank()) {
            Spacer(Modifier.height(10.dp))
            InfoBanner(
                icon = Icons.Rounded.Warning,
                tint = MaterialTheme.colorScheme.error,
                title = stringResource(R.string.loc_backup_a_backup_needs_attention),
                text = "Last automatic backup problem: ${settings.autoBackupLastError}. " +
                    "Keep a verified copy elsewhere before relying on it."
            )
        }
        if (app.isSampleOnly) {
            Spacer(Modifier.height(10.dp))
            InfoBanner(
                icon = Icons.Rounded.Warning,
                tint = MaterialTheme.colorScheme.error,
                title = stringResource(R.string.loc_backup_sample_only_vault),
                text = TrialSafety.publicPasswordBackupWarning(true)
                    ?: "Set a personal password before backing up private data."
            )
        }

        SettingsSectionTitle(stringResource(R.string.loc_backup_create_a_backup))
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Archive,
                tint = BrandBlue,
                title = stringResource(R.string.loc_backup_create_encrypted_backup),
                subtitle = stringResource(R.string.loc_backup_items_collections_profile_and_every_attached_file),
                onClick = {
                    createPassword = ""
                    createConfirm = ""
                    showCreateDialog = true
                }
            )
        }

        SettingsSectionTitle(stringResource(R.string.loc_backup_automatic_backups))
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.Archive,
                tint = BrandBlue,
                title = stringResource(R.string.loc_backup_daily_automatic_backup),
                subtitle = if (app.isDecoyActive) {
                    "Disabled inside the decoy vault."
                } else {
                    "Runs on the next password unlock when a day has passed."
                },
                checked = settings.autoBackupEnabled,
                enabled = !app.isDecoyActive,
                onCheckedChange = { enabled ->
                    if (enabled && settings.autoBackupTreeUri.isBlank()) {
                        app.session.beginExternalActivity()
                        treeLauncher.launch(null)
                    } else {
                        app.preferences.setAutoBackupEnabled(enabled)
                    }
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandMint,
                title = stringResource(R.string.loc_backup_backup_folder),
                subtitle = stringResource(R.string.loc_backup_any_folder_including_google_drive),
                value = if (settings.autoBackupTreeUri.isBlank()) "Not chosen" else "Selected",
                onClick = {
                    app.session.beginExternalActivity()
                    treeLauncher.launch(null)
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Restore,
                tint = BrandViolet,
                title = stringResource(R.string.loc_backup_snapshots_to_keep),
                subtitle = lastBackupLabel(settings.autoBackupLastAt),
                value = "${settings.autoBackupKeep}",
                onClick = { showKeep = true }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandMint,
                title = stringResource(R.string.loc_backup_verify_latest_snapshot),
                subtitle = stringResource(R.string.loc_backup_decrypt_the_newest_archive_without_touching_the_vault),
                value = if (verifyingBackup) "Checking…" else "Run",
                onClick = {
                    when {
                        app.isDecoyActive -> android.widget.Toast.makeText(
                            context,
                            "Automatic backups are disabled in the decoy vault",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        settings.autoBackupTreeUri.isBlank() -> android.widget.Toast.makeText(
                            context,
                            "Choose a backup folder first",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                        else -> {
                            verifyBackupPassword = ""
                            showVerifyBackup = true
                        }
                    }
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Archive,
                tint = BrandMint,
                title = stringResource(R.string.loc_backup_back_up_now),
                subtitle = stringResource(R.string.loc_backup_write_one_encrypted_archive_to_the_chosen_folder),
                value = stringResource(R.string.loc_backup_run),
                onClick = {
                    if (settings.autoBackupTreeUri.isBlank()) {
                        app.session.beginExternalActivity()
                        treeLauncher.launch(null)
                    } else {
                        cloudPassword = ""
                        cloudConfirm = ""
                        showCloudPassword = true
                    }
                }
            )
        }
        Spacer(Modifier.height(10.dp))
        WhyNote(
            "Daily snapshots run after you unlock with your password, and older ones beyond the keep limit are removed. The folder can be local or Google Drive; the provider only ever sees encrypted bytes because Android's system picker writes the file, and no cloud account is connected inside Locker."
        )

        if (showCloudPassword) {
            BackupPasswordDialog(
                title = stringResource(R.string.loc_backup_backup_password),
                description = "This password encrypts the archive. It is separate from your vault password and is required to restore it.",
                password = cloudPassword,
                confirm = cloudConfirm,
                onPassword = { cloudPassword = it },
                onConfirm = { cloudConfirm = it },
                onDismiss = { showCloudPassword = false },
                onContinue = {
                    val password = cloudPassword
                    val treeUri = settings.autoBackupTreeUri
                    showCloudPassword = false
                    cloudPassword = ""
                    cloudConfirm = ""
                    if (password.length < 10 || treeUri.isBlank()) return@BackupPasswordDialog
                    progressTitle = "Encrypting backup"
                    progress = 0f
                    error = null
                    status = null
                    scope.launch {
                        val result = withContext(Dispatchers.IO) {
                            runCatching {
                                val tree = DocumentFile.fromTreeUri(context, Uri.parse(treeUri))
                                    ?: error("Cloud folder is unavailable")
                                val target = tree.createFile(
                                    "application/octet-stream",
                                    app.backupManager.suggestedFileName()
                                ) ?: error("Could not create the cloud backup file")
                                val created = app.backupManager.createBackup(
                                    uri = target.uri,
                                    password = password.toCharArray(),
                                    onProgress = { progress = it }
                                )
                                if (created.isFailure) {
                                    target.delete()
                                    throw created.exceptionOrNull() ?: IllegalStateException("Cloud backup failed")
                                }
                                target
                            }
                        }
                        progress = null
                        result.onSuccess {
                            status = "Backup created · encrypted .locker archive"
                        }.onFailure {
                            error = it.message ?: "Could not create the cloud backup"
                        }
                    }
                }
            )
        }

        if (showKeep) {
            AlertDialog(
                onDismissRequest = { showKeep = false },
                title = { Text(stringResource(R.string.loc_backup_snapshots_to_keep)) },
                text = {
                    Column {
                        listOf(3, 5, 10).forEach { count ->
                            Surface(
                                onClick = {
                                    app.preferences.setAutoBackupKeep(count)
                                    showKeep = false
                                },
                                shape = RoundedCornerShape(16.dp),
                                color = MaterialTheme.colorScheme.surfaceContainer,
                                modifier = Modifier
                                    .fillMaxWidth()
                                    .padding(vertical = 3.dp)
                            ) {
                                Text(
                                    "$count snapshots",
                                    style = MaterialTheme.typography.bodyMedium,
                                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 12.dp)
                                )
                            }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = {
                    TextButton(onClick = { showKeep = false }) { Text(stringResource(R.string.loc_backup_close)) }
                }
            )
        }

        if (showVerifyBackup) {
            AlertDialog(
                onDismissRequest = { if (!verifyingBackup) showVerifyBackup = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(28.dp),
                title = { Text(if (verifyAnyUri != null) stringResource(R.string.loc_backup_verify_backup) else stringResource(R.string.loc_backup_verify_latest_snapshot)) },
                text = {
                    Column {
                        Text(
                            stringResource(R.string.loc_backup_enter_the_backup_password_every_record_is_decrypted_and_auth),
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        LockerTextField(
                            value = verifyBackupPassword,
                            onValueChange = { verifyBackupPassword = it },
                            placeholder = stringResource(R.string.loc_backup_backup_password),
                            label = stringResource(R.string.loc_backup_password),
                            keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                            visualTransformation = PasswordVisualTransformation(),
                            isSensitive = true
                        )
                    }
                },
                confirmButton = {
                    TextButton(
                        enabled = verifyBackupPassword.length >= 10 && !verifyingBackup,
                        onClick = {
                            val password = verifyBackupPassword
                            verifyBackupPassword = ""
                            verifyingBackup = true
                            scope.launch {
                                val target = verifyAnyUri ?: withContext(Dispatchers.IO) {
                                    runCatching {
                                        DocumentFile.fromTreeUri(
                                            context,
                                            Uri.parse(settings.autoBackupTreeUri)
                                        )
                                            ?.listFiles()
                                            ?.filter {
                                                it.isFile &&
                                                    it.name?.startsWith("Locker-backup-") == true
                                            }
                                            ?.maxByOrNull { it.name.orEmpty() }
                                            ?.uri
                                    }.getOrNull()
                                }
                                verifyAnyUri = null
                                if (target == null) {
                                    verifyingBackup = false
                                    showVerifyBackup = false
                                    android.widget.Toast.makeText(
                                        context,
                                        "No automatic snapshot found",
                                        android.widget.Toast.LENGTH_SHORT
                                    ).show()
                                    return@launch
                                }
                                val result = withContext(Dispatchers.IO) {
                                    app.backupManager.verify(target, password.toCharArray())
                                }
                                verifyingBackup = false
                                showVerifyBackup = false
                                android.widget.Toast.makeText(
                                    context,
                                    result.fold(
                                        { report ->
                                            if (report.isHealthy) {
                                                "Verified · ${report.itemCount} items · " +
                                                    "${report.fileCount} file records"
                                            } else {
                                                "FAILED · ${report.issues.size} problem(s) found"
                                            }
                                        },
                                        { it.message ?: "Verification failed" }
                                    ),
                                    android.widget.Toast.LENGTH_LONG
                                ).show()
                            }
                        }
                    ) {
                        if (verifyingBackup) {
                            CircularProgressIndicator(
                                modifier = Modifier.size(18.dp),
                                strokeWidth = 2.dp
                            )
                        } else {
                            Text(stringResource(R.string.loc_backup_verify))
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { if (!verifyingBackup) showVerifyBackup = false }
                    ) { Text(stringResource(R.string.loc_backup_cancel)) }
                }
            )
        }

        SettingsSectionTitle(stringResource(R.string.loc_backup_restore))
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Restore,
                tint = BrandViolet,
                title = stringResource(R.string.loc_backup_restore_from_a_locker_file),
                subtitle = stringResource(R.string.loc_backup_preview_the_archive_first_then_merge_or_replace),
                onClick = {
                    error = null
                    status = null
                    preview = null
                    app.session.beginExternalActivity()
                    openLauncher.launch(arrayOf("*/*"))
                }
            )
        }

        if (preview != null) {
            Spacer(Modifier.height(14.dp))
            RestorePreviewCard(
                preview = preview!!,
                mode = restoreMode,
                onMode = { restoreMode = it },
                onRestore = { showRestoreReview = true }
            )
        }

        if (lastSummary != null) {
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(22.dp),
                color = BrandMint.copy(alpha = 0.11f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(15.dp)) {
                    androidx.compose.material3.Icon(
                        Icons.Rounded.CheckCircle,
                        contentDescription = null,
                        tint = BrandMint
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            stringResource(R.string.loc_backup_restore_complete),
                            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${lastSummary!!.itemsRestored} items · " +
                                "${lastSummary!!.collectionsRestored} collections · " +
                                "${lastSummary!!.filesRestored} files",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        }

        if (error != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                error ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.error
            )
        }
        if (status != null) {
            Spacer(Modifier.height(12.dp))
            Text(
                status ?: "",
                style = MaterialTheme.typography.bodySmall,
                color = BrandMint
            )
        }

        Spacer(Modifier.height(12.dp))
        WhyNote(
            "The backup password is separate from your vault password. Without it the file cannot be opened, even by us."
        )
        Spacer(Modifier.height(34.dp))
    }

    if (progress != null) {
        AlertDialog(
            onDismissRequest = {},
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text(progressTitle) },
            text = {
                Column {
                    LinearProgressIndicator(
                        progress = { progress ?: 0f },
                        modifier = Modifier.fillMaxWidth()
                    )
                    Spacer(Modifier.height(12.dp))
                    Text(
                        "${((progress ?: 0f) * 100).toInt()}%",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            },
            confirmButton = {}
        )
    }

    if (showCreateDialog) {
        BackupPasswordDialog(
            title = stringResource(R.string.loc_backup_backup_password),
            description = "Use a long, unique password. You will need it to restore this file.",
            password = createPassword,
            confirm = createConfirm,
            onPassword = { createPassword = it },
            onConfirm = { createConfirm = it },
            onDismiss = { showCreateDialog = false },
            onContinue = {
                pendingCreatePassword = createPassword
                showCreateDialog = false
                app.session.beginExternalActivity()
                createLauncher.launch(app.backupManager.suggestedFileName())
            }
        )
    }

    if (showRestorePassword && restoreUri != null) {
        BackupPasswordDialog(
            title = stringResource(R.string.loc_backup_open_backup),
            description = "Enter the password used when this .locker file was created.",
            password = restorePassword,
            confirm = null,
            error = error,
            onPassword = { restorePassword = it; error = null },
            onConfirm = {},
            onDismiss = { if (progress == null) { showRestorePassword = false; restoreUri = null; error = null } },
            onContinue = {
                val uri = restoreUri
                if (uri == null) return@BackupPasswordDialog
                progressTitle = "Inspecting backup"
                progress = 0f
                error = null
                scope.launch {
                    val result = app.backupManager.previewRestore(
                        uri,
                        restorePassword.toCharArray()
                    )
                    progress = null
                    result.onSuccess {
                        preview = it
                        showRestorePassword = false
                    }.onFailure {
                        error = it.message ?: "Could not open backup"
                    }
                }
            }
        )
    }

    if (showRestoreReview && preview != null) {
        RestoreReviewDialog(
            preview = preview!!,
            mode = restoreMode,
            applySecurityPreferences = applySecurityPreferences,
            onApplySecurityChange = { applySecurityPreferences = it },
            onDismiss = { showRestoreReview = false },
            onConfirm = {
                showRestoreReview = false
                progressTitle = "Restoring"
                performRestore(
                    app, restoreUri, restorePassword, restoreMode, applySecurityPreferences,
                    onProgress = { progress = it },
                    onDone = { summary ->
                        progress = null
                        lastSummary = summary
                        status = "Restored ${summary.itemsRestored} items and ${summary.filesRestored} files" +
                            if (summary.biometricReEnrollNeeded) {
                                " · enable biometric unlock again in Security"
                            } else ""
                        preview = null
                    },
                    onError = { error = it; progress = null }
                )
            }
        )
    }
}

private fun performRestore(
    app: app.locker.vault.AppContainer,
    uri: android.net.Uri?,
    password: String,
    mode: RestoreMode,
    applySecurityPreferences: Boolean,
    onProgress: (Float) -> Unit,
    onDone: (BackupSummary) -> Unit,
    onError: (String) -> Unit
) {
    if (uri == null) {
        onError("No backup selected")
        return
    }
    app.appScope.launch {
        val kind = if (mode == RestoreMode.REPLACE) {
            RestoreKind.SAME_VAULT_REPLACE
        } else {
            RestoreKind.SAME_VAULT_MERGE
        }
        val passwordCopy = password.toCharArray()
        val result = try {
            app.restoreCoordinator.restore(
                RestoreRequest(
                    uri, passwordCopy, kind,
                    applyDevicePreferences = applySecurityPreferences
                )
            )
        } finally {
            passwordCopy.fill('\u0000')
        }
        result.onSuccess { summary ->
            onDone(
                BackupSummary(
                    itemsRestored = summary.itemsRestored,
                    collectionsRestored = summary.collectionsRestored,
                    filesRestored = summary.filesRestored,
                    replaced = mode == RestoreMode.REPLACE,
                    biometricReEnrollNeeded = summary.biometricReEnrollNeeded,
                    devicePreferencesApplied = summary.devicePreferencesApplied
                )
            )
        }.onFailure { onError(it.message ?: "Could not restore backup") }
    }
}

@Composable
private fun RestorePreviewCard(
    preview: RestorePreview,
    mode: RestoreMode,
    onMode: (RestoreMode) -> Unit,
    onRestore: () -> Unit
) {
    val backup = preview.backup
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Text(
                stringResource(R.string.loc_backup_backup_preview),
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Spacer(Modifier.height(6.dp))
            Text(
                "${backup.itemCount} items · ${backup.collectionCount} collections · " +
                    "${backup.fileCount} files · ${Formatting.bytes(backup.totalBytes)}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Text(
                "Created ${Formatting.fullDate(backup.createdAt)}",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f)
            )
            Spacer(Modifier.height(12.dp))
            if (!backup.matchesCurrentVault) {
                Text(
                    stringResource(R.string.loc_backup_this_backup_belongs_to_a_different_vault_and_cannot_be_resto),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            } else {
                Row(horizontalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
                    ModeChip("Merge", mode == RestoreMode.MERGE) { onMode(RestoreMode.MERGE) }
                    ModeChip("Replace", mode == RestoreMode.REPLACE) { onMode(RestoreMode.REPLACE) }
                }
                Spacer(Modifier.height(12.dp))
                RestoreChangeHighlights(preview.diffFor(mode))
                Spacer(Modifier.height(14.dp))
                PrimaryButton(text = stringResource(R.string.loc_backup_review_and_restore), onClick = onRestore)
            }
        }
    }
}

/** Compact category counts plus the first few affected item names. */
@Composable
private fun RestoreChangeHighlights(diff: RestoreDiff) {
    Column(verticalArrangement = androidx.compose.foundation.layout.Arrangement.spacedBy(8.dp)) {
        ChangeLine(
            icon = Icons.Rounded.AddCircle,
            label = stringResource(R.string.loc_backup_added),
            items = diff.added,
            tint = BrandMint
        )
        ChangeLine(
            icon = Icons.Rounded.SwapHoriz,
            label = stringResource(R.string.loc_backup_replaced),
            items = diff.replaced,
            tint = BrandBlue
        )
        ChangeLine(
            icon = Icons.Rounded.RemoveCircle,
            label = if (diff.mode == RestoreMode.REPLACE) "Removed"
            else "Removed (merge keeps current items)",
            items = diff.removed,
            tint = if (diff.removedCount > 0) MaterialTheme.colorScheme.error
            else MaterialTheme.colorScheme.onSurfaceVariant
        )
        if (diff.unchangedCount > 0) {
            Text(
                "${diff.unchangedCount} unchanged item" +
                    if (diff.unchangedCount == 1) "" else "s",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (!diff.hasChanges) {
            Text(
                stringResource(R.string.loc_backup_this_backup_matches_the_current_vault_no_items_will_change),
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun ChangeLine(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    items: List<BackupItemChange>,
    tint: androidx.compose.ui.graphics.Color
) {
    Column {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.Icon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface,
                modifier = Modifier.weight(1f)
            )
            Text(
                "${items.size}",
                style = MaterialTheme.typography.labelMedium.copy(fontWeight = FontWeight.SemiBold),
                color = tint
            )
        }
        if (items.isNotEmpty()) {
            Text(
                items.take(3).joinToString(" - ") { it.title } +
                    if (items.size > 3) "  +${items.size - 3} more" else "",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 2,
                overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 24.dp, top = 2.dp)
            )
        }
    }
}

@Composable
private fun RestoreReviewDialog(
    preview: RestorePreview,
    mode: RestoreMode,
    applySecurityPreferences: Boolean,
    onApplySecurityChange: (Boolean) -> Unit,
    onDismiss: () -> Unit,
    onConfirm: () -> Unit
) {
    val diff = preview.diffFor(mode)
    val destructive = mode == RestoreMode.REPLACE
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        icon = {
            androidx.compose.material3.Icon(
                if (destructive) Icons.Rounded.Warning else Icons.Rounded.Restore,
                contentDescription = null
            )
        },
        title = { Text(if (destructive) stringResource(R.string.loc_backup_replace_this_vault) else stringResource(R.string.loc_backup_review_restore)) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    stringResource(
                        R.string.loc_backup_review_counts,
                        diff.addedCount, diff.replacedCount, diff.removedCount, diff.unchangedCount
                    ),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (destructive) {
                        stringResource(R.string.loc_backup_review_replace_warning)
                    } else {
                        stringResource(R.string.loc_backup_review_merge_warning)
                    },
                    style = MaterialTheme.typography.bodySmall,
                    color = if (destructive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(10.dp))
                Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
                    Checkbox(
                        checked = applySecurityPreferences,
                        onCheckedChange = onApplySecurityChange
                    )
                    Text(
                        stringResource(R.string.loc_backup_also_restore_security_network_settings),
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    stringResource(R.string.loc_backup_off_by_default_this_device_keeps_its_own_network_backup_and),
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                RestoreChangeSection(stringResource(R.string.loc_backup_added), diff.added, BrandMint, Icons.Rounded.AddCircle)
                RestoreChangeSection(stringResource(R.string.loc_backup_replaced), diff.replaced, BrandBlue, Icons.Rounded.SwapHoriz)
                if (destructive) {
                    RestoreChangeSection(
                        stringResource(R.string.loc_backup_review_removed),
                        diff.removed,
                        MaterialTheme.colorScheme.error,
                        Icons.Rounded.RemoveCircle
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onConfirm) {
                Text(
                    stringResource(if (destructive) R.string.loc_backup_review_replace_vault else R.string.loc_backup_restore),
                    color = if (destructive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.loc_backup_cancel)) }
        }
    )
}

/** Full, capped list for the review dialog. */
@Composable
private fun RestoreChangeSection(
    title: String,
    items: List<BackupItemChange>,
    tint: androidx.compose.ui.graphics.Color,
    icon: androidx.compose.ui.graphics.vector.ImageVector
) {
    Column(Modifier.padding(top = 14.dp)) {
        Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
            androidx.compose.material3.Icon(
                icon,
                contentDescription = null,
                tint = tint,
                modifier = Modifier.size(16.dp)
            )
            Spacer(Modifier.width(8.dp))
            Text(
                "$title (${items.size})",
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
        }
        if (items.isEmpty()) {
            Text(
                stringResource(R.string.loc_backup_none),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 4.dp)
            )
            return@Column
        }
        items.take(MAX_DIFF_ROWS).forEach { item ->
            Row(
                verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                modifier = Modifier.padding(start = 24.dp, top = 4.dp)
            ) {
                Text(
                    item.title,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    item.typeLabel,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        if (items.size > MAX_DIFF_ROWS) {
            Text(
                "+${items.size - MAX_DIFF_ROWS} more",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(start = 24.dp, top = 4.dp)
            )
        }
    }
}

private const val MAX_DIFF_ROWS = 50

@Composable
private fun ModeChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 18.dp, vertical = 10.dp)
        )
    }
}

@Composable
private fun BackupPasswordDialog(
    title: String,
    description: String,
    password: String,
    confirm: String?,
    error: String? = null,
    onPassword: (String) -> Unit,
    onConfirm: (String) -> Unit,
    onDismiss: () -> Unit,
    onContinue: () -> Unit
) {
    val valid = password.length >= 10 && (confirm == null || password == confirm)
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = { Text(title, style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column(
                Modifier
                    .height(440.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    description,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                LockerTextField(
                    value = password,
                    onValueChange = onPassword,
                    placeholder = stringResource(R.string.loc_backup_at_least_10_characters),
                    label = stringResource(R.string.loc_backup_password),
                    required = true,
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                    visualTransformation = PasswordVisualTransformation(),
                    isSensitive = true
                )
                if (confirm != null) {
                    Spacer(Modifier.height(14.dp))
                    LockerTextField(
                        value = confirm,
                        onValueChange = onConfirm,
                        placeholder = stringResource(R.string.loc_backup_repeat_the_password),
                        label = stringResource(R.string.loc_backup_confirm),
                        required = true,
                        keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password),
                        visualTransformation = PasswordVisualTransformation(),
                        isSensitive = true
                    )
                }
                if (!error.isNullOrBlank()) {
                    Spacer(Modifier.height(12.dp))
                    Text(
                        error ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onContinue, enabled = valid) { Text(stringResource(R.string.loc_backup_continue)) }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text(stringResource(R.string.loc_backup_cancel)) }
        }
    )
}
