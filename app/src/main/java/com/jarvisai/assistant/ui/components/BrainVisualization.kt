package com.jarvisai.assistant.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.withFrameNanos
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import com.jarvisai.assistant.ui.theme.JarvisColors

/**
 * Procedural holographic neural brain driven only by real [BrainState] values.
 *
 * All layers (hemispheres, neural nodes/links, orbital rings, particles and the
 * listening waveform) are drawn with Canvas primitives on the Compose frame
 * clock, so pacing follows the display refresh rate. Low-performance mode
 * reduces rings and particles instead of dropping state accuracy.
 */

/** Motion profile for one state; derived from the state, never random. */
private data class BrainProfile(
    val rotationDegPerSecond: Float,
    val baseIntensity: Float,
    val pulseAmplitude: Float
)

private fun profileFor(state: BrainState): BrainProfile = when (state) {
    BrainState.STOPPED -> BrainProfile(2f, 0.18f, 0.03f)
    BrainState.PAUSED -> BrainProfile(4f, 0.24f, 0.06f)
    BrainState.IDLE -> BrainProfile(8f, 0.38f, 0.14f)
    BrainState.LISTENING -> BrainProfile(14f, 0.58f, 0.24f)
    BrainState.HEARING -> BrainProfile(18f, 0.72f, 0.30f)
    BrainState.THINKING -> BrainProfile(30f, 0.82f, 0.40f)
    BrainState.EXECUTING -> BrainProfile(24f, 0.86f, 0.30f)
    BrainState.SPEAKING -> BrainProfile(16f, 0.72f, 0.30f)
    BrainState.ERROR -> BrainProfile(10f, 0.55f, 0.22f)
}

/** Semantic accent for each presentation state. */
fun brainAccent(state: BrainState): Color = when (state) {
    BrainState.STOPPED -> JarvisColors.BrainStopped
    BrainState.PAUSED -> JarvisColors.BrainPaused
    BrainState.IDLE -> JarvisColors.BrainIdle
    BrainState.LISTENING -> JarvisColors.BrainListening
    BrainState.HEARING -> JarvisColors.BrainHearing
    BrainState.THINKING -> JarvisColors.BrainThinking
    BrainState.EXECUTING -> JarvisColors.BrainExecuting
    BrainState.SPEAKING -> JarvisColors.BrainSpeaking
    BrainState.ERROR -> JarvisColors.BrainError
}

@Composable
fun BrainSurface(
    state: BrainState,
    waveform: Float,
    lowPerformance: Boolean,
    modifier: Modifier = Modifier
) {
    val accent = brainAccent(state)
    val profile = profileFor(state)
    var rotation by remember { mutableFloatStateOf(0f) }
    LaunchedEffect(state, lowPerformance) {
        var lastFrameNanos = 0L
        while (true) {
            withFrameNanos { frameTime ->
                if (lastFrameNanos != 0L) {
                    val deltaMs = ((frameTime - lastFrameNanos) / 1_000_000L).coerceIn(1L, 64L)
                    rotation = (rotation + profile.rotationDegPerSecond * deltaMs / 1000f).mod(360f)
                }
                lastFrameNanos = frameTime
            }
        }
    }
    val breath = ((kotlin.math.sin(Math.toRadians(rotation.toDouble())) + 1.0) / 2.0).toFloat()
    val intensity = (profile.baseIntensity + profile.pulseAmplitude * breath).coerceIn(0f, 1f)

    Canvas(
        modifier = modifier.semantics {
            contentDescription = "JARVIS brain, ${BrainStateMapper.label(state)}"
        }
    ) {
        drawBrain(
            accent = accent,
            intensity = intensity,
            rotation = rotation,
            breath = breath,
            waveform = waveform,
            state = state,
            lowPerformance = lowPerformance
        )
    }
}

private fun DrawScope.drawBrain(
    accent: Color,
    intensity: Float,
    rotation: Float,
    breath: Float,
    waveform: Float,
    state: BrainState,
    lowPerformance: Boolean
) {
    val radius = size.minDimension
    val cx = size.width / 2f
    val cy = size.height / 2f
    val center = Offset(cx, cy)

    // 1. Halo: cheap radial gradient, no blur.
    drawCircle(
        brush = Brush.radialGradient(
            colors = listOf(accent.copy(alpha = 0.20f * intensity + 0.04f), Color.Transparent),
            center = center,
            radius = radius * 0.55f
        ),
        radius = radius * 0.55f,
        center = center
    )

    // 2. Hemispheres with a central fissure.
    val separation = radius * 0.09f
    listOf(-1f, 1f).forEach { side ->
        val path = hemispherePath(
            cx = cx + side * separation,
            cy = cy,
            width = radius * 0.34f,
            height = radius * 0.42f,
            phase = rotation * 0.5f
        )
        drawPath(path, color = accent.copy(alpha = 0.14f * intensity + 0.03f))
        drawPath(
            path,
            color = accent.copy(alpha = 0.50f * intensity + 0.10f),
            style = Stroke(width = 1.2.dp.toPx())
        )
    }

    // 3. Neural links: travelling light along fixed paths.
    neuralLinks.forEachIndexed { index, link ->
        val start = brainNodeAt(link.first, cx, cy, radius)
        val end = brainNodeAt(link.second, cx, cy, radius)
        val pulse = 0.4f + 0.6f * ((kotlin.math.sin(Math.toRadians((rotation + index * 37f).toDouble())) + 1.0) / 2.0).toFloat()
        drawLine(
            color = accent.copy(alpha = (0.10f + 0.35f * intensity) * pulse),
            start = start,
            end = end,
            strokeWidth = 0.9.dp.toPx()
        )
    }

    // 4. Neural nodes with layered glow.
    neuralNodes.forEachIndexed { index, _ ->
        val point = brainNodeAt(index, cx, cy, radius)
        val pulse = 0.5f + 0.5f * ((kotlin.math.sin(Math.toRadians((rotation * 1.3 + index * 45.0).toDouble())) + 1.0) / 2.0).toFloat()
        drawCircle(
            color = accent.copy(alpha = 0.10f * pulse * intensity),
            radius = 5.dp.toPx(),
            center = point
        )
        drawCircle(
            color = accent.copy(alpha = 0.55f * pulse * intensity + 0.08f),
            radius = 1.6.dp.toPx(),
            center = point
        )
    }

    // 5. Orbital energy rings: tilted ellipses give cheap 3D depth.
    repeat(if (lowPerformance) 1 else 2) { ring ->
        val tilt = 0.26f + ring * 0.14f
        val ringRadius = radius * (0.36f + ring * 0.05f)
        val ringPhase = Math.toRadians((rotation * (if (ring % 2 == 0) 1.0 else -0.7)).toDouble())
        val path = Path()
        val steps = 60
        for (step in 0..steps) {
            val angle = step * 2.0 * Math.PI / steps
            val x = cx + (ringRadius * kotlin.math.cos(angle + ringPhase)).toFloat()
            val y = cy + (ringRadius * tilt * kotlin.math.sin(angle + ringPhase)).toFloat()
            if (step == 0) path.moveTo(x, y) else path.lineTo(x, y)
        }
        drawPath(
            path,
            color = accent.copy(alpha = 0.20f * intensity + 0.05f),
            style = Stroke(width = 1.dp.toPx())
        )
    }

    // 6. Particles: budgeted, deterministic orbits.
    val particleCount = if (lowPerformance) 4 else 10
    repeat(particleCount) { index ->
        val angle = Math.toRadians((rotation * 1.5 + index * (360.0 / particleCount)).toDouble())
        val orbit = radius * (0.30f + 0.06f * (index % 3))
        val x = cx + (orbit * kotlin.math.cos(angle)).toFloat()
        val y = cy + (orbit * 0.32f * kotlin.math.sin(angle)).toFloat()
        drawCircle(
            color = accent.copy(alpha = 0.25f + 0.35f * intensity),
            radius = 1.1.dp.toPx(),
            center = Offset(x, y)
        )
    }

    // 7. Listening / hearing ring fed by the REAL microphone RMS level.
    if (state == BrainState.LISTENING || state == BrainState.HEARING) {
        drawWaveRing(accent, center, radius * 0.40f, waveform.coerceIn(0f, 1f), rotation)
    }

    // 8. Speaking ring: a state indication (breathing), not measured TTS audio.
    if (state == BrainState.SPEAKING) {
        drawCircle(
            color = accent.copy(alpha = 0.30f + 0.20f * breath),
            radius = radius * (0.38f + 0.03f * breath),
            center = center,
            style = Stroke(width = 1.4.dp.toPx())
        )
    }

    // 9. Error ring: clear but non-alarming.
    if (state == BrainState.ERROR) {
        drawCircle(
            color = accent.copy(alpha = 0.45f),
            radius = radius * 0.46f,
            center = center,
            style = Stroke(1.2.dp.toPx())
        )
    }
}

private fun DrawScope.drawWaveRing(
    accent: Color,
    center: Offset,
    baseRadius: Float,
    amplitude: Float,
    rotation: Float
) {
    val path = Path()
    val points = 48
    for (i in 0..points) {
        val angle = Math.toRadians(i * 360.0 / points)
        val wobble = 1f + amplitude * 0.08f * kotlin.math.sin(i * 0.8f + rotation * 0.1f)
        val x = center.x + (baseRadius * wobble * kotlin.math.cos(angle)).toFloat()
        val y = center.y + (baseRadius * wobble * kotlin.math.sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    drawPath(path, color = accent.copy(alpha = 0.55f), style = Stroke(1.4.dp.toPx()))
}

private fun hemispherePath(cx: Float, cy: Float, width: Float, height: Float, phase: Float): Path {
    val path = Path()
    val steps = 48
    for (i in 0..steps) {
        val angle = Math.toRadians(i * 360.0 / steps)
        val lobe = 1f + 0.05f * kotlin.math.sin(i * 0.9f + phase) +
            0.035f * kotlin.math.cos(i * 1.7f - phase)
        val x = cx + (width * 0.5f * lobe * kotlin.math.cos(angle)).toFloat()
        val y = cy + (height * 0.5f * lobe * kotlin.math.sin(angle)).toFloat()
        if (i == 0) path.moveTo(x, y) else path.lineTo(x, y)
    }
    path.close()
    return path
}

private fun brainNodeAt(index: Int, cx: Float, cy: Float, radius: Float): Offset {
    val (fx, fy) = neuralNodes[index]
    return Offset(
        cx + (fx - 0.5f) * radius * 0.62f,
        cy + (fy - 0.5f) * radius * 0.72f
    )
}

// Fixed anatomical-ish layout: deterministic, no per-frame randomness.
private val neuralNodes: List<Pair<Float, Float>> = listOf(
    0.42f to 0.22f, 0.58f to 0.22f, 0.34f to 0.32f, 0.66f to 0.32f,
    0.30f to 0.44f, 0.50f to 0.40f, 0.70f to 0.44f, 0.36f to 0.56f,
    0.64f to 0.56f, 0.44f to 0.64f, 0.56f to 0.64f, 0.50f to 0.30f,
    0.42f to 0.48f, 0.58f to 0.48f
)

private val neuralLinks: List<Pair<Int, Int>> = listOf(
    0 to 2, 1 to 3, 2 to 4, 3 to 6, 0 to 11, 1 to 11, 11 to 5,
    4 to 7, 6 to 8, 5 to 12, 5 to 13, 7 to 9, 8 to 10, 9 to 10,
    12 to 9, 13 to 10, 2 to 5, 3 to 5
)

/**
 * Dashboard hero card: state label, animated brain and one honest detail line.
 * Tapping opens the voice console, which owns all voice controls.
 */
@Composable
fun BrainHeroCard(
    state: BrainState,
    detail: String,
    waveform: Float,
    lowPerformance: Boolean,
    onOpenVoice: () -> Unit,
    modifier: Modifier = Modifier
) {
    val accent = brainAccent(state)
    GlassPanel(
        onClick = onOpenVoice,
        active = state != BrainState.STOPPED && state != BrainState.PAUSED,
        borderColor = accent.copy(alpha = 0.45f),
        modifier = modifier
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Column(Modifier.weight(1f)) {
                Text(
                    text = "JARVIS",
                    style = MaterialTheme.typography.labelMedium,
                    color = JarvisColors.TextSecondary
                )
                Text(
                    text = BrainStateMapper.label(state),
                    style = MaterialTheme.typography.titleMedium,
                    fontWeight = FontWeight.Bold,
                    color = accent
                )
            }
            StatusDot(
                active = state != BrainState.STOPPED,
                activeColor = accent,
                label = "LIVE"
            )
        }
        Spacer(Modifier.height(4.dp))
        BrainSurface(
            state = state,
            waveform = waveform,
            lowPerformance = lowPerformance,
            modifier = Modifier
                .fillMaxWidth()
                .height(190.dp)
        )
        Spacer(Modifier.height(4.dp))
        Text(
            text = detail,
            style = MaterialTheme.typography.bodyMedium,
            color = JarvisColors.TextSecondary,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis
        )
    }
}
