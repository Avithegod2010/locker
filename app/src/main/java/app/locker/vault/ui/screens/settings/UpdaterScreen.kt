package app.locker.vault.ui.screens.settings

import android.content.Context
import android.content.Intent
import android.net.Uri
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Language
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import app.locker.vault.BuildConfig
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet

private const val RELEASES = "https://github.com/Avithegod2010/locker/releases/latest"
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
 * Update centre. Locker has no INTERNET permission by design, so it cannot poll a server or
 * download an APK itself. This screen opens the official releases page in the user's browser,
 * where the signed APK can be downloaded and verified against the permanent certificate.
 */
@Composable
fun UpdaterScreen(onBack: () -> Unit) {
    val context = LocalContext.current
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

        Spacer(Modifier.height(10.dp))
        InfoBanner(
            icon = Icons.Rounded.Info,
            tint = BrandViolet,
            title = "Why Locker doesn't check silently",
            text = "Locker has no internet permission, no account and no telemetry. It never contacts a server. To check for a release, open the official GitHub releases page in your browser and verify the APK before installing."
        )

        SettingsSectionTitle("Get updates")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.SystemUpdate,
                tint = BrandMint,
                title = "Check for updates",
                subtitle = "Open the latest release in your browser",
                onClick = { openLink(context, RELEASES) }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Language,
                tint = BrandBlue,
                title = "View release notes",
                subtitle = "What changed in each version",
                onClick = { openLink(context, RELEASES) }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Download,
                tint = BrandViolet,
                title = "Verify a download",
                subtitle = "APK hash and signing certificate instructions",
                onClick = { openLink(context, VERIFY_GUIDE) }
            )
        }

        Spacer(Modifier.height(10.dp))
        InfoBanner(
            icon = Icons.Rounded.Info,
            tint = BrandMint,
            title = "Signing certificate",
            text = "Every genuine Locker release is signed with SHA-256 96fb04402dbea1109402e6755e1b1187f393d632f0835d4a790b0ad083420867. If it differs, do not install."
        )
        Spacer(Modifier.height(28.dp))
    }
}
