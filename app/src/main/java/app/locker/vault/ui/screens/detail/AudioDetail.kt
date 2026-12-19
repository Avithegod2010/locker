package app.locker.vault.ui.screens.detail

import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.tween
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.interaction.collectIsPressedAsState
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Pause
import androidx.compose.material.icons.rounded.PlayArrow
import androidx.compose.material.icons.rounded.VolumeOff
import androidx.compose.material.icons.rounded.VolumeUp
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Slider
import androidx.compose.material3.SliderDefaults
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.semantics.stateDescription
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.media3.common.MediaItem
import androidx.media3.common.Player
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import app.locker.vault.core.PlaybackVolume
import app.locker.vault.data.EncryptedMediaDataSource
import app.locker.vault.data.EncryptedMediaUri
import app.locker.vault.data.VaultItem
import app.locker.vault.ui.LocalAppContainer
import app.locker.vault.ui.components.Studio
import app.locker.vault.ui.components.WaveformStrip
import kotlinx.coroutines.delay
import kotlinx.coroutines.isActive
import java.util.Locale

/**
 * Studio-style player for encrypted voice memos. The waveform is the scrubber: tap or drag it
 * to seek, and the played portion is painted in the active Locker accent. Volume is an
 * in-player gain control with mute/unmute and keyboard/screen-reader semantics, remembered per
 * item alongside the playback speed.
 */
@Composable
fun AudioDetail(item: VaultItem) {
    val app = LocalAppContainer.current
    val context = LocalContext.current
    var player by remember(item.id) { mutableStateOf<ExoPlayer?>(null) }
    var playing by remember(item.id) { mutableStateOf(false) }
    var durationMs by remember(item.id) { mutableLongStateOf(0L) }
    var positionMs by remember(item.id) { mutableLongStateOf(0L) }
    var speed by remember(item.id) { mutableStateOf(1f) }
    var volume by remember(item.id) { mutableFloatStateOf(PlaybackVolume.normalize(app.playback.volume(item.id))) }
    var lastAudibleVolume by remember(item.id) {
        mutableFloatStateOf(PlaybackVolume.audibleLevel(volume, 1f))
    }
    var error by remember(item.id) { mutableStateOf<String?>(null) }
    val currentVolume by rememberUpdatedState(volume)

    val peaks = remember(item.id) {
        val raw = item.fields.firstOrNull { it.label == "waveform" }?.value
            ?.split(',')
            ?.mapNotNull { it.trim().toFloatOrNull() }
            ?.takeIf { it.isNotEmpty() }
            ?: List(48) { 0.2f }
        val max = raw.maxOrNull()?.coerceAtLeast(0.02f) ?: 1f
        raw.map { kotlin.math.sqrt((it / max).coerceIn(0f, 1f)) }
    }

    LaunchedEffect(item.id) {
        val mediaItem = MediaItem.Builder()
            .setUri(EncryptedMediaUri.forItem(item.id))
            .apply { if (item.mimeType.isNotBlank()) setMimeType(item.mimeType) }
            .build()
        val exo = ExoPlayer.Builder(context).build().apply {
            setMediaSource(
                ProgressiveMediaSource.Factory(
                    EncryptedMediaDataSource.Factory { id -> app.repository.openStreamingReader(id) }
                ).createMediaSource(mediaItem)
            )
            this.volume = currentVolume
            prepare()
            addListener(object : Player.Listener {
                override fun onPlaybackStateChanged(state: Int) {
                    if (state == Player.STATE_READY) durationMs = this@apply.duration.coerceAtLeast(0)
                    if (state == Player.STATE_ENDED) {
                        playing = false
                        positionMs = 0
                    }
                }

                override fun onIsPlayingChanged(isPlaying: Boolean) {
                    playing = isPlaying
                }

                override fun onPlayerError(playbackError: androidx.media3.common.PlaybackException) {
                    error = "Could not open this recording."
                    pause()
                }
            })
        }
        player = exo
        while (isActive) {
            positionMs = exo.currentPosition
            delay(250)
        }
    }

    DisposableEffect(item.id) {
        onDispose { player?.release() }
    }

    LaunchedEffect(item.id, volume) {
        app.playback.saveVolume(item.id, volume)
        player?.volume = volume
    }

    fun applyVolume(value: Float) {
        val normalized = PlaybackVolume.normalize(value)
        if (normalized > 0f) lastAudibleVolume = normalized
        volume = normalized
        player?.volume = normalized
    }

    val accent = MaterialTheme.colorScheme.primary
    val progress = if (durationMs > 0) positionMs.toFloat() / durationMs else 0f
    val animatedProgress by animateFloatAsState(
        targetValue = progress.coerceIn(0f, 1f),
        animationSpec = tween(260),
        label = "audio-progress"
    )
    val interaction = remember { MutableInteractionSource() }
    val pressed by interaction.collectIsPressedAsState()
    val buttonScale by animateFloatAsState(
        targetValue = if (pressed) 0.92f else 1f,
        animationSpec = Studio.calmSpring,
        label = "audio-button-scale"
    )

    fun seekToFraction(fraction: Float) {
        val target = (fraction.coerceIn(0f, 1f) * durationMs).toLong()
        positionMs = target
        player?.seekTo(target)
    }

    Surface(
        shape = RoundedCornerShape(28.dp),
        color = Studio.Surface,
        border = BorderStroke(1.dp, Studio.Hairline),
        modifier = Modifier.fillMaxWidth()
    ) {
        Column(Modifier.padding(18.dp)) {
            if (error != null) {
                Text(
                    error ?: "",
                    color = Color(0xFFFF8F7A),
                    fontSize = 12.sp
                )
                return@Column
            }

            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(
                    "VOICE MEMO",
                    color = Studio.Muted,
                    fontSize = 10.sp,
                    letterSpacing = 1.4.sp,
                    fontWeight = FontWeight.SemiBold
                )
                Spacer(Modifier.weight(1f))
                Text(format(durationMs), color = Studio.Muted, fontSize = 11.sp)
            }

            Spacer(Modifier.height(10.dp))

            val seekModifier = Modifier
                .fillMaxWidth()
                .height(76.dp)
                .semantics {
                    contentDescription = "Recording waveform; tap or drag to seek"
                    stateDescription = "${PlaybackVolume.percent(progress)} percent played"
                }
                .pointerInput(durationMs) {
                    detectTapGestures { offset ->
                        if (durationMs > 0) seekToFraction(offset.x / size.width.toFloat())
                    }
                }
                .pointerInput(durationMs) {
                    detectHorizontalDragGestures(
                        onDragStart = { offset ->
                            if (durationMs > 0) seekToFraction(offset.x / size.width.toFloat())
                        }
                    ) { change, _ ->
                        change.consume()
                        if (durationMs > 0) {
                            seekToFraction(change.position.x / size.width.toFloat())
                        }
                    }
                }

            WaveformStrip(
                samples = peaks,
                accent = accent,
                idle = Studio.Muted,
                progress = animatedProgress,
                modifier = seekModifier
            )

            Spacer(Modifier.height(12.dp))

            Row(verticalAlignment = Alignment.CenterVertically) {
                Surface(
                    onClick = {
                        val exo = player
                        if (exo != null) {
                            if (exo.isPlaying) exo.pause() else exo.play()
                        }
                    },
                    shape = CircleShape,
                    color = accent,
                    interactionSource = interaction,
                    modifier = Modifier
                        .size(56.dp)
                        .graphicsLayer { scaleX = buttonScale; scaleY = buttonScale }
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Icon(
                            if (playing) Icons.Rounded.Pause else Icons.Rounded.PlayArrow,
                            contentDescription = if (playing) "Pause" else "Play",
                            tint = Studio.onAccent(accent),
                            modifier = Modifier.size(28.dp)
                        )
                    }
                }
                Spacer(Modifier.width(14.dp))
                Column {
                    Text(
                        format(positionMs),
                        color = Studio.OnSurface,
                        style = MaterialTheme.typography.titleMedium.copy(
                            fontFeatureSettings = "tnum"
                        )
                    )
                    Text(
                        "of ${format(durationMs)}",
                        color = Studio.Muted,
                        fontSize = 11.sp
                    )
                }
                Spacer(Modifier.weight(1f))
                val speedLabel = if (speed == 1f) "1x" else "${speed}x"
                Surface(
                    onClick = {
                        val speeds = listOf(0.5f, 1f, 1.5f, 2f)
                        val next = speeds[(speeds.indexOf(speed).coerceAtLeast(0) + 1) % speeds.size]
                        speed = next
                        player?.setPlaybackSpeed(next)
                    },
                    shape = CircleShape,
                    color = Studio.SurfaceHigh,
                    border = BorderStroke(1.dp, Studio.Hairline),
                    modifier = Modifier.semantics {
                        contentDescription = "Playback speed"
                        stateDescription = speedLabel
                    }
                ) {
                    Text(
                        speedLabel,
                        color = Studio.OnSurface,
                        fontSize = 12.sp,
                        modifier = Modifier.padding(horizontal = 12.dp, vertical = 7.dp)
                    )
                }
            }

            Spacer(Modifier.height(14.dp))

            Surface(
                shape = RoundedCornerShape(18.dp),
                color = Studio.SurfaceHigh.copy(alpha = 0.72f),
                modifier = Modifier.fillMaxWidth()
            ) {
                Row(
                    modifier = Modifier.padding(horizontal = 6.dp, vertical = 2.dp),
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    IconButton(
                        onClick = {
                            val next = PlaybackVolume.toggle(volume, lastAudibleVolume)
                            if (next > 0f) lastAudibleVolume = next
                            applyVolume(next)
                        }
                    ) {
                        Icon(
                            if (volume <= 0f) Icons.Rounded.VolumeOff else Icons.Rounded.VolumeUp,
                            contentDescription = if (volume <= 0f) "Unmute" else "Mute",
                            tint = Studio.OnSurface
                        )
                    }
                    Slider(
                        value = volume,
                        onValueChange = { applyVolume(it) },
                        valueRange = 0f..1f,
                        modifier = Modifier
                            .weight(1f)
                            .semantics {
                                contentDescription = "Playback volume"
                                stateDescription = "${PlaybackVolume.percent(volume)} percent"
                            },
                        colors = SliderDefaults.colors(
                            thumbColor = accent,
                            activeTrackColor = accent,
                            inactiveTrackColor = Studio.Muted.copy(alpha = 0.35f)
                        )
                    )
                    Text(
                        "${PlaybackVolume.percent(volume)}%",
                        color = Studio.Muted,
                        fontSize = 11.sp,
                        modifier = Modifier
                            .width(40.dp)
                            .padding(end = 4.dp),
                        textAlign = androidx.compose.ui.text.style.TextAlign.End
                    )
                }
            }
        }
    }
}

private fun format(ms: Long): String {
    val total = (ms / 1000L).coerceAtLeast(0)
    return String.format(Locale.US, "%d:%02d", total / 60, total % 60)
}
