@file:OptIn(
    androidx.compose.foundation.ExperimentalFoundationApi::class,
    androidx.compose.material3.ExperimentalMaterial3Api::class
)

package app.locker.vault.ui.screens.gallery

import android.content.Intent
import android.graphics.Bitmap
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.clickable
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.gestures.calculatePan
import androidx.compose.foundation.gestures.calculateZoom
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items as lazyRowItems
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyGridState
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items as gridItems
import androidx.compose.foundation.lazy.grid.rememberLazyGridState
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Add
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Check
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Delete
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Favorite
import androidx.compose.material.icons.rounded.FavoriteBorder
import androidx.compose.material.icons.rounded.Folder
import androidx.compose.material.icons.rounded.Image
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.PhotoCamera
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.Visibility
import androidx.compose.material.icons.rounded.VisibilityOff
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.blur
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.selected
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.FileProvider
import app.locker.vault.core.PrivateExports
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.R
import app.locker.vault.BiometricAuthActivity
import app.locker.vault.core.CollectionLocks
import app.locker.vault.core.Formatting
import app.locker.vault.data.VaultCollection
import app.locker.vault.data.VaultItem
import app.locker.vault.core.MediaKind
import app.locker.vault.core.MetadataField
import app.locker.vault.core.ShareMetadata
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.MetadataPromptRequest
import app.locker.vault.ui.components.ShareMetadataSheet
import app.locker.vault.ui.components.ThumbnailCache
import app.locker.vault.ui.components.decodeSampledBitmap
import app.locker.vault.ui.components.findFragmentActivity
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.text.SimpleDateFormat
import java.util.Date
import java.util.Locale
import kotlin.math.roundToInt

private const val ALL_ALBUMS = "all"
private const val FAVORITES = "favorites"

/**
 * The private gallery. Photos and videos live here by default; the ordinary item list only shows
 * them when "Show photos in the item list" is enabled in Settings → General.
 */
@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun GalleryScreen(
    onBack: () -> Unit,
    onImport: () -> Unit,
    onCamera: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenSlideshow: () -> Unit
) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val scope = rememberCoroutineScope()
    val items by app.repository.items.collectAsStateWithLifecycle()
    val collections by app.repository.collections.collectAsStateWithLifecycle()
    val unlocked by app.unlockedCollections.collectAsStateWithLifecycle()
    val settings by app.preferences.settings.collectAsStateWithLifecycle()

    val media = remember(items, collections, unlocked) {
        val candidates = items.filter {
            it.deletedAt == null && it.archivedAt == null && it.parentId.isEmpty() && it.isMedia
        }
        CollectionLocks.visibleItems(candidates, collections, unlocked)
            .sortedByDescending { it.capturedAt }
    }

    var album by rememberSaveable { mutableStateOf(ALL_ALBUMS) }
    var revealAll by rememberSaveable { mutableStateOf(false) }
    var selectionMode by remember { mutableStateOf(false) }
    var selected by remember { mutableStateOf<Set<String>>(emptySet()) }
    var viewerId by remember { mutableStateOf<String?>(null) }
    var albumDialogFor by remember { mutableStateOf<List<VaultItem>?>(null) }
    var confirmDelete by remember { mutableStateOf(false) }
    var pendingOpenId by remember { mutableStateOf<String?>(null) }
    var unlockedProtected by remember { mutableStateOf<Set<String>>(emptySet()) }

    val biometricLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.StartActivityForResult()
    ) { result ->
        val id = pendingOpenId
        pendingOpenId = null
        if (result.resultCode == android.app.Activity.RESULT_OK && id != null) {
            val item = media.firstOrNull { it.id == id }
            if (item != null) {
                unlockedProtected = unlockedProtected + id
                if (item.isVideo) onOpenVideo(id) else viewerId = id
            }
        }
    }

    fun openItem(item: VaultItem) {
        if (item.requireBiometric) {
            pendingOpenId = item.id
            biometricLauncher.launch(
                Intent(context, BiometricAuthActivity::class.java)
                    .putExtra(
                        BiometricAuthActivity.EXTRA_MODE,
                        BiometricAuthActivity.MODE_CONFIRM
                    )
            )
        } else if (item.isVideo) {
            onOpenVideo(item.id)
        } else {
            viewerId = item.id
        }
    }

    val blurEnabled = settings.blurPhotoPreviews && !revealAll
    val albumItems = remember(media, collections) {
        collections.mapNotNull { collection ->
            val inside = media.filter { collection.id in it.collectionIds }
            if (inside.isEmpty()) null else collection to inside
        }
    }
    val filtered = remember(media, album) {
        when (album) {
            ALL_ALBUMS -> media
            FAVORITES -> media.filter { it.favorite }
            else -> media.filter { album in it.collectionIds }
        }
    }
    val selectedItems = remember(selected, media) { media.filter { it.id in selected } }

    fun exitSelection() {
        selectionMode = false
        selected = emptySet()
    }

    BackHandler(enabled = viewerId != null) { viewerId = null }
    BackHandler(enabled = viewerId == null && selectionMode) { exitSelection() }

    Column(Modifier.fillMaxSize()) {
        if (selectionMode) {
            SelectionBar(
                count = selected.size,
                onClose = { exitSelection() },
                onSelectAll = {
                    selected = if (selected.size == filtered.size) {
                        emptySet()
                    } else {
                        filtered.map { it.id }.toSet()
                    }
                },
                onAlbum = { albumDialogFor = selectedItems },
                onDelete = { confirmDelete = true }
            )
        } else {
            GalleryBar(
                total = media.size,
                blurEnabled = settings.blurPhotoPreviews,
                revealAll = revealAll,
                onBack = onBack,
                onToggleReveal = { revealAll = !revealAll },
                onCamera = onCamera,
                onImport = onImport,
                onSlideshow = onOpenSlideshow
            )
        }

        if (media.isEmpty()) {
            EmptyGallery(onCamera = onCamera, onImport = onImport)
            return@Column
        }

        val months = remember(filtered) { groupByMonth(filtered) }
        val showsAlbumStrip = album == ALL_ALBUMS && albumItems.isNotEmpty()
        val showsAlbumHeader = album != ALL_ALBUMS
        val leadingHeaders = (if (showsAlbumStrip) 1 else 0) + (if (showsAlbumHeader) 1 else 0)
        val totalItems = leadingHeaders + months.sumOf { 1 + it.second.size }
        val sections = remember(months, leadingHeaders) {
            buildList {
                var index = leadingHeaders
                months.forEach { (label, list) ->
                    add(TimelineSection(index, label))
                    index += 1 + list.size
                }
            }
        }
        val gridState = rememberLazyGridState()
        val canScroll by remember {
            derivedStateOf { gridState.canScrollForward || gridState.canScrollBackward }
        }

        Box(Modifier.fillMaxSize()) {
            LazyVerticalGrid(
                state = gridState,
                columns = GridCells.Fixed(3),
                modifier = Modifier.fillMaxSize().navigationBarsPadding(),
                contentPadding = PaddingValues(start = 3.dp, end = 3.dp, top = 2.dp, bottom = 32.dp),
                horizontalArrangement = Arrangement.spacedBy(3.dp),
                verticalArrangement = Arrangement.spacedBy(3.dp)
            ) {
                if (showsAlbumStrip) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "albums") {
                        AlbumsStrip(
                            albums = albumItems,
                            favouriteCount = media.count { it.favorite },
                            onOpenFavorites = { album = FAVORITES },
                            onOpenAlbum = { album = it }
                        )
                    }
                }
                if (showsAlbumHeader) {
                    item(span = { GridItemSpan(maxLineSpan) }, key = "album-header") {
                        AlbumHeader(
                            title = when (album) {
                                FAVORITES -> "Favourites"
                                else -> collections.firstOrNull { it.id == album }?.name ?: "Album"
                            },
                            count = filtered.size,
                            onClear = { album = ALL_ALBUMS }
                        )
                    }
                }
                months.forEach { (label, list) ->
                    item(span = { GridItemSpan(maxLineSpan) }, key = "month-$label") {
                        MonthHeader(label = label, count = list.size)
                    }
                    gridItems(list, key = { it.id }) { item ->
                        GalleryTile(
                            item = item,
                            blurred = blurEnabled,
                            locked = item.requireBiometric && item.id !in unlockedProtected,
                            selectionMode = selectionMode,
                            selected = item.id in selected,
                            onClick = {
                                if (selectionMode) {
                                    val next = if (item.id in selected) {
                                        selected - item.id
                                    } else {
                                        selected + item.id
                                    }
                                    selected = next
                                    if (next.isEmpty()) selectionMode = false
                                } else {
                                    openItem(item)
                                }
                            },
                            onLongClick = {
                                selectionMode = true
                                selected = selected + item.id
                            }
                        )
                    }
                }
            }

            // Fast-scroll rail: drag the thumb to jump through months without flicking.
            if (canScroll) {
                TimelineScrollbar(
                    sections = sections,
                    totalItems = totalItems,
                    gridState = gridState,
                    modifier = Modifier
                        .align(Alignment.CenterEnd)
                        .fillMaxHeight()
                        .padding(top = 150.dp, bottom = 30.dp)
                )
            }
        }
    }

    viewerId?.let { id ->
        val ordered = filtered.filter { !it.requireBiometric || it.id in unlockedProtected }
        val index = ordered.indexOfFirst { it.id == id }
        if (index >= 0) {
            GalleryViewer(
                items = ordered,
                startIndex = index,
                collections = collections,
                onClose = { viewerId = null },
                onOpenVideo = { videoId -> viewerId = null; onOpenVideo(videoId) },
                onOpenAlbums = { item -> albumDialogFor = listOf(item) },
                onDeleted = { viewerId = null }
            )
        }
    }

    albumDialogFor?.let { targets ->
        AlbumPickerDialog(
            collections = collections,
            initial = targets.flatMap { it.collectionIds }.toSet(),
            onDismiss = { albumDialogFor = null },
            onSave = { ids ->
                scope.launch {
                    targets.forEach { item -> app.repository.setCollections(item.id, ids.toList()) }
                    albumDialogFor = null
                    exitSelection()
                }
            }
        )
    }

    if (confirmDelete) {
        AlertDialog(
            onDismissRequest = { confirmDelete = false },
            title = { Text("Move ${selected.size} to trash?") },
            text = { Text("They stay in Trash for 30 days before being deleted for good.") },
            confirmButton = {
                TextButton(
                    onClick = {
                        val targets = selectedItems
                        confirmDelete = false
                        scope.launch {
                            targets.forEach { app.repository.softDelete(it) }
                            exitSelection()
                        }
                    }
                ) { Text("Move to trash", color = MaterialTheme.colorScheme.error) }
            },
            dismissButton = {
                TextButton(onClick = { confirmDelete = false }) { Text("Cancel") }
            }
        )
    }
}

@Composable
private fun GalleryBar(
    total: Int,
    blurEnabled: Boolean,
    revealAll: Boolean,
    onBack: () -> Unit,
    onToggleReveal: () -> Unit,
    onCamera: () -> Unit,
    onImport: () -> Unit,
    onSlideshow: () -> Unit
) {
    var menu by remember { mutableStateOf(false) }
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(start = 4.dp, end = 4.dp, top = 2.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onBack) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = "Back")
        }
        Column(Modifier.weight(1f).padding(start = 4.dp)) {
            Text(
                "Photos",
                style = MaterialTheme.typography.headlineSmall.copy(
                    fontWeight = FontWeight.ExtraBold,
                    letterSpacing = (-0.5).sp
                ),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                if (total == 1) "1 item" else "$total items",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        if (blurEnabled) {
            IconButton(onClick = onToggleReveal) {
                Icon(
                    if (revealAll) Icons.Rounded.VisibilityOff else Icons.Rounded.Visibility,
                    contentDescription = if (revealAll) "Blur previews" else "Reveal previews",
                    tint = MaterialTheme.colorScheme.onSurfaceVariant
                )
            }
        }
        IconButton(onClick = onCamera) {
            Icon(
                Icons.Rounded.PhotoCamera,
                contentDescription = "Take a private photo",
                tint = MaterialTheme.colorScheme.primary
            )
        }
        IconButton(onClick = onImport) {
            Icon(
                Icons.Rounded.Add,
                contentDescription = "Add photos",
                tint = MaterialTheme.colorScheme.onSurface
            )
        }
        Box {
            IconButton(onClick = { menu = true }) {
                Icon(Icons.Rounded.MoreVert, contentDescription = "More")
            }
            DropdownMenu(expanded = menu, onDismissRequest = { menu = false }) {
                DropdownMenuItem(
                    text = { Text("Slideshow") },
                    leadingIcon = { Icon(Icons.Rounded.PlayArrow, contentDescription = null) },
                    onClick = { menu = false; onSlideshow() }
                )
            }
        }
    }
}

@Composable
private fun SelectionBar(
    count: Int,
    onClose: () -> Unit,
    onSelectAll: () -> Unit,
    onAlbum: () -> Unit,
    onDelete: () -> Unit
) {
    Row(
        Modifier
            .fillMaxWidth()
            .statusBarsPadding()
            .padding(horizontal = 4.dp, vertical = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        IconButton(onClick = onClose) {
            Icon(Icons.Rounded.Close, contentDescription = "Cancel selection")
        }
        Text(
            if (count == 1) "1 selected" else "$count selected",
            style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
            modifier = Modifier.weight(1f)
        )
        IconButton(onClick = onSelectAll) {
            Icon(Icons.Rounded.Check, contentDescription = "Select all")
        }
        IconButton(onClick = onAlbum, enabled = count > 0) {
            Icon(Icons.Rounded.Folder, contentDescription = "Add to album")
        }
        IconButton(onClick = onDelete, enabled = count > 0) {
            Icon(
                Icons.Rounded.Delete,
                contentDescription = "Move to trash",
                tint = MaterialTheme.colorScheme.error
            )
        }
    }
}

@Composable
private fun AlbumsStrip(
    albums: List<Pair<VaultCollection, List<VaultItem>>>,
    favouriteCount: Int,
    onOpenFavorites: () -> Unit,
    onOpenAlbum: (String) -> Unit
) {
    Column(Modifier.padding(top = 4.dp, bottom = 2.dp)) {
        Text(
            "Albums",
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            modifier = Modifier.padding(horizontal = 13.dp, vertical = 6.dp)
        )
        LazyRow(
            contentPadding = PaddingValues(horizontal = 12.dp),
            horizontalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            item(key = "fav") {
                AlbumCard(
                    title = "Favourites",
                    count = favouriteCount,
                    cover = null,
                    favorite = true,
                    onClick = onOpenFavorites
                )
            }
            lazyRowItems(albums, key = { it.first.id }) { (collection, inside) ->
                AlbumCard(
                    title = collection.name,
                    count = inside.size,
                    cover = inside.firstOrNull(),
                    favorite = false,
                    onClick = { onOpenAlbum(collection.id) }
                )
            }
        }
    }
}

/**
 * A quiet album card: one cover, the name and the count. No gradient or text over the photo,
 * which kept the old strip looking busy.
 */
@Composable
private fun AlbumCard(
    title: String,
    count: Int,
    cover: VaultItem?,
    favorite: Boolean,
    onClick: () -> Unit
) {
    Column(
        Modifier
            .width(116.dp)
            .clip(RoundedCornerShape(14.dp))
            .combinedClickable(onClick = onClick, onLongClick = {})
    ) {
        Box(
            Modifier
                .fillMaxWidth()
                .height(86.dp)
                .clip(RoundedCornerShape(14.dp))
                .background(MaterialTheme.colorScheme.surfaceContainerHigh),
            contentAlignment = Alignment.Center
        ) {
            if (favorite) {
                Icon(
                    Icons.Rounded.Favorite,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(30.dp)
                )
            } else {
                val bitmap = cover?.let { rememberThumbnail(it) }
                if (bitmap != null) {
                    Image(
                        bitmap = bitmap.asImageBitmap(),
                        contentDescription = null,
                        contentScale = ContentScale.Crop,
                        modifier = Modifier.fillMaxSize()
                    )
                } else {
                    Icon(
                        Icons.Rounded.Folder,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.55f),
                        modifier = Modifier.size(26.dp)
                    )
                }
            }
        }
        Spacer(Modifier.height(7.dp))
        Text(
            title,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
        Text(
            if (count == 1) "1 item" else "$count items",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

@Composable
private fun MonthHeader(label: String, count: Int) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 13.dp, end = 13.dp, top = 14.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            label,
            style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.width(8.dp))
        Text(
            "$count",
            style = MaterialTheme.typography.labelSmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
    }
}

private data class TimelineSection(val index: Int, val label: String)

/**
 * A slim draggable rail on the right edge. Dragging moves the thumb through the grid and shows
 * the month it lands on, so a long library does not need repeated flicks.
 */
@Composable
private fun TimelineScrollbar(
    sections: List<TimelineSection>,
    totalItems: Int,
    gridState: LazyGridState,
    modifier: Modifier = Modifier
) {
    val haptics = LocalHapticFeedback.current
    val accent = MaterialTheme.colorScheme.primary
    var heightPx by remember { mutableStateOf(1f) }
    var scrubbing by remember { mutableStateOf(false) }
    var label by remember { mutableStateOf<String?>(null) }
    val firstIndex by remember { derivedStateOf { gridState.firstVisibleItemIndex } }
    val thumbIndex = firstIndex

    fun targetFor(y: Float): Int =
        ((y / heightPx).coerceIn(0f, 1f) * (totalItems - 1)).roundToInt()

    fun scrub(y: Float) {
        val index = targetFor(y)
        val nearest = sections.lastOrNull { it.index <= index } ?: sections.firstOrNull()
        if (nearest != null && nearest.label != label) {
            label = nearest.label
            haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        }
        gridState.requestScrollToItem(index)
    }

    Box(
        modifier
            .width(32.dp)
            .onSizeChanged { heightPx = it.height.toFloat().coerceAtLeast(1f) }
            .pointerInput(totalItems) {
                detectDragGestures(
                    onDragStart = { offset -> scrubbing = true; scrub(offset.y) },
                    onDragEnd = { scrubbing = false; label = null },
                    onDragCancel = { scrubbing = false; label = null }
                ) { change, _ ->
                    scrub(change.position.y)
                    change.consume()
                }
            }
    ) {
        Canvas(
            Modifier
                .align(Alignment.CenterEnd)
                .width(14.dp)
                .fillMaxHeight()
        ) {
            val x = size.width / 2f
            drawLine(
                color = Color.White.copy(alpha = 0.16f),
                start = Offset(x, 0f),
                end = Offset(x, size.height),
                strokeWidth = 1.5.dp.toPx(),
                cap = StrokeCap.Round
            )
            sections.forEach { section ->
                val fraction = if (totalItems <= 1) {
                    0f
                } else {
                    section.index.toFloat() / (totalItems - 1)
                }
                drawCircle(
                    color = Color.White.copy(alpha = 0.30f),
                    radius = 1.4.dp.toPx(),
                    center = Offset(x, size.height * fraction.coerceIn(0f, 1f))
                )
            }
            val thumbHeight = 40.dp.toPx()
            val fraction = if (totalItems <= 1) 0f else {
                thumbIndex.toFloat() / (totalItems - 1)
            }
            val thumbY = (size.height * fraction - thumbHeight / 2f)
                .coerceIn(0f, (size.height - thumbHeight).coerceAtLeast(0f))
            drawRoundRect(
                color = accent,
                topLeft = Offset(x - 2.5.dp.toPx(), thumbY),
                size = Size(5.dp.toPx(), thumbHeight),
                cornerRadius = CornerRadius(2.5.dp.toPx())
            )
        }
        if (scrubbing && label != null) {
            Surface(
                shape = RoundedCornerShape(12.dp),
                color = MaterialTheme.colorScheme.inverseSurface,
                contentColor = MaterialTheme.colorScheme.inverseOnSurface,
                modifier = Modifier
                    .align(Alignment.CenterEnd)
                    .offset(x = (-34).dp)
            ) {
                Text(
                    label ?: "",
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                )
            }
        }
    }
}

@Composable
private fun AlbumHeader(title: String, count: Int, onClear: () -> Unit) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(start = 13.dp, end = 6.dp, top = 10.dp, bottom = 2.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text(
                title,
                style = MaterialTheme.typography.titleMedium.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                if (count == 1) "1 item" else "$count items",
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
        TextButton(onClick = onClear) {
            Text("All photos", color = MaterialTheme.colorScheme.primary)
        }
    }
}

@Composable
private fun GalleryTile(
    item: VaultItem,
    blurred: Boolean,
    locked: Boolean,
    selectionMode: Boolean,
    selected: Boolean,
    onClick: () -> Unit,
    onLongClick: () -> Unit
) {
    val bitmap = rememberThumbnail(item)
    val isSelected = selected
    val clickLabel = stringResource(when {
        selectionMode && selected -> R.string.gallery_deselect_item
        selectionMode -> R.string.gallery_select_item
        locked -> R.string.gallery_unlock_item
        item.isVideo -> R.string.gallery_open_video
        else -> R.string.gallery_open_photo
    })
    val selectionLabel = stringResource(R.string.gallery_select_item)
    Box(
        Modifier
            .aspectRatio(1f)
            .clip(RoundedCornerShape(9.dp))
            .combinedClickable(
                onClickLabel = clickLabel, onLongClickLabel = selectionLabel,
                role = Role.Button, onClick = onClick, onLongClick = onLongClick
            )
            .semantics {
                if (!locked) {
                    contentDescription = if (blurred) "Blurred preview of ${item.title}" else item.title
                }
                if (selectionMode) this.selected = isSelected
            }
            .background(MaterialTheme.colorScheme.surfaceContainerHigh)
    ) {
        val canBlur = android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.S
        if (bitmap != null && (!blurred || canBlur)) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = null,
                contentScale = ContentScale.Crop,
                modifier = Modifier
                    .fillMaxSize()
                    .then(if (blurred) Modifier.blur(24.dp) else Modifier)
            )
        } else {
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                Icon(
                    when {
                        blurred -> Icons.Rounded.VisibilityOff
                        item.isVideo -> Icons.Rounded.PlayArrow
                        else -> Icons.Rounded.Image
                    },
                    contentDescription = if (blurred) "Preview hidden" else null,
                    tint = MaterialTheme.colorScheme.onSurfaceVariant.copy(alpha = 0.6f)
                )
            }
        }
        if (blurred) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.18f)))
        }
        if (locked) {
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.30f)))
            Box(
                Modifier
                    .align(Alignment.Center)
                    .size(30.dp)
                    .clip(CircleShape)
                    .background(Color.Black.copy(alpha = 0.45f)),
                contentAlignment = Alignment.Center
            ) {
                Icon(
                    Icons.Rounded.Lock,
                    contentDescription = "Needs biometric confirmation",
                    tint = Color.White,
                    modifier = Modifier.size(16.dp)
                )
            }
        }
        if (item.isVideo) {
            Surface(
                shape = RoundedCornerShape(50),
                color = Color.Black.copy(alpha = 0.52f),
                modifier = Modifier
                    .align(Alignment.BottomStart)
                    .padding(5.dp)
            ) {
                Row(
                    Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.PlayArrow,
                        contentDescription = null,
                        tint = Color.White,
                        modifier = Modifier.size(12.dp)
                    )
                    if (item.durationMs > 0) {
                        Spacer(Modifier.width(2.dp))
                        Text(
                            durationLabel(item.durationMs),
                            color = Color.White,
                            style = MaterialTheme.typography.labelSmall
                        )
                    }
                }
            }
        }
        if (selectionMode) {
            Box(
                Modifier
                    .align(Alignment.TopEnd)
                    .padding(6.dp)
                    .size(22.dp)
                    .clip(CircleShape)
                    .background(
                        if (selected) MaterialTheme.colorScheme.primary else Color.Black.copy(alpha = 0.35f)
                    ),
                contentAlignment = Alignment.Center
            ) {
                if (selected) {
                    Icon(
                        Icons.Rounded.Check,
                        contentDescription = null,
                        tint = MaterialTheme.colorScheme.onPrimary,
                        modifier = Modifier.size(15.dp)
                    )
                }
            }
        }
    }
}

@Composable
private fun EmptyGallery(onCamera: () -> Unit, onImport: () -> Unit) {
    Column(
        Modifier
            .fillMaxSize()
            .padding(horizontal = 34.dp, vertical = 60.dp),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center
    ) {
        Surface(
            shape = CircleShape,
            color = MaterialTheme.colorScheme.primary.copy(alpha = 0.12f),
            modifier = Modifier.size(88.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.Image,
                    contentDescription = null,
                    tint = MaterialTheme.colorScheme.primary,
                    modifier = Modifier.size(38.dp)
                )
            }
        }
        Spacer(Modifier.height(18.dp))
        Text(
            "Your private gallery",
            style = MaterialTheme.typography.titleLarge,
            color = MaterialTheme.colorScheme.onSurface
        )
        Spacer(Modifier.height(6.dp))
        Text(
            "Photos and videos are encrypted on this device. Nothing is uploaded.",
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant
        )
        Spacer(Modifier.height(20.dp))
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            Surface(
                onClick = onCamera,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.surfaceContainerHigh
            ) {
                Text(
                    "Take a photo",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp)
                )
            }
            Surface(
                onClick = onImport,
                shape = CircleShape,
                color = MaterialTheme.colorScheme.primary,
                contentColor = MaterialTheme.colorScheme.onPrimary
            ) {
                Text(
                    "Add from gallery",
                    style = MaterialTheme.typography.labelLarge,
                    modifier = Modifier.padding(horizontal = 18.dp, vertical = 11.dp)
                )
            }
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun GalleryViewer(
    items: List<VaultItem>,
    startIndex: Int,
    collections: List<VaultCollection>,
    onClose: () -> Unit,
    onOpenVideo: (String) -> Unit,
    onOpenAlbums: (VaultItem) -> Unit,
    onDeleted: () -> Unit
) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val view = LocalView.current
    val scope = rememberCoroutineScope()
    val pagerState = rememberPagerState(initialPage = startIndex, pageCount = { items.size })
    var zoomed by remember { mutableStateOf(false) }
    var detailsFor by remember { mutableStateOf<VaultItem?>(null) }
    var menuFor by remember { mutableStateOf<VaultItem?>(null) }
    var showMenu by remember { mutableStateOf(false) }
    var sharing by remember { mutableStateOf(false) }
    var metadataPrompt by remember { mutableStateOf<MetadataPromptRequest?>(null) }
    var pendingExportItem by remember { mutableStateOf<VaultItem?>(null) }
    var pendingExportRemove by remember { mutableStateOf<Set<MetadataField>>(emptySet()) }

    val current = items.getOrNull(pagerState.currentPage)
    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(
            current?.mimeType?.ifBlank { "image/jpeg" } ?: "image/jpeg"
        )
    ) { uri ->
        app.session.endExternalActivity()
        val item = pendingExportItem ?: current ?: return@rememberLauncherForActivityResult
        val remove = pendingExportRemove
        pendingExportItem = null
        pendingExportRemove = emptySet()
        if (uri == null) return@rememberLauncherForActivityResult
        scope.launch {
            PrivateExports.writeNewDocument(context.contentResolver, uri) { output ->
                app.repository.exportShareCopy(item, remove, output)
            }
        }
    }

    fun performShare(item: VaultItem, remove: Set<MetadataField>) {
        if (sharing) return
        sharing = true
        app.session.beginExternalActivity()
        scope.launch {
            val file = runCatching { app.repository.prepareShareCopy(item, remove) }.getOrNull()
            sharing = false
            if (file == null) {
                app.session.endExternalActivity()
                return@launch
            }
            val uri = FileProvider.getUriForFile(
                context,
                "${context.packageName}.files",
                file
            )
            val intent = Intent(Intent.ACTION_SEND).apply {
                type = item.mimeType.ifBlank { "*/*" }
                putExtra(Intent.EXTRA_STREAM, uri)
                addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
            }
            runCatching {
                context.startActivity(Intent.createChooser(intent, "Share decrypted copy"))
            }
            delay(60_000)
            app.session.endExternalActivity()
        }
    }

    fun startShare(item: VaultItem) {
        val kind = ShareMetadata.kindFor(item.mimeType, item.isImage, item.isVideo)
        val prefs = app.preferences
        val settings = prefs.settings.value
        when {
            kind != MediaKind.OTHER && ShareMetadata.asks(settings, kind) -> {
                metadataPrompt = MetadataPromptRequest(
                    kind = kind,
                    initial = ShareMetadata.defaults(settings, kind),
                    title = "Remove metadata before sharing?",
                    confirmLabel = "Share",
                    allowRemember = true
                ) { fields, remember ->
                    if (remember) ShareMetadata.remember(prefs, kind, fields)
                    performShare(item, fields)
                }
            }
            kind != MediaKind.OTHER -> performShare(item, ShareMetadata.defaults(settings, kind))
            else -> performShare(item, emptySet())
        }
    }

    fun startStripStored(item: VaultItem) {
        val kind = ShareMetadata.kindFor(item.mimeType, item.isImage, item.isVideo)
        if (kind == MediaKind.OTHER) return
        metadataPrompt = MetadataPromptRequest(
            kind = kind,
            initial = ShareMetadata.allFields(kind),
            title = if (kind == MediaKind.PHOTO) {
                "Remove metadata from this photo?"
            } else {
                "Remove metadata from this video?"
            },
            confirmLabel = "Remove",
            allowRemember = false
        ) { fields, _ ->
            if (fields.isEmpty()) {
                android.widget.Toast.makeText(
                    context,
                    "Choose at least one detail to remove",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
            } else {
                scope.launch {
                    val result = runCatching { app.repository.stripItemMetadata(item, fields) }
                    result.onSuccess {
                        android.widget.Toast.makeText(
                            context,
                            "Metadata removed",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }.onFailure {
                        android.widget.Toast.makeText(
                            context,
                            it.message ?: "Could not remove metadata",
                            android.widget.Toast.LENGTH_SHORT
                        ).show()
                    }
                }
            }
        }
    }

    fun startExport(item: VaultItem) {
        val kind = ShareMetadata.kindFor(item.mimeType, item.isImage, item.isVideo)
        val prefs = app.preferences
        val settings = prefs.settings.value
        fun launch(fields: Set<MetadataField>) {
            pendingExportItem = item
            pendingExportRemove = fields
            app.session.beginExternalActivity()
            exportLauncher.launch(
                item.fileName.ifBlank {
                    if (item.isVideo) "Locker video.mp4" else "Locker photo.jpg"
                }
            )
        }
        when {
            kind != MediaKind.OTHER && ShareMetadata.asks(settings, kind) -> {
                metadataPrompt = MetadataPromptRequest(
                    kind = kind,
                    initial = ShareMetadata.defaults(settings, kind),
                    title = "Remove metadata before exporting?",
                    confirmLabel = "Export",
                    allowRemember = true
                ) { fields, remember ->
                    if (remember) ShareMetadata.remember(prefs, kind, fields)
                    launch(fields)
                }
            }
            kind != MediaKind.OTHER -> launch(ShareMetadata.defaults(settings, kind))
            else -> launch(emptySet())
        }
    }

    DisposableEffect(Unit) {
        val window = context.findFragmentActivity()?.window
        val controller = window?.let { WindowCompat.getInsetsController(it, view) }
        controller?.hide(WindowInsetsCompat.Type.systemBars())
        controller?.systemBarsBehavior =
            WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        onDispose { controller?.show(WindowInsetsCompat.Type.systemBars()) }
    }

    LaunchedEffect(pagerState.currentPage) { zoomed = false }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            userScrollEnabled = !zoomed,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = items[page]
            if (item.isVideo) {
                VideoPreviewPage(item = item, onPlay = { onOpenVideo(item.id) })
            } else {
                PhotoPage(
                    item = item,
                    onZoomChanged = { zoomed = it },
                    onSwipeUp = { detailsFor = item }
                )
            }
        }

        // Top chrome
        Row(
            Modifier
                .fillMaxWidth()
                .statusBarsPadding()
                .padding(horizontal = 6.dp, vertical = 4.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.38f)) {
                IconButton(onClick = onClose) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }
            Spacer(Modifier.width(10.dp))
            Column(Modifier.weight(1f)) {
                Text(
                    current?.title ?: "Photo",
                    color = Color.White,
                    style = MaterialTheme.typography.titleSmall.copy(fontWeight = FontWeight.SemiBold),
                    maxLines = 1,
                    overflow = TextOverflow.Ellipsis
                )
                current?.let {
                    Text(
                        Formatting.fullDate(it.capturedAt),
                        color = Color.White.copy(alpha = 0.6f),
                        style = MaterialTheme.typography.labelSmall
                    )
                }
            }
            current?.let { item ->
                Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.38f)) {
                    IconButton(
                        onClick = {
                            scope.launch { app.repository.toggleFavorite(item) }
                        }
                    ) {
                        Icon(
                            if (item.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                            contentDescription = "Favourite",
                            tint = if (item.favorite) Color(0xFFFF8AA0) else Color.White
                        )
                    }
                }
                Spacer(Modifier.width(6.dp))
                Box {
                    Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.38f)) {
                        IconButton(onClick = { menuFor = item; showMenu = true }) {
                            Icon(Icons.Rounded.MoreVert, contentDescription = "More", tint = Color.White)
                        }
                    }
                    DropdownMenu(
                        expanded = showMenu,
                        onDismissRequest = { showMenu = false }
                    ) {
                        DropdownMenuItem(
                            text = { Text("Details") },
                            onClick = { showMenu = false; detailsFor = menuFor }
                        )
                        DropdownMenuItem(
                            text = { Text("Share") },
                            onClick = { showMenu = false; menuFor?.let { startShare(it) } }
                        )
                        DropdownMenuItem(
                            text = { Text("Export a decrypted copy") },
                            onClick = {
                                val target = menuFor
                                showMenu = false
                                if (target != null) startExport(target)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Add to album") },
                            onClick = {
                                val target = menuFor
                                showMenu = false
                                if (target != null) onOpenAlbums(target)
                            }
                        )
                        DropdownMenuItem(
                            text = { Text("Move to trash", color = MaterialTheme.colorScheme.error) },
                            onClick = {
                                val target = menuFor
                                showMenu = false
                                if (target != null) {
                                    scope.launch {
                                        app.repository.softDelete(target)
                                        onDeleted()
                                    }
                                }
                            }
                        )
                    }
                }
            }
        }

        Text(
            "${pagerState.currentPage + 1} / ${items.size}",
            color = Color.White.copy(alpha = 0.55f),
            style = MaterialTheme.typography.labelSmall,
            modifier = Modifier
                .align(Alignment.BottomCenter)
                .navigationBarsPadding()
                .padding(bottom = 18.dp)
        )
    }

    detailsFor?.let { item ->
        DetailsSheet(
            item = item,
            collections = collections,
            onDismiss = { detailsFor = null },
            onFavourite = { scope.launch { app.repository.toggleFavorite(item) } },
            onShare = { detailsFor = null; startShare(item) },
            onExport = {
                detailsFor = null
                startExport(item)
            },
            onRemoveMetadata = {
                detailsFor = null
                startStripStored(item)
            }
        )
    }

    metadataPrompt?.let { prompt ->
        ShareMetadataSheet(request = prompt, onDismiss = { metadataPrompt = null })
    }
}

@Composable
private fun PhotoPage(
    item: VaultItem,
    onZoomChanged: (Boolean) -> Unit,
    onSwipeUp: () -> Unit
) {
    val app = LocalAppContainer.current
    var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
    var failed by remember(item.id) { mutableStateOf(false) }
    var scale by remember(item.id) { mutableFloatStateOf(1f) }
    var offset by remember(item.id) { mutableStateOf(Offset.Zero) }

    LaunchedEffect(item.id) {
        failed = false
        val bytes = runCatching { app.repository.readImage(item) }.getOrNull()
        bitmap = bytes?.let {
            withContext(Dispatchers.Default) { decodeSampledBitmap(it, 2400, 2400) }
        }
        failed = bitmap == null
    }

    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        val image = bitmap
        if (image != null) {
            Image(
                bitmap = image.asImageBitmap(),
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier
                    .fillMaxSize()
                    .pointerInput(item.id) {
                        detectTapGestures(
                            onDoubleTap = {
                                if (scale > 1.05f) {
                                    scale = 1f
                                    offset = Offset.Zero
                                    onZoomChanged(false)
                                } else {
                                    scale = 2.5f
                                    onZoomChanged(true)
                                }
                            }
                        )
                    }
                    .pointerInput(item.id) {
                        // One gesture loop for pinch, pan and swipe-up. The pager keeps plain
                        // horizontal drags at 1x; only a clear upward drag is taken over.
                        awaitEachGesture {
                            awaitFirstDown(requireUnconsumed = false)
                            var pinch = false
                            var swipeUp = 0f
                            while (true) {
                                val event = awaitPointerEvent()
                                val pressed = event.changes.filter { it.pressed }
                                if (pressed.isEmpty()) break
                                if (pressed.size >= 2) {
                                    pinch = true
                                    val next = (scale * event.calculateZoom()).coerceIn(1f, 6f)
                                    if (next != scale) {
                                        scale = next
                                        if (next <= 1.02f) offset = Offset.Zero
                                        onZoomChanged(next > 1.02f)
                                    }
                                    if (scale > 1.02f) {
                                        offset += event.calculatePan()
                                        offset = clampOffset(offset, scale, size)
                                    }
                                    event.changes.forEach { it.consume() }
                                } else {
                                    val change = pressed.first()
                                    val delta = change.position - change.previousPosition
                                    if (scale > 1.02f && !pinch) {
                                        offset = clampOffset(offset + delta, scale, size)
                                        change.consume()
                                    } else if (!pinch) {
                                        swipeUp += delta.y
                                        if (kotlin.math.abs(delta.x) > kotlin.math.abs(delta.y)) {
                                            swipeUp = 0f
                                        }
                                        if (swipeUp < -80f) {
                                            swipeUp = 0f
                                            change.consume()
                                            onSwipeUp()
                                            break
                                        }
                                    }
                                }
                            }
                        }
                    }
                    .graphicsLayer {
                        scaleX = scale
                        scaleY = scale
                        translationX = offset.x
                        translationY = offset.y
                    }
            )
        } else if (failed) {
            Text("Could not open this photo", color = Color.White.copy(alpha = 0.75f))
        } else {
            androidx.compose.material3.CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.dp
            )
        }
    }
}

private fun clampOffset(offset: Offset, scale: Float, size: androidx.compose.ui.unit.IntSize): Offset {
    val maxX = size.width * (scale - 1f) / 2f
    val maxY = size.height * (scale - 1f) / 2f
    return Offset(
        offset.x.coerceIn(-maxX, maxX),
        offset.y.coerceIn(-maxY, maxY)
    )
}

@Composable
private fun VideoPreviewPage(item: VaultItem, onPlay: () -> Unit) {
    val bitmap = rememberThumbnail(item)
    val playLabel = stringResource(R.string.gallery_play_video)
    Box(
        Modifier
            .fillMaxSize()
            .clickable(role = Role.Button, onClickLabel = playLabel, onClick = onPlay),
        contentAlignment = Alignment.Center
    ) {
        if (bitmap != null) {
            Image(
                bitmap = bitmap.asImageBitmap(),
                contentDescription = item.title,
                contentScale = ContentScale.Fit,
                modifier = Modifier.fillMaxSize()
            )
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.28f)))
        }
        Surface(
            shape = CircleShape,
            color = Color.Black.copy(alpha = 0.45f),
            modifier = Modifier.size(74.dp)
        ) {
            Box(contentAlignment = Alignment.Center) {
                Icon(
                    Icons.Rounded.PlayArrow,
                    contentDescription = playLabel,
                    tint = Color.White,
                    modifier = Modifier.size(38.dp)
                )
            }
        }
        if (item.durationMs > 0) {
            Text(
                durationLabel(item.durationMs),
                color = Color.White,
                style = MaterialTheme.typography.labelMedium,
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .padding(bottom = 96.dp)
            )
        }
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
private fun DetailsSheet(
    item: VaultItem,
    collections: List<VaultCollection>,
    onDismiss: () -> Unit,
    onFavourite: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onRemoveMetadata: () -> Unit
) {
    val app = LocalAppContainer.current
    val details = item.mediaDetails
    val latitude = details["latitude"]
    val longitude = details["longitude"]
    val coordinates = if (latitude != null && longitude != null) {
        "$latitude, $longitude"
    } else {
        null
    }
    val albumNames = collections.filter { it.id in item.collectionIds }
        .joinToString(", ") { it.name }

    ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = MaterialTheme.colorScheme.surfaceContainerLow
    ) {
        Column(
            Modifier
                .fillMaxWidth()
                .heightIn(max = 620.dp)
                .verticalScroll(rememberScrollState())
                .navigationBarsPadding()
                .padding(start = 22.dp, end = 22.dp, bottom = 26.dp)
        ) {
            Text(
                Formatting.dateOnly(item.capturedAt),
                style = MaterialTheme.typography.titleLarge.copy(fontWeight = FontWeight.SemiBold),
                color = MaterialTheme.colorScheme.onSurface
            )
            Text(
                if (item.takenAt > 0L) {
                    "Taken ${Formatting.fullDate(item.takenAt)}"
                } else {
                    "Added ${Formatting.fullDate(item.createdAt)}"
                },
                style = MaterialTheme.typography.bodySmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )

            DetailSection("File") {
                DetailRow("Type", if (item.isVideo) "Video" else "Photo")
                if (item.mimeType.isNotBlank()) DetailRow("Format", item.mimeType)
                if (item.width > 0 && item.height > 0) {
                    DetailRow("Dimensions", "${item.width} × ${item.height}")
                }
                if (item.durationMs > 0) DetailRow("Duration", durationLabel(item.durationMs))
                DetailRow("Size", Formatting.bytes(item.sizeBytes))
                if (item.fileName.isNotBlank()) DetailRow("File", item.fileName)
            }

            val cameraKeys = listOf("camera", "lens", "aperture", "shutter", "iso", "focal", "flash")
            if (cameraKeys.any { details[it] != null }) {
                DetailSection("Camera") {
                    DetailRowIf("Camera", details["camera"])
                    DetailRowIf("Lens", details["lens"])
                    DetailRowIf("Aperture", details["aperture"])
                    DetailRowIf("Shutter", details["shutter"])
                    DetailRowIf("ISO", details["iso"])
                    DetailRowIf("Focal length", details["focal"])
                    DetailRowIf("Flash", details["flash"])
                }
            }

            val videoKeys = listOf("codec", "bitrate", "frameRate", "audio")
            if (videoKeys.any { details[it] != null }) {
                DetailSection("Video") {
                    details["codec"]?.let { DetailRow("Codec", codecLabel(it)) }
                    DetailRowIf("Bitrate", details["bitrate"])
                    DetailRowIf("Frame rate", details["frameRate"])
                    DetailRowIf("Audio", details["audio"])
                }
            }

            if (coordinates != null) {
                DetailSection("Location") {
                    DetailRow("Coordinates", coordinates)
                    DetailRowIf("Altitude", details["altitude"])
                    TextButton(
                        onClick = {
                            app.secureClipboard.copy(
                                "Location",
                                coordinates,
                                app.preferences.settings.value.clipboardClearSeconds
                            )
                        }
                    ) {
                        Text("Copy coordinates", color = MaterialTheme.colorScheme.primary)
                    }
                }
            }

            if (albumNames.isNotBlank()) {
                DetailSection("Albums") {
                    DetailRow("Albums", albumNames)
                }
            }

            if (item.tags.isNotEmpty()) {
                DetailSection("Tags") {
                    DetailRow("Tags", item.tags.joinToString(", ") { "#$it" })
                }
            }

            Spacer(Modifier.height(18.dp))
            Row(
                Modifier.fillMaxWidth(),
                horizontalArrangement = Arrangement.spacedBy(10.dp)
            ) {
                DetailAction(
                    icon = if (item.favorite) Icons.Rounded.Favorite else Icons.Rounded.FavoriteBorder,
                    label = if (item.favorite) "Favourited" else "Favourite",
                    onClick = onFavourite,
                    modifier = Modifier.weight(1f)
                )
                DetailAction(
                    icon = Icons.Rounded.Share,
                    label = "Share",
                    onClick = onShare,
                    modifier = Modifier.weight(1f)
                )
                DetailAction(
                    icon = Icons.Rounded.Download,
                    label = "Export",
                    onClick = onExport,
                    modifier = Modifier.weight(1f)
                )
            }
            Spacer(Modifier.height(8.dp))
            TextButton(
                onClick = onRemoveMetadata,
                modifier = Modifier.fillMaxWidth()
            ) {
                Text("Remove metadata from this item")
            }
        }
    }
}

@Composable
private fun DetailSection(title: String, content: @Composable () -> Unit) {
    Spacer(Modifier.height(16.dp))
    Text(
        title.uppercase(Locale.getDefault()),
        style = MaterialTheme.typography.labelSmall.copy(letterSpacing = 1.1.sp),
        color = MaterialTheme.colorScheme.onSurfaceVariant
    )
    Spacer(Modifier.height(2.dp))
    content()
}

@Composable
private fun DetailRowIf(label: String, value: String?) {
    if (!value.isNullOrBlank()) DetailRow(label, value)
}

private fun codecLabel(raw: String): String = when (raw.lowercase(Locale.US)) {
    "video/avc" -> "H.264 (AVC)"
    "video/hevc" -> "H.265 (HEVC)"
    "video/av01" -> "AV1"
    "video/mp4v-es" -> "MPEG-4"
    "video/x-vnd.on2.vp8" -> "VP8"
    "video/x-vnd.on2.vp9" -> "VP9"
    else -> raw
}

@Composable
private fun DetailRow(label: String, value: String) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 6.dp)
    ) {
        Text(
            label,
            style = MaterialTheme.typography.bodySmall,
            color = MaterialTheme.colorScheme.onSurfaceVariant,
            modifier = Modifier.width(110.dp)
        )
        Text(
            value,
            style = MaterialTheme.typography.bodyMedium,
            color = MaterialTheme.colorScheme.onSurface
        )
    }
}

@Composable
private fun DetailAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(18.dp),
        color = MaterialTheme.colorScheme.surfaceContainerHigh,
        modifier = modifier
    ) {
        Column(
            Modifier.padding(vertical = 14.dp),
            horizontalAlignment = Alignment.CenterHorizontally
        ) {
            Icon(icon, contentDescription = null, tint = MaterialTheme.colorScheme.primary)
            Spacer(Modifier.height(5.dp))
            Text(
                label,
                style = MaterialTheme.typography.labelSmall,
                color = MaterialTheme.colorScheme.onSurfaceVariant
            )
        }
    }
}

@Composable
private fun AlbumPickerDialog(
    collections: List<VaultCollection>,
    initial: Set<String>,
    onDismiss: () -> Unit,
    onSave: (Set<String>) -> Unit
) {
    var chosen by remember { mutableStateOf(initial) }
    AlertDialog(
        onDismissRequest = onDismiss,
        title = { Text("Add to album") },
        text = {
            if (collections.isEmpty()) {
                Text("Create a collection first from the menu, then it appears here.")
            } else {
                Column {
                    collections.forEach { collection ->
                        Row(
                            Modifier
                                .fillMaxWidth()
                                .combinedClickable(
                                    onClick = {
                                        chosen = if (collection.id in chosen) {
                                            chosen - collection.id
                                        } else {
                                            chosen + collection.id
                                        }
                                    },
                                    onLongClick = {}
                                )
                                .padding(vertical = 10.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Box(
                                Modifier
                                    .size(22.dp)
                                    .clip(CircleShape)
                                    .background(
                                        if (collection.id in chosen) {
                                            MaterialTheme.colorScheme.primary
                                        } else {
                                            MaterialTheme.colorScheme.surfaceContainerHighest
                                        }
                                    ),
                                contentAlignment = Alignment.Center
                            ) {
                                if (collection.id in chosen) {
                                    Icon(
                                        Icons.Rounded.Check,
                                        contentDescription = null,
                                        tint = MaterialTheme.colorScheme.onPrimary,
                                        modifier = Modifier.size(15.dp)
                                    )
                                }
                            }
                            Spacer(Modifier.width(12.dp))
                            Text(collection.name, style = MaterialTheme.typography.bodyLarge)
                        }
                    }
                }
            }
        },
        confirmButton = {
            TextButton(onClick = { onSave(chosen) }) { Text("Save") }
        },
        dismissButton = {
            TextButton(onClick = onDismiss) { Text("Cancel") }
        }
    )
}

@Composable
private fun rememberThumbnail(item: VaultItem): Bitmap? {
    val container = LocalAppContainer.current
    var bitmap by remember(item.id) { mutableStateOf(ThumbnailCache.get(item)) }
    LaunchedEffect(item.id, item.hasThumbnail) {
        if (bitmap == null && item.hasThumbnail) {
            val bytes = runCatching { container.repository.readThumbnail(item) }.getOrNull()
            if (bytes != null) {
                val decoded = withContext(Dispatchers.Default) {
                    decodeSampledBitmap(bytes, 512, 512)
                }
                if (decoded != null) {
                    ThumbnailCache.put(item, decoded)
                    bitmap = decoded
                }
            }
        }
    }
    return bitmap
}

private fun groupByMonth(items: List<VaultItem>): List<Pair<String, List<VaultItem>>> {
    val format = SimpleDateFormat("MMMM yyyy", Locale.getDefault())
    return items.groupBy { format.format(Date(it.capturedAt)) }.toList()
}

private fun durationLabel(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0L)
    val minutes = total / 60
    val seconds = total % 60
    return if (minutes >= 60) {
        val hours = minutes / 60
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes % 60, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}
