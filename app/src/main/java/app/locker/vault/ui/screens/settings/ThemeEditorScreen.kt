package app.locker.vault.ui.screens.settings

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Warning
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.core.CustomTheme
import app.locker.vault.core.CustomThemes
import app.locker.vault.core.ThemeIds
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.FilterPill
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.theme.BrandAmber
import app.locker.vault.ui.theme.BrandCoral
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.contrastRatio
import app.locker.vault.ui.theme.customScheme
import app.locker.vault.ui.theme.themePalettes

private const val DARK_BG = 0xFF121018L
private const val DARK_SURFACE = 0xFF1F1A2BL
private const val DARK_ACCENT = 0xFFB9A6FFL
private const val DARK_TEXT = 0xFFEBE5F5L
private const val LIGHT_BG = 0xFFF6F3ECL
private const val LIGHT_SURFACE = 0xFFFFFDF8L
private const val LIGHT_ACCENT = 0xFF8A6A38L
private const val LIGHT_TEXT = 0xFF2B241BL

/** Curated, tested swatches: neutrals first, then tints, then deep darks. */
private val ThemeSwatches: List<Long> = listOf(
    0xFFFFFFFF, 0xFFFDFAF3, 0xFFF8F3E8, 0xFFF3EADA, 0xFFEDE4D4, 0xFFE2D6C3,
    0xFFF1F4F7, 0xFFECF5FF, 0xFFE1EFFC, 0xFFD5E5F2, 0xFFC7D8E8, 0xFFA9C0D6,
    0xFFEAF3EC, 0xFFDDE8CB, 0xFFC6E3C9, 0xFFA9CFAC, 0xFF86B389, 0xFF5E8A62,
    0xFFF7E9EC, 0xFFF3D3D8, 0xFFE7B3BC, 0xFFD88A99, 0xFFC06075, 0xFF9E3E55,
    0xFFF7EFD9, 0xFFF4E2BE, 0xFFE7CF8C, 0xFFD9B85E, 0xFFB98F35, 0xFF8F6A1F,
    0xFFEDE8F8, 0xFFE0D7F5, 0xFFC4B4E8, 0xFFA88FDB, 0xFF8467C4, 0xFF63499E,
    0xFFE7F1F3, 0xFFC6EDF2, 0xFF9FD5DE, 0xFF6FBBC8, 0xFF3E97A7, 0xFF226E7C,
    0xFF2B2F33, 0xFF1F2225, 0xFF181C1F, 0xFF121018, 0xFF15110D, 0xFF12130D,
    0xFF1A1113, 0xFF2A1D21, 0xFF3E2C31, 0xFF5C3A24, 0xFF8A5A34, 0xFFD9A066
)

@Composable
fun ThemeEditorScreen(themeId: String?, onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val existing = remember(themeId) {
        themeId?.let { CustomThemes.find(settings.customThemesJson, it) }
    }
    val draftId = remember(themeId) { existing?.id ?: CustomThemes.newId() }

    var name by remember { mutableStateOf(existing?.name ?: "My theme") }
    var isDark by remember { mutableStateOf(existing?.isDark ?: true) }
    var background by remember { mutableStateOf(existing?.background ?: DARK_BG) }
    var surface by remember { mutableStateOf(existing?.surface ?: DARK_SURFACE) }
    var accent by remember { mutableStateOf(existing?.accent ?: DARK_ACCENT) }
    var text by remember { mutableStateOf(existing?.text ?: DARK_TEXT) }
    var editingRole by remember { mutableStateOf<String?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }

    fun applyMode(dark: Boolean) {
        isDark = dark
        background = if (dark) DARK_BG else LIGHT_BG
        surface = if (dark) DARK_SURFACE else LIGHT_SURFACE
        accent = if (dark) DARK_ACCENT else LIGHT_ACCENT
        text = if (dark) DARK_TEXT else LIGHT_TEXT
    }

    val draft = CustomTheme(
        id = draftId,
        name = name.trim().ifBlank { "My theme" },
        isDark = isDark,
        background = background,
        surface = surface,
        accent = accent,
        text = text
    )
    val scheme = remember(draft) { customScheme(draft) }
    val textContrast = remember(text, background) {
        contrastRatio(Color(text), Color(background))
    }
    val surfaceContrast = remember(text, surface) {
        contrastRatio(Color(text), Color(surface))
    }
    val worstContrast = minOf(textContrast, surfaceContrast)

    SettingsScaffold(title = if (existing == null) "New theme" else "Edit theme", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        ThemeDraftPreview(scheme = scheme, name = draft.name)

        if (worstContrast < 4.5f) {
            Spacer(Modifier.height(10.dp))
            InfoBanner(
                icon = Icons.Rounded.Warning,
                tint = MaterialTheme.colorScheme.error,
                title = "Text contrast is low",
                text = "Chosen text is ${"%.1f".format(worstContrast)}:1 against the background or surface. Aim for at least 4.5:1 so labels stay readable."
            )
        }

        SettingsSectionTitle("Basics")
        LockerTextField(
            value = name,
            onValueChange = { name = it.take(CustomThemes.MAX_NAME_LENGTH) },
            placeholder = "Theme name",
            label = "Name"
        )
        Spacer(Modifier.height(12.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            FilterPill(
                label = "Light",
                selected = !isDark,
                onClick = { if (isDark) applyMode(false) }
            )
            FilterPill(
                label = "Dark",
                selected = isDark,
                onClick = { if (!isDark) applyMode(true) }
            )
        }

        SettingsSectionTitle("Colours")
        SettingsGroup {
            ColourRoleRow("Background", "The main canvas.", background) { editingRole = "background" }
            RowDivider()
            ColourRoleRow("Surface / cards", "Panels and item cards.", surface) { editingRole = "surface" }
            RowDivider()
            ColourRoleRow("Accent", "Buttons, highlights and icons.", accent) { editingRole = "accent" }
            RowDivider()
            ColourRoleRow("Text", "Labels and body copy.", text) { editingRole = "text" }
        }

        Spacer(Modifier.height(18.dp))
        PrimaryButton(text = "Save theme", onClick = {
            val saved = draft.copy(id = draftId)
            app.preferences.setCustomThemesJson(
                CustomThemes.upsert(settings.customThemesJson, saved)
            )
            app.preferences.selectTheme(saved.id, saved.isDark)
            onBack()
        })

        if (existing != null) {
            Spacer(Modifier.height(10.dp))
            TextButton(
                onClick = { confirmDelete = true },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Delete theme", color = MaterialTheme.colorScheme.error)
            }
        }

        Spacer(Modifier.height(34.dp))
    }

    editingRole?.let { role ->
        val current = when (role) {
            "background" -> background
            "surface" -> surface
            "accent" -> accent
            else -> text
        }
        ColourPlateDialog(
            role = when (role) {
                "background" -> "background"
                "surface" -> "surface"
                "accent" -> "accent"
                else -> "text"
            },
            selected = current,
            onPick = { value ->
                when (role) {
                    "background" -> background = value
                    "surface" -> surface = value
                    "accent" -> accent = value
                    else -> text = value
                }
            },
            onDismiss = { editingRole = null }
        )
    }

    if (confirmDelete && existing != null) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Delete this theme?") },
            text = {
                Text(
                    "\"${existing.name}\" will be removed. Your vault items and other themes stay the same.",
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            },
            confirmButton = {
                TextButton(onClick = {
                    confirmDelete = false
                    app.preferences.setCustomThemesJson(
                        CustomThemes.remove(settings.customThemesJson, existing.id)
                    )
                    if (app.preferences.settings.value.themeId == existing.id) {
                        app.preferences.selectTheme(
                            if (existing.isDark) ThemeIds.MIDNIGHT else ThemeIds.DAYLIGHT,
                            existing.isDark
                        )
                    }
                    onBack()
                }) { Text("Delete", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun ColourRoleRow(
    title: String,
    subtitle: String,
    value: Long,
    onClick: () -> Unit
) {
    SettingRow(
        icon = Icons.Rounded.Palette,
        tint = Color(value),
        title = title,
        subtitle = subtitle,
        onClick = onClick,
        trailing = {
            Box(
                Modifier
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color(value))
                    .border(
                        1.dp,
                        MaterialTheme.colorScheme.outlineVariant,
                        CircleShape
                    )
            )
        }
    )
}

@Composable
private fun ColourPlateDialog(
    role: String,
    selected: Long,
    onPick: (Long) -> Unit,
    onDismiss: () -> Unit
) {
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Choose $role colour") },
        text = {
            Column(
                Modifier
                    .heightIn(max = 430.dp)
                    .verticalScroll(rememberScrollState())
            ) {
                ThemeSwatches.chunked(6).forEach { row ->
                    Row(
                        horizontalArrangement = Arrangement.spacedBy(10.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        row.forEach { value ->
                            val swatch = Color(value)
                            Box(
                                modifier = Modifier
                                    .size(38.dp)
                                    .clip(CircleShape)
                                    .background(swatch)
                                    .border(
                                        width = if (value == selected) 3.dp else 1.dp,
                                        color = if (value == selected) {
                                            MaterialTheme.colorScheme.onSurface
                                        } else {
                                            MaterialTheme.colorScheme.outlineVariant
                                        },
                                        shape = CircleShape
                                    )
                                    .clickable { onPick(value) },
                                contentAlignment = Alignment.Center
                            ) {
                                if (value == selected) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = "Selected",
                                        tint = if (swatch.luminance() > 0.5f) {
                                            Color.Black
                                        } else {
                                            Color.White
                                        },
                                        modifier = Modifier.size(17.dp)
                                    )
                                }
                            }
                        }
                    }
                    Spacer(Modifier.height(10.dp))
                }
            }
        },
        confirmButton = {
            TextButton(onClick = onDismiss) { Text("Done") }
        }
    )
}

@Composable
private fun ThemeDraftPreview(
    scheme: androidx.compose.material3.ColorScheme,
    name: String
) {
    Surface(
        shape = RoundedCornerShape(26.dp),
        color = scheme.background,
        border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(16.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box(
                    Modifier
                        .size(38.dp)
                        .clip(RoundedCornerShape(12.dp))
                        .background(scheme.primaryContainer),
                    contentAlignment = Alignment.Center
                ) {
                    Icon(
                        Icons.Rounded.Lock,
                        contentDescription = null,
                        tint = scheme.onPrimaryContainer,
                        modifier = Modifier.size(20.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(
                        name.ifBlank { "My theme" },
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontWeight = FontWeight.SemiBold
                        ),
                        color = scheme.onBackground
                    )
                    Text(
                        "Preview",
                        style = MaterialTheme.typography.bodySmall,
                        color = scheme.onBackground.copy(alpha = 0.7f)
                    )
                }
                Box(
                    Modifier
                        .size(10.dp)
                        .clip(CircleShape)
                        .background(scheme.primary)
                )
            }
            Spacer(Modifier.height(14.dp))
            Surface(
                shape = RoundedCornerShape(18.dp),
                color = scheme.surfaceContainer,
                border = androidx.compose.foundation.BorderStroke(1.dp, scheme.outlineVariant),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(Modifier.padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    Box(
                        Modifier
                            .size(34.dp)
                            .clip(RoundedCornerShape(11.dp))
                            .background(scheme.primaryContainer)
                    )
                    Spacer(Modifier.width(10.dp))
                    Column {
                        Text(
                            "Vault item",
                            style = MaterialTheme.typography.titleSmall.copy(
                                fontWeight = FontWeight.SemiBold
                            ),
                            color = scheme.onSurface
                        )
                        Text(
                            "Encrypted on this device",
                            style = MaterialTheme.typography.bodySmall,
                            color = scheme.onSurfaceVariant
                        )
                    }
                }
            }
            Spacer(Modifier.height(12.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(shape = CircleShape, color = scheme.primary) {
                    Text(
                        "Unlock",
                        style = MaterialTheme.typography.labelLarge,
                        color = scheme.onPrimary,
                        modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                    )
                }
                Spacer(Modifier.width(10.dp))
                Text(
                    "AES-256-GCM",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.onBackground.copy(alpha = 0.75f)
                )
                Spacer(Modifier.weight(1f))
                Text(
                    "Argon2id",
                    style = MaterialTheme.typography.labelMedium,
                    color = scheme.tertiary
                )
            }
        }
    }
}
