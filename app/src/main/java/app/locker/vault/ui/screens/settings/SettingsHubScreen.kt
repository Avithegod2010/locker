package app.locker.vault.ui.screens.settings

import androidx.annotation.StringRes
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Archive
import androidx.compose.material.icons.rounded.ChevronRight
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Info
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.Palette
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material.icons.rounded.Settings
import androidx.compose.material.icons.rounded.Shield
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.res.pluralStringResource
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import app.locker.vault.R
import app.locker.vault.ui.components.EmptyState
import app.locker.vault.ui.components.IconTile
import app.locker.vault.ui.components.LockerCard
import app.locker.vault.ui.components.LockerSearchField
import app.locker.vault.ui.navigation.Routes
import app.locker.vault.ui.theme.BrandAmber
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandCoral
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet

private data class SettingsEntry(
    @StringRes val section: Int,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val keywords: List<String>,
    val route: String
)

@Composable
private fun localizedSettingsEntries() = listOf(
    SettingsEntry(
        section = R.string.loc_settings_hub_section_preferences,
        title = stringResource(R.string.loc_settings_hub_security),
        subtitle = stringResource(R.string.loc_settings_hub_security_description),
        icon = Icons.Rounded.Shield,
        tint = BrandBlue,
        keywords = listOf(
            "password", "biometric", "fingerprint", "face", "auto lock", "auto-lock",
            "screenshot", "duress", "decoy", "hidden vault", "wipe", "recovery", "lock"
        ),
        route = Routes.SECURITY
    ),
    SettingsEntry(
        section = R.string.loc_settings_hub_section_preferences,
        title = stringResource(R.string.loc_settings_hub_appearance),
        subtitle = stringResource(R.string.loc_settings_hub_appearance_description),
        icon = Icons.Rounded.Palette,
        tint = BrandViolet,
        keywords = listOf(
            "theme", "palette", "dark", "light", "system", "custom", "colour", "color"
        ),
        route = Routes.APPEARANCE
    ),
    SettingsEntry(
        section = R.string.loc_settings_hub_section_preferences,
        title = stringResource(R.string.loc_settings_hub_general),
        subtitle = stringResource(R.string.loc_settings_hub_general_description),
        icon = Icons.Rounded.Settings,
        tint = BrandAmber,
        keywords = listOf(
            "sort", "order", "newest", "oldest", "folders", "layout", "storage",
            "trash", "auto delete", "auto-delete"
        ),
        route = Routes.GENERAL
    ),
    SettingsEntry(
        section = R.string.loc_settings_hub_section_data,
        title = stringResource(R.string.loc_settings_hub_backup_restore),
        subtitle = stringResource(R.string.loc_settings_hub_backup_restore_description),
        icon = Icons.Rounded.Archive,
        tint = BrandMint,
        keywords = listOf("backup", "restore", "export", "archive", "save"),
        route = Routes.BACKUP
    ),
    SettingsEntry(
        section = R.string.loc_settings_hub_section_data,
        title = stringResource(R.string.loc_settings_hub_password_health),
        subtitle = stringResource(R.string.loc_settings_hub_password_health_description),
        icon = Icons.Rounded.Key,
        tint = BrandCoral,
        keywords = listOf("password", "weak", "reused", "old", "health", "audit", "expiry"),
        route = Routes.PASSWORD_HEALTH
    ),
    SettingsEntry(
        section = R.string.loc_settings_hub_section_data,
        title = stringResource(R.string.loc_settings_hub_import),
        subtitle = stringResource(R.string.loc_settings_hub_import_description),
        icon = Icons.Rounded.UploadFile,
        tint = BrandMint,
        keywords = listOf(
            "import", "contacts", "vcf", "vcard", "notes", "markdown", "txt", "json",
            "passwords", "csv", "bitwarden", "1password", "lastpass", "chrome", "logins"
        ),
        route = Routes.IMPORT
    ),
    SettingsEntry(
        section = R.string.loc_settings_hub_section_app,
        title = stringResource(R.string.loc_settings_hub_about),
        subtitle = stringResource(R.string.loc_settings_hub_about_description),
        icon = Icons.Rounded.Info,
        tint = BrandBlue,
        keywords = listOf(
            "about", "version", "update", "check update", "diagnostics",
            "support", "privacy", "licence", "license", "build"
        ),
        route = Routes.ABOUT
    )
)

private data class SettingShortcut(
    val title: String,
    val location: String,
    val route: String,
    val keywords: List<String>
)

/** Individual settings inside a screen, so search can find "clipboard" and similar terms. */
@Composable
private fun localizedSettingShortcuts() = listOf(
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_clear_clipboard),
        stringResource(R.string.loc_settings_location_security_privacy), Routes.SECURITY_PRIVACY,
        listOf("clipboard", "clear", "copy", "paste", "timeout", "password")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_clipboard_timeout),
        stringResource(R.string.loc_settings_location_security_privacy), Routes.SECURITY_PRIVACY,
        listOf("clipboard", "timeout", "seconds", "minutes", "clear")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_prevent_screenshots),
        stringResource(R.string.loc_settings_location_security_privacy), Routes.SECURITY_PRIVACY,
        listOf("screenshot", "screen", "protect", "recents", "privacy")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_autofill_in_other_apps),
        stringResource(R.string.loc_settings_location_security_privacy), Routes.SECURITY_PRIVACY,
        listOf("autofill", "fill", "logins", "keyboard")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_auto_lock),
        stringResource(R.string.loc_settings_location_security_unlock_lock), Routes.SECURITY_UNLOCK,
        listOf("auto lock", "lock", "timeout", "background")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_biometric_unlock),
        stringResource(R.string.loc_settings_location_security_unlock_lock), Routes.SECURITY_UNLOCK,
        listOf("biometric", "fingerprint", "face", "unlock")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_change_vault_password),
        stringResource(R.string.loc_settings_location_security_unlock_lock), Routes.SECURITY_UNLOCK,
        listOf("password", "change", "vault")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_lock_vault_now),
        stringResource(R.string.loc_settings_location_security_unlock_lock), Routes.SECURITY_UNLOCK,
        listOf("lock", "now", "key", "memory")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_launcher_disguise),
        stringResource(R.string.loc_settings_location_security_disguise_decoy), Routes.SECURITY_DECOY,
        listOf("disguise", "icon", "calculator", "calendar", "notes", "launcher")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_disguise_passcode),
        stringResource(R.string.loc_settings_location_security_disguise_decoy), Routes.SECURITY_DECOY,
        listOf("passcode", "disguise", "code", "calculator")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_duress_password),
        stringResource(R.string.loc_settings_location_security_disguise_decoy), Routes.SECURITY_DECOY,
        listOf("duress", "decoy", "fake", "password")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_hidden_vault),
        stringResource(R.string.loc_settings_location_security_disguise_decoy), Routes.SECURITY_DECOY,
        listOf("hidden", "vault", "travel", "space")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_view_recovery_key),
        stringResource(R.string.loc_settings_location_security_recovery), Routes.SECURITY_RECOVERY,
        listOf("recovery", "key", "view", "code")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_rotate_recovery_key),
        stringResource(R.string.loc_settings_location_security_recovery), Routes.SECURITY_RECOVERY,
        listOf("recovery", "rotate", "new key", "code")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_save_recovery_kit),
        stringResource(R.string.loc_settings_location_security_recovery), Routes.SECURITY_RECOVERY,
        listOf("recovery", "kit", "pdf", "print")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_split_recovery_key),
        stringResource(R.string.loc_settings_location_security_recovery), Routes.SECURITY_RECOVERY,
        listOf("recovery", "shares", "split", "shamir", "2-of-3")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_erase_after_failed_attempts),
        stringResource(R.string.loc_settings_location_security_advanced), Routes.SECURITY_ADVANCED,
        listOf("erase", "failed", "attempts", "wipe", "intrusion")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_erase_this_vault),
        stringResource(R.string.loc_settings_location_security_advanced), Routes.SECURITY_ADVANCED,
        listOf("erase", "wipe", "delete", "vault", "danger")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_sort_items),
        stringResource(R.string.loc_settings_location_general_browsing), Routes.GENERAL,
        listOf("sort", "order", "newest", "oldest", "name")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_show_folders_only),
        stringResource(R.string.loc_settings_location_general_browsing), Routes.GENERAL,
        listOf("folders", "layout", "home", "collections")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_show_photos_in_the_item_list),
        stringResource(R.string.loc_settings_location_general_gallery), Routes.GENERAL,
        listOf("photos", "videos", "gallery", "list", "sync", "media")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_show_welcome_guide),
        stringResource(R.string.loc_settings_location_general_help), Routes.GENERAL,
        listOf("welcome", "guide", "tour", "onboarding", "replay", "help")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_blur_photo_previews),
        stringResource(R.string.loc_settings_location_general_gallery), Routes.GENERAL,
        listOf("blur", "preview", "thumbnails", "gallery", "privacy", "media")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_auto_delete_trash),
        stringResource(R.string.loc_settings_location_general_storage), Routes.GENERAL,
        listOf("trash", "delete", "storage", "30 days", "purge")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_true_black),
        stringResource(R.string.loc_settings_location_appearance_options), Routes.APPEARANCE,
        listOf("amoled", "black", "oled", "true black", "battery")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_use_wallpaper_colours),
        stringResource(R.string.loc_settings_location_appearance_options), Routes.APPEARANCE,
        listOf("material you", "wallpaper", "dynamic", "colors", "colours")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_haptic_feedback),
        stringResource(R.string.loc_settings_location_appearance_feedback), Routes.APPEARANCE,
        listOf("haptic", "vibration", "feedback")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_follow_system),
        stringResource(R.string.loc_settings_hub_appearance), Routes.APPEARANCE,
        listOf("system", "follow", "auto", "light", "dark", "mode")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_create_a_theme),
        stringResource(R.string.loc_settings_location_appearance_your_themes), Routes.APPEARANCE,
        listOf("theme", "custom", "create", "color", "colour", "palette")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_chrome_autofill),
        stringResource(R.string.loc_settings_location_security_privacy_hyphen), Routes.SECURITY_PRIVACY,
        listOf("autofill", "chrome", "password manager", "fill", "logins")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_import_contacts_notes_and_passwords),
        stringResource(R.string.loc_settings_hub_import), Routes.IMPORT,
        listOf("import", "contacts", "vcf", "notes", "passwords", "csv", "json")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_back_up_now),
        stringResource(R.string.loc_settings_hub_backup_restore), Routes.BACKUP,
        listOf("backup", "now", "archive", "export")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_restore_from_backup),
        stringResource(R.string.loc_settings_hub_backup_restore), Routes.BACKUP,
        listOf("restore", "backup", "locker file", "import")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_backup_folder),
        stringResource(R.string.loc_settings_hub_backup_restore), Routes.BACKUP,
        listOf("backup", "folder", "drive", "cloud", "snapshot")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_check_for_updates),
        stringResource(R.string.loc_settings_location_about_updates), Routes.UPDATER,
        listOf("update", "version", "release", "new")
    ),
    SettingShortcut(
        stringResource(R.string.loc_settings_shortcut_diagnostics),
        stringResource(R.string.loc_settings_location_about_updates), Routes.DIAGNOSTICS,
        listOf("diagnostics", "crash", "log", "build", "bug")
    )
)

/**
 * Searchable index for every setting. Keeping one entry point makes the drawer short and lets
 * people jump straight to the screen they mean instead of hunting through nested menus.
 */
@Composable
fun SettingsHubScreen(
    onBack: () -> Unit,
    onOpenSecurity: () -> Unit,
    onOpenAppearance: () -> Unit,
    onOpenGeneral: () -> Unit,
    onOpenBackup: () -> Unit,
    onOpenAbout: () -> Unit,
    onOpenImport: () -> Unit = {},
    onOpenPasswordHealth: () -> Unit = {},
    onOpenImportPasswords: () -> Unit = {},
    onOpenImportNotes: () -> Unit = {},
    onOpenRoute: (String) -> Unit = {}
) {
    var query by rememberSaveable { mutableStateOf("") }
    val settingsEntries = localizedSettingsEntries()
    val settingShortcuts = localizedSettingShortcuts()
    val results = remember(query, settingsEntries) {
        settingsEntries.filter { it.matches(query) }
    }
    val shortcutResults = remember(query, settingShortcuts) {
        settingShortcuts.filter { it.matches(query) }
    }
    val totalResults = results.size + shortcutResults.size
    val open: (SettingsEntry) -> Unit = { entry ->
        when (entry.route) {
            Routes.SECURITY -> onOpenSecurity()
            Routes.APPEARANCE -> onOpenAppearance()
            Routes.GENERAL -> onOpenGeneral()
            Routes.BACKUP -> onOpenBackup()
            Routes.IMPORT -> onOpenImport()
            Routes.PASSWORD_HEALTH -> onOpenPasswordHealth()
            Routes.IMPORT_PASSWORDS -> onOpenImportPasswords()
            Routes.IMPORT_NOTES -> onOpenImportNotes()
            Routes.ABOUT -> onOpenAbout()
        }
    }

    SettingsScaffold(title = stringResource(R.string.loc_settings_hub_settings), onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        LockerSearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = stringResource(R.string.loc_settings_hub_search)
        )
        Spacer(Modifier.height(4.dp))

        if (query.isBlank()) {
            LockerLanguagePreference()
            settingsEntries.groupBy { it.section }.forEach { (section, entries) ->
                SettingsSectionTitle(stringResource(section))
                entries.forEachIndexed { index, entry ->
                    if (index > 0) Spacer(Modifier.height(8.dp))
                    SettingsEntryRow(entry = entry, onClick = { open(entry) })
                }
            }
        } else if (totalResults == 0) {
            EmptyState(
                icon = Icons.Rounded.Search,
                title = stringResource(R.string.loc_settings_hub_search_empty),
                subtitle = stringResource(R.string.loc_settings_hub_search_hint)
            )
            TextButton(
                onClick = { query = "" },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text(stringResource(R.string.loc_settings_hub_clear_search), color = MaterialTheme.colorScheme.primary)
            }
        } else {
            SettingsSectionTitle(
                pluralStringResource(R.plurals.loc_settings_hub_results, totalResults, totalResults)
            )
            results.forEachIndexed { index, entry ->
                if (index > 0) Spacer(Modifier.height(8.dp))
                SettingsEntryRow(entry = entry, onClick = { open(entry) })
            }
            shortcutResults.forEachIndexed { index, shortcut ->
                if (results.isNotEmpty() || index > 0) Spacer(Modifier.height(8.dp))
                SettingShortcutRow(
                    shortcut = shortcut,
                    onClick = { onOpenRoute(shortcut.route) }
                )
            }
        }

        Spacer(Modifier.height(36.dp))
    }
}

@Composable
private fun SettingsEntryRow(entry: SettingsEntry, onClick: () -> Unit) {
    LockerCard(
        onClick = onClick,
        shape = RoundedCornerShape(22.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            IconTile(
                icon = entry.icon,
                tint = entry.tint,
                size = 42.dp,
                iconSize = 20.dp
            )
            Spacer(Modifier.width(13.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    entry.title,
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Spacer(Modifier.height(2.dp))
                Text(
                    entry.subtitle,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 2,
                    overflow = TextOverflow.Ellipsis
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier
                    .padding(start = 8.dp)
                    .size(18.dp)
            )
        }
    }
}

@Composable
private fun SettingShortcutRow(shortcut: SettingShortcut, onClick: () -> Unit) {
    LockerCard(
        onClick = onClick,
        shape = RoundedCornerShape(20.dp),
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Box(
                Modifier
                    .size(8.dp)
                    .clip(CircleShape)
                    .background(MaterialTheme.colorScheme.primary)
            )
            Spacer(Modifier.width(12.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    shortcut.title,
                    style = MaterialTheme.typography.titleSmall.copy(
                        fontWeight = FontWeight.SemiBold
                    ),
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                Text(
                    shortcut.location,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
            Icon(
                Icons.Rounded.ChevronRight,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.7f),
                modifier = Modifier.size(18.dp)
            )
        }
    }
}

private fun SettingsEntry.matches(query: String): Boolean =
    matchesQuery(listOf(title, subtitle) + keywords, query)

private fun SettingShortcut.matches(query: String): Boolean =
    matchesQuery(listOf(title, location) + keywords, query)

private fun matchesQuery(parts: List<String>, query: String): Boolean {
    if (query.isBlank()) return true
    val haystack = parts.joinToString(" ").lowercase()
    val stopWords = setOf("setting", "settings", "the", "a", "an", "for", "of", "to", "my")
    val terms = query.trim().lowercase()
        .split(Regex("\\s+"))
        .filter { it.isNotBlank() && it !in stopWords }
    return if (terms.isEmpty()) {
        haystack.contains(query.trim().lowercase())
    } else {
        terms.all { haystack.contains(it) }
    }
}
