package com.jarvisai.assistant.ui.components

import android.graphics.Movie
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.drawIntoCanvas
import androidx.compose.ui.graphics.nativeCanvas
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.R
import com.jarvisai.assistant.ui.theme.JarvisColors
import kotlinx.coroutines.delay

/** Dashboard brain art plus low-cost Compose energy layers driven by real app activity. */
@Composable
fun HolographicBrain(
    state: OrbVisualState,
    lowPower: Boolean,
    waveform: Float,
    hasInternet: Boolean,
    statusText: String,
    modifier: Modifier = Modifier
) {
    val context = LocalContext.current
    val movie = remember(context) {
        runCatching {
            context.resources.openRawResource(R.raw.brain_hologram).use { stream -> Movie.decodeStream(stream) }
        }.getOrNull()
    }
    var frameTime by remember { mutableIntStateOf(0) }
    val frameInterval = if (state == OrbVisualState.PROCESSING || state == OrbVisualState.REASONING) 66L else 120L
    LaunchedEffect(movie, state, lowPower) {
        val duration = movie?.duration() ?: 0
        if (movie != null && duration > 0 && !lowPower && state != OrbVisualState.OFFLINE && state != OrbVisualState.STOPPED) {
            while (true) {
                frameTime = (frameTime + frameInterval.toInt()) % duration
                delay(frameInterval)
            }
        } else {
            frameTime = 0
        }
    }

    val rotationDuration = if (lowPower) 18_000 else when (state) {
        OrbVisualState.PROCESSING, OrbVisualState.ANALYZING, OrbVisualState.REASONING -> 1_400
        OrbVisualState.VISION -> 5_000
        OrbVisualState.THINKING -> 3_200
        OrbVisualState.WAKE_WORD -> 5_000
        OrbVisualState.LISTENING, OrbVisualState.RESPONDING, OrbVisualState.SPEAKING -> 4_000
        else -> 10_000
    }
    var rotation by remember { mutableFloatStateOf(0f) }
    // Real active display mode, bucketed to 60/90/120/144. Never a claim that
    // the device *renders* that rate - only that its display reports it.
    val refreshBucket = remember(context) {
        val rate = runCatching {
            if (android.os.Build.VERSION.SDK_INT >= android.os.Build.VERSION_CODES.R) {
                context.display?.refreshRate
            } else {
                @Suppress("DEPRECATION")
                (context.getSystemService(android.content.Context.WINDOW_SERVICE) as android.view.WindowManager)
                    .defaultDisplay.refreshRate
            }
        }.getOrNull() ?: 60f
        DisplayRefreshRate.bucket(rate)
    }
    LaunchedEffect(state, lowPower, rotationDuration) {
        if (state == OrbVisualState.OFFLINE || state == OrbVisualState.STOPPED) {
            rotation = 0f
            return@LaunchedEffect
        }
        if (lowPower) {
            while (true) {
                delay(200L)
                rotation = (rotation + 360f * 200f / rotationDuration).mod(360f)
            }
        } else {
            // Frame-clock driven: pacing follows the display's actual vsync
            // instead of a hardcoded interval, so high-refresh panels are not
            // artificially capped. Elapsed time keeps speed constant on jank.
            var lastFrameNanos = 0L
            while (true) {
                withFrameNanos { frameTime ->
                    if (lastFrameNanos != 0L) {
                        val deltaMs = ((frameTime - lastFrameNanos) / 1_000_000L).coerceIn(1L, 64L)
                        rotation = (rotation + 360f * deltaMs / rotationDuration).mod(360f)
                    }
                    lastFrameNanos = frameTime
                }
            }
        }
    }
    val breath = ((kotlin.math.sin(Math.toRadians(rotation.toDouble() - 90.0)) + 1.0) / 2.0).toFloat()

    val accent = when (state) {
        OrbVisualState.ERROR -> Color(0xFFFFA34D)
        OrbVisualState.OFFLINE, OrbVisualState.STOPPED -> Color(0xFF6B9AC4)
        OrbVisualState.LISTENING, OrbVisualState.RESPONDING, OrbVisualState.SPEAKING,
        OrbVisualState.VISION, OrbVisualState.ANALYZING, OrbVisualState.WAKE_WORD -> JarvisColors.NeonCyan
        OrbVisualState.REASONING -> Color(0xFFB18CFF)
        else -> Color(0xFF39A7FF)
    }
    val dynamic = !lowPower && state != OrbVisualState.OFFLINE && state != OrbVisualState.STOPPED

    Box(
        modifier = modifier
            .clip(RoundedCornerShape(20.dp))
            .semantics { contentDescription = "Holographic JARVIS brain, ${state.name.lowercase()}" }
    ) {
        Canvas(Modifier.fillMaxSize()) {
            val native = drawContext.canvas.nativeCanvas
            if (movie != null && movie.width() > 0 && movie.height() > 0) {
                native.save()
                native.scale(size.width / movie.width(), size.height / movie.height())
                movie.setTime(frameTime)
                movie.draw(native, 0f, 0f)
                native.restore()
            }

            // Soft vignette helps the supplied dark GIF blend into the dashboard.
            drawRect(
                brush = Brush.verticalGradient(
                    0f to Color(0x55030A18),
                    0.55f to Color.Transparent,
                    1f to Color(0x77030A18)
                )
            )

            fun nodeAt(index: Int) = androidx.compose.ui.geometry.Offset(
                size.width * neuralNodes[index].first,
                size.height * neuralNodes[index].second
            )
            val intensity = when (state) {
                OrbVisualState.LISTENING -> 0.2f + waveform.coerceIn(0f, 1f) * 0.72f
                OrbVisualState.RESPONDING, OrbVisualState.SPEAKING -> 0.48f + breath * 0.42f
                OrbVisualState.PROCESSING, OrbVisualState.ANALYZING -> 0.58f + breath * 0.4f
                OrbVisualState.REASONING -> 0.52f + breath * 0.46f
                OrbVisualState.VISION -> 0.35f + breath * 0.4f
                OrbVisualState.WAKE_WORD -> 0.24f + breath * 0.28f
                OrbVisualState.THINKING -> 0.28f + breath * 0.55f
                OrbVisualState.ERROR -> 0.38f
                OrbVisualState.OFFLINE, OrbVisualState.STOPPED -> 0.18f
                else -> 0.14f + breath * 0.45f
            }
            val lineAlpha = if (dynamic) intensity else 0.16f
            neuralLinks.forEachIndexed { index, (from, to) ->
                val pulse = if (dynamic) (0.55f + 0.45f * kotlin.math.sin(Math.toRadians((rotation + index * 31f).toDouble()).toFloat())).coerceIn(0.1f, 1f) else 0.35f
                drawLine(
                    color = accent.copy(alpha = lineAlpha * pulse),
                    start = nodeAt(from),
                    end = nodeAt(to),
                    strokeWidth = if (state == OrbVisualState.PROCESSING || state == OrbVisualState.REASONING) 1.5.dp.toPx() else 0.9.dp.toPx()
                )
            }
            neuralNodes.indices.forEach { index ->
                val point = nodeAt(index)
                val activePulse = if (dynamic) 0.65f + 0.35f * kotlin.math.sin(Math.toRadians((rotation * 1.4f + index * 45f).toDouble()).toFloat()) else 0.4f
                // Layered glow beneath each node gives depth without heavy blur passes.
                drawCircle(
                    color = JarvisColors.NeonCyan.copy(alpha = activePulse * lineAlpha * 0.18f),
                    radius = 6.dp.toPx(),
                    center = point
                )
                drawCircle(
                    color = if (state == OrbVisualState.ERROR && index % 4 == 0) accent.copy(alpha = activePulse) else JarvisColors.NeonCyan.copy(alpha = activePulse * lineAlpha),
                    radius = (if (state == OrbVisualState.PROCESSING || state == OrbVisualState.REASONING) 2.2f else 1.5f).dp.toPx(),
                    center = point
                )
            }

            // Rotating energy rings at different speeds and radii for depth.
            repeat(DisplayRefreshRate.ringBudget(refreshBucket, lowPower)) { ring ->
                val ringRotation = rotation * (if (ring == 0) 1f else -0.6f)
                drawArc(
                    color = accent.copy(alpha = (if (dynamic) 0.18f + intensity * 0.5f else 0.14f) * (1f - ring * 0.4f)),
                    startAngle = ringRotation,
                    sweepAngle = 110f + breath * 60f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(
                        size.width * (0.10f + ring * 0.05f),
                        size.height * (0.10f + ring * 0.05f)
                    ),
                    size = androidx.compose.ui.geometry.Size(
                        size.width * (0.80f - ring * 0.10f),
                        size.height * (0.80f - ring * 0.10f)
                    ),
                    style = Stroke(
                        width = (1.1f - ring * 0.3f).dp.toPx(),
                        cap = androidx.compose.ui.graphics.StrokeCap.Round
                    )
                )
            }

            // Speaking waveform ring driven by the real TTS state and mic amplitude.
            if (state == OrbVisualState.SPEAKING || state == OrbVisualState.RESPONDING) {
                val points = 48
                val path = androidx.compose.ui.graphics.Path()
                for (i in 0..points) {
                    val angle = Math.toRadians(i * 360.0 / points).toFloat()
                    val amplitude = (0.02f + 0.05f * (waveform * 0.6f + breath * 0.4f)) * size.minDimension
                    val radius = size.minDimension * 0.36f + amplitude * kotlin.math.sin(i * 0.8f + rotation * 0.1f)
                    val x = center.x + radius * kotlin.math.cos(angle)
                    val y = center.y + radius * kotlin.math.sin(angle)
                    if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
                }
                drawPath(path, color = accent.copy(alpha = 0.55f), style = Stroke(1.4.dp.toPx()))
            }

            // Sparse orbit particles sit around the supplied holographic projection.
            repeat(DisplayRefreshRate.particleBudget(refreshBucket, lowPower)) { index ->
                val angle = Math.toRadians(rotation.toDouble() + index * 36.0).toFloat()
                val particle = androidx.compose.ui.geometry.Offset(
                    size.width * (0.5f + 0.46f * kotlin.math.cos(angle)),
                    size.height * (0.47f + 0.34f * kotlin.math.sin(angle))
                )
                drawCircle(
                    color = accent.copy(alpha = if (dynamic) 0.28f + intensity * 0.48f else 0.2f),
                    radius = (if (state == OrbVisualState.PROCESSING || state == OrbVisualState.REASONING) 2f else 1.2f).dp.toPx(),
                    center = particle
                )
            }

            if (state == OrbVisualState.ERROR) {
                drawCircle(accent.copy(alpha = 0.38f), radius = size.minDimension * 0.47f, style = Stroke(1.2.dp.toPx()))
            }
        }

        Row(
            modifier = Modifier
                .align(Alignment.TopEnd)
                .padding(8.dp)
                .clip(RoundedCornerShape(50))
                .background(Color(0xCC030A18))
                .widthIn(min = 94.dp)
                .padding(horizontal = 9.dp, vertical = 5.dp),
            horizontalArrangement = Arrangement.Center,
            verticalAlignment = Alignment.CenterVertically
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(6.dp)) {
                drawCircle(if (state == OrbVisualState.ERROR) accent else if (hasInternet) JarvisColors.SuccessGreen else accent)
            }
            Spacer(Modifier.width(5.dp))
            Text(
                text = when {
                    state == OrbVisualState.ERROR -> "ATTENTION"
                    !hasInternet -> "OFFLINE"
                    else -> "NETWORK ONLINE"
                },
                color = if (state == OrbVisualState.ERROR) accent else JarvisColors.TextPrimary,
                fontSize = 9.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }

        Text(
            text = statusText.ifBlank { state.name.lowercase().replaceFirstChar { it.uppercase() } },
            modifier = Modifier
                .align(Alignment.BottomStart)
                .padding(start = 12.dp, bottom = 9.dp, end = 90.dp)
                .clip(RoundedCornerShape(8.dp))
                .background(Color(0xCC030A18))
                .padding(horizontal = 9.dp, vertical = 5.dp),
            color = if (state == OrbVisualState.ERROR) accent else JarvisColors.NeonCyan,
            fontSize = 10.sp,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

private val neuralNodes = listOf(
    0.22f to 0.18f, 0.40f to 0.13f, 0.57f to 0.15f, 0.75f to 0.20f,
    0.17f to 0.34f, 0.34f to 0.31f, 0.53f to 0.33f, 0.78f to 0.36f,
    0.23f to 0.49f, 0.42f to 0.47f, 0.62f to 0.49f, 0.75f to 0.52f
)

private val neuralLinks = arrayOf(
    0 to 1, 1 to 2, 2 to 3, 3 to 4, 4 to 5, 5 to 6,
    0 to 7, 7 to 8, 8 to 9, 9 to 10, 10 to 11,
    2 to 8, 3 to 9, 4 to 10, 1 to 8, 5 to 11
)
