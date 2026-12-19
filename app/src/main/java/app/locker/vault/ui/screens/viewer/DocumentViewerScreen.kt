package app.locker.vault.ui.screens.viewer

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.selection.SelectionContainer
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.text.input.PasswordVisualTransformation
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.core.FilePreviewKinds
import app.locker.vault.core.InAppFilePreview
import app.locker.vault.core.Formatting
import app.locker.vault.data.ArchiveEntryInfo
import app.locker.vault.data.ArchiveEntryResult
import app.locker.vault.data.ArchiveFormat
import app.locker.vault.data.ArchiveInspector
import app.locker.vault.data.ArchiveListResult
import app.locker.vault.data.VaultItem
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.BackTopBar
import app.locker.vault.ui.components.LockerCard
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.PrimaryButton
import app.locker.vault.ui.components.SecureWindow
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

private const val MAX_TEXT_BYTES = 2 * 1024 * 1024
private const val MAX_TEXT_CHARS = 300_000
private const val MAX_ARCHIVE_BYTES = 32 * 1024 * 1024
private const val MAX_ENTRY_PREVIEW_BYTES = 1024 * 1024

/**
 * In-app viewer for plain text documents and ZIP/RAR archives stored in the vault.
 * File bytes stay in memory; archives are never extracted to a plaintext cache.
 */
@Composable
fun DocumentViewerScreen(itemId: String, onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val items by app.repository.items.collectAsStateWithLifecycle()
    val item = remember(itemId, items) { items.firstOrNull { it.id == itemId } }
    SecureWindow()
    when (item?.let { FilePreviewKinds.kindFor(it.mimeType, it.fileName, it.title) }) {
        InAppFilePreview.TEXT -> TextViewer(item!!, onBack)
        InAppFilePreview.ARCHIVE -> ArchiveViewer(item!!, onBack)
        else -> {
            Column(
                Modifier
                    .fillMaxSize()
                    .background(MaterialTheme.colorScheme.background)
                    .statusBarsPadding()
            ) {
                BackTopBar(title = item?.title ?: "Document", onBack = onBack)
                Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    Text(
                        "This file type can't be previewed here.",
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
            }
        }
    }
}

@Composable
private fun TextViewer(item: VaultItem, onBack: () -> Unit) {
    val app = LocalAppContainer.current
    var content by remember(item.id) { mutableStateOf<String?>(null) }
    var truncated by remember(item.id) { mutableStateOf(false) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    var loading by remember(item.id) { mutableStateOf(true) }

    LaunchedEffect(item.id) {
        loading = true
        error = null
        val result = withContext(Dispatchers.IO) {
            runCatching {
                val reader = app.repository.openStreamingReader(item)
                    ?: error("Could not open this file.")
                reader.use { source ->
                    if (source.size > MAX_TEXT_BYTES) {
                        error("This text file is too large to preview. Export it to open it in another app.")
                        return@use null
                    }
                    FilePreviewKinds.decodeText(source.readFully(0, source.size.toInt()))
                }
            }
        }
        loading = false
        result.onSuccess { text ->
            if (error == null && text != null) {
                truncated = text.length > MAX_TEXT_CHARS
                content = if (truncated) text.take(MAX_TEXT_CHARS) else text
            }
        }.onFailure { error = it.message ?: "Could not read this file." }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        BackTopBar(title = item.title.ifBlank { "Text file" }, onBack = onBack)
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            error != null -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    error ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            else -> Column(
                Modifier
                    .fillMaxSize()
                    .verticalScroll(rememberScrollState())
                    .navigationBarsPadding()
                    .padding(horizontal = 18.dp, vertical = 12.dp)
            ) {
                LockerCard(Modifier.fillMaxWidth()) {
                    SelectionContainer {
                        Text(
                            text = content.orEmpty().ifBlank { "(This file is empty.)" },
                            style = MaterialTheme.typography.bodySmall.copy(
                                fontFamily = FontFamily.Monospace,
                                lineHeight = 20.sp
                            ),
                            color = MaterialTheme.colorScheme.onSurface
                        )
                    }
                }
                if (truncated) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        "Showing the first $MAX_TEXT_CHARS characters. Export the file to read the rest.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                Spacer(Modifier.height(28.dp))
            }
        }
    }
}

@Composable
private fun ArchiveViewer(item: VaultItem, onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val scope = rememberCoroutineScope()
    var bytes by remember(item.id) { mutableStateOf<ByteArray?>(null) }
    var format by remember(item.id) { mutableStateOf<ArchiveFormat?>(null) }
    var entries by remember(item.id) { mutableStateOf<List<ArchiveEntryInfo>?>(null) }
    var encrypted by remember(item.id) { mutableStateOf(false) }
    var needsPassword by remember(item.id) { mutableStateOf(false) }
    var acceptedPassword by remember(item.id) { mutableStateOf<String?>(null) }
    var passwordInput by remember(item.id) { mutableStateOf("") }
    var loading by remember(item.id) { mutableStateOf(true) }
    var opening by remember(item.id) { mutableStateOf(false) }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    var previewEntry by remember(item.id) { mutableStateOf<String?>(null) }
    var previewText by remember(item.id) { mutableStateOf<String?>(null) }
    var previewTruncated by remember(item.id) { mutableStateOf(false) }
    var previewMessage by remember(item.id) { mutableStateOf<String?>(null) }
    var previewLoading by remember(item.id) { mutableStateOf(false) }

    fun applyListing(result: ArchiveListResult, usedPassword: String?) {
        when (result) {
            is ArchiveListResult.Listed -> {
                entries = result.entries
                encrypted = result.encrypted
                needsPassword = false
                acceptedPassword = if (usedPassword.isNullOrEmpty()) null else usedPassword
                passwordInput = ""
                error = null
            }
            ArchiveListResult.PasswordRequired -> {
                needsPassword = true
                error = if (usedPassword != null) "Incorrect archive password." else null
            }
            is ArchiveListResult.Failed -> {
                error = result.message
                if (result.message.contains("password", ignoreCase = true)) needsPassword = true
            }
        }
    }

    suspend fun listArchive(source: ByteArray, archFormat: ArchiveFormat, password: String?) {
        val chars = password?.toCharArray()
        val result = withContext(Dispatchers.IO) {
            try {
                ArchiveInspector.list(source, archFormat, chars)
            } finally {
                chars?.fill('\u0000')
            }
        }
        applyListing(result, password)
    }

    LaunchedEffect(item.id) {
        loading = true
        error = null
        val loaded = withContext(Dispatchers.IO) {
            runCatching {
                val reader = app.repository.openStreamingReader(item)
                    ?: error("Could not open this archive.")
                reader.use { source ->
                    if (source.size > MAX_ARCHIVE_BYTES) {
                        error("This archive is larger than 32 MB. Export it to open it in another app.")
                        return@use null
                    }
                    source.readFully(0, source.size.toInt())
                }
            }
        }
        if (loaded.isFailure) {
            error = loaded.exceptionOrNull()?.message ?: "Could not open this archive."
            loading = false
            return@LaunchedEffect
        }
        val source = loaded.getOrNull()
        if (source == null) {
            loading = false
            return@LaunchedEffect
        }
        bytes = source
        val detected = withContext(Dispatchers.IO) {
            ArchiveInspector.formatOf(source, item.fileName.ifBlank { item.title })
        }
        if (detected == null) {
            error = "This archive format could not be recognised."
            loading = false
            return@LaunchedEffect
        }
        format = detected
        listArchive(source, detected, null)
        loading = false
    }

    fun openEntry(entry: ArchiveEntryInfo) {
        if (entry.directory || previewLoading) return
        val source = bytes ?: return
        val archFormat = format ?: return
        if (!FilePreviewKinds.isTextEntry(entry.name)) {
            previewEntry = entry.name
            previewText = null
            previewTruncated = false
            previewMessage = "Preview is available for text files inside the archive. Export the archive to open this file type."
            previewLoading = false
            return
        }
        previewEntry = entry.name
        previewText = null
        previewTruncated = false
        previewMessage = null
        previewLoading = true
        scope.launch {
            val chars = acceptedPassword?.toCharArray()
            val result = withContext(Dispatchers.IO) {
                try {
                    ArchiveInspector.readEntry(
                        source,
                        archFormat,
                        chars,
                        entry.index,
                        MAX_ENTRY_PREVIEW_BYTES
                    )
                } finally {
                    chars?.fill('\u0000')
                }
            }
            previewLoading = false
            when (result) {
                is ArchiveEntryResult.Data -> {
                    val decoded = FilePreviewKinds.decodeText(result.bytes)
                    previewTruncated = decoded.length > MAX_TEXT_CHARS
                    previewText = if (previewTruncated) decoded.take(MAX_TEXT_CHARS) else decoded
                }
                ArchiveEntryResult.TooLarge ->
                    previewMessage = "This entry is too large to preview inside the archive."
                ArchiveEntryResult.Unsupported ->
                    previewMessage = "Folders cannot be previewed."
                is ArchiveEntryResult.Failed -> previewMessage = result.message
            }
        }
    }

    if (previewEntry != null) {
        Column(
            Modifier
                .fillMaxSize()
                .background(MaterialTheme.colorScheme.background)
                .statusBarsPadding()
        ) {
            BackTopBar(
                title = previewEntry ?: "Entry",
                onBack = {
                    previewEntry = null
                    previewText = null
                    previewTruncated = false
                    previewMessage = null
                }
            )
            when {
                previewLoading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                    CircularProgressIndicator()
                }
                previewMessage != null -> Box(
                    Modifier
                        .fillMaxSize()
                        .padding(24.dp),
                    contentAlignment = Alignment.Center
                ) {
                    Text(
                        previewMessage ?: "",
                        style = MaterialTheme.typography.bodyMedium,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                }
                else -> Column(
                    Modifier
                        .fillMaxSize()
                        .verticalScroll(rememberScrollState())
                        .navigationBarsPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    LockerCard(Modifier.fillMaxWidth()) {
                        SelectionContainer {
                            Text(
                                text = previewText.orEmpty().ifBlank { "(This file is empty.)" },
                                style = MaterialTheme.typography.bodySmall.copy(
                                    fontFamily = FontFamily.Monospace,
                                    lineHeight = 20.sp
                                ),
                                color = MaterialTheme.colorScheme.onSurface
                            )
                        }
                    }
                    if (previewTruncated) {
                        Spacer(Modifier.height(10.dp))
                        Text(
                            "Showing the first $MAX_TEXT_CHARS characters of this entry.",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Spacer(Modifier.height(28.dp))
                }
            }
        }
        return
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        BackTopBar(title = item.title.ifBlank { "Archive" }, onBack = onBack)
        when {
            loading -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            needsPassword || (encrypted && acceptedPassword == null) -> Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(22.dp)
            ) {
                Text(
                    if (encrypted) "This archive is password-protected. Enter its password to view the contents." else "Enter the archive password.",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(14.dp))
                LockerTextField(
                    value = passwordInput,
                    onValueChange = { passwordInput = it; error = null },
                    placeholder = "Archive password",
                    label = "Password",
                    isSensitive = true,
                    visualTransformation = PasswordVisualTransformation(),
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Password)
                )
                if (error != null) {
                    Spacer(Modifier.height(10.dp))
                    Text(
                        error ?: "",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.error
                    )
                }
                Spacer(Modifier.height(16.dp))
                PrimaryButton(
                    text = if (opening) "Opening…" else "View archive",
                    enabled = !opening && passwordInput.isNotEmpty(),
                    onClick = {
                        val source = bytes ?: return@PrimaryButton
                        val archFormat = format ?: return@PrimaryButton
                        opening = true
                        error = null
                        scope.launch {
                            listArchive(source, archFormat, passwordInput)
                            opening = false
                        }
                    }
                )
                Spacer(Modifier.height(22.dp))
            }
            error != null && entries == null -> Box(
                Modifier
                    .fillMaxSize()
                    .padding(24.dp),
                contentAlignment = Alignment.Center
            ) {
                Text(
                    error ?: "",
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.error
                )
            }
            else -> LazyColumn(
                modifier = Modifier
                    .fillMaxSize()
                    .navigationBarsPadding(),
                contentPadding = PaddingValues(horizontal = 16.dp, vertical = 10.dp),
                verticalArrangement = Arrangement.spacedBy(8.dp)
            ) {
                item {
                    Row(
                        Modifier.padding(horizontal = 4.dp, vertical = 4.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        Icon(
                            if (encrypted) Icons.Rounded.Lock else Icons.Rounded.Folder,
                            contentDescription = null,
                            tint = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.size(16.dp)
                        )
                        Spacer(Modifier.width(6.dp))
                        Text(
                            buildString {
                                append(entries?.size ?: 0)
                                append(" entr")
                                append(if ((entries?.size ?: 0) == 1) "y" else "ies")
                                if (encrypted) append(" · password-protected")
                            },
                            style = MaterialTheme.typography.labelMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
                val listed = entries.orEmpty()
                if (listed.none { !it.directory }) {
                    item {
                        Text(
                            "This archive has no files.",
                            style = MaterialTheme.typography.bodyMedium,
                            color = MaterialTheme.colorScheme.onSurfaceVariant,
                            modifier = Modifier.padding(18.dp)
                        )
                    }
                }
                items(listed, key = { it.index }) { entry ->
                    LockerCard(
                        onClick = { if (!entry.directory) openEntry(entry) },
                        shape = RoundedCornerShape(18.dp),
                        contentPadding = PaddingValues(horizontal = 14.dp, vertical = 11.dp),
                        modifier = Modifier.fillMaxWidth()
                    ) {
                        Row(
                            Modifier.fillMaxWidth(),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(
                                if (entry.directory) Icons.Rounded.Folder else Icons.Rounded.Description,
                                contentDescription = null,
                                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                modifier = Modifier.size(20.dp)
                            )
                            Spacer(Modifier.width(10.dp))
                            Column(Modifier.weight(1f)) {
                                Text(
                                    entry.name.substringAfterLast('/').ifBlank { entry.name },
                                    style = MaterialTheme.typography.bodyMedium,
                                    color = MaterialTheme.colorScheme.onSurface,
                                    maxLines = 1
                                )
                                if (entry.name.contains('/')) {
                                    Text(
                                        entry.name.substringBeforeLast('/').substringAfterLast('/'),
                                        style = MaterialTheme.typography.labelSmall,
                                        color = MaterialTheme.colorScheme.onSurfaceVariant,
                                        maxLines = 1
                                    )
                                }
                            }
                            if (!entry.directory) {
                                Text(
                                    Formatting.bytes(entry.size),
                                    style = MaterialTheme.typography.labelSmall,
                                    color = MaterialTheme.colorScheme.onSurfaceVariant
                                )
                            }
                            if (entry.encrypted) {
                                Spacer(Modifier.width(6.dp))
                                Icon(
                                    Icons.Rounded.Lock,
                                    contentDescription = "Encrypted entry",
                                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                                    modifier = Modifier.size(14.dp)
                                )
                            }
                        }
                    }
                }
                item { Spacer(Modifier.height(24.dp)) }
            }
        }
    }
}
