package app.locker.vault.ui.screens.settings

import android.net.Uri
import android.provider.OpenableColumns
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.UploadFile
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.R
import app.locker.vault.data.NoteImport
import app.locker.vault.data.VaultType
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.LockerCard
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.screens.editor.NewCollectionDialog
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.InputStream

/**
 * Local note import for plain text, Markdown and supported JSON exports.
 *
 * Files are read through the system picker; nothing is uploaded. A preview is shown before any
 * item is created, duplicates are skipped by default, and every error is a generic message.
 * Proprietary formats are deliberately not claimed: only tested TXT/MD/JSON shapes import.
 */
@Composable
fun ImportNotesScreen(onBack: () -> Unit) {
    SecureWindow()
    SettingsScaffold(title = "Import notes", onBack = onBack) {
        ImportNotesContent()
    }
}

@Composable
fun ImportNotesContent() {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val collections by app.repository.collections.collectAsStateWithLifecycle()
    val items by app.repository.items.collectAsStateWithLifecycle()

    var candidates by remember { mutableStateOf<List<NoteImport.Candidate>>(emptyList()) }
    var errors by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedNames by remember { mutableStateOf<List<String>>(emptyList()) }
    var selectedCollectionId by remember { mutableStateOf<String?>(null) }
    var showNewFolder by remember { mutableStateOf(false) }
    var skipDuplicates by remember { mutableStateOf(true) }
    var parsing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var result by remember { mutableStateOf<String?>(null) }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenMultipleDocuments()
    ) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        parsing = true
        errors = emptyList()
        candidates = emptyList()
        result = null
        scope.launch {
            val parsed = withContext(Dispatchers.IO) { uris.map { readNote(context, it) } }
            val notes = mutableListOf<NoteImport.Candidate>()
            val problems = mutableListOf<String>()
            val names = mutableListOf<String>()
            parsed.forEach { attempt ->
                attempt.onSuccess { parsedResult ->
                    notes += parsedResult.notes
                    problems += parsedResult.errors
                    names += parsedResult.notes.map { it.sourceLabel }
                }.onFailure { problems += it.message ?: "Could not read a file" }
            }
            candidates = notes
            errors = problems.distinct()
            selectedNames = names.distinct()
            parsing = false
        }
    }

    val existingKeys = remember(items) {
        items.filter { it.type == VaultType.NOTE && it.deletedAt == null }
            .map { NoteImport.importPreviewKey(it.title, it.body) }
            .toSet()
    }
    val duplicates = remember(candidates, existingKeys) {
        candidates.filter { NoteImport.importPreviewKey(it.title, it.body) in existingKeys }
    }

    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        InfoBanner(
            icon = Icons.Rounded.Description,
            tint = BrandBlue,
            title = "Local, preview-first import",
            text = "Supported here: .txt, .md/.markdown, Google Keep Takeout JSON, and simple JSON arrays of notes. Files are read on this device and nothing is uploaded. Other apps' proprietary exports are not claimed to work."
        )

        SettingsSectionTitle("Choose files")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.UploadFile,
                tint = BrandMint,
                title = "Select note files",
                subtitle = "You can choose several files at once.",
                value = if (parsing) "Reading…" else "Choose",
                onClick = {
                    if (!parsing) picker.launch(
                        arrayOf("text/plain", "text/markdown", "application/json", "application/octet-stream")
                    )
                }
            )
        }

        if (parsing) {
            Spacer(Modifier.height(14.dp))
            Row(Modifier.padding(horizontal = 4.dp)) {
                CircularProgressIndicator(Modifier.width(20.dp).height(20.dp), strokeWidth = 2.dp)
                Spacer(Modifier.width(10.dp))
                Text("Reading selected files…", style = MaterialTheme.typography.bodyMedium)
            }
        }

        if (candidates.isNotEmpty()) {
            SettingsSectionTitle("Preview")
            LockerCard(Modifier.fillMaxWidth()) {
                Text(
                    "${candidates.size} note${if (candidates.size == 1) "" else "s"} ready",
                    style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold)
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "From: ${selectedNames.joinToString(", ")}",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                if (duplicates.isNotEmpty()) {
                    Spacer(Modifier.height(6.dp))
                    Text(
                        "${duplicates.size} already exist in this vault.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(10.dp))
                candidates.take(20).forEach { note ->
                    Text(
                        "• ${note.title}",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurface,
                        maxLines = 1,
                        overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
                    )
                }
                if (candidates.size > 20) {
                    Text(
                        "+${candidates.size - 20} more",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }

            SettingsSectionTitle("Duplicate handling")
            SettingsGroup {
                SettingSwitchRow(
                    icon = Icons.Rounded.Description,
                    tint = BrandBlue,
                    title = "Skip notes already in the vault",
                    subtitle = "Matches title and body. Turn off to import a second copy.",
                    checked = skipDuplicates,
                    onCheckedChange = { skipDuplicates = it }
                )
            }

            SettingsSectionTitle("Destination folder")
            SettingsGroup {
                Column(Modifier.padding(14.dp)) {
                    FolderChip(
                        label = "No folder",
                        selected = selectedCollectionId == null,
                        onClick = { selectedCollectionId = null }
                    )
                    collections.forEach { collection ->
                        Spacer(Modifier.height(6.dp))
                        FolderChip(
                            label = collection.name,
                            selected = selectedCollectionId == collection.id,
                            onClick = { selectedCollectionId = collection.id }
                        )
                    }
                    TextButton(onClick = { showNewFolder = true }, enabled = !importing) {
                        Text(stringResource(R.string.notes_import_new_folder))
                    }
                    if (collections.isEmpty()) {
                        Spacer(Modifier.height(4.dp))
                        Text(
                            "No folders yet. Notes will be saved without one.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }

            Spacer(Modifier.height(18.dp))
            PrimaryButton(
                text = if (importing) "Importing…" else "Import ${candidates.size} note${if (candidates.size == 1) "" else "s"}",
                enabled = !importing,
                onClick = {
                    val destination = selectedCollectionId
                    val ignoreDuplicates = skipDuplicates
                    importing = true
                    result = null
                    scope.launch {
                        var imported = 0
                        var skipped = 0
                        candidates.forEach { note ->
                            val isDuplicate = NoteImport.importPreviewKey(note.title, note.body) in existingKeys
                            if (ignoreDuplicates && isDuplicate) {
                                skipped++
                                return@forEach
                            }
                            val created = app.repository.createTextItem(
                                type = VaultType.NOTE,
                                title = note.title,
                                body = note.body,
                                collectionIds = listOfNotNull(destination)
                            )
                            if (created.isSuccess) imported++ else skipped++
                        }
                        importing = false
                        result = "Imported $imported note${if (imported == 1) "" else "s"}" +
                            if (skipped > 0) " · skipped $skipped" else ""
                    }
                }
            )
        }

        if (errors.isNotEmpty()) {
            Spacer(Modifier.height(12.dp))
            InfoBanner(
                icon = Icons.Rounded.Description,
                tint = MaterialTheme.colorScheme.error,
                title = "Some files could not be read",
                text = errors.joinToString(" ")
            )
        }
        if (result != null) {
            Spacer(Modifier.height(12.dp))
            InfoBanner(
                icon = Icons.Rounded.Description,
                tint = BrandMint,
                title = "Import finished",
                text = result ?: ""
            )
        }
        Spacer(Modifier.height(30.dp))
    }
    if (showNewFolder) {
        NewCollectionDialog(
            onDismiss = { showNewFolder = false },
            onCreated = { id ->
                selectedCollectionId = id
                showNewFolder = false
            }
        )
    }
}

@Composable
private fun FolderChip(label: String, selected: Boolean, onClick: () -> Unit) {
    val isSelected = selected
    Surface(
        onClick = onClick,
        modifier = Modifier.semantics { this.selected = isSelected },
        shape = RoundedCornerShape(50),
        color = if (selected) MaterialTheme.colorScheme.primaryContainer
        else MaterialTheme.colorScheme.surfaceContainerHigh
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelLarge,
            color = if (selected) MaterialTheme.colorScheme.onPrimaryContainer
            else MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 8.dp)
        )
    }
}

private const val MAX_NOTE_FILE_BYTES = 8L * 1024 * 1024

private fun readNote(context: android.content.Context, uri: Uri): Result<NoteImport.Result> =
    runCatching {
        var displayName: String? = null
        runCatching {
            context.contentResolver.query(uri, arrayOf(OpenableColumns.DISPLAY_NAME), null, null, null)
                ?.use { cursor ->
                    val index = cursor.getColumnIndex(OpenableColumns.DISPLAY_NAME)
                    if (index >= 0 && cursor.moveToFirst()) {
                        displayName = cursor.getString(index)
                    }
                }
        }
        // Some providers expose only an opaque URI without a display name. Treat that as a
        // plain text note; NoteImport.parse recognises markdown and JSON from the content.
        val candidate = displayName?.takeIf { it.isNotBlank() }
            ?: uri.lastPathSegment?.substringAfterLast('/')
        val name = candidate?.takeIf { it.contains('.') } ?: "note.txt"
        val extension = name.substringAfterLast('.', "").lowercase()
        if (extension !in setOf("txt", "md", "markdown", "json")) {
            error("Unsupported file type. Choose .txt, .md, .markdown or .json note files.")
        }
        val text = context.contentResolver.openInputStream(uri)?.use { input: InputStream ->
            val out = java.io.ByteArrayOutputStream()
            val buffer = ByteArray(64 * 1024)
            var total = 0L
            while (true) {
                val count = input.read(buffer)
                if (count <= 0) break
                total += count
                if (total > MAX_NOTE_FILE_BYTES) error("$name is too large to import (maximum 8 MB).")
                out.write(buffer, 0, count)
            }
            String(out.toByteArray(), Charsets.UTF_8)
        } ?: error("Could not read $name")
        if (text.isBlank()) error("$name is empty.")
        NoteImport.parse(name, text).also { parsed ->
            if (parsed.notes.isEmpty() && parsed.errors.isEmpty()) {
                error("No notes found in $name")
            }
        }
    }
