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
import app.locker.vault.data.RestoreDiff
import app.locker.vault.data.RestoreKind
import app.locker.vault.data.RestoreMode
import app.locker.vault.data.RestorePreview
import app.locker.vault.data.RestoreRequest
import app.locker.vault.data.RestoreResult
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
    var lastSummary by remember { mutableStateOf<RestoreResult?>(null) }
    val restoreCleanupPending by app.restoreCoordinator.cleanupPending.collectAsStateWithLifecycle()
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val activeSpace by app.activeSpace.collectAsStateWithLifecycle()
    val canRestore = activeSpace.restoreCoordinator.supportsRestore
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

    SettingsScaffold(title = "Backup & restore", onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        Text(
            "Encrypted .locker archives, written only where you choose.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )

        SettingsSectionTitle("Status")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandMint,
                title = "Last successful backup",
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
                title = "Last full verification",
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
                title = "Backup destination",
                subtitle = "Automatic snapshots go to the selected folder.",
                value = if (settings.autoBackupTreeUri.isBlank()) "Not configured" else "Selected",
                onClick = {}
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandViolet,
                title = "Verify any .locker backup",
                subtitle = "Full read-only check: tags, checksum, records and files.",
                value = "Run",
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
                title = "A backup needs attention",
                text = "Last automatic backup problem: ${settings.autoBackupLastError}. " +
                    "Keep a verified copy elsewhere before relying on it."
            )
        }
        if (app.isSampleOnly) {
            Spacer(Modifier.height(10.dp))
            InfoBanner(
                icon = Icons.Rounded.Warning,
                tint = MaterialTheme.colorScheme.error,
                title = "Sample-only vault",
                text = TrialSafety.publicPasswordBackupWarning(true)
                    ?: "Set a personal password before backing up private data."
            )
        }

        SettingsSectionTitle("Create a backup")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Archive,
                tint = BrandBlue,
                title = "Create encrypted backup",
                subtitle = "Items, collections, profile, and every attached file.",
                onClick = {
                    createPassword = ""
                    createConfirm = ""
                    showCreateDialog = true
                }
            )
        }

        SettingsSectionTitle("Automatic backups")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.Archive,
                tint = BrandBlue,
                title = "Daily automatic backup",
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
                title = "Backup folder",
                subtitle = "Any folder, including Google Drive.",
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
                title = "Snapshots to keep",
                subtitle = lastBackupLabel(settings.autoBackupLastAt),
                value = "${settings.autoBackupKeep}",
                onClick = { showKeep = true }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.CheckCircle,
                tint = BrandMint,
                title = "Verify latest snapshot",
                subtitle = "Decrypt the newest archive without touching the vault.",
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
                title = "Back up now",
                subtitle = "Write one encrypted archive to the chosen folder.",
                value = "Run",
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
            "Daily snapshots run after you unlock with your password, and older ones beyond the keep limit are removed. The folder can be local or Google Drive; the provider only ever sees encrypted bytes because Android's system picker writes the file, and no cloud account is connected inside Locker. Free space can't be checked for arbitrary folder providers, so Locker verifies each snapshot and removes incomplete files if the write fails."
        )

        if (showCloudPassword) {
            BackupPasswordDialog(
                title = "Backup password",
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
                title = { Text("Snapshots to keep") },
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
                    TextButton(onClick = { showKeep = false }) { Text("Close") }
                }
            )
        }

        if (showVerifyBackup) {
            AlertDialog(
                onDismissRequest = { if (!verifyingBackup) showVerifyBackup = false },
                containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
                shape = RoundedCornerShape(28.dp),
                title = { Text(if (verifyAnyUri != null) "Verify backup" else "Verify latest snapshot") },
                text = {
                    Column {
                        Text(
                            "Enter the backup password. Every record is decrypted and authenticated, the checksum is checked, and the vault is not modified.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                        Spacer(Modifier.height(12.dp))
                        LockerTextField(
                            value = verifyBackupPassword,
                            onValueChange = { verifyBackupPassword = it },
                            placeholder = "Backup password",
                            label = "Password",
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
                            Text("Verify")
                        }
                    }
                },
                dismissButton = {
                    TextButton(
                        onClick = { if (!verifyingBackup) showVerifyBackup = false }
                    ) { Text("Cancel") }
                }
            )
        }

        SettingsSectionTitle("Restore")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Restore,
                tint = BrandViolet,
                title = "Restore from a .locker file",
                subtitle = if (canRestore) {
                    "Preview the archive first, then merge or replace."
                } else {
                    "Restore is unavailable in this vault."
                },
                onClick = if (canRestore) {
                    {
                        error = null
                        status = null
                        preview = null
                        app.session.beginExternalActivity()
                        openLauncher.launch(arrayOf("*/*"))
                    }
                } else null
            )
        }

        if (canRestore && preview != null) {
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
                            "Restore complete",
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

        if (restoreCleanupPending) {
            Spacer(Modifier.height(12.dp))
            Text(
                stringResource(R.string.restore_cleanup_pending),
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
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
            title = "Backup password",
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

    if (canRestore && showRestorePassword && restoreUri != null) {
        BackupPasswordDialog(
            title = "Open backup",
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

    if (canRestore && showRestoreReview && preview != null) {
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
    onDone: (RestoreResult) -> Unit,
    onError: (String) -> Unit
) {
    if (uri == null) {
        onError("No backup selected")
        return
    }
    // Pin the vault that the user confirmed; a later space change must not retarget it.
    val coordinator = app.restoreCoordinator
    if (!coordinator.supportsRestore) {
        onError("Restore is unavailable in this vault")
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
            coordinator.restore(
                RestoreRequest(
                    uri, passwordCopy, kind,
                    applyDevicePreferences = applySecurityPreferences
                )
            )
        } finally {
            passwordCopy.fill('\u0000')
        }
        result.onSuccess(onDone).onFailure { onError(it.message ?: "Could not restore backup") }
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
                "Backup preview",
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
                    "This backup belongs to a different vault and cannot be restored here.",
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
                PrimaryButton(text = "Review and restore", onClick = onRestore)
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
            label = "Added",
            items = diff.added,
            tint = BrandMint
        )
        ChangeLine(
            icon = Icons.Rounded.SwapHoriz,
            label = "Replaced",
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
                "This backup matches the current vault; no items will change.",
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
        title = { Text(if (destructive) "Replace this vault?" else "Review restore") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 470.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                Text(
                    "${diff.addedCount} added - ${diff.replacedCount} replaced - " +
                        "${diff.removedCount} removed - ${diff.unchangedCount} unchanged",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(8.dp))
                Text(
                    if (destructive) {
                        "Every current item and file will be deleted, then the backup will be written in its place. This cannot be undone. The archive checksum is verified again before anything is written."
                    } else {
                        "Current items are kept. Missing items are added and newer backup copies replace older ones. The archive checksum is verified again before anything is written."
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
                        "Also restore security & network settings",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Text(
                    "Off by default. This device keeps its own network, backup and lock " +
                        "policies unless you opt in. Biometric unlock is never imported.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                RestoreChangeSection("Added", diff.added, BrandMint, Icons.Rounded.AddCircle)
                RestoreChangeSection("Replaced", diff.replaced, BrandBlue, Icons.Rounded.SwapHoriz)
                if (destructive) {
                    RestoreChangeSection(
                        "Removed",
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
                    if (destructive) "Replace vault" else "Restore",
                    color = if (destructive) MaterialTheme.colorScheme.error
                    else MaterialTheme.colorScheme.primary
                )
            }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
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
                "None",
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
                    placeholder = "At least 10 characters",
                    label = "Password",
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
                        placeholder = "Repeat the password",
                        label = "Confirm",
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
            TextButton(onClick = onContinue, enabled = valid) { Text("Continue") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}
