package app.locker.vault.ui.screens.settings

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.core.DisguiseManager
import app.locker.vault.core.DeviceIntegrity
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.IconTile
import app.locker.vault.ui.components.LockerCard
import app.locker.vault.ui.theme.BrandAmber
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandCoral
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet

@Composable
fun SecurityHubScreen(
    onBack: () -> Unit,
    onOpenUnlock: () -> Unit,
    onOpenPrivacy: () -> Unit,
    onOpenDecoy: () -> Unit,
    onOpenRecovery: () -> Unit,
    onOpenAdvanced: () -> Unit
) {
    val app = LocalAppContainer.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val deviceRooted = remember { DeviceIntegrity.isProbablyRooted() }

    val unlockValue = buildString {
        append(if (settings.biometricEnabled) "Biometrics on" else "Password")
        append(" · ")
        append(autoLockSummary(settings.autoLockSeconds))
    }
    val privacyValue = if (settings.blockScreenshots) {
        "Screenshots blocked"
    } else {
        "Screenshots allowed"
    }
    val decoyValue = buildList {
        if (settings.disguiseMode != DisguiseManager.ID_NONE) {
            add(DisguiseManager.labelFor(settings.disguiseMode))
        }
        if (settings.duressVerifier.isNotBlank()) add("Duress on")
        if (settings.hiddenVerifier.isNotBlank()) add("Hidden on")
    }.joinToString(" · ").ifBlank { "Off" }
    val advancedValue = if (settings.wipeAfterAttempts == 0) {
        "Wipe off"
    } else {
        "Wipe after ${settings.wipeAfterAttempts} tries"
    }

    SettingsScaffold(title = "Security", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        if (deviceRooted) {
            InfoBanner(
                icon = Icons.Rounded.Warning,
                tint = BrandCoral,
                title = "Modified system detected",
                text = "Screenshot blocking and Keystore protections are weaker on this phone. Vault encryption still applies."
            )
            Spacer(Modifier.height(10.dp))
        }

        Surface(
            shape = RoundedCornerShape(24.dp),
            color = BrandMint.copy(alpha = 0.11f),
            modifier = Modifier.fillMaxWidth()
        ) {
            Row(Modifier.padding(16.dp), verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Shield,
                    contentDescription = null,
                    tint = BrandMint,
                    modifier = Modifier.size(24.dp)
                )
                Spacer(Modifier.width(12.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        "Vault protected",
                        style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                        color = MaterialTheme.colorScheme.onSurface
                    )
                    Text(
                        "AES-256-GCM · Argon2id · key only in memory",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }

        if (settings.recoveryUsed) {
            Spacer(Modifier.height(10.dp))
            ActionBanner(
                title = "Recovery access is active",
                text = "Set a fresh password. Your recovery key stays valid.",
                action = "Set password",
                onClick = onOpenUnlock
            )
        }

        if (settings.trialVault && !app.isDecoyActive && !app.isHiddenActive) {
            Spacer(Modifier.height(10.dp))
            ActionBanner(
                title = "Temporary vault",
                text = "The password is still the public default.",
                action = "Change it",
                onClick = onOpenUnlock
            )
        }

        SettingsSectionTitle("Protection")
        HubRow(
            icon = Icons.Rounded.Fingerprint,
            tint = BrandBlue,
            title = "Unlock & lock",
            subtitle = "Password, biometrics and auto-lock.",
            value = unlockValue,
            onClick = onOpenUnlock
        )
        Spacer(Modifier.height(8.dp))
        HubRow(
            icon = Icons.Rounded.VisibilityOff,
            tint = BrandCoral,
            title = "Privacy",
            subtitle = "Screenshots, clipboard and autofill.",
            value = privacyValue,
            onClick = onOpenPrivacy
        )
        Spacer(Modifier.height(8.dp))
        HubRow(
            icon = Icons.Rounded.Tune,
            tint = BrandViolet,
            title = "Disguise & decoy",
            subtitle = "Launcher disguise, duress and hidden vault.",
            value = decoyValue,
            onClick = onOpenDecoy
        )
        Spacer(Modifier.height(8.dp))
        HubRow(
            icon = Icons.Rounded.Key,
            tint = BrandAmber,
            title = "Recovery",
            subtitle = "View, rotate, print or split your key.",
            value = "View",
            onClick = onOpenRecovery
        )
        Spacer(Modifier.height(8.dp))
        HubRow(
            icon = Icons.Rounded.Warning,
            tint = BrandAmber,
            title = "Advanced",
            subtitle = "Failed-attempt wipe and vault erase.",
            value = advancedValue,
            onClick = onOpenAdvanced
        )

        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun HubRow(
    icon: ImageVector,
    tint: androidx.compose.ui.graphics.Color,
    title: String,
    subtitle: String,
    value: String,
    onClick: () -> Unit
) {
    LockerCard(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(icon = icon, tint = tint, size = 42.dp, iconSize = 20.dp)
            Spacer(Modifier.width(13.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Text(
                value,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.padding(start = 8.dp)
            )
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .padding(start = 4.dp)
                    .size(18.dp)
            )
        }
    }
}

@Composable
private fun ActionBanner(
    title: String,
    text: String,
    action: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = BrandAmber.copy(alpha = 0.14f),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Lock,
                contentDescription = null,
                tint = BrandAmber,
                modifier = Modifier.size(18.dp)
            )
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    title,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    text,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Text(
                action,
                style = MaterialTheme.typography.labelLarge,
                color = BrandAmber
            )
        }
    }
}

private fun autoLockSummary(seconds: Int): String = when (seconds) {
    0 -> "Immediate"
    30 -> "30s"
    60 -> "1m"
    300 -> "5m"
    900 -> "15m"
    else -> "${seconds}s"
}
