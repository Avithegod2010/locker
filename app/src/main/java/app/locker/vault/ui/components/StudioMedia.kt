package app.locker.vault.ui.components

import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.Spring
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.spring
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.clipRect
import androidx.compose.ui.graphics.luminance
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import kotlin.math.PI
import kotlin.math.sin
import kotlin.math.sqrt

/** Studio palette used by the media surfaces so they feel like one product. */
object Studio {
    val Background = Color(0xFF090B0D)
    val BackgroundLift = Color(0xFF101418)
    val Surface = Color(0xFF151A1F)
    val SurfaceHigh = Color(0xFF1D242A)
    val OnSurface = Color(0xFFF2F5F7)
    val Muted = Color(0xFF98A4AD)
    val Hairline = Color(0x22FFFFFF)

    val gentleSpring = spring<Float>(
        dampingRatio = 0.88f,
        stiffness = Spring.StiffnessLow
    )
    val calmSpring = spring<Float>(
        dampingRatio = 0.82f,
        stiffness = Spring.StiffnessMediumLow
    )

    /**
     * A readable icon colour for an accent-filled control. Light accents (lime, amber, mint)
     * get near-black, dark accents keep white. The theme's onPrimary is often a tinted navy
     * that reads as a stray blue shape.
     */
    fun onAccent(accent: Color): Color =
        if (accent.luminance() > 0.55f) Color(0xFF0A0D0B) else Color.White
}

/**
 * The studio screens are dark in every theme, so the system bar icons must be light while
 * they are visible and restored when the screen leaves.
 */
@Composable
fun DarkSystemBars() {
    val view = LocalView.current
    val context = androidx.compose.ui.platform.LocalContext.current
    val activity = remember(context) { context.findActivity() }
    DisposableEffect(activity, view) {
        val controller = activity?.window?.let { WindowCompat.getInsetsController(it, view) }
        val wasLightStatus = controller?.isAppearanceLightStatusBars ?: false
        val wasLightNav = controller?.isAppearanceLightNavigationBars ?: false
        controller?.isAppearanceLightStatusBars = false
        controller?.isAppearanceLightNavigationBars = false
        onDispose {
            controller?.isAppearanceLightStatusBars = wasLightStatus
            controller?.isAppearanceLightNavigationBars = wasLightNav
        }
    }
}

/** Soft vertical wash from the accent into the studio background. */
@Composable
fun StudioBackdrop(
    accent: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    Box(
        modifier
            .fillMaxSize()
            .background(
                Brush.verticalGradient(
                    0f to accent.copy(alpha = 0.16f),
                    0.34f to Studio.Background,
                    1f to Studio.Background
                )
            ),
        content = content
    )
}

/**
 * A bar-based mirrored waveform.
 *
 * Bars sit in a fixed grid and the newest sample enters at the right edge. The previous
 * implementation slid the whole strip between samples, which read as a wobble at 60 fps, and
 * normalised against the window maximum, which made every bar rescale when a loud sample left
 * the window. Both are deliberately gone: the bars are stable and the level is smoothed.
 */
@Composable
fun WaveformStrip(
    samples: List<Float>,
    accent: Color,
    idle: Color,
    modifier: Modifier = Modifier,
    progress: Float = 1f,
    live: Boolean = false,
    barWidth: Dp = 3.dp,
    gap: Dp = 3.dp
) {
    val visible = remember(samples) { samples.map { it.coerceIn(0f, 1f) } }
    val targetLevel = remember(visible) {
        (visible.maxOrNull() ?: 0f).coerceAtLeast(0.30f)
    }
    val level by animateFloatAsState(
        targetValue = targetLevel,
        animationSpec = tween(520),
        label = "wave-level"
    )

    // Only animate while live. Pausing the recorder freezes the waveform completely instead of
    // letting the hidden idle animation keep invalidating every frame.
    val breath = if (live) {
        val transition = rememberInfiniteTransition(label = "wave-breath")
        val phase by transition.animateFloat(
            initialValue = 0f,
            targetValue = (PI * 2).toFloat(),
            animationSpec = infiniteRepeatable(
                animation = tween(6000, easing = LinearEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "wave-breath-phase"
        )
        phase
    } else {
        0f
    }

    Canvas(modifier) {
        val bar = barWidth.toPx().coerceAtLeast(1f)
        val space = gap.toPx().coerceAtLeast(1f)
        val step = bar + space
        val columns = (size.width / step).toInt().coerceAtLeast(1)
        val centerY = size.height / 2f
        val maxHeight = size.height * 0.94f
        val clamped = progress.coerceIn(0f, 1f)

        drawLine(
            color = idle.copy(alpha = 0.10f),
            start = Offset(0f, centerY),
            end = Offset(size.width, centerY),
            strokeWidth = 1.dp.toPx()
        )

        for (i in 0 until columns) {
            val sampleIndex = visible.size - columns + i
            val raw = when {
                visible.isEmpty() ->
                    0.012f + 0.030f * (0.5f + 0.5f * sin(i * 0.42f + breath))
                sampleIndex in visible.indices -> visible[sampleIndex]
                else -> 0f
            }
            if (raw <= 0.0001f) continue
            val amplitude = sqrt((raw / level).coerceIn(0f, 1f))
            val height = (amplitude * maxHeight).coerceAtLeast(4.dp.toPx())
            val x = size.width - bar - (columns - 1 - i) * step
            val fraction = i.toFloat() / (columns - 1).coerceAtLeast(1)
            val color = when {
                live -> accent.copy(alpha = 0.88f)
                fraction <= clamped -> accent
                else -> idle.copy(alpha = 0.38f)
            }
            drawRoundRect(
                color = color,
                topLeft = Offset(x, centerY - height / 2f),
                size = androidx.compose.ui.geometry.Size(bar, height),
                cornerRadius = androidx.compose.ui.geometry.CornerRadius(bar / 2f)
            )
        }
    }
}

/**
 * Expanding rings behind the record button. Only animates while [active], so an idle screen
 * stays still.
 */
@Composable
fun PulseHalo(
    active: Boolean,
    color: Color,
    modifier: Modifier = Modifier,
    content: @Composable BoxScope.() -> Unit
) {
    // The pulse only exists while [active]; keeping the transition alive on an idle screen
    // invalidates an animation every frame for a shape that is not drawn at all.
    val pulse = if (active) {
        val transition = rememberInfiniteTransition(label = "pulse")
        val value by transition.animateFloat(
            initialValue = 0f,
            targetValue = 1f,
            animationSpec = infiniteRepeatable(
                animation = tween(1900, easing = FastOutSlowInEasing),
                repeatMode = RepeatMode.Restart
            ),
            label = "pulse-value"
        )
        value
    } else {
        0f
    }
    Box(modifier, contentAlignment = androidx.compose.ui.Alignment.Center) {
        if (active) {
            Canvas(Modifier.fillMaxSize()) {
                val base = size.minDimension * 0.30f
                drawCircle(
                    color = color.copy(alpha = 0.22f * (1f - pulse)),
                    radius = base * (1f + 0.34f * pulse)
                )
                drawCircle(
                    color = color.copy(alpha = 0.10f * (1f - pulse)),
                    radius = base * (1f + 0.58f * pulse)
                )
            }
        }
        content()
    }
}
