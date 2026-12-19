package app.locker.vault.ui.screens.settings

import android.os.Build
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.PickVisualMediaRequest
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.isSystemInDarkTheme
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.AutoAwesome
import androidx.compose.material.icons.rounded.BrightnessAuto
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.BugReport
import androidx.compose.material.icons.rounded.Edit
import androidx.compose.material.icons.rounded.DarkMode
import androidx.compose.material.icons.rounded.Fingerprint
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Group
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Person
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PhotoLibrary
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material.icons.rounded.Storage
import androidx.compose.material.icons.rounded.SystemUpdate
import androidx.compose.material.icons.rounded.Vibration
import androidx.compose.material.icons.rounded.VerifiedUser
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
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
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.BuildConfig
import app.locker.vault.R
import app.locker.vault.core.AppIconStyle
import app.locker.vault.core.DisguiseManager
import app.locker.vault.core.Formatting
import app.locker.vault.core.SortMode
import app.locker.vault.data.VaultProfile
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.FilterPill
import app.locker.vault.ui.components.LockerCard
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.ProfileAvatar
import app.locker.vault.ui.components.avatarBase64FromUri
import app.locker.vault.ui.theme.BrandAmber
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet
import app.locker.vault.ui.theme.ThemePalette
import app.locker.vault.ui.theme.resolveTheme
import app.locker.vault.ui.theme.themePalettes
import kotlinx.coroutines.launch

@Composable
fun AppearanceSettingsScreen(
    onBack: () -> Unit,
    onOpenThemeEditor: (String?) -> Unit = {}
) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val dynamicSupported = Build.VERSION.SDK_INT >= Build.VERSION_CODES.S
    val systemDark = isSystemInDarkTheme()
    val palettes = remember(settings.customThemesJson) { themePalettes(settings) }
    val themeKey = listOf(
        settings.themeId,
        settings.followSystem,
        settings.lightThemeId,
        settings.darkThemeId,
        settings.customThemesJson,
        systemDark
    )
    val active = remember(themeKey) { resolveTheme(settings, systemDark) }
    val lightThemes = palettes.filter { !it.isDark && !it.custom }
    val darkThemes = palettes.filter { it.isDark && !it.custom }
    val customThemes = palettes.filter { it.custom }

    fun select(palette: ThemePalette) {
        app.preferences.selectTheme(palette.id, palette.isDark)
    }

    SettingsScaffold(title = "Appearance", onBack = onBack) {
        Spacer(Modifier.height(6.dp))
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.BrightnessAuto,
                tint = BrandBlue,
                title = "Follow system",
                subtitle = if (settings.followSystem) {
                    "Using ${active.label} for the current system mode."
                } else {
                    "Switch between your last light and dark theme automatically."
                },
                checked = settings.followSystem,
                onCheckedChange = { enabled ->
                    if (enabled) {
                        app.preferences.setFollowSystem(true)
                    } else {
                        app.preferences.selectTheme(active.id, active.isDark)
                    }
                }
            )
        }

        SettingsSectionTitle("App icon")
        AppIconPicker(
            selected = settings.appIconStyle,
            onSelect = { style ->
                app.preferences.setAppIconStyle(style)
                DisguiseManager.apply(context, app.preferences.settings.value.disguiseMode, style)
                DisguiseManager.refresh(context, app.preferences.settings.value.disguiseMode, style)
            }
        )

        SettingsSectionTitle("Light")
        ThemeGrid(themes = lightThemes, activeId = active.id, onSelect = ::select)

        SettingsSectionTitle("Dark")
        ThemeGrid(themes = darkThemes, activeId = active.id, onSelect = ::select)

        SettingsSectionTitle("Your themes")
        if (customThemes.isNotEmpty()) {
            ThemeGrid(
                themes = customThemes,
                activeId = active.id,
                onSelect = ::select,
                onEdit = { palette -> onOpenThemeEditor(palette.id) }
            )
        }
        CreateThemeCard(onClick = { onOpenThemeEditor(null) })

        if (settings.dynamicColor && dynamicSupported) {
            Spacer(Modifier.height(8.dp))
            Text(
                "Wallpaper colours are on and temporarily override the selected theme.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 6.dp)
            )
        }

        SettingsSectionTitle("Options")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.DarkMode,
                tint = BrandViolet,
                title = "True black",
                subtitle = "Pure #000000 surfaces for dark themes.",
                checked = settings.trueBlack,
                onCheckedChange = { app.preferences.setTrueBlack(it) }
            )
            if (dynamicSupported) {
                RowDivider()
                SettingSwitchRow(
                    icon = Icons.Rounded.Palette,
                    tint = BrandMint,
                    title = "Use wallpaper colours",
                    subtitle = "Let Material You tint Locker instead of the theme.",
                    checked = settings.dynamicColor,
                    onCheckedChange = { app.preferences.setDynamicColor(it) }
                )
            }
        }

        SettingsSectionTitle("Feedback")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.Vibration,
                tint = BrandMint,
                title = "Haptic feedback",
                subtitle = "A subtle vibration when you tap cards and actions.",
                checked = settings.haptics,
                onCheckedChange = { app.preferences.setHaptics(it) }
            )
        }

        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun AppIconPicker(selected: String, onSelect: (String) -> Unit) {
    Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
        AppIconChoice(
            label = "Blue",
            hint = "Default",
            background = R.drawable.ic_launcher_background,
            foreground = R.drawable.ic_launcher_foreground,
            selected = selected == AppIconStyle.ID_BLUE,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(AppIconStyle.ID_BLUE) }
        )
        AppIconChoice(
            label = "Dark",
            hint = "Black and grey",
            background = R.drawable.ic_launcher_dark_background,
            foreground = R.drawable.ic_launcher_dark_foreground,
            selected = selected == AppIconStyle.ID_DARK,
            modifier = Modifier.weight(1f),
            onClick = { onSelect(AppIconStyle.ID_DARK) }
        )
    }
}

@Composable
private fun AppIconChoice(
    label: String,
    hint: String,
    background: Int,
    foreground: Int,
    selected: Boolean,
    modifier: Modifier = Modifier,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainer
        },
        border = if (selected) {
            BorderStroke(1.5.dp, MaterialTheme.colorScheme.primary)
        } else {
            null
        },
        modifier = modifier
    ) {
        Column(
            Modifier.padding(14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Box(
                Modifier
                    .size(64.dp)
                    .clip(RoundedCornerShape(18.dp))
            ) {
                Image(
                    painter = painterResource(background),
                    contentDescription = null,
                    contentScale = ContentScale.Crop,
                    modifier = Modifier.fillMaxSize()
                )
                Image(
                    painter = painterResource(foreground),
                    contentDescription = null,
                    modifier = Modifier.fillMaxSize()
                )
            }
            Spacer(Modifier.height(8.dp))
            Text(
                label,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurface
                }
            )
            Text(
                hint,
                style = MaterialTheme.typography.bodySmall,
                color = if (selected) {
                    MaterialTheme.colorScheme.onPrimaryContainer
                } else {
                    MaterialTheme.colorScheme.onSurfaceVariant
                }
            )
        }
    }
}

@Composable
private fun ThemeGrid(
    themes: List<ThemePalette>,
    activeId: String,
    onSelect: (ThemePalette) -> Unit,
    onEdit: ((ThemePalette) -> Unit)? = null
) {
    themes.chunked(2).forEach { pair ->
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            pair.forEach { palette ->
                val editAction = onEdit
                ThemeCard(
                    palette = palette,
                    selected = palette.id == activeId,
                    onClick = { onSelect(palette) },
                    onEdit = if (palette.custom && editAction != null) {
                        { editAction(palette) }
                    } else {
                        null
                    },
                    modifier = Modifier.weight(1f)
                )
            }
            if (pair.size == 1) Spacer(Modifier.weight(1f))
        }
        Spacer(Modifier.height(9.dp))
    }
}

@Composable
private fun ThemeCard(
    palette: ThemePalette,
    selected: Boolean,
    onClick: () -> Unit,
    onEdit: (() -> Unit)?,
    modifier: Modifier = Modifier
) {
    val scheme = palette.scheme
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(
            width = if (selected) 2.dp else 1.dp,
            color = if (selected) {
                MaterialTheme.colorScheme.primary
            } else {
                MaterialTheme.colorScheme.outlineVariant
            }
        ),
        modifier = modifier.height(142.dp)
    ) {
        Column(Modifier.padding(8.dp)) {
            Box(
                Modifier
                    .fillMaxWidth()
                    .weight(1f)
                    .clip(RoundedCornerShape(14.dp))
                    .background(scheme.background)
                    .padding(9.dp)
            ) {
                Column(Modifier.fillMaxSize()) {
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Box(
                            Modifier
                                .width(34.dp)
                                .height(6.dp)
                                .clip(CircleShape)
                                .background(scheme.onBackground.copy(alpha = 0.85f))
                        )
                        Spacer(Modifier.weight(1f))
                        Box(
                            Modifier
                                .size(10.dp)
                                .clip(CircleShape)
                                .background(scheme.primary)
                        )
                    }
                    Spacer(Modifier.height(7.dp))
                    Box(
                        Modifier
                            .fillMaxWidth()
                            .height(26.dp)
                            .clip(RoundedCornerShape(9.dp))
                            .background(scheme.surfaceContainerHigh)
                    )
                    Spacer(Modifier.height(5.dp))
                    Box(
                        Modifier
                            .fillMaxWidth(0.7f)
                            .height(18.dp)
                            .clip(RoundedCornerShape(8.dp))
                            .background(scheme.surfaceContainer)
                    )
                }
            }
            Spacer(Modifier.height(7.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    palette.label,
                    style = MaterialTheme.typography.labelLarge,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis,
                    modifier = Modifier.weight(1f)
                )
                if (onEdit != null) {
                    IconButton(onClick = onEdit, modifier = Modifier.size(26.dp)) {
                        Icon(
                            Icons.Rounded.Edit,
                            contentDescription = "Edit theme",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                    }
                }
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = "Selected",
                        tint = MaterialTheme.colorScheme.primary,
                        modifier = Modifier.size(18.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun CreateThemeCard(onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        ),
        modifier = Modifier
            .fillMaxWidth()
            .height(66.dp)
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 15.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.primary,
                modifier = Modifier.size(22.dp)
            )
            Spacer(Modifier.width(11.dp))
            Column {
                Text(
                    "Create a theme",
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface
                )
                Text(
                    "Pick your own colours and preview them live.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
fun GeneralSettingsScreen(onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val settings by app.preferences.settings.collectAsStateWithLifecycle()
    val items by app.repository.items.collectAsStateWithLifecycle()
    val collections by app.repository.collections.collectAsStateWithLifecycle()
    val legacy by app.repository.legacyContacts.collectAsStateWithLifecycle()
    val active = items.filter { it.deletedAt == null }
    val bytes = active.sumOf { it.sizeBytes }
    var showSort by remember { mutableStateOf(false) }

    val sortModes = listOf(SortMode.NEWEST, SortMode.OLDEST, SortMode.NAME)
    val sortOptions = listOf(
        ChoiceOption("Newest first", "Recently edited items appear first"),
        ChoiceOption("Oldest first", "Original items appear first"),
        ChoiceOption("Name A–Z", "Alphabetical by title")
    )
    val sortIndex = sortModes.indexOf(settings.sortMode).coerceAtLeast(0)

    SettingsScaffold(title = "General", onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        Text(
            "${active.size} items · ${Formatting.bytes(bytes)} · ${collections.size} collections · ${legacy.size} contacts",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(start = 6.dp)
        )

        SettingsSectionTitle("Browsing")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Settings,
                tint = BrandBlue,
                title = "Sort items",
                subtitle = "The default order on the home screen.",
                value = sortOptions[sortIndex].label,
                onClick = { showSort = true }
            )
            RowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.Folder,
                tint = BrandViolet,
                title = "Show folders only",
                subtitle = "Home lists collections; open one to see its items.",
                checked = settings.homeFolderOnly,
                onCheckedChange = { app.preferences.setHomeFolderOnly(it) }
            )
        }
        Spacer(Modifier.height(10.dp))
        WhyNote(
            "With folders only on, search and filters still work and nothing is moved or deleted. Turn it off any time."
        )

        SettingsSectionTitle("Gallery")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.PhotoLibrary,
                tint = BrandMint,
                title = "Show photos in the item list",
                subtitle = "Keep photos and videos in sync with the home list, not just Photos.",
                checked = settings.photosInList,
                onCheckedChange = { app.preferences.setPhotosInList(it) }
            )
            RowDivider()
            SettingSwitchRow(
                icon = Icons.Rounded.VisibilityOff,
                tint = BrandViolet,
                title = "Blur previews",
                subtitle = "Gallery thumbnails stay blurred until you open or reveal them.",
                checked = settings.blurPhotoPreviews,
                onCheckedChange = { app.preferences.setBlurPhotoPreviews(it) }
            )
        }
        Spacer(Modifier.height(10.dp))
        WhyNote(
            "Photos always live in Photos. Turning sync on only adds them to the home list and search; nothing is copied."
        )

        SettingsSectionTitle("Help")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.AutoAwesome,
                tint = BrandViolet,
                title = "Show welcome guide",
                subtitle = "Replay the short tour of features, themes and privacy.",
                onClick = { app.preferences.setOnboardingGuideSeen(false) }
            )
        }

        SettingsSectionTitle("Storage")
        SettingsGroup {
            SettingSwitchRow(
                icon = Icons.Rounded.Storage,
                tint = BrandAmber,
                title = "Auto-delete trash",
                subtitle = "Erase trashed items after 30 days.",
                checked = settings.autoPurgeTrash,
                onCheckedChange = { app.preferences.setAutoPurgeTrash(it) }
            )
        }

        Spacer(Modifier.height(36.dp))
    }

    if (showSort) {
        ChoiceDialog(
            title = "Sort items",
            options = sortOptions,
            selectedIndex = sortIndex,
            onSelect = { index -> app.preferences.setSortMode(sortModes[index]) },
            onDismiss = { showSort = false }
        )
    }
}

@Composable
fun AccountScreen(
    onBack: () -> Unit,
    onOpenSecurity: () -> Unit = {},
    onOpenBackup: () -> Unit = {}
) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val profile by app.repository.profile.collectAsStateWithLifecycle()
    val items by app.repository.items.collectAsStateWithLifecycle()
    val collections by app.repository.collections.collectAsStateWithLifecycle()
    val active = items.filter { it.deletedAt == null && it.archivedAt == null }
    var showEdit by remember { mutableStateOf(false) }
    var savingAvatar by remember { mutableStateOf(false) }
    var avatarError by remember { mutableStateOf<String?>(null) }

    val pickAvatar = rememberLauncherForActivityResult(
        ActivityResultContracts.PickVisualMedia()
    ) { uri ->
        if (uri != null) {
            savingAvatar = true
            avatarError = null
            scope.launch {
                val avatar = avatarBase64FromUri(context, uri)
                savingAvatar = false
                if (avatar == null) {
                    avatarError = "That image could not be read."
                } else {
                    app.repository.saveProfile(profile.name, profile.email, avatar)
                        .onFailure { avatarError = "Could not save the photo." }
                }
            }
        }
    }

    val openPhotoPicker: () -> Unit = {
        pickAvatar.launch(
            PickVisualMediaRequest(ActivityResultContracts.PickVisualMedia.ImageOnly)
        )
    }

    SettingsScaffold(title = "Account", onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        LockerCard(shape = RoundedCornerShape(28.dp), modifier = Modifier.fillMaxWidth()) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Box {
                    Box(
                        modifier = Modifier
                            .size(72.dp)
                            .clip(CircleShape)
                            .clickable(onClickLabel = "Change profile photo") {
                                openPhotoPicker()
                            }
                    ) {
                        ProfileAvatar(
                            avatarBase64 = profile.avatarBase64,
                            name = profile.name,
                            size = 72.dp
                        )
                    }
                    Surface(
                        onClick = openPhotoPicker,
                        shape = CircleShape,
                        color = MaterialTheme.colorScheme.primary,
                        modifier = Modifier
                            .align(Alignment.BottomEnd)
                            .size(26.dp)
                            .border(
                                2.dp,
                                MaterialTheme.colorScheme.surfaceContainer,
                                CircleShape
                            )
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            Icon(
                                Icons.Rounded.PhotoCamera,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onPrimary,
                                modifier = Modifier.size(14.dp)
                            )
                        }
                    }
                }
                Spacer(Modifier.width(15.dp))
                Column(modifier = Modifier.weight(1f)) {
                    Text(
                        profile.name,
                        style = MaterialTheme.typography.titleLarge,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                    Text(
                        profile.email,
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
                TextButton(onClick = { showEdit = true }) { Text("Edit") }
            }
            Spacer(Modifier.height(14.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = null,
                    tint = BrandMint,
                    modifier = Modifier.size(15.dp)
                )
                Spacer(Modifier.width(7.dp))
                Text(
                    "Local profile · encrypted inside your vault",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            if (savingAvatar) {
                Spacer(Modifier.height(8.dp))
                Row(verticalAlignment = Alignment.CenterVertically) {
                    CircularProgressIndicator(
                        modifier = Modifier.size(14.dp),
                        strokeWidth = 2.dp,
                        color = MaterialTheme.colorScheme.primary
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Saving photo…",
                        style = MaterialTheme.typography.labelSmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
            avatarError?.let { message ->
                Spacer(Modifier.height(8.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        SettingsSectionTitle("Your vault")
        Row(horizontalArrangement = Arrangement.spacedBy(9.dp)) {
            StatTile(
                value = active.size.toString(),
                label = "items",
                tint = BrandBlue,
                modifier = Modifier.weight(1f)
            )
            StatTile(
                value = collections.size.toString(),
                label = "collections",
                tint = BrandMint,
                modifier = Modifier.weight(1f)
            )
            StatTile(
                value = Formatting.bytes(active.sumOf { it.sizeBytes }),
                label = "encrypted",
                tint = BrandViolet,
                modifier = Modifier.weight(1f)
            )
        }

        SettingsSectionTitle("Shortcuts")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.Shield,
                tint = BrandBlue,
                title = "Security",
                subtitle = "Passwords, biometrics, and auto-lock.",
                onClick = onOpenSecurity
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Archive,
                tint = BrandMint,
                title = "Backup & restore",
                subtitle = "Encrypted backups and restore preview.",
                onClick = onOpenBackup
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Lock,
                tint = BrandAmber,
                title = "Lock vault now",
                onClick = { app.lockNow() }
            )
        }
        Spacer(Modifier.height(36.dp))
    }

    if (showEdit) {
        EditProfileDialog(
            profile = profile,
            onDismiss = { showEdit = false }
        )
    }
}

@Composable
private fun StatTile(
    value: String,
    label: String,
    tint: Color,
    modifier: Modifier = Modifier
) {
    Surface(
        modifier = modifier,
        shape = RoundedCornerShape(22.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(horizontal = 13.dp, vertical = 15.dp)) {
            Text(
                value,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.Bold),
                color = tint,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
            Spacer(Modifier.height(2.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun EditProfileDialog(profile: VaultProfile, onDismiss: () -> Unit) {
    val app = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var name by remember { mutableStateOf(profile.name) }
    var email by remember { mutableStateOf(profile.email) }
    var saving by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<String?>(null) }

    AlertDialog(
        onDismissRequest = { if (!saving) onDismiss() },
        containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
        shape = RoundedCornerShape(28.dp),
        title = { Text("Edit local profile", style = MaterialTheme.typography.headlineSmall) },
        text = {
            Column {
                Text(
                    "These details are encrypted inside your vault, not stored in system settings.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(16.dp))
                LockerTextField(
                    value = name,
                    onValueChange = { name = it; error = null },
                    placeholder = "Your name",
                    label = "Name"
                )
                Spacer(Modifier.height(14.dp))
                LockerTextField(
                    value = email,
                    onValueChange = { email = it; error = null },
                    placeholder = "you@example.com",
                    label = "Label or email"
                )
                if (profile.avatarBase64 != null) {
                    Spacer(Modifier.height(4.dp))
                    TextButton(
                        enabled = !saving,
                        onClick = {
                            saving = true
                            scope.launch {
                                app.repository.saveProfile(name, email, null)
                                    .onSuccess { onDismiss() }
                                    .onFailure {
                                        saving = false
                                        error = "Could not remove photo"
                                    }
                            }
                        }
                    ) {
                        Text(
                            "Remove photo",
                            color = MaterialTheme.colorScheme.error
                        )
                    }
                }
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        error ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
            }
        },
        confirmButton = {
            TextButton(
                enabled = !saving,
                onClick = {
                    saving = true
                    scope.launch {
                        app.repository.saveProfile(name, email, profile.avatarBase64)
                            .onSuccess { onDismiss() }
                            .onFailure {
                                saving = false
                                error = "Could not save profile"
                            }
                    }
                }
            ) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss, enabled = !saving) { Text("Cancel") }
        }
    )
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun AboutScreen(
    onBack: () -> Unit,
    onDiagnostics: () -> Unit = {},
    onCommunitySupport: () -> Unit = {},
    onUpdates: () -> Unit = {}
) {
    SettingsScaffold(title = "About", onBack = onBack) {
        Spacer(Modifier.height(22.dp))
        Column(
            modifier = Modifier.fillMaxWidth(),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Surface(
                modifier = Modifier.size(92.dp),
                shape = RoundedCornerShape(30.dp),
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Box(contentAlignment = Alignment.Center) {
                    Icon(
                        painter = painterResource(R.drawable.ic_shield_heart),
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurface,
                        modifier = Modifier.size(46.dp)
                    )
                }
            }
            Spacer(Modifier.height(16.dp))
            Text(
                "Locker",
                style = MaterialTheme.typography.displayMedium,
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                "Version ${BuildConfig.VERSION_NAME}${if (BuildConfig.DEV_BUILD) " · dev build" else ""}",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            Spacer(Modifier.height(14.dp))
            Text(
                "A calm, private home for your passwords, notes, documents, things, and photos.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                textAlign = TextAlign.Center,
                lineHeight = 21.sp,
                modifier = Modifier.padding(horizontal = 16.dp)
            )
            Spacer(Modifier.height(18.dp))
            FlowRow(
                horizontalArrangement = Arrangement.spacedBy(8.dp, Alignment.CenterHorizontally),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                SecurityPill("Network off by default")
                SecurityPill("No account")
                SecurityPill("No telemetry")
                SecurityPill("Local only")
            }
        }

        SettingsSectionTitle("How Locker protects you")
        SettingsGroup {
            AboutSecurityRow("AES-256-GCM", "Authenticated encryption for every item and file chunk.")
            RowDivider()
            AboutSecurityRow("Argon2id", "Memory-hard key derivation with 64 MB, 3 passes and 4 lanes.")
            RowDivider()
            AboutSecurityRow("Network off by default", "Network access is used only for update checks and backups you start.")
        }
        Spacer(Modifier.height(10.dp))
        WhyNote(
            "Every file also gets its own random key wrapped by the vault key. Biometric keys live in the hardware-backed Android Keystore, and even your display name is encrypted inside the vault."
        )

        SettingsSectionTitle("Updates & community")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.SystemUpdate,
                tint = BrandMint,
                title = "Check for updates",
                subtitle = "Open the official releases page in your browser.",
                onClick = onUpdates
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Group,
                tint = BrandViolet,
                title = "Community & Support",
                subtitle = "Telegram community, feedback and ways to help.",
                onClick = onCommunitySupport
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.BugReport,
                tint = BrandBlue,
                title = "Diagnostics",
                subtitle = "Build details and the app-private crash log.",
                onClick = onDiagnostics
            )
        }

        SettingsSectionTitle("Built with")
        WhyNote(
            "Kotlin, Jetpack Compose, Material 3, Bouncy Castle Argon2, and the Plus Jakarta Sans typeface under the SIL Open Font License."
        )

        Spacer(Modifier.height(18.dp))
        Text(
            "Your vault belongs to you. No servers, no resets, no tracking.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
            textAlign = TextAlign.Center,
            modifier = Modifier
                .fillMaxWidth()
                .padding(horizontal = 20.dp)
        )
        Spacer(Modifier.height(38.dp))
    }
}

@Composable
private fun SecurityPill(label: String) {
    Surface(
        shape = CircleShape,
        color = MaterialTheme.colorScheme.surfaceContainer,
        border = androidx.compose.foundation.BorderStroke(
            1.dp,
            MaterialTheme.colorScheme.outlineVariant
        )
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                Icons.Rounded.Check,
                contentDescription = null,
                tint = BrandMint,
                modifier = Modifier.size(13.dp)
            )
            Spacer(Modifier.width(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AboutSecurityRow(title: String, subtitle: String) {
    Row(Modifier.padding(horizontal = 16.dp, vertical = 12.dp)) {
        Icon(
            Icons.Rounded.VerifiedUser,
            contentDescription = null,
            tint = BrandMint,
            modifier = Modifier.padding(top = 1.dp).size(19.dp)
        )
        Spacer(Modifier.width(11.dp))
        Column {
            Text(
                title,
                style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                subtitle,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                lineHeight = 17.sp
            )
        }
    }
}
