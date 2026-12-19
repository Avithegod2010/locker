package app.locker.vault.ui.screens.settings

import android.graphics.BitmapFactory
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import androidx.compose.material.icons.rounded.FileDownload
import androidx.compose.material.icons.rounded.Key
import androidx.compose.material.icons.rounded.NoteAdd
import androidx.compose.material.icons.rounded.QrCode2
import androidx.compose.material.icons.rounded.Security
import androidx.compose.material3.Checkbox
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.data.PasswordImport
import app.locker.vault.data.TotpImport
import app.locker.vault.data.VaultItem
import app.locker.vault.data.VaultType
import app.locker.vault.core.CollectionLocks
import app.locker.vault.core.TransferCodec
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.LockerTextField
import app.locker.vault.ui.components.SecureWindow
import app.locker.vault.ui.components.decodeQrCode
import app.locker.vault.ui.components.decodeSampledBitmap
import app.locker.vault.ui.theme.BrandBlue
import app.locker.vault.ui.theme.BrandMint
import app.locker.vault.ui.theme.BrandViolet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

/**
 * Offline password import from other managers: CSV, KeePass XML, or 1Password .1pux.
 * Selected rows are previewed and de-duplicated before anything is written to the vault.
 */
@Composable
fun ImportPasswordsScreen(onBack: () -> Unit) {
    SecureWindow()
    SettingsScaffold(title = "Import passwords", onBack = onBack) {
        ImportPasswordsContent()
    }
}

@Composable
fun ImportPasswordsContent() {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val collections by app.repository.collections.collectAsStateWithLifecycle()
    val items by app.repository.items.collectAsStateWithLifecycle()

    var fileName by remember { mutableStateOf<String?>(null) }
    var parsed by remember { mutableStateOf<PasswordImport.Parsed?>(null) }
    var selected by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var duplicates by remember { mutableStateOf<Set<Int>>(emptySet()) }
    var parsing by remember { mutableStateOf(false) }
    var importing by remember { mutableStateOf(false) }
    var errorText by remember { mutableStateOf<String?>(null) }
    var importedCount by remember { mutableStateOf(0) }
    var useFileFolders by remember { mutableStateOf(true) }
    var selectedCollectionId by remember { mutableStateOf<String?>(null) }
    var transferPayload by remember { mutableStateOf<String?>(null) }
    var transferName by remember { mutableStateOf<String?>(null) }
    var transferPassphrase by remember { mutableStateOf("") }
    var transferItem by remember { mutableStateOf<VaultItem?>(null) }
    var transferError by remember { mutableStateOf<String?>(null) }
    var transferBusy by remember { mutableStateOf(false) }

    fun reset() {
        fileName = null
        parsed = null
        selected = emptySet()
        duplicates = emptySet()
        errorText = null
        importedCount = 0
    }

    fun duplicateOf(row: PasswordImport.Row): Boolean {
        if (row.title.isBlank() && row.username.isBlank()) return false
        return items.any { item ->
            item.type == VaultType.SECRET &&
                item.deletedAt == null &&
                item.title.equals(row.title, ignoreCase = true) &&
                item.username.equals(row.username, ignoreCase = true)
        }
    }

    fun applyParsed(data: PasswordImport.Parsed, name: String?) {
        parsed = data
        fileName = name
        val duplicateIndexes = data.rows.indices
            .filter { index -> duplicateOf(data.rows[index]) }
            .toSet()
        duplicates = duplicateIndexes
        selected = data.rows.indices.filterNot { it in duplicateIndexes }.toSet()
    }

    val picker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        reset()
        parsing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = readLimitedBytes(context, uri, PasswordImport.MAX_FILE_BYTES.toLong())
                    PasswordImport.parseBytes(bytes) to uri.displayName(context)
                }
            }
            parsing = false
            result.onSuccess { (data, name) ->
                applyParsed(data, name)
            }.onFailure {
                errorText = when (it) {
                    is PasswordImport.Unrecognized -> it.message
                    else -> "The file could not be read. Export an unencrypted CSV, JSON, KeePass XML, or 1PUX file."
                }
            }
        }
    }

    val qrPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        reset()
        parsing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = readLimitedBytes(context, uri, 8L * 1024 * 1024)
                    val bitmap = decodeSampledBitmap(bytes, 1600, 1600)
                        ?: throw PasswordImport.Unrecognized("The selected image could not be read.")
                    val content = decodeQrCode(bitmap)
                        ?: throw PasswordImport.Unrecognized(
                            "No QR code was found in that image. Choose a clear screenshot or photo of the setup QR."
                        )
                    val data = PasswordImport.Parsed(
                        provider = "TOTP QR",
                        rows = TotpImport.parseOrThrow(content),
                        skipped = 0
                    )
                    data to uri.displayName(context)
                }
            }
            parsing = false
            result.onSuccess { (data, name) -> applyParsed(data, name) }
                .onFailure {
                    errorText = when (it) {
                        is PasswordImport.Unrecognized -> it.message
                        else -> "The QR image could not be read."
                    }
                }
        }
    }

    val transferPicker = rememberLauncherForActivityResult(
        ActivityResultContracts.OpenDocument()
    ) { uri: Uri? ->
        if (uri == null) return@rememberLauncherForActivityResult
        reset()
        transferPayload = null
        transferName = null
        transferItem = null
        transferPassphrase = ""
        transferError = null
        parsing = true
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                runCatching {
                    val bytes = readLimitedBytes(context, uri, 8L * 1024 * 1024)
                    val bitmap = decodeSampledBitmap(bytes, 1600, 1600)
                        ?: throw PasswordImport.Unrecognized("The selected image could not be read.")
                    val content = decodeQrCode(bitmap)
                        ?: throw PasswordImport.Unrecognized("No QR code was found in that image.")
                    if (!TransferCodec.looksLikeTransfer(content)) {
                        throw PasswordImport.Unrecognized("That QR is not a Locker transfer.")
                    }
                    content to uri.displayName(context)
                }
            }
            parsing = false
            result.onSuccess { (content, name) ->
                transferPayload = content
                transferName = name
            }.onFailure {
                transferError = it.message ?: "The transfer QR could not be read."
            }
        }
    }

    fun toggle(index: Int) {
        selected = if (index in selected) selected - index else selected + index
    }

    fun decryptTransfer() {
        val payload = transferPayload ?: return
        if (transferBusy) return
        if (transferPassphrase.length < 8) {
            transferError = "Enter the transfer passphrase (8+ characters)."
            return
        }
        transferBusy = true
        transferError = null
        scope.launch {
            val result = withContext(Dispatchers.Default) {
                runCatching {
                    TransferCodec.decode(payload, transferPassphrase.toCharArray())
                }
            }
            transferBusy = false
            result.onSuccess {
                transferItem = it
                transferError = null
            }.onFailure {
                transferItem = null
                transferError = it.message ?: "Could not decrypt the transfer."
            }
        }
    }

    fun importTransfer() {
        val incoming = transferItem ?: return
        if (transferBusy) return
        transferBusy = true
        transferError = null
        scope.launch {
            val result = app.repository.createTextItem(
                type = incoming.type,
                title = incoming.title,
                body = incoming.body,
                username = incoming.username,
                password = incoming.password,
                location = incoming.location,
                website = incoming.website,
                otpSecret = incoming.otpSecret,
                tags = incoming.tags,
                fields = incoming.fields,
                favorite = false,
                expiresAt = incoming.expiresAt,
                requireBiometric = incoming.requireBiometric
            )
            transferBusy = false
            result.onSuccess {
                importedCount = 1
                transferItem = null
                transferPayload = null
                transferName = null
                transferPassphrase = ""
            }.onFailure {
                transferError = it.message ?: "Could not add the transferred item."
            }
        }
    }

    fun runImport() {
        val data = parsed ?: return
        if (importing || selected.isEmpty()) return
        importing = true
        errorText = null
        scope.launch {
            val unlockedCollections = app.unlockedCollections.value
            val byFolderName = collections
                .filterNot { CollectionLocks.isHidden(it.id, collections, unlockedCollections) }
                .associateBy { it.name.trim().lowercase() }
            val planned = data.rows.indices.filter { it in selected }
            var ok = 0
            var failed = 0
            val succeeded = mutableSetOf<Int>()
            planned.forEach { rowIndex ->
                val row = data.rows[rowIndex]
                val folderIds = if (useFileFolders) {
                    row.folder.trim().takeIf { it.isNotBlank() }
                        ?.let { byFolderName[it.trim().lowercase()] }
                        ?.let { listOf(it.id) }
                        .orEmpty()
                } else {
                    listOfNotNull(selectedCollectionId)
                }
                val result = app.repository.createTextItem(
                    type = VaultType.SECRET,
                    title = row.title.ifBlank {
                        row.username.ifBlank { row.website.ifBlank { "Imported login" } }
                    },
                    body = row.notes,
                    username = row.username,
                    password = row.password,
                    website = row.website,
                    otpSecret = row.totp,
                    collectionIds = folderIds,
                    favorite = row.favorite
                )
                if (result.isSuccess) {
                    ok++
                    succeeded += rowIndex
                } else {
                    failed++
                }
            }
            importedCount += ok
            importing = false
            if (failed > 0) {
                // Keep only the failed rows selected so a retry never duplicates rows that
                // were already saved into the vault.
                selected = selected - succeeded
                duplicates = duplicates + succeeded
                errorText = "Could not save $failed login${if (failed == 1) "" else "s"} " +
                    "to the vault. Only the failed rows stay selected so you can try again."
            } else {
                errorText = null
                parsed = null
                selected = emptySet()
                fileName = null
            }
        }
    }

    Column(Modifier.fillMaxWidth()) {
        Spacer(Modifier.height(8.dp))
        InfoBanner(
            icon = Icons.Rounded.Security,
            tint = BrandBlue,
            title = "Fully offline import",
            text = "Supported files: CSV, Bitwarden JSON, KeePass XML, 1Password .1pux, or a Dashlane ZIP up to 16 MB. You can also import TOTP accounts from a QR screenshot. Everything is parsed on this device; nothing is uploaded, and you can untick anything before it is encrypted into the vault."
        )
        Spacer(Modifier.height(8.dp))

        SettingsSectionTitle("Export file")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.NoteAdd,
                tint = BrandMint,
                title = if (parsing) "Reading file…" else "Choose export file",
                value = fileName ?: "Not selected",
                onClick = {
                    picker.launch(
                        arrayOf(
                            "text/csv",
                            "text/comma-separated-values",
                            "application/json",
                            "text/json",
                            "text/xml",
                            "application/xml",
                            "application/zip",
                            "application/octet-stream",
                            "text/plain"
                        )
                    )
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.Key,
                tint = BrandBlue,
                title = "Import TOTP QR",
                subtitle = "Choose a QR screenshot or photo",
                onClick = {
                    qrPicker.launch(arrayOf("image/*"))
                }
            )
            RowDivider()
            SettingRow(
                icon = Icons.Rounded.FileDownload,
                tint = BrandViolet,
                title = if (importing) "Importing…" else "Import selected",
                value = parsed?.let { "${selected.size} of ${it.rows.size} selected" } ?: "No file yet",
                onClick = { if (parsed != null && !importing && selected.isNotEmpty()) runImport() }
            )
        }

        SettingsSectionTitle("Encrypted QR transfer")
        SettingsGroup {
            SettingRow(
                icon = Icons.Rounded.QrCode2,
                tint = BrandViolet,
                title = "Choose transfer QR",
                value = transferName ?: "No image yet",
                onClick = { transferPicker.launch(arrayOf("image/*")) }
            )
        }
        if (transferPayload != null) {
            Spacer(Modifier.height(10.dp))
            LockerTextField(
                value = transferPassphrase,
                onValueChange = { transferPassphrase = it; transferError = null },
                placeholder = "The passphrase used on the other device",
                label = "Transfer passphrase"
            )
            Spacer(Modifier.height(8.dp))
            Row(verticalAlignment = Alignment.CenterVertically) {
                TextButton(onClick = { decryptTransfer() }, enabled = !transferBusy) {
                    Text("Decrypt", color = MaterialTheme.colorScheme.primary)
                }
                if (transferItem != null) {
                    TextButton(onClick = { importTransfer() }, enabled = !transferBusy) {
                        Text("Add to vault", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }
            transferItem?.let { incoming ->
                Surface(
                    shape = RoundedCornerShape(18.dp),
                    color = MaterialTheme.colorScheme.surfaceContainer,
                    modifier = Modifier.fillMaxWidth()
                ) {
                    Column(Modifier.padding(14.dp)) {
                        Text(
                            incoming.title.ifBlank { incoming.type.label },
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "${incoming.type.label} · ${incoming.subtitle.ifBlank { "Encrypted item" }}",
                            style = MaterialTheme.typography.bodySmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
            if (transferError != null) {
                Spacer(Modifier.height(8.dp))
                Text(
                    transferError ?: "",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.error
                )
            }
        }

        parsed?.let { data ->
            Spacer(Modifier.height(10.dp))
            Text(
                "Detected ${data.provider} export · ${data.rows.size} login(s), ${data.skipped} empty row(s) skipped.",
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            Spacer(Modifier.height(4.dp))
            Text(
                "Auto-mapped: title · username · password · website · notes · TOTP · folder · favorite",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
            Spacer(Modifier.height(8.dp))
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                Text(
                    "${duplicates.size} duplicate(s) found",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.weight(1f))
                TextButton(onClick = {
                    selected = data.rows.indices.filterNot { it in duplicates }.toSet()
                }) { Text("All") }
                TextButton(onClick = { selected = emptySet() }) { Text("None") }
            }
            SettingsGroup {
                data.rows.take(120).forEachIndexed { index, row ->
                    if (index > 0) RowDivider()
                    ImportPreviewRow(
                        row = row,
                        checked = index in selected,
                        duplicate = index in duplicates,
                        onToggle = { toggle(index) }
                    )
                }
            }
            if (data.rows.size > 120) {
                Text(
                    "Showing the first 120 rows of ${data.rows.size}.",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.padding(horizontal = 10.dp, vertical = 6.dp)
                )
            }
            Spacer(Modifier.height(4.dp))
            ImportDestinationSection(
                collections = collections,
                selectedCollectionId = selectedCollectionId,
                onSelect = { id ->
                    useFileFolders = false
                    selectedCollectionId = id
                },
                noneLabel = "No folder",
                fileFoldersSelected = useFileFolders,
                fileFoldersLabel = "Match folders from the file",
                onSelectFileFolders = { useFileFolders = true },
                hint = if (useFileFolders) {
                    "Folders named in the export are matched to existing collections; other logins stay unfiled."
                } else null
            )
        }

        if (importedCount > 0 && parsed == null && !importing) {
            Spacer(Modifier.height(10.dp))
            Text(
                "Imported $importedCount password(s) into the vault.",
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.primary,
                modifier = Modifier
                    .fillMaxWidth()
                    .padding(vertical = 6.dp)
            )
        }

        errorText?.let { message ->
            Spacer(Modifier.height(10.dp))
            Text(
                message,
                style = MaterialTheme.typography.bodyMedium,
                color = MaterialTheme.colorScheme.error,
                modifier = Modifier.padding(horizontal = 10.dp)
            )
        }

        if (importing || parsing) {
            Spacer(Modifier.height(14.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.Center
            ) {
                CircularProgressIndicator(
                    modifier = Modifier.size(22.dp),
                    strokeWidth = 2.4.dp,
                    color = MaterialTheme.colorScheme.primary
                )
                Spacer(Modifier.width(10.dp))
                Text(
                    if (importing) "Saving entries to the encrypted vault…" else "Parsing export…",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}

@Composable
private fun ImportPreviewRow(
    row: PasswordImport.Row,
    checked: Boolean,
    duplicate: Boolean,
    onToggle: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .clickable(onClick = onToggle)
            .padding(horizontal = 8.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Checkbox(checked = checked, onCheckedChange = { onToggle() })
        Spacer(Modifier.width(2.dp))
        Column(Modifier.weight(1f)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    row.title.ifBlank {
                        row.username.ifBlank { row.website.ifBlank { "Imported login" } }
                    },
                    style = MaterialTheme.typography.bodyMedium,
                    color = MaterialTheme.colorScheme.onSurface,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                if (duplicate) {
                    Spacer(Modifier.width(8.dp))
                    Surface(
                        shape = RoundedCornerShape(50),
                        color = MaterialTheme.colorScheme.error.copy(alpha = 0.12f)
                    ) {
                        Text(
                            "Duplicate",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.error,
                            modifier = Modifier.padding(horizontal = 8.dp, vertical = 2.dp)
                        )
                    }
                }
            }
            if (row.username.isNotBlank() || row.website.isNotBlank() || row.totp.isNotBlank()) {
                Text(
                    row.username.ifBlank {
                        row.website.ifBlank {
                            if (row.totp.isNotBlank()) "TOTP setup key" else ""
                        }
                    },
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant,
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
            }
        }
    }
}

private fun readLimitedBytes(context: android.content.Context, uri: Uri, maxBytes: Long): ByteArray {
    val input = context.contentResolver.openInputStream(uri)
        ?: throw PasswordImport.Unrecognized("The file could not be read.")
    return input.use { stream ->
        val out = java.io.ByteArrayOutputStream()
        val buffer = ByteArray(64 * 1024)
        var total = 0L
        while (true) {
            val count = stream.read(buffer)
            if (count <= 0) break
            total += count
            if (total > maxBytes) {
                throw PasswordImport.Unrecognized("The selected file is too large to import safely.")
            }
            out.write(buffer, 0, count)
        }
        out.toByteArray()
    }
}

private fun Uri.displayName(context: android.content.Context): String =
    runCatching {
        context.contentResolver.query(this, null, null, null, null)?.use { cursor ->
            val index = cursor.getColumnIndex(android.provider.OpenableColumns.DISPLAY_NAME)
            if (index >= 0 && cursor.moveToFirst()) cursor.getString(index) else null
        }
    }.getOrNull().orEmpty().ifBlank { "Selected file" }
