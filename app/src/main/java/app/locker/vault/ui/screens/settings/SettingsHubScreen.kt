package app.locker.vault.ui.screens.settings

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
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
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
    val section: String,
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val tint: Color,
    val keywords: List<String>,
    val route: String
)

private val settingsEntries = listOf(
    SettingsEntry(
        section = "Preferences",
        title = "Security",
        subtitle = "Passwords, biometrics, auto-lock and duress.",
        icon = Icons.Rounded.Shield,
        tint = BrandBlue,
        keywords = listOf(
            "password", "biometric", "fingerprint", "face", "auto lock", "auto-lock",
            "screenshot", "duress", "decoy", "hidden vault", "wipe", "recovery", "lock"
        ),
        route = Routes.SECURITY
    ),
    SettingsEntry(
        section = "Preferences",
        title = "Appearance",
        subtitle = "Themes, dark mode and colour.",
        icon = Icons.Rounded.Palette,
        tint = BrandViolet,
        keywords = listOf(
            "theme", "palette", "dark", "light", "system", "custom", "colour", "color"
        ),
        route = Routes.APPEARANCE
    ),
    SettingsEntry(
        section = "Preferences",
        title = "General",
        subtitle = "Sorting, home layout and storage.",
        icon = Icons.Rounded.Settings,
        tint = BrandAmber,
        keywords = listOf(
            "sort", "order", "newest", "oldest", "folders", "layout", "storage",
            "trash", "auto delete", "auto-delete"
        ),
        route = Routes.GENERAL
    ),
    SettingsEntry(
        section = "Data",
        title = "Backup & restore",
        subtitle = "Encrypted backups, export and restore.",
        icon = Icons.Rounded.Archive,
        tint = BrandMint,
        keywords = listOf("backup", "restore", "export", "archive", "save"),
        route = Routes.BACKUP
    ),
    SettingsEntry(
        section = "Data",
        title = "Password health",
        subtitle = "Find weak, reused and old passwords.",
        icon = Icons.Rounded.Key,
        tint = BrandCoral,
        keywords = listOf("password", "weak", "reused", "old", "health", "audit", "expiry"),
        route = Routes.PASSWORD_HEALTH
    ),
    SettingsEntry(
        section = "Data",
        title = "Import",
        subtitle = "Contacts, notes and passwords in separate tabs, with preview.",
        icon = Icons.Rounded.UploadFile,
        tint = BrandMint,
        keywords = listOf(
            "import", "contacts", "vcf", "vcard", "notes", "markdown", "txt", "json",
            "passwords", "csv", "bitwarden", "1password", "lastpass", "chrome", "logins"
        ),
        route = Routes.IMPORT
    ),
    SettingsEntry(
        section = "App",
        title = "About",
        subtitle = "Version, updates, diagnostics and support.",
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
private val settingShortcuts = listOf(
    SettingShortcut(
        "Clear clipboard", "Security · Privacy", Routes.SECURITY_PRIVACY,
        listOf("clipboard", "clear", "copy", "paste", "timeout", "password")
    ),
    SettingShortcut(
        "Clipboard timeout", "Security · Privacy", Routes.SECURITY_PRIVACY,
        listOf("clipboard", "timeout", "seconds", "minutes", "clear")
    ),
    SettingShortcut(
        "Prevent screenshots", "Security · Privacy", Routes.SECURITY_PRIVACY,
        listOf("screenshot", "screen", "protect", "recents", "privacy")
    ),
    SettingShortcut(
        "Autofill in other apps", "Security · Privacy", Routes.SECURITY_PRIVACY,
        listOf("autofill", "fill", "logins", "keyboard")
    ),
    SettingShortcut(
        "Auto-lock", "Security · Unlock & lock", Routes.SECURITY_UNLOCK,
        listOf("auto lock", "lock", "timeout", "background")
    ),
    SettingShortcut(
        "Biometric unlock", "Security · Unlock & lock", Routes.SECURITY_UNLOCK,
        listOf("biometric", "fingerprint", "face", "unlock")
    ),
    SettingShortcut(
        "Change vault password", "Security · Unlock & lock", Routes.SECURITY_UNLOCK,
        listOf("password", "change", "vault")
    ),
    SettingShortcut(
        "Lock vault now", "Security · Unlock & lock", Routes.SECURITY_UNLOCK,
        listOf("lock", "now", "key", "memory")
    ),
    SettingShortcut(
        "Launcher disguise", "Security · Disguise & decoy", Routes.SECURITY_DECOY,
        listOf("disguise", "icon", "calculator", "calendar", "notes", "launcher")
    ),
    SettingShortcut(
        "Disguise passcode", "Security · Disguise & decoy", Routes.SECURITY_DECOY,
        listOf("passcode", "disguise", "code", "calculator")
    ),
    SettingShortcut(
        "Duress password", "Security · Disguise & decoy", Routes.SECURITY_DECOY,
        listOf("duress", "decoy", "fake", "password")
    ),
    SettingShortcut(
        "Hidden vault", "Security · Disguise & decoy", Routes.SECURITY_DECOY,
        listOf("hidden", "vault", "travel", "space")
    ),
    SettingShortcut(
        "View recovery key", "Security · Recovery", Routes.SECURITY_RECOVERY,
        listOf("recovery", "key", "view", "code")
    ),
    SettingShortcut(
        "Rotate recovery key", "Security · Recovery", Routes.SECURITY_RECOVERY,
        listOf("recovery", "rotate", "new key", "code")
    ),
    SettingShortcut(
        "Save recovery kit", "Security · Recovery", Routes.SECURITY_RECOVERY,
        listOf("recovery", "kit", "pdf", "print")
    ),
    SettingShortcut(
        "Split recovery key", "Security · Recovery", Routes.SECURITY_RECOVERY,
        listOf("recovery", "shares", "split", "shamir", "2-of-3")
    ),
    SettingShortcut(
        "Erase after failed attempts", "Security · Advanced", Routes.SECURITY_ADVANCED,
        listOf("erase", "failed", "attempts", "wipe", "intrusion")
    ),
    SettingShortcut(
        "Erase this vault", "Security · Advanced", Routes.SECURITY_ADVANCED,
        listOf("erase", "wipe", "delete", "vault", "danger")
    ),
    SettingShortcut(
        "Sort items", "General · Browsing", Routes.GENERAL,
        listOf("sort", "order", "newest", "oldest", "name")
    ),
    SettingShortcut(
        "Show folders only", "General · Browsing", Routes.GENERAL,
        listOf("folders", "layout", "home", "collections")
    ),
    SettingShortcut(
        "Show photos in the item list", "General · Gallery", Routes.GENERAL,
        listOf("photos", "videos", "gallery", "list", "sync", "media")
    ),
    SettingShortcut(
        "Show welcome guide", "General · Help", Routes.GENERAL,
        listOf("welcome", "guide", "tour", "onboarding", "replay", "help")
    ),
    SettingShortcut(
        "Blur photo previews", "General · Gallery", Routes.GENERAL,
        listOf("blur", "preview", "thumbnails", "gallery", "privacy", "media")
    ),
    SettingShortcut(
        "Auto-delete trash", "General · Storage", Routes.GENERAL,
        listOf("trash", "delete", "storage", "30 days", "purge")
    ),
    SettingShortcut(
        "True black", "Appearance · Options", Routes.APPEARANCE,
        listOf("amoled", "black", "oled", "true black", "battery")
    ),
    SettingShortcut(
        "Use wallpaper colours", "Appearance · Options", Routes.APPEARANCE,
        listOf("material you", "wallpaper", "dynamic", "colors", "colours")
    ),
    SettingShortcut(
        "Haptic feedback", "Appearance · Feedback", Routes.APPEARANCE,
        listOf("haptic", "vibration", "feedback")
    ),
    SettingShortcut(
        "Follow system", "Appearance", Routes.APPEARANCE,
        listOf("system", "follow", "auto", "light", "dark", "mode")
    ),
    SettingShortcut(
        "Create a theme", "Appearance · Your themes", Routes.APPEARANCE,
        listOf("theme", "custom", "create", "color", "colour", "palette")
    ),
    SettingShortcut(
        "Chrome autofill", "Security - Privacy", Routes.SECURITY_PRIVACY,
        listOf("autofill", "chrome", "password manager", "fill", "logins")
    ),
    SettingShortcut(
        "Import contacts, notes and passwords", "Import", Routes.IMPORT,
        listOf("import", "contacts", "vcf", "notes", "passwords", "csv", "json")
    ),
    SettingShortcut(
        "Back up now", "Backup & restore", Routes.BACKUP,
        listOf("backup", "now", "archive", "export")
    ),
    SettingShortcut(
        "Restore from backup", "Backup & restore", Routes.BACKUP,
        listOf("restore", "backup", "locker file", "import")
    ),
    SettingShortcut(
        "Backup folder", "Backup & restore", Routes.BACKUP,
        listOf("backup", "folder", "drive", "cloud", "snapshot")
    ),
    SettingShortcut(
        "Check for updates", "About · Updates", Routes.UPDATER,
        listOf("update", "version", "release", "new")
    ),
    SettingShortcut(
        "Diagnostics", "About · Updates", Routes.DIAGNOSTICS,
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
    val results = remember(query) {
        settingsEntries.filter { it.matches(query) }
    }
    val shortcutResults = remember(query) {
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

    SettingsScaffold(title = "Settings", onBack = onBack) {
        Spacer(Modifier.height(8.dp))
        LockerSearchField(
            query = query,
            onQueryChange = { query = it },
            placeholder = "Search settings"
        )
        Spacer(Modifier.height(4.dp))

        if (query.isBlank()) {
            settingsEntries.groupBy { it.section }.forEach { (section, entries) ->
                SettingsSectionTitle(section)
                entries.forEachIndexed { index, entry ->
                    if (index > 0) Spacer(Modifier.height(8.dp))
                    SettingsEntryRow(entry = entry, onClick = { open(entry) })
                }
            }
        } else if (totalResults == 0) {
            EmptyState(
                icon = Icons.Rounded.Search,
                title = "No settings found",
                subtitle = "Try \"clipboard\", \"theme\", \"backup\", or \"password\"."
            )
            TextButton(
                onClick = { query = "" },
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Clear search", color = MaterialTheme.colorScheme.primary)
            }
        } else {
            SettingsSectionTitle(
                if (totalResults == 1) "1 result" else "$totalResults results"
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
