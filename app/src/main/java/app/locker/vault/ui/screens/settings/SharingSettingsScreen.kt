package app.locker.vault.ui.screens.settings

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.PlayCircle
import androidx.compose.material3.Checkbox
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.core.MediaKind
import app.locker.vault.core.ShareMetadata
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet

@Composable
fun SharingSettingsScreen(onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val photoDefaults = ShareMetadata.photoDefaults(settings)
    val videoDefaults = ShareMetadata.videoDefaults(settings)

    SettingsScaffold(title = "Sharing", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        Text(
            "Choose what happens to details in photos and videos when you share, export or open them in another app. Your vault copy is never changed.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )

        SettingsSectionTitle("Photos")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.Image,
                tint = BrandMint,
                title = "Ask every time",
                subtitle = "Show these choices before sharing a photo. Turn off to use the choices below automatically.",
                checked = settings.sharePhotoAsk,
                onCheckedChange = { app.preferences.setSharePhotoAsk(it) }
            )
            RowDivider()
            ShareFieldsLabel("Remove from shared photos")
            ShareMetadata.photoFields.forEach { field ->
                ShareFieldRow(
                    label = ShareMetadata.label(MediaKind.PHOTO, field),
                    checked = field in photoDefaults,
                    onCheckedChange = { app.preferences.setSharePhotoField(field, it) }
                )
            }
        }

        SettingsSectionTitle("Videos")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.PlayCircle,
                tint = BrandViolet,
                title = "Ask every time",
                subtitle = "Show these choices before sharing a video. Turn off to use the choices below automatically.",
                checked = settings.shareVideoAsk,
                onCheckedChange = { app.preferences.setShareVideoAsk(it) }
            )
            RowDivider()
            ShareFieldsLabel("Remove from shared videos")
            ShareMetadata.videoFields.forEach { field ->
                ShareFieldRow(
                    label = ShareMetadata.label(MediaKind.VIDEO, field),
                    checked = field in videoDefaults,
                    onCheckedChange = { app.preferences.setShareVideoField(field, it) }
                )
            }
        }

        Spacer(Modifier.height(10.dp))
        Text(
            "Photos stay upright because orientation is not removed. Removing details only affects the shared or exported copy.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 6.dp)
        )
        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun ShareFieldsLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelMedium,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(start = 18.dp, end = 18.dp, top = 12.dp, bottom = 2.dp)
    )
}

@Composable
private fun ShareFieldRow(
    label: String,
    checked: Boolean,
    onCheckedChange: (Boolean) -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable { onCheckedChange(!checked) }
            .padding(start = 10.dp, end = 18.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = onCheckedChange)
        Spacer(Modifier.width(6.dp))
        Text(
            label,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.weight(1f)
        )
    }
}
