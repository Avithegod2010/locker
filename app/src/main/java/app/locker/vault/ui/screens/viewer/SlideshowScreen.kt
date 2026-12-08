@file:OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)

package app.locker.vault.ui.screens.viewer

import android.graphics.Bitmap
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.pager.HorizontalPager
import androidx.compose.foundation.pager.rememberPagerState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Shuffle
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import app.locker.vault.core.CollectionLocks
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.decodeSampledBitmap
import app.locker.vault.ui.theme.BrandMint
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@Composable
fun SlideshowScreen(onBack: () -> Unit) {
    val app = LocalAppContainer.current
    val items by app.repository.items.collectAsStateWithLifecycle()
    val collections by app.repository.collections.collectAsStateWithLifecycle()
    val unlocked by app.unlockedCollections.collectAsStateWithLifecycle()
    val photos = remember(items, collections, unlocked) {
        val visible = CollectionLocks.visibleItems(items, collections, unlocked)
        visible.filter { it.deletedAt == null && it.isImage && it.isFileBacked }
            .sortedByDescending { it.capturedAt }
    }
    if (photos.isEmpty()) {
        Box(
            Modifier
                .fillMaxSize()
                .background(Color.Black),
            contentAlignment = Alignment.Center
        ) {
            Column(horizontalAlignment = Alignment.CenterHorizontally) {
                Text("No photos to show yet.", color = Color.White)
                Spacer(Modifier.height(12.dp))
                IconButton(onClick = onBack) {
                    Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
                }
            }
        }
        return
    }

    val pagerState = rememberPagerState(pageCount = { photos.size })
    var playing by rememberSaveable { mutableStateOf(true) }
    var shuffle by rememberSaveable { mutableStateOf(false) }
    var intervalMs by rememberSaveable { mutableStateOf(4_500L) }
    val view = LocalView.current

    DisposableEffect(Unit) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    LaunchedEffect(pagerState.currentPage, photos.size, playing, shuffle, intervalMs) {
        if (!playing || photos.size <= 1) return@LaunchedEffect
        delay(intervalMs)
        val next = if (shuffle) {
            photos.indices.filter { it != pagerState.currentPage }.randomOrNull()
                ?: pagerState.currentPage
        } else {
            (pagerState.currentPage + 1) % photos.size
        }
        if (next != pagerState.currentPage) pagerState.animateScrollToPage(next)
    }

    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        HorizontalPager(
            state = pagerState,
            modifier = Modifier.fillMaxSize()
        ) { page ->
            val item = photos[page]
            var bitmap by remember(item.id) { mutableStateOf<Bitmap?>(null) }
            var failed by remember(item.id) { mutableStateOf(false) }
            LaunchedEffect(item.id) {
                val bytes = runCatching { app.repository.readImage(item) }.getOrNull()
                bitmap = bytes?.let { withContext(Dispatchers.Default) { decodeSampledBitmap(it, 2200, 2200) } }
                failed = bitmap == null
            }
            Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
                val current = bitmap
                if (current != null) {
                    Image(
                        bitmap = current.asImageBitmap(),
                        contentDescription = item.title,
                        contentScale = ContentScale.Fit,
                        modifier = Modifier.fillMaxSize()
                    )
                } else if (failed) {
                    Text("Could not open this photo", color = Color.White.copy(alpha = 0.7f))
                } else {
                    CircularProgressIndicator(color = BrandMint, strokeWidth = 2.5.dp)
                }
                Text(
                    item.title,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = TextAlign.Center,
                    modifier = Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .background(Color.Black.copy(alpha = 0.35f))
                        .padding(horizontal = 20.dp, vertical = 16.dp)
                )
            }
        }

        IconButton(
            onClick = onBack,
            modifier = Modifier
                .align(Alignment.TopStart)
                .padding(top = 36.dp, start = 12.dp)
                .background(Color.Black.copy(alpha = 0.4f), CircleShape)
        ) {
            Icon(Icons.Rounded.ArrowBack, contentDescription = "Back", tint = Color.White)
        }

        Text(
            "${pagerState.currentPage + 1} / ${photos.size}",
            color = Color.White.copy(alpha = 0.75f),
            style = MaterialTheme.typography.labelMedium,
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(top = 54.dp, end = 22.dp)
        )

        Row(
            Modifier
                .align(Alignment.BottomCenter)
                .padding(bottom = 60.dp),
            horizontalArrangement = Arrangement.spacedBy(10.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                IconButton(onClick = { playing = !playing }) {
                    Icon(
                        if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                        contentDescription = if (playing) "Pause slideshow" else "Play slideshow",
                        tint = Color.White
                    )
                }
            }
            Surface(shape = CircleShape, color = Color.Black.copy(alpha = 0.45f)) {
                IconButton(onClick = { shuffle = !shuffle }) {
                    Icon(
                        Icons.Rounded.Shuffle,
                        contentDescription = if (shuffle) "Turn shuffle off" else "Shuffle",
                        tint = if (shuffle) BrandMint else Color.White
                    )
                }
            }
            Surface(
                onClick = {
                    intervalMs = when (intervalMs) {
                        4_500L -> 7_000L
                        7_000L -> 12_000L
                        else -> 4_500L
                    }
                },
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.45f)
            ) {
                Text(
                    "${intervalMs / 1000}s",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp)
                )
            }
        }
    }
}
