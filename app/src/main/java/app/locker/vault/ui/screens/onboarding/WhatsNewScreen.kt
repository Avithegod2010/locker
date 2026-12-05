package app.locker.vault.ui.screens.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import app.locker.vault.BuildConfig
import app.locker.vault.core.WhatsNewRelease
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.screens.settings.SettingsGroup
import app.locker.vault.ui.screens.settings.SettingsScaffold
import app.locker.vault.ui.screens.settings.SettingsSectionTitle
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet

/**
 * Shown once after an upgrade, before the community page. Every section is optional so future
 * releases can omit, for example, security notes without changing the screen.
 */
@Composable
fun WhatsNewScreen(
    release: WhatsNewRelease,
    onContinue: () -> Unit
) {
    SecureWindow()
    SettingsScaffold(title = "What's new", onBack = onContinue) {
        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = androidx.compose.ui.Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (release.versionName.isBlank()) "Locker ${BuildConfig.VERSION_NAME}"
                else "Locker ${release.versionName}",
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            Spacer(Modifier.height(6.dp))
            Text(
                release.title,
                style = MaterialTheme.typography.titleMedium,
                color = MaterialTheme.colorScheme.primary
            )
        }

        Spacer(Modifier.height(18.dp))
        Text(
            release.intro,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )

        NotesSection("Highlights", Icons.Rounded.Star, BrandViolet, release.highlights)
        NotesSection("Improvements", Icons.Rounded.AutoAwesome, BrandBlue, release.improvements)
        NotesSection("Bug fixes", Icons.Rounded.BugReport, BrandMint, release.fixes)
        NotesSection("Security", Icons.Rounded.Shield, BrandMint, release.security)

        Spacer(Modifier.height(24.dp))
        PrimaryButton(text = "Continue", onClick = onContinue)
        Spacer(Modifier.height(28.dp))
    }
}

@Composable
private fun NotesSection(
    title: String,
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    items: List<String>
) {
    if (items.isEmpty()) return
    SettingsSectionTitle(title)
    SettingsGroup {
        Column(Modifier.padding(16.dp)) {
            items.forEachIndexed { index, item ->
                if (index > 0) Spacer(Modifier.height(10.dp))
                Row(
                    verticalAlignment = androidx.compose.ui.Alignment.CenterVertically,
                    horizontalArrangement = Arrangement.spacedBy(12.dp)
                ) {
                    Icon(icon, contentDescription = null, tint = tint)
                    Text(
                        item,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurface
                    )
                }
            }
        }
    }
}
