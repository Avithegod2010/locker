package app.locker.vault.ui.screens.viewer

import android.app.Activity
import android.content.Context
import android.content.ContextWrapper
import android.content.Intent
import android.content.pm.ActivityInfo
import android.media.AudioManager
import android.os.ParcelFileDescriptor
import android.provider.Settings
import android.view.WindowManager
import android.view.accessibility.AccessibilityManager
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.focusGroup
import androidx.compose.foundation.gestures.detectDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.displayCutoutPadding
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.ArrowBack
import androidx.compose.material.icons.rounded.Audiotrack
import androidx.compose.material.icons.rounded.BrightnessMedium
import androidx.compose.material.icons.rounded.Compress
import androidx.compose.material.icons.rounded.ContentCut
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material.icons.rounded.Forward10
import androidx.compose.material.icons.rounded.Fullscreen
import androidx.compose.material.icons.rounded.FullscreenExit
import androidx.compose.material.icons.rounded.Lock
import androidx.compose.material.icons.rounded.LockOpen
import androidx.compose.material.icons.rounded.MoreVert
import androidx.compose.material.icons.rounded.OpenInNew
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.Replay
import androidx.compose.material.icons.rounded.Replay10
import androidx.compose.material.icons.rounded.Share
import androidx.compose.material.icons.rounded.SkipNext
import androidx.compose.material.icons.rounded.SkipPrevious
import androidx.compose.material.icons.rounded.Speed
import androidx.compose.material.icons.rounded.Subtitles
import androidx.compose.material.icons.rounded.Tune
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.ExperimentalMaterial3Api
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.ModalBottomSheet
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.material3.rememberModalBottomSheetState
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.focus.onFocusChanged
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.hapticfeedback.HapticFeedbackType
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalHapticFeedback
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.core.content.FileProvider
import app.locker.vault.core.PrivateExports
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.compose.LocalLifecycleOwner
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MediaItem
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.Tracks
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.ui.compose.ContentFrame
import androidx.media3.ui.compose.SURFACE_TYPE_SURFACE_VIEW
import app.locker.vault.R
import app.locker.vault.core.CollectionLocks
import app.locker.vault.core.MediaKind
import app.locker.vault.core.MetadataField
import app.locker.vault.core.SessionState
import app.locker.vault.core.ShareMetadata
import app.locker.vault.data.EncryptedMediaDataSource
import app.locker.vault.data.EncryptedMediaUri
import app.locker.vault.data.EncryptedProxyFile
import app.locker.vault.data.MediaExport
import app.locker.vault.data.Mp4Trimmer
import app.locker.vault.data.VaultItem
import app.locker.vault.data.VaultType
import app.locker.vault.data.VideoTranscode
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.DarkSystemBars
import app.locker.vault.ui.components.MetadataPromptRequest
import app.locker.vault.ui.components.ShareMetadataSheet
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import java.io.File
import java.util.Locale
import kotlin.math.abs

/** LocalContext is often a themed wrapper rather than the Activity itself. */
private fun Context.findHostActivity(): Activity? {
    var current: Context? = this
    while (current is ContextWrapper) {
        if (current is Activity) return current
        current = current.baseContext
    }
    return current as? Activity
}

private fun shareVideoIntent(
    context: Context,
    item: VaultItem,
    file: File,
    view: Boolean
) {
    val uri = FileProvider.getUriForFile(context, "${context.packageName}.files", file)
    val intent = if (view) {
        Intent(Intent.ACTION_VIEW).apply {
            setDataAndType(uri, item.mimeType.ifBlank { "video/*" })
        }
    } else {
        Intent(Intent.ACTION_SEND).apply {
            type = item.mimeType.ifBlank { "video/*" }
            putExtra(Intent.EXTRA_STREAM, uri)
        }
    }
    intent.addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
    runCatching {
        context.startActivity(
            if (view) intent else Intent.createChooser(intent, "Share decrypted copy")
        )
    }.onFailure {
        android.widget.Toast.makeText(
            context,
            "No app can open this file",
            android.widget.Toast.LENGTH_SHORT
        ).show()
    }
}

private enum class DragMode { UNDECIDED, HORIZONTAL, VERTICAL }

private fun clock(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0)
    val hours = total / 3600
    val minutes = (total % 3600) / 60
    val seconds = total % 60
    return if (hours > 0) {
        String.format(Locale.US, "%d:%02d:%02d", hours, minutes, seconds)
    } else {
        String.format(Locale.US, "%d:%02d", minutes, seconds)
    }
}

@OptIn(ExperimentalMaterial3Api::class)
@Composable
fun VideoPlayerScreen(
    itemId: String,
    onBack: () -> Unit
) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    val view = LocalView.current
    val lifecycleOwner = LocalLifecycleOwner.current
    val scope = rememberCoroutineScope()
    val haptics = LocalHapticFeedback.current
    val activity = remember(context) { context.findHostActivity() }
    val audioManager = remember(context) {
        context.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    }
    val maxVolume = remember(audioManager) {
        audioManager?.getStreamMaxVolume(AudioManager.STREAM_MUSIC)?.coerceAtLeast(1) ?: 15
    }
    val systemBrightness = remember(context) {
        runCatching {
            Settings.System.getInt(context.contentResolver, Settings.System.SCREEN_BRIGHTNESS)
        }.getOrDefault(128).toFloat() / 255f
    }
    val originalBrightness = remember(activity) {
        activity?.window?.attributes?.screenBrightness
            ?: WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE
    }

    val items by app.repository.items.collectAsStateWithLifecycle()
    val collections by app.repository.collections.collectAsStateWithLifecycle()
    val unlockedCollections by app.unlockedCollections.collectAsStateWithLifecycle()
    val sessionState by app.session.state.collectAsStateWithLifecycle()

    val playable = remember(items, collections, unlockedCollections) {
        items.filter {
            it.type == VaultType.VIDEO &&
                it.deletedAt == null &&
                it.archivedAt == null &&
                !CollectionLocks.isItemHidden(it, collections, unlockedCollections)
        }.sortedBy { it.updatedAt }
    }

    var activeId by rememberSaveable { mutableStateOf(itemId) }
    val item = remember(activeId, items) { items.firstOrNull { it.id == activeId } }
    val index = remember(activeId, playable) { playable.indexOfFirst { it.id == activeId } }

    var player by remember { mutableStateOf<ExoPlayer?>(null) }
    var reloadKey by remember { mutableIntStateOf(0) }
    var error by remember { mutableStateOf<String?>(null) }
    var buffering by remember { mutableStateOf(true) }
    var isPlaying by remember { mutableStateOf(false) }
    var playRequested by remember { mutableStateOf(false) }
    var durationMs by remember { mutableLongStateOf(0L) }
    var positionMs by remember { mutableLongStateOf(0L) }
    var speed by remember(activeId) { mutableFloatStateOf(app.playback.speed(activeId)) }
    var tracks by remember { mutableStateOf<Tracks?>(null) }
    var subtitleText by remember { mutableStateOf("") }
    var controlsVisible by remember { mutableStateOf(true) }
    val accessibility = remember(context) {
        context.getSystemService(Context.ACCESSIBILITY_SERVICE) as? AccessibilityManager
    }
    var touchExploration by remember(accessibility) {
        mutableStateOf(accessibility?.isTouchExplorationEnabled == true)
    }
    var controlsHaveFocus by remember { mutableStateOf(false) }
    DisposableEffect(accessibility) {
        val listener = AccessibilityManager.TouchExplorationStateChangeListener { enabled ->
            touchExploration = enabled
            if (enabled) controlsVisible = true
        }
        accessibility?.addTouchExplorationStateChangeListener(listener)
        onDispose { accessibility?.removeTouchExplorationStateChangeListener(listener) }
    }
    val toggleControlsLabel = stringResource(R.string.player_toggle_controls)
    val brightnessLabel = stringResource(R.string.player_brightness)
    val volumeLabel = stringResource(R.string.player_volume)
    val seekLabel = stringResource(R.string.player_seek)
    var controlsLocked by rememberSaveable { mutableStateOf(false) }
    var scaleMode by rememberSaveable { mutableIntStateOf(0) }
    var showMenu by remember { mutableStateOf(false) }
    var seekFeedback by remember { mutableStateOf<Pair<Int, Long>?>(null) }
    var showCompress by remember { mutableStateOf(false) }
    var showTrim by remember { mutableStateOf(false) }
    var metadataPrompt by remember { mutableStateOf<MetadataPromptRequest?>(null) }
    var pendingExportRemove by remember { mutableStateOf<Set<MetadataField>>(emptySet()) }

    var fullscreen by rememberSaveable { mutableStateOf(false) }
    var resumeOnResume by rememberSaveable { mutableStateOf(false) }
    var createdOnce by rememberSaveable(activeId) { mutableStateOf(false) }
    var hostResumed by remember { mutableStateOf(true) }

    var brightness by remember {
        mutableFloatStateOf(
            if (originalBrightness >= 0f) originalBrightness.coerceIn(0f, 1f)
            else systemBrightness.coerceIn(0f, 1f)
        )
    }
    var volume by remember {
        mutableFloatStateOf(
            audioManager?.getStreamVolume(AudioManager.STREAM_MUSIC)?.toFloat()
                ?: (maxVolume / 2f)
        )
    }
    var dragLabel by remember { mutableStateOf<String?>(null) }
    var dragFraction by remember { mutableFloatStateOf(0f) }
    var seekPreview by remember { mutableStateOf<Long?>(null) }
    var boost by remember { mutableStateOf(false) }
    var scrubbing by remember { mutableStateOf(false) }
    var scrubPosition by remember { mutableLongStateOf(0L) }

    var trimming by remember { mutableStateOf(false) }
    var exportingAudio by remember { mutableStateOf(false) }
    var compressing by remember { mutableStateOf(false) }
    var trimStart by remember { mutableFloatStateOf(0f) }
    var trimEnd by remember { mutableFloatStateOf(0f) }
    var replaceOriginal by remember { mutableStateOf(true) }

    val exportLauncher = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument(item?.mimeType?.ifBlank { "video/*" } ?: "video/*")
    ) { uri ->
        app.session.endExternalActivity()
        val target = item
        if (target == null) {
            android.widget.Toast.makeText(
                context,
                "Video is no longer available",
                android.widget.Toast.LENGTH_SHORT
            ).show()
            return@rememberLauncherForActivityResult
        }
        if (uri == null) return@rememberLauncherForActivityResult
        val remove = pendingExportRemove
        pendingExportRemove = emptySet()
        scope.launch {
            val ok = PrivateExports.writeNewDocument(context.contentResolver, uri) { output ->
                app.repository.exportShareCopy(target, remove, output)
            }
            android.widget.Toast.makeText(
                context,
                if (ok) "Decrypted copy exported" else "Could not export file",
                android.widget.Toast.LENGTH_SHORT
            ).show()
        }
    }

    fun performShare(target: VaultItem, remove: Set<MetadataField>) {
        app.session.beginExternalActivity()
        scope.launch {
            val file = runCatching { app.repository.prepareShareCopy(target, remove) }.getOrNull()
            if (file == null) {
                app.session.endExternalActivity()
                android.widget.Toast.makeText(
                    context,
                    "Could not prepare video",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            shareVideoIntent(context, target, file, view = false)
            delay(60_000)
            app.session.endExternalActivity()
        }
    }

    fun performOpen(target: VaultItem, remove: Set<MetadataField>) {
        app.session.beginExternalActivity()
        scope.launch {
            val file = runCatching { app.repository.prepareShareCopy(target, remove) }.getOrNull()
            if (file == null) {
                app.session.endExternalActivity()
                android.widget.Toast.makeText(
                    context,
                    "Could not open video",
                    android.widget.Toast.LENGTH_SHORT
                ).show()
                return@launch
            }
            shareVideoIntent(context, target, file, view = true)
            delay(60_000)
            app.session.endExternalActivity()
        }
    }

    fun startShare(target: VaultItem) {
        val kind = ShareMetadata.kindFor(target.mimeType, target.isImage, target.isVideo)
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
                    performShare(target, fields)
                }
            }
            kind != MediaKind.OTHER -> performShare(target, ShareMetadata.defaults(settings, kind))
            else -> performShare(target, emptySet())
        }
    }

    fun startOpen(target: VaultItem) {
        val kind = ShareMetadata.kindFor(target.mimeType, target.isImage, target.isVideo)
        val prefs = app.preferences
        val settings = prefs.settings.value
        when {
            kind != MediaKind.OTHER && ShareMetadata.asks(settings, kind) -> {
                metadataPrompt = MetadataPromptRequest(
                    kind = kind,
                    initial = ShareMetadata.defaults(settings, kind),
                    title = "Remove metadata before opening?",
                    confirmLabel = "Open",
                    allowRemember = true
                ) { fields, remember ->
                    if (remember) ShareMetadata.remember(prefs, kind, fields)
                    performOpen(target, fields)
                }
            }
            kind != MediaKind.OTHER -> performOpen(target, ShareMetadata.defaults(settings, kind))
            else -> performOpen(target, emptySet())
        }
    }

    fun startExport(target: VaultItem) {
        val kind = ShareMetadata.kindFor(target.mimeType, target.isImage, target.isVideo)
        val prefs = app.preferences
        val settings = prefs.settings.value
        fun launch(fields: Set<MetadataField>) {
            pendingExportRemove = fields
            app.session.beginExternalActivity()
            exportLauncher.launch(target.fileName.ifBlank { "Locker video.mp4" })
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

    fun startStripStored(target: VaultItem) {
        val kind = ShareMetadata.kindFor(target.mimeType, target.isImage, target.isVideo)
        if (kind == MediaKind.OTHER) return
        metadataPrompt = MetadataPromptRequest(
            kind = kind,
            initial = ShareMetadata.allFields(kind),
            title = "Remove metadata from this video?",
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
                player?.pause()
                scope.launch {
                    val result = runCatching { app.repository.stripItemMetadata(target, fields) }
                    result.onSuccess {
                        reloadKey++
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

    val contentScale = when (scaleMode) {
        1 -> ContentScale.FillBounds
        2 -> ContentScale.Crop
        else -> ContentScale.Fit
    }
    val hasTextTracks = remember(tracks) {
        tracks?.groups?.any { it.type == C.TRACK_TYPE_TEXT } == true
    }
    val smoothPosition by animateFloatAsState(
        targetValue = positionMs.toFloat(),
        animationSpec = tween(260, easing = LinearEasing),
        label = "player-position"
    )

    fun savePosition(exo: ExoPlayer) {
        if (exo.playbackState != Player.STATE_ENDED &&
            exo.duration > 0 &&
            exo.currentPosition < exo.duration - 2_000L
        ) {
            app.playback.save(activeId, exo.currentPosition, speed)
        }
    }

    fun setBrightness(value: Float) {
        brightness = value.coerceIn(0f, 1f)
        val window = activity?.window ?: return
        val params = window.attributes ?: return
        params.screenBrightness = brightness
        window.attributes = params
    }

    fun setVolume(value: Float) {
        val manager = audioManager ?: return
        val target = value.coerceIn(0f, maxVolume.toFloat()).toInt().coerceIn(0, maxVolume)
        volume = target.toFloat()
        if (manager.getStreamVolume(AudioManager.STREAM_MUSIC) != target) {
            manager.setStreamVolume(AudioManager.STREAM_MUSIC, target, 0)
        }
    }

    fun changeSpeed(value: Float) {
        speed = value
        player?.setPlaybackSpeed(if (boost) 2f else value)
        app.playback.save(activeId, player?.currentPosition ?: 0L, value)
    }

    fun seekTo(position: Long) {
        val exo = player ?: return
        val target = position.coerceIn(0L, durationMs.coerceAtLeast(0L))
        exo.seekTo(target)
        positionMs = target
    }

    fun seekBy(deltaMs: Long) {
        seekTo((player?.currentPosition ?: positionMs) + deltaMs)
    }

    fun togglePlay() {
        val exo = player ?: return
        haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
        val ended = durationMs > 0 && exo.currentPosition >= durationMs - 250
        if (ended) {
            exo.seekTo(0L)
            exo.play()
        } else if (exo.playWhenReady) {
            exo.pause()
        } else {
            exo.play()
        }
        controlsVisible = true
    }

    // Pause on STOP/PAUSE, resume only when playback was actually running.
    DisposableEffect(lifecycleOwner) {
        val observer = LifecycleEventObserver { _, event ->
            when (event) {
                Lifecycle.Event.ON_PAUSE, Lifecycle.Event.ON_STOP -> {
                    hostResumed = false
                    player?.let { exo ->
                        if (exo.isPlaying) {
                            resumeOnResume = true
                            savePosition(exo)
                            exo.pause()
                        }
                    }
                }
                Lifecycle.Event.ON_RESUME -> {
                    hostResumed = true
                    if (resumeOnResume) {
                        resumeOnResume = false
                        player?.play()
                    }
                }
                else -> Unit
            }
        }
        lifecycleOwner.lifecycle.addObserver(observer)
        onDispose { lifecycleOwner.lifecycle.removeObserver(observer) }
    }

    // A vault lock must stop playback immediately; readers are closed by the session itself.
    LaunchedEffect(sessionState) {
        if (sessionState != SessionState.UNLOCKED) {
            player?.release()
            player = null
            onBack()
        }
    }

    LaunchedEffect(activeId, reloadKey) {
        player?.release()
        player = null
        error = null
        buffering = true
        durationMs = 0
        positionMs = 0
        subtitleText = ""
        val current = item
        if (current == null) {
            error = "This video isn't available."
            return@LaunchedEffect
        }
        val mediaItem = MediaItem.Builder()
            .setUri(EncryptedMediaUri.forItem(current.id))
            .apply { if (current.mimeType.isNotBlank()) setMimeType(current.mimeType) }
            .build()
        var restoredPosition = false
        val exo = ExoPlayer.Builder(context).build().apply {
            setMediaSource(
                ProgressiveMediaSource.Factory(
                    EncryptedMediaDataSource.Factory { id -> app.repository.openStreamingReader(id) }
                ).createMediaSource(mediaItem)
            )
            setPlaybackSpeed(speed)
            setAudioAttributes(
                AudioAttributes.Builder()
                    .setUsage(C.USAGE_MEDIA)
                    .setContentType(C.AUDIO_CONTENT_TYPE_MOVIE)
                    .build(),
                true
            )
            setHandleAudioBecomingNoisy(true)
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    buffering = state == Player.STATE_BUFFERING
                    if (state == Player.STATE_READY) {
                        durationMs = this@apply.duration.coerceAtLeast(0)
                        if (trimEnd <= 0f) {
                            trimEnd = (durationMs / 1000f).coerceAtLeast(1f)
                        }
                        if (!restoredPosition) {
                            restoredPosition = true
                            val saved = app.playback.position(activeId)
                            if (saved in 1_000 until (durationMs - 2_000)) {
                                seekTo(saved)
                            }
                        }
                    }
                    if (state == Player.STATE_ENDED) {
                        app.playback.clear(activeId)
                        controlsVisible = true
                    }
                }

                override fun onIsPlayingChanged(playingNow: Boolean) {
                    isPlaying = playingNow
                    if (playingNow) {
                        resumeOnResume = false
                    } else {
                        savePosition(this@apply)
                    }
                }

                override fun onPlayWhenReadyChanged(
                    newPlayWhenReady: Boolean,
                    reason: Int
                ) {
                    playRequested = newPlayWhenReady
                }

                override fun onTracksChanged(trackGroups: Tracks) {
                    tracks = trackGroups
                }

                override fun onCues(cueGroup: androidx.media3.common.text.CueGroup) {
                    subtitleText = cueGroup.cues
                        .mapNotNull { it.text?.toString()?.trim() }
                        .filter { it.isNotEmpty() }
                        .joinToString("\n")
                }

                override fun onPlayerError(playbackError: PlaybackException) {
                    error = "This video could not be played. It may be damaged, or the vault was locked."
                    buffering = false
                    isPlaying = false
                    playRequested = false
                    if (player === this@apply) {
                        player = null
                        runCatching { this@apply.release() }
                    }
                }
            })
            prepare()
            playWhenReady = hostResumed && (resumeOnResume || !createdOnce)
        }
        createdOnce = true
        player = exo
    }

    // Position ticker: only one lightweight state update every 250 ms.
    LaunchedEffect(player) {
        val exo = player ?: return@LaunchedEffect
        while (true) {
            if (!scrubbing) positionMs = exo.currentPosition
            delay(250)
        }
    }

    // Long-press acceleration, like a media app's 2x scrub.
    LaunchedEffect(boost) {
        player?.setPlaybackSpeed(if (boost) 2f else speed)
    }

    // Keep the controls out of the way while the video plays.
    LaunchedEffect(controlsVisible, isPlaying, showMenu, showTrim, showCompress,
        controlsLocked, touchExploration, controlsHaveFocus) {
        if (controlsVisible && isPlaying && !showMenu &&
            !showTrim && !showCompress && !controlsLocked && !touchExploration && !controlsHaveFocus
        ) {
            delay(3_600)
            controlsVisible = false
        }
    }

    LaunchedEffect(seekFeedback) {
        if (seekFeedback != null) {
            delay(700)
            seekFeedback = null
        }
    }

    // Orientation policy: fullscreen is the only state that may hold landscape. MainActivity
    // handles orientation config changes itself, so this never races an Activity recreation.
    LaunchedEffect(fullscreen, activity) {
        activity?.requestedOrientation = if (fullscreen) {
            ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Keep the screen awake while the video player is the active screen.
    DisposableEffect(view) {
        val previous = view.keepScreenOn
        view.keepScreenOn = true
        onDispose { view.keepScreenOn = previous }
    }

    DisposableEffect(Unit) {
        onDispose {
            // Leaving the player must never strand the vault in landscape.
            activity?.requestedOrientation = ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        }
    }

    // Immersive system bars follow fullscreen separately from the orientation request.
    DisposableEffect(fullscreen, view, activity) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        if (fullscreen) {
            controller?.hide(WindowInsetsCompat.Type.systemBars())
            controller?.systemBarsBehavior =
                WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
        } else {
            controller?.show(WindowInsetsCompat.Type.systemBars())
            controller?.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_DEFAULT
        }
        onDispose {
            if (fullscreen) {
                controller?.show(WindowInsetsCompat.Type.systemBars())
            }
        }
    }

    DisposableEffect(Unit) {
        onDispose {
            player?.let { exo ->
                savePosition(exo)
                exo.release()
            }
            val window = activity?.window
            val params = window?.attributes
            if (window != null && params != null) {
                params.screenBrightness = originalBrightness
                window.attributes = params
            }
        }
    }

    /**
     * Runs an operation against the video through a seekable encrypted descriptor. Nothing is
     * decrypted to the cache: the reader and proxy descriptor are closed as soon as [block]
     * returns, and a vault lock closes the reader underneath the native consumer.
     */
    suspend fun <T> withEncryptedSource(block: suspend (ParcelFileDescriptor) -> T): T? {
        val current = item ?: return null
        return withContext(Dispatchers.IO) {
            val reader = app.repository.openStreamingReader(current) ?: return@withContext null
            val descriptor = try {
                EncryptedProxyFile.open(context, reader)
            } catch (_: Throwable) {
                runCatching { reader.close() }
                return@withContext null
            }
            try {
                block(descriptor)
            } finally {
                // Closing the proxy descriptor releases the reader, which wipes its file key.
                runCatching { descriptor.close() }
            }
        }
    }

    fun seekToNeighbour(delta: Int) {
        val target = playable.getOrNull(index + delta) ?: return
        savePosition(player ?: return)
        player?.release()
        player = null
        activeId = target.id
        controlsVisible = true
        speed = app.playback.speed(target.id)
    }

    fun chooseTrack(type: Int, groupIndex: Int, trackIndex: Int?) {
        val exo = player ?: return
        val groups = exo.currentTracks.groups.filter { it.type == type }
        val builder = exo.trackSelectionParameters.buildUpon()
        if (trackIndex == null && type == C.TRACK_TYPE_TEXT) {
            builder.setTrackTypeDisabled(type, true)
        } else if (trackIndex == null) {
            builder.clearOverridesOfType(type)
            builder.setTrackTypeDisabled(type, false)
        } else {
            val group = groups.getOrNull(groupIndex) ?: return
            if (!group.isTrackSupported(trackIndex)) return
            builder.setTrackTypeDisabled(type, false)
            builder.setOverrideForType(
                androidx.media3.common.TrackSelectionOverride(group.mediaTrackGroup, trackIndex)
            )
        }
        exo.trackSelectionParameters = builder.build()
    }

    fun compressVideo(preset: VideoTranscode.Preset) {
        val current = item ?: return
        if (compressing) return
        showCompress = false
        compressing = true
        app.appScope.launch {
            val output = File(context.cacheDir, "shrink_${System.currentTimeMillis()}.mp4")
            val ok = withEncryptedSource { descriptor ->
                VideoTranscode.export(descriptor, output, preset)
            } ?: false
            if (!ok || !output.exists() || output.length() == 0L) {
                output.delete()
                compressing = false
                toast(context, "Could not re-encode this video")
                return@launch
            }
            val imported = app.repository.importFile(
                uri = android.net.Uri.fromFile(output),
                type = VaultType.VIDEO,
                title = VideoTranscode.outputName(current.title, preset.id),
                collectionIds = current.collectionIds
            )
            output.delete()
            compressing = false
            toast(
                context,
                if (imported.isSuccess) "Smaller copy saved to the vault"
                else "Could not save the smaller copy"
            )
        }
    }

    fun saveAudioTrack() {
        val current = item ?: return
        if (exportingAudio) return
        exportingAudio = true
        app.appScope.launch {
            val output = File(context.cacheDir, "audio_${System.currentTimeMillis()}.m4a")
            val ok = withEncryptedSource { descriptor ->
                MediaExport.extractAudio(descriptor, output)
            } ?: false
            if (!ok || !output.exists() || output.length() == 0L) {
                output.delete()
                exportingAudio = false
                toast(context, "This video has no audio track to save")
                return@launch
            }
            val imported = app.repository.importFile(
                uri = android.net.Uri.fromFile(output),
                type = VaultType.FILE,
                title = MediaExport.audioFileName(current.title),
                collectionIds = current.collectionIds
            )
            output.delete()
            exportingAudio = false
            toast(
                context,
                if (imported.isSuccess) "Audio saved to the vault" else "Could not save the audio"
            )
        }
    }

    fun saveTrim() {
        val current = item ?: return
        if (trimming) return
        val startMs = (trimStart * 1000f).toLong()
        val endMs = (trimEnd * 1000f).toLong()
        if (endMs - startMs < 1_000L) {
            toast(context, "Pick a clip of at least one second")
            return
        }
        trimming = true
        scope.launch {
            val output = File(context.cacheDir, "trim_${System.currentTimeMillis()}.mp4")
            val ok = withEncryptedSource { descriptor ->
                Mp4Trimmer.trim(descriptor, output, startMs, endMs)
            } ?: false
            if (!ok) {
                output.delete()
                trimming = false
                toast(context, "Could not trim this video")
                return@launch
            }
            val clipUri = android.net.Uri.fromFile(output)

            if (replaceOriginal) {
                val backup = app.repository.duplicateItem(
                    current,
                    "${current.title} (original)"
                )
                if (backup.isFailure) {
                    val clip = app.repository.importFile(
                        uri = clipUri,
                        type = VaultType.VIDEO,
                        title = "${current.title} (clip)",
                        collectionIds = current.collectionIds
                    )
                    output.delete()
                    trimming = false
                    showTrim = false
                    toast(
                        context,
                        if (clip.isSuccess) "Backup copy failed — trimmed clip saved separately"
                        else clip.exceptionOrNull()?.message ?: "Could not save the clip"
                    )
                    return@launch
                }
                val replaced = app.repository.replaceMediaFile(current.id, clipUri)
                output.delete()
                trimming = false
                showTrim = false
                if (replaced.isSuccess) {
                    toast(context, "Trimmed in place — original kept as \"${current.title} (original)\"")
                    onBack()
                } else {
                    val clip = app.repository.importFile(
                        uri = clipUri,
                        type = VaultType.VIDEO,
                        title = "${current.title} (clip)",
                        collectionIds = current.collectionIds
                    )
                    toast(
                        context,
                        if (clip.isSuccess) "Original kept; trimmed clip saved separately"
                        else replaced.exceptionOrNull()?.message ?: "Could not save the clip"
                    )
                }
                return@launch
            }

            val result = app.repository.importFile(
                uri = clipUri,
                type = VaultType.VIDEO,
                title = "${current.title} (clip)",
                collectionIds = current.collectionIds
            )
            output.delete()
            trimming = false
            showTrim = false
            toast(
                context,
                result.fold(
                    { "Trimmed clip saved to the vault" },
                    { it.message ?: "Could not save the clip" }
                )
            )
        }
    }

    DarkSystemBars()
    Box(
        Modifier
            .fillMaxSize()
            .background(Color.Black)
    ) {
        val exo = player
        if (exo != null) {
            ContentFrame(
                exo,
                Modifier.fillMaxSize(),
                SURFACE_TYPE_SURFACE_VIEW,
                contentScale
            )
        } else if (error == null) {
            CircularProgressIndicator(
                color = Color.White,
                strokeWidth = 2.5.dp,
                modifier = Modifier
                    .align(Alignment.Center)
                    .size(42.dp)
            )
        }

        AnimatedVisibility(
            visible = buffering && exo != null && error == null,
            enter = fadeIn(tween(200)),
            exit = fadeOut(tween(220)),
            modifier = Modifier.align(Alignment.Center)
        ) {
            CircularProgressIndicator(
                color = Color.White.copy(alpha = 0.9f),
                strokeWidth = 2.5.dp,
                modifier = Modifier.size(40.dp)
            )
        }

        // ---- Gestures ----------------------------------------------------------------
        if (exo != null && !controlsLocked && !showTrim && !showCompress &&
            !showMenu && error == null
        ) {
            Box(
                Modifier
                    .fillMaxSize()
                    .semantics {
                        onClick(label = toggleControlsLabel) {
                            controlsVisible = !controlsVisible
                            true
                        }
                    }
                    .pointerInput(exo) {
                        detectTapGestures(
                            onTap = { controlsVisible = !controlsVisible },
                            onDoubleTap = { offset ->
                                val left = offset.x < size.width / 2f
                                seekBy(if (left) -10_000 else 10_000)
                                seekFeedback = (if (left) -1 else 1) to 10_000L
                                controlsVisible = true
                                haptics.performHapticFeedback(HapticFeedbackType.TextHandleMove)
                            },
                            onLongPress = { boost = true },
                            onPress = {
                                tryAwaitRelease()
                                boost = false
                            }
                        )
                    }
                    .pointerInput(exo) {
                        var mode = DragMode.UNDECIDED
                        var startX = 0f
                        var startBrightness = 0f
                        var startVolume = 0f
                        var startPosition = 0L
                        var horizontalDelta = 0f
                        var verticalDelta = 0f
                        detectDragGestures(
                            onDragStart = { offset ->
                                startX = offset.x
                                startBrightness = brightness
                                startVolume = volume
                                startPosition = exo.currentPosition
                                horizontalDelta = 0f
                                verticalDelta = 0f
                                mode = DragMode.UNDECIDED
                            },
                            onDrag = { change, amount ->
                                horizontalDelta += amount.x
                                verticalDelta += amount.y
                                if (mode == DragMode.UNDECIDED) {
                                    if (abs(horizontalDelta) > 24f || abs(verticalDelta) > 24f) {
                                        mode = if (abs(horizontalDelta) > abs(verticalDelta)) {
                                            DragMode.HORIZONTAL
                                        } else {
                                            DragMode.VERTICAL
                                        }
                                        dragLabel = when (mode) {
                                            DragMode.HORIZONTAL -> seekLabel
                                            DragMode.VERTICAL ->
                                                if (startX < size.width / 2f) brightnessLabel else volumeLabel
                                            DragMode.UNDECIDED -> null
                                        }
                                    }
                                }
                                when (mode) {
                                    DragMode.HORIZONTAL -> {
                                        val span = 120_000f * (horizontalDelta / size.width.toFloat())
                                        val preview = (startPosition + span.toLong())
                                            .coerceIn(0L, durationMs.coerceAtLeast(0L))
                                        seekPreview = preview
                                        dragFraction = if (durationMs > 0) {
                                            preview.toFloat() / durationMs
                                        } else {
                                            0f
                                        }
                                    }
                                    DragMode.VERTICAL -> {
                                        if (startX < size.width / 2f) {
                                            val next = startBrightness -
                                                verticalDelta / size.height.toFloat()
                                            setBrightness(next)
                                            dragFraction = brightness
                                        } else {
                                            val next = startVolume -
                                                verticalDelta / size.height.toFloat() * maxVolume
                                            setVolume(next)
                                            dragFraction = volume / maxVolume
                                        }
                                    }
                                    DragMode.UNDECIDED -> Unit
                                }
                                change.consume()
                            },
                            onDragEnd = {
                                seekPreview?.let { target ->
                                    exo.seekTo(target)
                                    positionMs = target
                                }
                                seekPreview = null
                                dragLabel = null
                                mode = DragMode.UNDECIDED
                            },
                            onDragCancel = {
                                seekPreview = null
                                dragLabel = null
                                mode = DragMode.UNDECIDED
                            }
                        )
                    }
            )
        }

        // ---- Controls ----------------------------------------------------------------
        AnimatedVisibility(
            visible = controlsVisible && !controlsLocked,
            enter = fadeIn(tween(180)) + scaleIn(initialScale = 0.99f, animationSpec = tween(220)),
            exit = fadeOut(tween(150)),
            modifier = Modifier.fillMaxSize()
        ) {
            Box(Modifier.fillMaxSize().onFocusChanged { controlsHaveFocus = it.hasFocus }.focusGroup()) {
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(190.dp)
                        .align(Alignment.TopCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Black.copy(alpha = 0.8f), Color.Transparent)
                            )
                        )
                )
                Box(
                    Modifier
                        .fillMaxWidth()
                        .height(240.dp)
                        .align(Alignment.BottomCenter)
                        .background(
                            Brush.verticalGradient(
                                listOf(Color.Transparent, Color.Black.copy(alpha = 0.88f))
                            )
                        )
                )

                Row(
                    Modifier
                        .align(Alignment.TopCenter)
                        .fillMaxWidth()
                        .statusBarsPadding()
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    GlassIcon(Icons.Rounded.ArrowBack, "Back", onBack)
                    Spacer(Modifier.width(10.dp))
                    Column(Modifier.weight(1f)) {
                        Text(
                            item?.title ?: "Video",
                            color = Color.White,
                            fontWeight = FontWeight.SemiBold,
                            maxLines = 1,
                            overflow = TextOverflow.Ellipsis,
                            style = MaterialTheme.typography.titleSmall
                        )
                        if (playable.size > 1) {
                            Text(
                                "${index + 1} of ${playable.size}",
                                color = Color.White.copy(alpha = 0.62f),
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                    if (isPlaying) {
                        GlassIcon(Icons.Rounded.Lock, "Lock controls") {
                            controlsLocked = true
                        }
                        Spacer(Modifier.width(8.dp))
                    }
                    GlassIcon(Icons.Rounded.MoreVert, "More options") {
                        showMenu = true
                    }
                }

                Row(
                    modifier = Modifier
                        .align(Alignment.Center)
                        .padding(horizontal = 16.dp),
                    horizontalArrangement = Arrangement.spacedBy(18.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    if (index > 0) {
                        IconButton(onClick = { seekToNeighbour(-1) }) {
                            Icon(
                                Icons.Rounded.SkipPrevious,
                                contentDescription = "Previous video",
                                tint = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                    SeekCircle(Icons.Rounded.Replay10, "Rewind 10 seconds") { seekBy(-10_000) }
                    Surface(
                        onClick = { togglePlay() },
                        shape = CircleShape,
                        color = Color.White,
                        modifier = Modifier.size(76.dp)
                    ) {
                        Box(contentAlignment = Alignment.Center) {
                            val ended = durationMs > 0 && positionMs >= durationMs - 300
                            val iconState = when {
                                ended -> 2
                                playRequested -> 1
                                else -> 0
                            }
                            AnimatedContent(
                                targetState = iconState,
                                transitionSpec = {
                                    (
                                        fadeIn(tween(140)) +
                                            scaleIn(initialScale = 0.72f, animationSpec = tween(160))
                                        ).togetherWith(fadeOut(tween(100)))
                                },
                                label = "play-icon"
                            ) { state ->
                                Icon(
                                    when (state) {
                                        2 -> Icons.Rounded.Replay
                                        1 -> Icons.Rounded.Pause
                                        else -> Icons.Rounded.PlayArrow
                                    },
                                    contentDescription = when (state) {
                                        2 -> "Replay"
                                        1 -> "Pause"
                                        else -> "Play"
                                    },
                                    tint = Color.Black,
                                    modifier = Modifier.size(36.dp)
                                )
                            }
                        }
                    }
                    SeekCircle(Icons.Rounded.Forward10, "Forward 10 seconds") { seekBy(10_000) }
                    if (index in 0 until playable.size - 1) {
                        IconButton(onClick = { seekToNeighbour(1) }) {
                            Icon(
                                Icons.Rounded.SkipNext,
                                contentDescription = "Next video",
                                tint = Color.White.copy(alpha = 0.9f)
                            )
                        }
                    }
                }

                Column(
                    Modifier
                        .align(Alignment.BottomCenter)
                        .fillMaxWidth()
                        .navigationBarsPadding()
                        .displayCutoutPadding()
                        .padding(horizontal = 18.dp, vertical = 12.dp)
                ) {
                    val shownPosition = if (scrubbing) scrubPosition else smoothPosition.toLong()
                    if (scrubbing) {
                        Text(
                            "${clock(shownPosition)} / ${clock(durationMs)}",
                            color = Color.White,
                            style = MaterialTheme.typography.titleSmall,
                            modifier = Modifier
                                .align(Alignment.CenterHorizontally)
                                .padding(bottom = 4.dp)
                        )
                    }
                    Slider(
                        value = if (durationMs > 0) {
                            shownPosition.toFloat().coerceIn(0f, durationMs.toFloat())
                        } else {
                            0f
                        },
                        onValueChange = {
                            scrubbing = true
                            scrubPosition = it.toLong()
                        },
                        onValueChangeFinished = {
                            seekTo(scrubPosition)
                            scrubbing = false
                            controlsVisible = true
                        },
                        valueRange = 0f..durationMs.coerceAtLeast(1L).toFloat(),
                        colors = SliderDefaults.colors(
                            thumbColor = Color.White,
                            activeTrackColor = MaterialTheme.colorScheme.primary,
                            inactiveTrackColor = Color.White.copy(alpha = 0.32f)
                        )
                    )
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            "${clock(shownPosition)} / ${clock(durationMs)}",
                            color = Color.White.copy(alpha = 0.92f),
                            style = MaterialTheme.typography.labelMedium
                        )
                        Spacer(Modifier.weight(1f))
                        if (hasTextTracks) {
                            GlassIcon(Icons.Rounded.Subtitles, "Subtitles") { showMenu = true }
                            Spacer(Modifier.width(6.dp))
                        }
                        Surface(
                            onClick = { showMenu = true },
                            shape = CircleShape,
                            color = Color.White.copy(alpha = 0.14f)
                        ) {
                            Row(
                                Modifier.padding(horizontal = 12.dp, vertical = 7.dp),
                                verticalAlignment = Alignment.CenterVertically
                            ) {
                                Icon(
                                    Icons.Rounded.Speed,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(15.dp)
                                )
                                Spacer(Modifier.width(6.dp))
                                Text(
                                    if (speed == 1f) "1×" else "${speed}×",
                                    color = Color.White,
                                    style = MaterialTheme.typography.labelMedium
                                )
                            }
                        }
                        Spacer(Modifier.width(6.dp))
                        GlassIcon(
                            if (fullscreen) Icons.Rounded.FullscreenExit else Icons.Rounded.Fullscreen,
                            if (fullscreen) "Exit fullscreen" else "Enter fullscreen"
                        ) { fullscreen = !fullscreen }
                    }
                }
            }
        }

        if (controlsLocked) {
            Surface(
                onClick = { controlsLocked = false; controlsVisible = true },
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.6f),
                modifier = Modifier
                    .align(Alignment.TopEnd)
                    .statusBarsPadding()
                    .padding(12.dp)
            ) {
                Row(
                    Modifier.padding(horizontal = 14.dp, vertical = 9.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Icon(
                        Icons.Rounded.LockOpen,
                        contentDescription = "Unlock controls",
                        tint = Color.White,
                        modifier = Modifier.size(18.dp)
                    )
                    Spacer(Modifier.width(8.dp))
                    Text(
                        "Controls locked",
                        color = Color.White,
                        style = MaterialTheme.typography.labelMedium
                    )
                }
            }
        }

        // Double-tap feedback on the side that was tapped.
        AnimatedContent(
            targetState = seekFeedback,
            transitionSpec = {
                (
                    fadeIn(tween(120)) +
                        scaleIn(initialScale = 0.72f, animationSpec = tween(170))
                    ).togetherWith(fadeOut(tween(180)))
            },
            label = "seek-feedback",
            modifier = Modifier.fillMaxSize()
        ) { feedback ->
            if (feedback != null) {
                val (direction, amount) = feedback
                Row(
                    Modifier
                        .fillMaxSize()
                        .padding(horizontal = 42.dp),
                    horizontalArrangement = if (direction < 0) Arrangement.Start else Arrangement.End,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Surface(
                        shape = CircleShape,
                        color = Color.Black.copy(alpha = 0.55f),
                        modifier = Modifier.size(86.dp)
                    ) {
                        Column(
                            horizontalAlignment = Alignment.CenterHorizontally,
                            verticalArrangement = Arrangement.Center
                        ) {
                            Icon(
                                if (direction < 0) Icons.Rounded.Replay10 else Icons.Rounded.Forward10,
                                contentDescription = null,
                                tint = Color.White,
                                modifier = Modifier.size(30.dp)
                            )
                            Text(
                                "+${amount / 1000}s",
                                color = Color.White,
                                style = MaterialTheme.typography.labelSmall
                            )
                        }
                    }
                }
            }
        }

        // ---- Gesture overlays ---------------------------------------------------------
        AnimatedContent(
            targetState = dragLabel,
            transitionSpec = {
                (
                    fadeIn(tween(120)) +
                        scaleIn(initialScale = 0.88f, animationSpec = tween(160))
                    ).togetherWith(fadeOut(tween(150)))
            },
            label = "gesture-overlay",
            modifier = Modifier.align(Alignment.Center)
        ) { label ->
            if (label != null) {
                Surface(
                    shape = RoundedCornerShape(20.dp),
                    color = Color.Black.copy(alpha = 0.84f)
                ) {
                    Column(
                        Modifier.padding(horizontal = 22.dp, vertical = 14.dp),
                        horizontalAlignment = Alignment.CenterHorizontally
                    ) {
                        Row(verticalAlignment = Alignment.CenterVertically) {
                            if (label == brightnessLabel) {
                                Icon(
                                    Icons.Rounded.BrightnessMedium,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            } else if (label == volumeLabel) {
                                Icon(
                                    Icons.Rounded.VolumeUp,
                                    contentDescription = null,
                                    tint = Color.White,
                                    modifier = Modifier.size(18.dp)
                                )
                            }
                            if (label != "Seek") {
                                Spacer(Modifier.width(8.dp))
                            }
                            Text(
                                if (label == "Seek") {
                                    val preview = seekPreview ?: positionMs
                                    val delta = preview - (player?.currentPosition ?: positionMs)
                                    "Seek ${if (delta >= 0) "+" else "-"}${clock(abs(delta))}"
                                } else {
                                    "$label · ${(dragFraction * 100).toInt()}%"
                                },
                                color = Color.White,
                                style = MaterialTheme.typography.titleSmall
                            )
                        }
                        if (label == "Seek") {
                            Spacer(Modifier.height(4.dp))
                            Text(
                                clock(seekPreview ?: positionMs),
                                color = Color.White.copy(alpha = 0.72f),
                                style = MaterialTheme.typography.labelMedium
                            )
                        } else {
                            Spacer(Modifier.height(8.dp))
                            Box(
                                Modifier
                                    .width(150.dp)
                                    .height(4.dp)
                                    .background(Color.White.copy(alpha = 0.25f), CircleShape)
                            ) {
                                Box(
                                    Modifier
                                        .fillMaxWidth(dragFraction.coerceIn(0f, 1f))
                                        .height(4.dp)
                                        .background(Color.White, CircleShape)
                                )
                            }
                        }
                    }
                }
            }
        }

        if (boost) {
            Surface(
                modifier = Modifier
                    .align(Alignment.TopCenter)
                    .statusBarsPadding()
                    .padding(top = 72.dp),
                shape = CircleShape,
                color = Color.Black.copy(alpha = 0.7f)
            ) {
                Text(
                    "2× speed",
                    color = Color.White,
                    style = MaterialTheme.typography.labelMedium,
                    modifier = Modifier.padding(horizontal = 14.dp, vertical = 7.dp)
                )
            }
        }

        if (subtitleText.isNotBlank() && error == null) {
            Surface(
                color = Color.Black.copy(alpha = 0.66f),
                shape = RoundedCornerShape(8.dp),
                modifier = Modifier
                    .align(Alignment.BottomCenter)
                    .navigationBarsPadding()
                    .padding(horizontal = 24.dp, vertical = 108.dp)
            ) {
                Text(
                    subtitleText,
                    color = Color.White,
                    style = MaterialTheme.typography.bodyMedium,
                    textAlign = androidx.compose.ui.text.style.TextAlign.Center,
                    modifier = Modifier.padding(horizontal = 12.dp, vertical = 6.dp)
                )
            }
        }

        if (error != null && exo == null) {
            Column(
                Modifier
                    .align(Alignment.Center)
                    .padding(32.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text(
                    error ?: "Could not open this video",
                    color = Color.White.copy(alpha = 0.85f),
                    style = MaterialTheme.typography.bodyMedium
                )
                Spacer(Modifier.height(12.dp))
                TextButton(onClick = { reloadKey++ }) { Text("Try again", color = Color.White) }
            }
        }
    }

    if (showMenu) {
        ModalBottomSheet(
            onDismissRequest = { showMenu = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow
        ) {
            PlayerMenuSheet(
                speed = speed,
                scaleMode = scaleMode,
                tracks = tracks,
                brightness = brightness.takeIf { activity != null },
                volume = volume.takeIf { audioManager != null },
                maxVolume = maxVolume,
                onBrightness = ::setBrightness,
                onVolume = ::setVolume,
                onSpeed = { changeSpeed(it) },
                onScaleMode = { scaleMode = it },
                onTrack = { type, group, track -> chooseTrack(type, group, track) },
                onTrim = {
                    showMenu = false
                    player?.pause()
                    showTrim = true
                },
                onSaveAudio = {
                    showMenu = false
                    saveAudioTrack()
                },
                onCompress = {
                    showMenu = false
                    showCompress = true
                },
                onLock = {
                    showMenu = false
                    controlsLocked = true
                },
                onShare = {
                    showMenu = false
                    item?.let { startShare(it) }
                },
                onExport = {
                    showMenu = false
                    item?.let { startExport(it) }
                },
                onOpenWith = {
                    showMenu = false
                    item?.let { startOpen(it) }
                },
                onRemoveMetadata = {
                    showMenu = false
                    item?.let { startStripStored(it) }
                }
            )
        }
    }

    if (showCompress) {
        AlertDialog(
            onDismissRequest = { showCompress = false },
            containerColor = MaterialTheme.colorScheme.surfaceContainerHigh,
            shape = RoundedCornerShape(28.dp),
            title = { Text("Save a smaller copy") },
            text = {
                Column {
                    Text(
                        "Locker re-encodes the video on this device and saves the result as a " +
                            "new item. The original stays untouched.",
                        style = MaterialTheme.typography.bodySmall,
                        color = MaterialTheme.colorScheme.onSurfaceVariant
                    )
                    Spacer(Modifier.height(8.dp))
                    VideoTranscode.presets.forEach { preset ->
                        TextButton(onClick = { compressVideo(preset) }) { Text(preset.label) }
                    }
                }
            },
            confirmButton = {
                TextButton(onClick = { showCompress = false }) { Text("Cancel") }
            }
        )
    }

    if (showTrim) {
        ModalBottomSheet(
            onDismissRequest = { if (!trimming) showTrim = false },
            sheetState = rememberModalBottomSheetState(skipPartiallyExpanded = true),
            containerColor = MaterialTheme.colorScheme.surfaceContainerLow,
            shape = RoundedCornerShape(topStart = 30.dp, topEnd = 30.dp)
        ) {
            Column(
                Modifier
                    .fillMaxWidth()
                    .navigationBarsPadding()
                    .padding(horizontal = 22.dp)
                    .padding(bottom = 22.dp)
            ) {
                Text(
                    "Trim video",
                    style = MaterialTheme.typography.headlineSmall,
                    color = MaterialTheme.colorScheme.onSurface
                )
                Spacer(Modifier.height(4.dp))
                Text(
                    "A clipped copy is saved to the vault. The original stays untouched.",
                    style = MaterialTheme.typography.bodySmall,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Spacer(Modifier.height(18.dp))
                Text(
                    "Start · ${clock((trimStart * 1000).toLong())}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = trimStart.coerceIn(0f, (trimEnd - 1f).coerceAtLeast(0f)),
                    onValueChange = { trimStart = it },
                    valueRange = 0f..(durationMs / 1000f).coerceAtLeast(1f)
                )
                Text(
                    "End · ${clock((trimEnd * 1000).toLong())}",
                    style = MaterialTheme.typography.labelMedium,
                    color = MaterialTheme.colorScheme.onSurfaceVariant
                )
                Slider(
                    value = trimEnd.coerceIn(trimStart + 1f, (durationMs / 1000f).coerceAtLeast(2f)),
                    onValueChange = { trimEnd = it },
                    valueRange = 1f..(durationMs / 1000f).coerceAtLeast(2f)
                )
                Spacer(Modifier.height(8.dp))
                Row(
                    Modifier.fillMaxWidth(),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Column(Modifier.weight(1f)) {
                        Text(
                            "Replace original",
                            style = MaterialTheme.typography.titleSmall,
                            color = MaterialTheme.colorScheme.onSurface
                        )
                        Text(
                            "Keeps a copy named \"(original)\" in the vault.",
                            style = MaterialTheme.typography.labelSmall,
                            color = MaterialTheme.colorScheme.onSurfaceVariant
                        )
                    }
                    Switch(checked = replaceOriginal, onCheckedChange = { replaceOriginal = it })
                }
                Spacer(Modifier.height(18.dp))
                Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                    TextButton(onClick = { if (!trimming) showTrim = false }) { Text("Cancel") }
                    Spacer(Modifier.width(6.dp))
                    TextButton(onClick = { saveTrim() }, enabled = !trimming) {
                        if (trimming) {
                            CircularProgressIndicator(modifier = Modifier.size(18.dp), strokeWidth = 2.dp)
                        } else {
                            Text("Save clip")
                        }
                    }
                }
            }
        }
    }

    metadataPrompt?.let { prompt ->
        ShareMetadataSheet(request = prompt, onDismiss = { metadataPrompt = null })
    }
}

@Composable
private fun GlassIcon(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.38f)
    ) {
        Box(
            Modifier.size(42.dp),
            contentAlignment = Alignment.Center
        ) {
            Icon(
                icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(21.dp)
            )
        }
    }
}

@Composable
private fun SeekCircle(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    description: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = Color.Black.copy(alpha = 0.42f),
        modifier = Modifier.size(54.dp)
    ) {
        Box(contentAlignment = Alignment.Center) {
            Icon(
                icon,
                contentDescription = description,
                tint = Color.White,
                modifier = Modifier.size(27.dp)
            )
        }
    }
}

@Composable
private fun PlayerMenuSheet(
    speed: Float,
    scaleMode: Int,
    tracks: Tracks?,
    brightness: Float?,
    volume: Float?,
    maxVolume: Int,
    onBrightness: (Float) -> Unit,
    onVolume: (Float) -> Unit,
    onSpeed: (Float) -> Unit,
    onScaleMode: (Int) -> Unit,
    onTrack: (type: Int, groupIndex: Int, trackIndex: Int?) -> Unit,
    onTrim: () -> Unit,
    onSaveAudio: () -> Unit,
    onCompress: () -> Unit,
    onLock: () -> Unit,
    onShare: () -> Unit,
    onExport: () -> Unit,
    onOpenWith: () -> Unit,
    onRemoveMetadata: () -> Unit
) {
    val audioGroups = tracks?.groups?.filter { it.type == C.TRACK_TYPE_AUDIO }.orEmpty()
    val textGroups = tracks?.groups?.filter { it.type == C.TRACK_TYPE_TEXT }.orEmpty()

    Column(
        Modifier
            .fillMaxWidth()
            .verticalScroll(rememberScrollState())
            .padding(horizontal = 22.dp)
            .padding(bottom = 30.dp)
    ) {
        Text("Playback", style = MaterialTheme.typography.titleLarge)
        Spacer(Modifier.height(16.dp))

        if (brightness != null) {
            val label = stringResource(R.string.player_brightness)
            SectionLabel(label)
            Slider(value = brightness, onValueChange = onBrightness,
                modifier = Modifier.semantics { contentDescription = label })
            Spacer(Modifier.height(8.dp))
        }
        if (volume != null) {
            val label = stringResource(R.string.player_volume)
            SectionLabel(label)
            Slider(value = volume, onValueChange = onVolume, valueRange = 0f..maxVolume.toFloat(),
                steps = (maxVolume - 1).coerceAtLeast(0),
                modifier = Modifier.semantics { contentDescription = label })
            Spacer(Modifier.height(8.dp))
        }
        SectionLabel("Speed")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf(0.5f, 0.75f, 1f, 1.25f, 1.5f, 2f).forEach { value ->
                ChoiceChip(
                    label = if (value == 1f) "1×" else "${value}×",
                    selected = speed == value,
                    onClick = { onSpeed(value) }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Video size")
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            listOf("Fit", "Fill", "Zoom").forEachIndexed { index, label ->
                ChoiceChip(
                    label = label,
                    selected = scaleMode == index,
                    onClick = { onScaleMode(index) }
                )
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Audio")
        if (audioGroups.isEmpty()) {
            Muted("This video has one audio track.")
        } else {
            audioGroups.forEachIndexed { groupIndex, group ->
                for (track in 0 until group.length) {
                    if (!group.isTrackSupported(track)) continue
                    val format = group.getTrackFormat(track)
                    TrackRow(
                        label = describeFormat(format, "Audio ${track + 1}"),
                        selected = group.isTrackSelected(track),
                        onClick = { onTrack(C.TRACK_TYPE_AUDIO, groupIndex, track) }
                    )
                }
            }
        }

        Spacer(Modifier.height(16.dp))
        SectionLabel("Subtitles")
        TrackRow(
            label = "Off",
            selected = textGroups.none { group ->
                (0 until group.length).any { group.isTrackSelected(it) }
            },
            onClick = { onTrack(C.TRACK_TYPE_TEXT, 0, null) }
        )
        textGroups.forEachIndexed { groupIndex, group ->
            for (track in 0 until group.length) {
                if (!group.isTrackSupported(track)) continue
                TrackRow(
                    label = describeFormat(group.getTrackFormat(track), "Subtitle ${track + 1}"),
                    selected = group.isTrackSelected(track),
                    onClick = { onTrack(C.TRACK_TYPE_TEXT, groupIndex, track) }
                )
            }
        }
        if (textGroups.isEmpty()) {
            Muted("No embedded subtitle tracks.")
        }

        Spacer(Modifier.height(18.dp))
        SectionLabel("Tools")
        MenuAction(Icons.Rounded.ContentCut, "Trim video", onTrim)
        MenuAction(Icons.Rounded.Audiotrack, "Save audio track", onSaveAudio)
        MenuAction(Icons.Rounded.Compress, "Save a smaller copy", onCompress)
        MenuAction(Icons.Rounded.Lock, "Lock controls", onLock)

        Spacer(Modifier.height(18.dp))
        SectionLabel("Share & export")
        MenuAction(Icons.Rounded.Share, "Share", onShare)
        MenuAction(Icons.Rounded.Download, "Export a decrypted copy", onExport)
        MenuAction(Icons.Rounded.OpenInNew, "Open with another app", onOpenWith)
        MenuAction(Icons.Rounded.Tune, "Remove metadata", onRemoveMetadata)
    }
}

@Composable
private fun SectionLabel(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.labelLarge,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

@Composable
private fun Muted(text: String) {
    Text(
        text,
        style = MaterialTheme.typography.bodySmall,
        color = MaterialTheme.colorScheme.onSurfaceVariant,
        modifier = Modifier.padding(vertical = 4.dp)
    )
}

@Composable
private fun ChoiceChip(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = CircleShape,
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            MaterialTheme.colorScheme.surfaceContainerHigh
        }
    ) {
        Text(
            label,
            style = MaterialTheme.typography.labelMedium,
            color = if (selected) {
                MaterialTheme.colorScheme.onPrimaryContainer
            } else {
                MaterialTheme.colorScheme.onSurfaceVariant
            },
            modifier = Modifier.padding(horizontal = 12.dp, vertical = 8.dp)
        )
    }
}

@Composable
private fun MenuAction(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = Color.Transparent,
        modifier = Modifier.fillMaxWidth()
    ) {
        Row(
            Modifier.padding(horizontal = 10.dp, vertical = 12.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                icon,
                contentDescription = null,
                tint = MaterialTheme.colorScheme.onSurfaceVariant,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(12.dp))
            Text(
                label,
                style = MaterialTheme.typography.bodyLarge,
                color = MaterialTheme.colorScheme.onSurface
            )
        }
    }
}

@Composable
private fun TrackRow(label: String, selected: Boolean, onClick: () -> Unit) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(14.dp),
        color = if (selected) {
            MaterialTheme.colorScheme.primaryContainer
        } else {
            Color.Transparent
        },
        modifier = Modifier.fillMaxWidth()
    ) {
        Text(
            label,
            modifier = Modifier.padding(horizontal = 14.dp, vertical = 11.dp),
            style = MaterialTheme.typography.bodyMedium
        )
    }
}

private fun describeFormat(format: Format, fallback: String): String {
    val label = format.label?.takeIf { it.isNotBlank() }
    val language = format.language?.takeIf { it.isNotBlank() }
    return when {
        label != null && language != null -> "$label · $language"
        label != null -> label
        language != null -> language
        else -> fallback
    }
}

private fun toast(context: Context, message: String) {
    android.widget.Toast.makeText(context, message, android.widget.Toast.LENGTH_SHORT).show()
}
