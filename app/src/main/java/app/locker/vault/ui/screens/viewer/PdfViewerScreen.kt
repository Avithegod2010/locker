package app.locker.vault.ui.screens.viewer

import android.graphics.Bitmap
import android.graphics.Color
import android.graphics.pdf.PdfRenderer
import androidx.compose.foundation.horizontalScroll
import androidx.compose.foundation.verticalScroll
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Build
import androidx.compose.material.icons.rounded.Description
import androidx.compose.material.icons.rounded.Search
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.R
import app.locker.vault.core.Ocr
import app.locker.vault.data.EncryptedPdfSource
import app.locker.vault.data.EncryptedProxyFile
import app.locker.vault.data.PdfSource
import app.locker.vault.data.PdfViewerBounds
import app.locker.vault.data.PdfTextIndex
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.BackTopBar
import app.locker.vault.ui.components.EmptyState
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext

@Composable
fun PdfViewerScreen(itemId: String, onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val items by app.repository.items.collectAsStateWithLifecycle()
    val item = remember(itemId, items) { items.firstOrNull { it.id == itemId } }
    val context = LocalContext.current
    val pdfSource = remember(item?.id, item?.updatedAt, context) {
        item?.let { EncryptedPdfSource(context, app.repository, it.id) }
    }
    val renderMutex = remember { Mutex() }
    var totalPages by remember(pdfSource) { mutableIntStateOf(0) }
    var error by remember(pdfSource) { mutableStateOf(false) }
    var pageIndex by rememberSaveable(itemId) { mutableIntStateOf(0) }
    var bitmap by remember(pdfSource, pageIndex) { mutableStateOf<Bitmap?>(null) }
    var pageFailed by remember(pdfSource, pageIndex) { mutableStateOf(false) }
    var zoomLevel by rememberSaveable(itemId) { mutableIntStateOf(0) }
    var showJump by remember { mutableStateOf(false) }
    var jumpInput by remember { mutableStateOf("") }
    var showSearch by rememberSaveable(itemId) { mutableStateOf(false) }
    val scope = rememberCoroutineScope()
    var indexing by remember { mutableStateOf(false) }
    var searchable by remember(itemId, item?.ocrText) {
        mutableStateOf(PdfTextIndex.isSearchable(item?.ocrText.orEmpty()))
    }
    var indexMessage by remember { mutableStateOf<String?>(null) }
    var indexedPages by remember { mutableIntStateOf(0) }
    var showTools by remember { mutableStateOf(false) }

    LaunchedEffect(pdfSource) {
        val source = pdfSource ?: return@LaunchedEffect
        try {
            val count = renderMutex.withLock {
                withContext(Dispatchers.IO) { source.withViewerRenderer { it.pageCount } }
            }
            if (count <= 0) error = true else {
                pageIndex = pageIndex.coerceIn(0, count - 1)
                totalPages = count
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            error = true
        }
    }

    LaunchedEffect(pdfSource, totalPages, pageIndex) {
        val source = pdfSource ?: return@LaunchedEffect
        if (pageIndex !in 0 until totalPages) return@LaunchedEffect
        val index = pageIndex
        try {
            bitmap = renderMutex.withLock {
                withContext(Dispatchers.IO) {
                    source.withViewerRenderer { renderer ->
                        renderer.openPage(index).use { page ->
                            val size = PdfViewerBounds.bitmapSize(page.width, page.height)
                            val preview = Bitmap.createBitmap(size.width, size.height, Bitmap.Config.ARGB_8888)
                            try {
                                preview.eraseColor(Color.WHITE)
                                page.render(preview, null, null, PdfRenderer.Page.RENDER_MODE_FOR_DISPLAY)
                                preview
                            } catch (failure: Exception) {
                                preview.recycle()
                                throw failure
                            }
                        }
                    }
                }
            }
        } catch (cancelled: CancellationException) {
            throw cancelled
        } catch (_: Exception) {
            pageFailed = true
        }
    }

    fun indexText() {
        val current = item ?: return
        if (indexing) return
        indexing = true
        indexMessage = null
        scope.launch {
            val result = withContext(Dispatchers.IO) {
                val reader = app.repository.openStreamingReader(current)
                    ?: return@withContext null
                val descriptor = runCatching { EncryptedProxyFile.open(context, reader) }
                    .getOrElse {
                        reader.close()
                        return@withContext null
                    }
                descriptor.use { source ->
                    Ocr.indexPdfFromDescriptor(source)
                }
            }
            if (result == null) {
                indexMessage = "Could not open this PDF on this device."
                indexing = false
                return@launch
            }
            if (result.text.isBlank()) {
                indexMessage = "No readable text in the first ${PdfTextIndex.DEFAULT_MAX_PAGES} pages. " +
                    "This PDF may be image-only or protected."
            } else {
                app.repository.updateItem(current.copy(ocrText = result.text))
                searchable = true
                indexedPages = result.pagesIndexed
                indexMessage = "Indexed ${result.pagesIndexed} page(s). Search now finds this document."
            }
            indexing = false
        }
    }

    Column(
        Modifier
            .fillMaxSize()
            .background(MaterialTheme.colorScheme.background)
            .statusBarsPadding()
    ) {
        BackTopBar(
            title = item?.title ?: "PDF",
            onBack = onBack,
            actions = {
                if (item != null && pdfSource != null && totalPages > 0) {
                    IconButton(onClick = { showSearch = !showSearch }) {
                        Icon(Icons.Rounded.Search, stringResource(R.string.pdf_viewer_search))
                    }
                    IconButton(onClick = { showTools = true }) {
                        Icon(
                            Icons.Rounded.Build,
                            contentDescription = "PDF tools",
                            tint = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                }
            }
        )
        when {
            error || item == null -> EmptyState(
                icon = Icons.Rounded.Description,
                title = stringResource(R.string.pdf_viewer_unavailable),
                subtitle = ""
            )
            totalPages == 0 -> Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                CircularProgressIndicator()
            }
            else -> Column(Modifier.fillMaxSize().navigationBarsPadding()) {
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { pageIndex-- }, enabled = pageIndex > 0) {
                        Text(stringResource(R.string.pdf_viewer_previous))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { jumpInput = (pageIndex + 1).toString(); showJump = true }) {
                        Text(stringResource(R.string.pdf_viewer_page_of, pageIndex + 1, totalPages))
                    }
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { pageIndex++ }, enabled = pageIndex + 1 < totalPages) {
                        Text(stringResource(R.string.pdf_viewer_next))
                    }
                }
                Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                    TextButton(onClick = { zoomLevel-- }, enabled = zoomLevel > 0) {
                        Text(stringResource(R.string.pdf_viewer_zoom_out))
                    }
                    Spacer(Modifier.weight(1f))
                    Text(stringResource(R.string.pdf_viewer_zoom_level, 100 + zoomLevel * 50))
                    Spacer(Modifier.weight(1f))
                    TextButton(onClick = { zoomLevel++ }, enabled = zoomLevel < 4) {
                        Text(stringResource(R.string.pdf_viewer_zoom_in))
                    }
                }
                if (showSearch) {
                    PdfSearchCard(
                        searchable = searchable, indexing = indexing, message = indexMessage,
                        preview = if (searchable) PdfTextIndex.preview(item?.ocrText.orEmpty())
                            else "Recognise the text on this device so the document can be found by its contents.",
                        pages = indexedPages, onIndex = ::indexText
                    )
                }
                val current = bitmap
                BoxWithConstraints(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) {
                    when {
                        current != null -> {
                            val ratio = current.width.toFloat() / current.height
                            val width = PdfViewerBounds.displayWidth(
                                maxWidth.value, ratio, 1f + zoomLevel * .5f
                            ).dp
                            Box(
                                Modifier.fillMaxSize().horizontalScroll(rememberScrollState())
                                    .verticalScroll(rememberScrollState()),
                                contentAlignment = Alignment.TopCenter
                            ) {
                                Image(current.asImageBitmap(),
                                    stringResource(R.string.pdf_viewer_page_of, pageIndex + 1, totalPages),
                                    modifier = Modifier.width(width).height(width / ratio),
                                    contentScale = ContentScale.Fit)
                            }
                        }
                        pageFailed -> Text(stringResource(R.string.pdf_viewer_page_failed),
                            modifier = Modifier.align(Alignment.Center))
                        else -> CircularProgressIndicator(Modifier.align(Alignment.Center))
                    }
                }
            }
        }
    }

    if (showJump && totalPages > 0) {
        val target = jumpInput.toIntOrNull()?.takeIf { it in 1..totalPages }
        AlertDialog(
            onDismissRequest = { showJump = false },
            title = { Text(stringResource(R.string.pdf_viewer_jump)) },
            text = {
                OutlinedTextField(jumpInput, { jumpInput = it.filter(Char::isDigit).take(10) },
                    singleLine = true, label = { Text(stringResource(R.string.pdf_viewer_page_number)) },
                    keyboardOptions = KeyboardOptions(keyboardType = KeyboardType.Number))
            },
            confirmButton = {
                TextButton(enabled = target != null, onClick = {
                    if (target != null) pageIndex = target - 1
                    showJump = false
                }) { Text(stringResource(R.string.pdf_viewer_open_page)) }
            },
            dismissButton = {
                TextButton(onClick = { showJump = false }) { Text(stringResource(android.R.string.cancel)) }
            }
        )
    }

    val toolItem = item
    val toolSource = pdfSource
    if (showTools && toolItem != null && toolSource != null) {
        PdfToolsSheet(
            item = toolItem,
            pdf = toolSource,
            totalPages = totalPages.coerceAtLeast(1),
            onDismiss = { showTools = false },
            onCreated = { showTools = false }
        )
    }
}

private fun <T> PdfSource.withViewerRenderer(block: (PdfRenderer) -> T): T {
    val descriptor = open() ?: error("Could not open encrypted document")
    val renderer = try { PdfRenderer(descriptor) } catch (failure: Exception) {
        runCatching { descriptor.close() }
        throw failure
    }
    return renderer.use(block)
}

/** Shows whether this PDF's text has been indexed and offers a one-tap local OCR pass. */
@Composable
private fun PdfSearchCard(
    searchable: Boolean,
    indexing: Boolean,
    message: String?,
    preview: String,
    pages: Int,
    onIndex: () -> Unit
) {
    Surface(
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainer
    ) {
        Column(Modifier.padding(14.dp)) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Icon(
                    Icons.Rounded.Search,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant,
                    modifier = Modifier.size(18.dp)
                )
                Spacer(Modifier.width(8.dp))
                Text(
                    if (searchable) "Text searchable" else "Not searchable yet",
                    style = MaterialTheme.typography.titleSmall,
                    color = MaterialTheme.colorScheme.onSurface,
                    modifier = Modifier.weight(1f)
                )
                if (!searchable) {
                    TextButton(onClick = onIndex, enabled = !indexing) {
                        Text(if (indexing) "Reading…" else "Index")
                    }
                }
            }
            Spacer(Modifier.height(4.dp))
            Text(
                preview,
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
            if (message != null) {
                Spacer(Modifier.height(6.dp))
                Text(
                    message,
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            } else if (searchable && pages > 0) {
                Spacer(Modifier.height(6.dp))
                Text(
                    "$pages page(s) indexed on this device",
                    style = MaterialTheme.typography.labelSmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
    }
}
