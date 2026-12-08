package app.locker.vault.ui.screens.onboarding

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Star
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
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
 * Shown once after an upgrade, before the community page. Every catalogued release between the
 * last version the user saw and this one is listed, so a larger jump shows the complete changelog
 * rather than only the newest release. Sections are optional and empty ones are dropped.
 */
@Composable
fun WhatsNewScreen(
    releases: List<WhatsNewRelease>,
    onContinue: () -> Unit
) {
    val newest = releases.lastOrNull()
    val earlier = releases.dropLast(1).asReversed()
    SecureWindow()
    SettingsScaffold(title = "What's new", onBack = onContinue) {
        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(
                Icons.Rounded.AutoAwesome,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary
            )
            Spacer(Modifier.height(12.dp))
            Text(
                if (newest == null || newest.versionName.isBlank()) {
                    "Locker ${BuildConfig.VERSION_NAME}"
                } else {
                    "Locker ${newest.versionName}"
                },
                style = MaterialTheme.typography.headlineMedium,
                fontWeight = FontWeight.SemiBold
            )
            if (newest != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    newest.title,
                    style = MaterialTheme.typography.titleMedium,
                    color = MaterialTheme.colorScheme.primary
                )
            }
        }

        if (newest != null) {
            Spacer(Modifier.height(18.dp))
            Text(
                newest.intro,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            NotesSection("Highlights", Icons.Rounded.Star, BrandViolet, newest.highlights)
            NotesSection("Improvements", Icons.Rounded.AutoAwesome, BrandBlue, newest.improvements)
            NotesSection("Bug fixes", Icons.Rounded.BugReport, BrandMint, newest.fixes)
            NotesSection("Security", Icons.Rounded.Shield, BrandMint, newest.security)
        }

        if (earlier.isNotEmpty()) {
            SettingsSectionTitle("Earlier releases")
            earlier.forEach { release ->
                HistoryCard(release)
                Spacer(Modifier.height(10.dp))
            }
        }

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
                    verticalAlignment = Alignment.CenterVertically,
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

/** Compact, complete changelog for a release the user skipped. */
@Composable
private fun HistoryCard(release: WhatsNewRelease) {
    Surface(
        shape = RoundedCornerShape(24.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(horizontal = 16.dp, vertical = 14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "Locker ${release.versionName}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.weight(1f))
            }
            Text(
                release.title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            if (release.intro.isNotBlank()) {
                Spacer(Modifier.height(4.dp))
                Text(
                    release.intro,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            HistoryGroup("Highlights", release.highlights, BrandViolet)
            HistoryGroup("Improvements", release.improvements, BrandBlue)
            HistoryGroup("Bug fixes", release.fixes, BrandMint)
            HistoryGroup("Security", release.security, BrandMint)
        }
    }
}

@Composable
private fun HistoryGroup(
    title: String,
    items: List<String>,
    tint: androidx.compose.ui.graphics.Color
) {
    if (items.isEmpty()) return
    Spacer(Modifier.height(10.dp))
    Text(
        title.uppercase(),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 0.9.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(4.dp))
    items.forEach { item ->
        Row(
            Modifier.padding(vertical = 2.dp),
            verticalAlignment = Alignment.Top
        ) {
            Surface(
                shape = RoundedCornerShape(50),
                color = tint,
                modifier = Modifier
                    .padding(top = 7.dp)
                    .width(5.dp)
                    .height(5.dp)
            ) {}
            Spacer(Modifier.width(8.dp))
            Text(
                item,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}
