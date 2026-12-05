package app.locker.vault.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Wifi
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.MaterialTheme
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
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.BuildConfig
import app.locker.vault.core.Formatting
import app.locker.vault.network.RemoteRelease
import app.locker.vault.network.UpdateClient
import app.locker.vault.network.UpdateInstaller
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet
import kotlinx.coroutines.launch

private const val VERIFY_GUIDE =
    "https://github.com/Avithegod2010/locker/blob/main/docs/verify-download.md"

private fun openLink(context: Context, url: String) {
    runCatching {
        context.startActivity(
            Intent(Intent.ACTION_VIEW, Uri.parse(url)).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
        )
    }
}

/**
 * Update centre with an in-app download. The GitHub check and APK download only run when the
 * user has enabled the network switch, and the APK must match the release SHA-256 before the
 * installer is offered.
 */
@Composable
fun UpdaterScreen(
    onBack: () -> Unit,
    onOpenBackup: () -> Unit = {}
) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val scope = rememberCoroutineScope()

    var checking by remember { mutableStateOf(false) }
    var release by remember { mutableStateOf<RemoteRelease?>(null) }
    var error by remember { mutableStateOf<String?>(null) }
    var progress by remember { mutableStateOf<Float?>(null) }
    var downloaded by remember { mutableStateOf<java.io.File?>(null) }
    var downloadedHash by remember { mutableStateOf<String?>(null) }
    var showDevWarning by remember { mutableStateOf(false) }
    val hasUpdate = release?.let {
        UpdateClient.isNewer(it.versionName, BuildConfig.VERSION_NAME)
    } == true

    fun check() {
        if (!settings.networkEnabled) {
            error = "Enable Internet access above to check for updates."
            return
        }
        checking = true
        error = null
        scope.launch {
            UpdateClient.latestRelease(context)
                .onSuccess { value ->
                    release = value
                    if (!UpdateClient.isNewer(value.versionName, BuildConfig.VERSION_NAME)) {
                        error = "You are on the latest version."
                    }
                }
                .onFailure { error = it.message ?: "Could not check for updates" }
            checking = false
        }
    }

    fun download() {
        if (!hasUpdate) {
            error = "You are already on the latest version."
            return
        }
        val asset = release?.apk ?: run { error = "This release has no APK asset."; return }
        progress = 0f
        error = null
        scope.launch {
            UpdateInstaller.download(context, asset) { progress = it }
                .onSuccess { file ->
                    downloaded = file
                    downloadedHash = UpdateInstaller.sha256(file)
                }
                .onFailure { error = it.message ?: "Download failed" }
            progress = null
        }
    }

    SecureWindow()
    SettingsScaffold(title = "Updates", onBack = onBack) {
        SettingsSectionTitle("This device")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.SystemUpdate,
                tint = BrandBlue,
                title = "Installed version",
                subtitle = "Application ID app.locker.vault",
                value = "${BuildConfig.VERSION_NAME} (${BuildConfig.VERSION_CODE})"
            )
        }

        SettingsSectionTitle("Network")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.Wifi,
                tint = BrandViolet,
                title = "Internet access",
                subtitle = "Off by default. Used only for update checks, downloads and cloud backup. Vault contents are never sent.",
                checked = settings.networkEnabled,
                onCheckedChange = { app.preferences.setNetworkEnabled(it) }
            )
        }

        SettingsSectionTitle("Update")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.SystemUpdate,
                tint = BrandMint,
                title = "Check for updates",
                subtitle = "Reads the latest public GitHub release",
                value = when {
                    checking -> "Checking…"
                    release != null -> release?.versionName ?: "—"
                    else -> "Check"
                },
                onClick = { if (!checking) check() }
            )
            // Only offer a download when the remote version is strictly newer. This prevents
            // installing an older or identical release over the current build.
            if (hasUpdate) {
                release?.apk?.let { asset ->
                    RowDivider()
                    SettingRow(
                        icon = Icons.Rounded.Download,
                        tint = BrandBlue,
                        title = when {
                            downloaded != null -> "Downloaded and verified"
                            progress != null -> "Downloading…"
                            else -> "Download update ${release?.versionName.orEmpty()}"
                        },
                        subtitle = "${asset.name} · ${Formatting.bytes(asset.sizeBytes)}" +
                            (asset.sha256?.let { " · SHA-256 available" } ?: ""),
                        value = when {
                            downloaded != null -> "Ready"
                            progress != null -> "${(progress!! * 100).toInt()}%"
                            else -> "Download"
                        },
                        onClick = { if (progress == null && downloaded == null) download() }
                    )
                }
            }
        }

        if (progress != null) {
            Spacer(Modifier.height(12.dp))
            LinearProgressIndicator(
                progress = { progress ?: 0f },
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp)
            )
        }

        if (hasUpdate && downloaded != null) {
            Spacer(Modifier.height(12.dp))
            PrimaryButton(
                text = "Install update",
                onClick = { showDevWarning = true }
            )
            downloadedHash?.let { hash ->
                Spacer(Modifier.height(8.dp))
                Text(
                    "Downloaded SHA-256: $hash",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }

        if (error != null) {
            Spacer(Modifier.height(10.dp))
            InfoBanner(
                icon = Icons.Rounded.Info,
                tint = MaterialTheme.colorScheme.error,
                title = "Update status",
                text = error ?: ""
            )
        }

        Spacer(Modifier.height(10.dp))
        InfoBanner(
            icon = Icons.Rounded.Security,
            tint = BrandMint,
            title = "Development build",
            text = "Locker is under active development. Updates may be unstable. Create a backup before installing, and verify the signing certificate if you install manually."
        )

        SettingsSectionTitle("Help")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Language,
                tint = BrandBlue,
                title = "Verify a download",
                subtitle = "APK hash and signing certificate instructions",
                onClick = { openLink(context, VERIFY_GUIDE) }
            )
        }
        Spacer(Modifier.height(28.dp))
    }

    if (showDevWarning) {
        AlertDialog(
            onDismissRequest = { showDevWarning = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            title = { Text("Install this update?") },
            text = {
                Text(
                    "Locker is still in development, so an update may be unstable. " +
                        "Create a backup first so your vault can be restored if anything goes wrong."
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    showDevWarning = false
                    downloaded?.let { file ->
                        UpdateInstaller.install(context, file)
                            .onFailure { error = it.message }
                    }
                }) { Text("Install anyway") }
            },
            dismissButton = {
                TextButton(onClick = {
                    showDevWarning = false
                    onOpenBackup()
                }) { Text("Back up first") }
            }
        )
    }
}
