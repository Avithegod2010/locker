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
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.core.CollectionLocks
import app.locker.vault.data.VaultCollection
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.screens.editor.NewCollectionDialog

/**
 * Shared destination-folder picker for every import tab. The user can pick an existing folder
 * or create a new one inline; the new collection is selected as soon as it is created.
 */
@Composable
fun ImportDestinationSection(
    collections: List<VaultCollection>,
    selectedCollectionId: String?,
    onSelect: (String?) -> Unit,
    noneLabel: String = "No folder",
    includeNone: Boolean = true,
    hint: String? = null,
    fileFoldersSelected: Boolean = false,
    fileFoldersLabel: String = "Folders from file",
    onSelectFileFolders: (() -> Unit)? = null
) {
    val app = LocalAppContainer.current
    val unlockedCollections by app.unlockedCollections.collectAsStateWithLifecycle()
    var showNewFolder by remember { mutableStateOf(false) }

    SettingsSectionTitle("Destination folder")
    SettingsGroup {
        Column(Modifier.padding(14.dp)) {
            if (onSelectFileFolders != null) {
                ImportFolderChip(
                    label = fileFoldersLabel,
                    selected = fileFoldersSelected,
                    onClick = onSelectFileFolders
                )
                Spacer(Modifier.height(6.dp))
            }
            if (includeNone) {
                ImportFolderChip(
                    label = noneLabel,
                    selected = !fileFoldersSelected && selectedCollectionId == null,
                    onClick = { onSelect(null) }
                )
            }
            collections.forEach { collection ->
                Spacer(Modifier.height(6.dp))
                val locked = CollectionLocks.isHidden(
                    collection.id,
                    collections,
                    unlockedCollections
                )
                ImportFolderChip(
                    label = if (locked) "${collection.name} (locked)" else collection.name,
                    selected = !fileFoldersSelected && selectedCollectionId == collection.id,
                    enabled = !locked,
                    onClick = { onSelect(collection.id) }
                )
            }
            Spacer(Modifier.height(10.dp))
            OutlinedButton(
                onClick = { showNewFolder = true },
                shape = RoundedCornerShape(50),
                modifier = Modifier.fillMaxWidth()
            ) {
                Icon(Icons.Rounded.Add, contentDescription = null, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(6.dp))
                Text("New folder")
            }
            if (hint != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    hint,
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (collections.isEmpty()) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "No folders yet. Create one here or save without a folder.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }

    if (showNewFolder) {
        NewCollectionDialog(
            onDismiss = { showNewFolder = false },
            onCreated = { id ->
                showNewFolder = false
                onSelect(id)
            }
        )
    }
}

@Composable
fun ImportFolderChip(
    label: String,
    selected: Boolean,
    enabled: Boolean = true,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        enabled = enabled,
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                label,
                style = MaterialTheme.typography.labelLarge,
                color = when {
                    !enabled -> MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.5f)
                    selected -> MaterialTheme.colorScheme.onPrimaryContainer
                    else -> MaterialTheme.colorScheme.onSurfaceVariant
                },
                modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
            )
        }
    }
}
