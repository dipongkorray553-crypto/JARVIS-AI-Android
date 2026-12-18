package com.jarvisai.assistant.ui.components

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.animateFloatAsState
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.animation.animateContentSize
import androidx.compose.foundation.BorderStroke
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.sizeIn
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.GenericShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.ArrowBack
import androidx.compose.material.icons.filled.Chat
import androidx.compose.material.icons.filled.EditNote
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.MoreHoriz
import androidx.compose.material.icons.filled.PhotoCamera
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material.icons.filled.Tune
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Button
import androidx.compose.material3.ButtonDefaults
import androidx.compose.material3.Card
import androidx.compose.material3.CardDefaults
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.OutlinedButton
import androidx.compose.material3.Surface
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.drawscope.DrawScope
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.rotate
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.jarvisai.assistant.R
import com.jarvisai.assistant.automation.PendingSensitiveAction
import com.jarvisai.assistant.data.preferences.AssistantAvatarMode
import com.jarvisai.assistant.navigation.JarvisRoutes
import com.jarvisai.assistant.ui.theme.JarvisColors

// Orb state type lives next to the shared state bus so Compose and the overlay agree.
typealias OrbState = OrbVisualState

@Composable
fun JarvisHudBackground(
    modifier: Modifier = Modifier,
    content: @Composable () -> Unit
) {
    Box(
        modifier = modifier
            .animateContentSize()
            .fillMaxSize()
            .background(JarvisColors.Obsidian)
    ) {
        Image(
            painter = painterResource(R.drawable.jarvis_bg_dark),
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier
                .fillMaxSize()
                .alpha(0.45f)
        )
        // Static circuit grid shared by every screen (cheap, battery-friendly).
        Canvas(modifier = Modifier.fillMaxSize()) {
            val spacing = 44.dp.toPx()
            var x = 0f
            while (x <= size.width) {
                drawLine(
                    color = JarvisColors.CircuitGrid.copy(alpha = 0.55f),
                    start = androidx.compose.ui.geometry.Offset(x, 0f),
                    end = androidx.compose.ui.geometry.Offset(x, size.height),
                    strokeWidth = 1f
                )
                x += spacing
            }
            var y = 0f
            while (y <= size.height) {
                drawLine(
                    color = JarvisColors.CircuitGrid.copy(alpha = 0.55f),
                    start = androidx.compose.ui.geometry.Offset(0f, y),
                    end = androidx.compose.ui.geometry.Offset(size.width, y),
                    strokeWidth = 1f
                )
                y += spacing
            }
        }
        content()
    }
}

@Composable
fun JarvisReactorOrb(
    size: Dp = 210.dp,
    isActive: Boolean = false,
    rmsLevel: Float = 0f,
    onClick: (() -> Unit)? = null,
    state: OrbVisualState? = null,
    lowPower: Boolean = false
) {
    val visualState = state ?: if (isActive) OrbVisualState.LISTENING else OrbVisualState.IDLE
    val infiniteTransition = rememberInfiniteTransition(label = "orb_spin")
    val rotation by infiniteTransition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(
                durationMillis = if (lowPower) 14000 else when (visualState) {
                    OrbVisualState.PROCESSING -> 950
                    OrbVisualState.REASONING -> 1600
                    OrbVisualState.THINKING -> 2100
                    OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> 1800
                    OrbVisualState.LISTENING -> 2800
                    OrbVisualState.WAKE_WORD -> 3400
                    OrbVisualState.OFFLINE -> 16000
                    OrbVisualState.ERROR -> 8000
                    else -> 9000
                },
                easing = LinearEasing
            ),
            repeatMode = RepeatMode.Restart
        ),
        label = "ring_rotation"
    )
    val breath by infiniteTransition.animateFloat(
        initialValue = 0.94f,
        targetValue = 1.06f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (lowPower) 2600 else 1500, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "breathing_glow"
    )
    val pulseScale by animateFloatAsState(
        targetValue = when (visualState) {
            OrbVisualState.LISTENING -> 1f + rmsLevel * 0.18f
            OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> 1.03f + (breath - 0.94f) * 0.4f
            OrbVisualState.THINKING -> 1.02f + (breath - 0.94f) * 0.28f
            OrbVisualState.REASONING -> 1.02f + (breath - 0.94f) * 0.42f
            OrbVisualState.PROCESSING -> 1.02f + (breath - 0.94f) * 0.5f
            OrbVisualState.WAKE_WORD -> 1f + (breath - 0.94f) * 0.18f
            OrbVisualState.OFFLINE -> 0.98f
            OrbVisualState.ERROR -> 1.03f
            OrbVisualState.STOPPED -> 0.98f
            else -> breath
        },
        animationSpec = tween(140),
        label = "orb_pulse"
    )

    val coreColors = when (visualState) {
        OrbVisualState.ERROR -> listOf(Color(0xFFFFB15C), JarvisColors.WarningAmber, Color.Transparent)
        OrbVisualState.OFFLINE -> listOf(Color(0xFF6B93B7), Color(0xFF294766), Color.Transparent)
        OrbVisualState.STOPPED -> listOf(JarvisColors.TextSecondary, JarvisColors.CardBorder, Color.Transparent)
        else -> listOf(Color.White, JarvisColors.NeonCyan, JarvisColors.ElectricPurple, Color.Transparent)
    }
    val ringColors = when (visualState) {
        OrbVisualState.ERROR -> listOf(Color(0xFFFF9B45), JarvisColors.WarningAmber, Color.Transparent, Color(0xFFFF9B45))
        OrbVisualState.OFFLINE -> listOf(Color(0xFF5B9DCE), Color(0xFF18324E), Color.Transparent)
        OrbVisualState.STOPPED -> listOf(JarvisColors.TextSecondary, JarvisColors.CardBorder, Color.Transparent)
        else -> listOf(JarvisColors.NeonCyan, Color(0xFF2979FF), JarvisColors.ElectricPurple, Color.Transparent, JarvisColors.NeonCyan)
    }

    Box(
        modifier = Modifier
            .size(size)
            .scale(pulseScale)
            .clip(CircleShape)
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        contentAlignment = Alignment.Center
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = androidx.compose.ui.geometry.Offset(this.size.width / 2f, this.size.height / 2f)
            val radius = minOf(this.size.width, this.size.height) / 2f

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColors[0].copy(alpha = 0.28f), coreColors[1].copy(alpha = 0.08f), Color.Transparent),
                    center = center,
                    radius = radius * 1.25f
                ),
                radius = radius * 1.25f,
                center = center
            )

            rotate(rotation) {
                drawArc(
                    brush = Brush.sweepGradient(ringColors),
                    startAngle = 0f,
                    sweepAngle = 290f,
                    useCenter = false,
                    style = Stroke(width = 4.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            rotate(-rotation * 1.4f) {
                val inset = radius * 0.13f
                drawArc(
                    brush = Brush.sweepGradient(ringColors.reversed()),
                    startAngle = 45f,
                    sweepAngle = 230f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(
                        this.size.width - inset * 2,
                        this.size.height - inset * 2
                    ),
                    style = Stroke(width = 2.5.dp.toPx(), cap = StrokeCap.Round)
                )
            }
            rotate(rotation * 0.65f) {
                val inset = radius * 0.27f
                drawArc(
                    brush = Brush.sweepGradient(listOf(JarvisColors.NeonCyan, Color.Transparent, Color(0xFF2979FF))),
                    startAngle = 120f,
                    sweepAngle = 180f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(inset, inset),
                    size = androidx.compose.ui.geometry.Size(
                        this.size.width - inset * 2,
                        this.size.height - inset * 2
                    ),
                    style = Stroke(width = 1.7.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            if (!lowPower || visualState == OrbVisualState.LISTENING || visualState == OrbVisualState.SPEAKING || visualState == OrbVisualState.RESPONDING) {
                val particleCount = if (lowPower) 6 else 14
                repeat(particleCount) { index ->
                    val angleRad = Math.toRadians((index * 360f / particleCount).toDouble() + rotation.toDouble() * 1.15).toFloat()
                    val orbit = radius * (0.84f + 0.05f * kotlin.math.sin(rotation * 0.03f + index))
                    val particle = androidx.compose.ui.geometry.Offset(
                        center.x + kotlin.math.cos(angleRad) * orbit,
                        center.y + kotlin.math.sin(angleRad) * orbit
                    )
                    drawCircle(
                        color = ringColors[index % ringColors.size].copy(alpha = if (visualState == OrbVisualState.STOPPED) 0.25f else 0.8f),
                        radius = (if (lowPower) 1.4f else 2.2f).dp.toPx(),
                        center = particle
                    )
                }

                val waveStrength = when (visualState) {
                    OrbVisualState.LISTENING -> 0.25f + rmsLevel * 0.75f
                    OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> 0.35f + 0.35f * kotlin.math.abs(kotlin.math.sin(rotation * 0.08f))
                    OrbVisualState.PROCESSING -> 0.48f
                    OrbVisualState.REASONING -> 0.44f
                    OrbVisualState.WAKE_WORD -> 0.28f
                    OrbVisualState.THINKING -> 0.32f
                    else -> 0.08f
                }
                if (waveStrength > 0.1f) {
                    repeat(28) { index ->
                        val angleRad = Math.toRadians((index * (360f / 28f)).toDouble()).toFloat()
                        val wave = 0.6f + 0.4f * kotlin.math.sin(index * 0.8f + rotation * 0.07f)
                        val inner = radius * 0.62f
                        val outer = inner + radius * 0.16f * waveStrength * wave
                        drawLine(
                            color = ringColors[index % ringColors.size].copy(alpha = 0.55f),
                            start = androidx.compose.ui.geometry.Offset(
                                center.x + kotlin.math.cos(angleRad) * inner,
                                center.y + kotlin.math.sin(angleRad) * inner
                            ),
                            end = androidx.compose.ui.geometry.Offset(
                                center.x + kotlin.math.cos(angleRad) * outer,
                                center.y + kotlin.math.sin(angleRad) * outer
                            ),
                            strokeWidth = 1.6.dp.toPx(),
                            cap = StrokeCap.Round
                        )
                    }
                }
            }

            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(coreColors[0], coreColors[1], Color.Transparent),
                    center = center,
                    radius = radius * 0.42f
                ),
                radius = radius * 0.42f,
                center = center
            )
            if (visualState == OrbVisualState.ERROR) {
                val d = radius * 0.16f
                drawLine(JarvisColors.DangerRed, androidx.compose.ui.geometry.Offset(center.x - d, center.y - d), androidx.compose.ui.geometry.Offset(center.x + d, center.y + d), 3.dp.toPx())
                drawLine(JarvisColors.DangerRed, androidx.compose.ui.geometry.Offset(center.x + d, center.y - d), androidx.compose.ui.geometry.Offset(center.x - d, center.y + d), 3.dp.toPx())
            }
        }

        Image(
            painter = painterResource(R.drawable.jarvis_orb),
            contentDescription = "JARVIS Holographic Orb — ${visualState.name.lowercase()}",
            contentScale = ContentScale.Fit,
            modifier = Modifier
                .size(size * 0.72f)
                .alpha(when (visualState) {
                    OrbVisualState.STOPPED -> 0.35f
                    OrbVisualState.OFFLINE -> 0.48f
                    OrbVisualState.ERROR -> 0.72f
                    else -> 0.85f
                })
                .clip(CircleShape)
        )
    }
}

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    borderColor: Color = JarvisColors.CardBorder,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier),
        shape = RoundedCornerShape(18.dp),
        colors = CardDefaults.cardColors(containerColor = JarvisColors.GlassSurface),
        border = BorderStroke(1.dp, borderColor)
    ) {
        Column(
            modifier = Modifier.padding(16.dp),
            content = content
        )
    }
}

@Composable
fun JarvisTopBar(
    title: String,
    subtitle: String? = null,
    onBack: (() -> Unit)? = null,
    trailing: @Composable (() -> Unit)? = null
) {
    Row(
        modifier = Modifier
            .fillMaxWidth()
            .padding(horizontal = 12.dp, vertical = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (onBack != null) {
            IconButton(onClick = onBack) {
                Icon(
                    imageVector = Icons.AutoMirrored.Filled.ArrowBack,
                    contentDescription = "Back",
                    tint = JarvisColors.NeonCyan
                )
            }
        } else {
            Image(
                painter = painterResource(R.drawable.jarvis_logo),
                contentDescription = "JARVIS Logo",
                modifier = Modifier
                    .size(34.dp)
                    .padding(end = 4.dp)
            )
            Spacer(Modifier.width(8.dp))
        }

        Column(modifier = Modifier.weight(1f)) {
            Text(
                text = title,
                style = MaterialTheme.typography.titleMedium,
                fontWeight = FontWeight.Bold,
                color = JarvisColors.TextPrimary
            )
            if (!subtitle.isNullOrBlank()) {
                Text(
                    text = subtitle,
                    style = MaterialTheme.typography.labelMedium,
                    fontSize = 10.sp
                )
            }
        }

        if (trailing != null) {
            trailing()
        }
    }
}

@Composable
fun StatusPill(
    label: String,
    active: Boolean,
    modifier: Modifier = Modifier
) {
    val bg = if (active) JarvisColors.SuccessGreen.copy(alpha = 0.16f) else JarvisColors.WarningAmber.copy(alpha = 0.16f)
    val fg = if (active) JarvisColors.SuccessGreen else JarvisColors.WarningAmber
    Surface(
        modifier = modifier,
        color = bg,
        shape = RoundedCornerShape(50),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.5f))
    ) {
        Text(
            text = label,
            color = fg,
            fontSize = 11.sp,
            fontWeight = FontWeight.SemiBold,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        )
    }
}

@Composable
fun SensitiveActionDialog(
    action: PendingSensitiveAction,
    onConfirm: () -> Unit,
    onDismiss: () -> Unit
) {
    val (title, body) = when (action) {
        is PendingSensitiveAction.Call ->
            "Confirm Phone Call" to "JARVIS requests confirmation before calling \"${action.target}\". Proceed?"
        is PendingSensitiveAction.Sms ->
            "Confirm SMS Composer" to "Open SMS composer to \"${action.recipient}\" with message:\n\"${action.body}\"?"
        is PendingSensitiveAction.WhatsAppVideoCall ->
            "Confirm WhatsApp Video Call" to "Open WhatsApp for a video call to \"${action.target}\"? JARVIS will open the chat; tap the video-call button to start it."
        is PendingSensitiveAction.WhatsAppMessage ->
            "Review WhatsApp Message" to "Prepare a message for \"${action.target}\"? Check the contact and message in WhatsApp, then tap Send there.\n\n${action.body}"
    }
    AlertDialog(
        onDismissRequest = onDismiss,
        containerColor = JarvisColors.SurfaceDark,
        title = { Text(title, color = JarvisColors.NeonCyan) },
        text = { Text(body, color = JarvisColors.TextPrimary) },
        confirmButton = {
            Button(
                onClick = onConfirm,
                colors = ButtonDefaults.buttonColors(containerColor = JarvisColors.NeonCyan, contentColor = JarvisColors.Obsidian)
            ) {
                Text(if (action is PendingSensitiveAction.WhatsAppMessage) "Prepare draft" else "Confirm")
            }
        },
        dismissButton = {
            OutlinedButton(onClick = onDismiss) {
                Text("Cancel", color = JarvisColors.TextSecondary)
            }
        }
    )
}

/** -------------------------------------------------------------------------- */
/**  NEW DESIGN SYSTEM – AI COMMAND CENTER                                     */
/** -------------------------------------------------------------------------- */

/**
 * Animated circuit-board grid background. Faint cyan grid lines with a slow
 * breathing glow; low-power mode reduces animation cost.
 */
@Composable
fun CircuitGridBackground(
    modifier: Modifier = Modifier,
    lowPower: Boolean = false
) {
    val pulse by animateFloatAsState(
        targetValue = if (lowPower) 0.15f else 0.45f,
        animationSpec = tween(
            durationMillis = if (lowPower) 6000 else 3000,
            easing = androidx.compose.animation.core.LinearOutSlowInEasing
        ),
        label = "circuit_pulse"
    )
    Box(
        modifier = modifier
            .fillMaxSize()
            .background(JarvisColors.Obsidian)
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val width = size.width
            val height = size.height
            val spacing = 40f
            val strokeWidth = 1f

            // Vertical grid lines
            var x = 0f
            while (x <= width) {
                drawLine(
                    color = JarvisColors.CircuitGrid.copy(alpha = pulse),
                    start = androidx.compose.ui.geometry.Offset(x, 0f),
                    end = androidx.compose.ui.geometry.Offset(x, height),
                    strokeWidth = strokeWidth
                )
                x += spacing
            }
            // Horizontal grid lines
            var y = 0f
            while (y <= height) {
                drawLine(
                    color = JarvisColors.CircuitGrid.copy(alpha = pulse),
                    start = androidx.compose.ui.geometry.Offset(0f, y),
                    end = androidx.compose.ui.geometry.Offset(width, y),
                    strokeWidth = strokeWidth
                )
                y += spacing
            }

            // Faint luminous crosshair at center for the AI Core anchor
            val cx = width / 2f
            val cy = height / 2f
            drawLine(
                color = JarvisColors.CircuitGlow.copy(alpha = pulse * 0.6f),
                start = androidx.compose.ui.geometry.Offset(cx - 60f, cy),
                end = androidx.compose.ui.geometry.Offset(cx + 60f, cy),
                strokeWidth = 1.5f
            )
            drawLine(
                color = JarvisColors.CircuitGlow.copy(alpha = pulse * 0.6f),
                start = androidx.compose.ui.geometry.Offset(cx, cy - 60f),
                end = androidx.compose.ui.geometry.Offset(cx, cy + 60f),
                strokeWidth = 1.5f
            )
        }
    }
}

/**
 * Premium glass-like panel with a thin luminous border. The border brightens
 * when [active] is true.
 */
@Composable
fun GlassPanel(
    modifier: Modifier = Modifier,
    borderColor: Color = JarvisColors.GlassBorder,
    active: Boolean = false,
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit
) {
    val border = if (active) JarvisColors.GlassBorderActive else borderColor
    Card(
        modifier = modifier
            .fillMaxWidth()
            .then(if (onClick != null) Modifier.clickable { onClick() } else Modifier)
            .border(BorderStroke(1.dp, border)),
        shape = androidx.compose.foundation.shape.RoundedCornerShape(16.dp),
        colors = CardDefaults.cardColors(containerColor = JarvisColors.GlassSurface)
    ) {
        Column(
            modifier = Modifier.padding(14.dp),
            content = content
        )
    }
}

/**
 * Status chip showing online/offline connection state honestly.
 */
@Composable
fun ConnectionStatusChip(
    hasInternet: Boolean,
    modifier: Modifier = Modifier
) {
    val active = hasInternet
    val bg = if (active) JarvisColors.StatusOnline.copy(alpha = 0.16f) else JarvisColors.StatusOffline.copy(alpha = 0.16f)
    val fg = if (active) JarvisColors.StatusOnline else JarvisColors.StatusOffline
    Surface(
        modifier = modifier,
        color = bg,
        shape = androidx.compose.foundation.shape.RoundedCornerShape(20.dp),
        border = BorderStroke(1.dp, fg.copy(alpha = 0.5f))
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 4.dp)
        ) {
            androidx.compose.foundation.Canvas(Modifier.size(6.dp)) {
                drawCircle(if (active) fg else fg, radius = 3.dp.toPx())
            }
            Spacer(Modifier.width(6.dp))
            Text(
                text = connectionStatusLabel(hasInternet),
                color = fg,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1
            )
        }
    }
}

/**
 * A single connected module node. Tapping navigates to its route.
 * The [accent] color drives the neon border and connector-line glow.
 */
@Composable
fun ModuleNode(
    title: String,
    icon: ImageVector,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    active: Boolean = false
) {
    val pulse by animateFloatAsState(
        targetValue = if (active) 1f else 0.5f,
        animationSpec = tween(1500),
        label = "module_pulse"
    )
    Box(
        modifier = modifier
            .size(120.dp)
            .clickable { onClick() },
        contentAlignment = Alignment.Center
    ) {
        Column(
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.Center
        ) {
            Box(
                modifier = Modifier
                    .size(44.dp)
                    .background(accent.copy(alpha = 0.15f * pulse))
                    .border(BorderStroke(1.dp, accent.copy(alpha = 0.8f * pulse)), CircleShape)
                    .clip(CircleShape)
            )
            Spacer(Modifier.height(8.dp))
            Text(
                text = title,
                color = JarvisColors.TextPrimary,
                fontSize = 11.sp,
                fontWeight = FontWeight.Medium,
                maxLines = 1,
                textAlign = TextAlign.Center
            )
        }
    }
}

/**
 * Draws a glowing connector line between two points in the [DrawScope].
 */
internal fun DrawScope.connectorLine(
    from: androidx.compose.ui.geometry.Offset,
    to: androidx.compose.ui.geometry.Offset,
    color: Color,
    pulse: Float,
    width: Float = 1.5f
) {
    drawLine(
        color = color.copy(alpha = 0.35f + 0.45f * pulse),
        start = from,
        end = to,
        strokeWidth = width,
        cap = StrokeCap.Round
    )
}

/**
 * Describes one connected module shown around the AI Core.
 */
data class DashboardModule(
    val id: String,
    val title: String,
    val icon: ImageVector,
    val route: String,
    val accent: Color
)

/**
 * Layout for the six connected module nodes arranged around the central AI Core.
 * Module nodes are placed in an arc to the left of the orb, with neon connector
 * lines drawn from each node toward the orb edge.
 */
@Composable
fun ConnectedModuleLayout(
    orbCenter: androidx.compose.ui.geometry.Offset,
    orbRadius: Float,
    modules: List<DashboardModule>,
    activeModule: String?,
    onModuleClick: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.fillMaxSize()
    ) {
        // Neon connector lines drawn behind the nodes
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = orbCenter.x
            val cy = orbCenter.y

            modules.forEachIndexed { index, module ->
                val angle = Math.toRadians(180.0 - index * 20.0).toFloat()
                val nodeDistance = orbRadius + 70f
                val nodeX = cx + kotlin.math.cos(angle) * nodeDistance
                val nodeY = cy + kotlin.math.sin(angle) * nodeDistance

                val edgeDistance = orbRadius + 8f
                val edgeX = cx + kotlin.math.cos(angle) * edgeDistance
                val edgeY = cy + kotlin.math.sin(angle) * edgeDistance

                val pulse = if (activeModule == module.id) 1f else 0.5f
                connectorLine(
                    from = androidx.compose.ui.geometry.Offset(nodeX, nodeY),
                    to = androidx.compose.ui.geometry.Offset(edgeX, edgeY),
                    color = module.accent,
                    pulse = pulse
                )
            }
        }

        // Module nodes positioned absolutely in an arc to the left of the orb
        modules.forEachIndexed { index, module ->
            val angle = Math.toRadians(180.0 - index * 20.0).toFloat()
            val nodeDistance = orbRadius + 70f
            val nodeX = orbCenter.x + kotlin.math.cos(angle) * nodeDistance
            val nodeY = orbCenter.y + kotlin.math.sin(angle) * nodeDistance

            Box(
                modifier = Modifier
                    .offset(x = (nodeX - 60f).dp, y = (nodeY - 60f).dp)
                    .size(120.dp),
                contentAlignment = Alignment.Center
            ) {
                ModuleNode(
                    title = module.title,
                    icon = module.icon,
                    accent = module.accent,
                    active = activeModule == module.id,
                    // Single real handler: ModuleNode owns the 120 dp click area,
                    // so there is no dead nested onClick and no double navigation.
                    onClick = { onModuleClick(module.id) }
                )
            }
        }
    }
}

/**
 * Compact navigation drawer launcher button. Opens the module drawer screen
 * for all secondary features not shown on the home dashboard.
 */
@Composable
fun ModuleLauncherButton(
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Box(
        modifier = modifier.size(52.dp),
        contentAlignment = Alignment.Center
    ) {
        Surface(
            color = JarvisColors.GlassSurface,
            shape = CircleShape,
            modifier = Modifier
                .size(48.dp)
                .border(BorderStroke(1.dp, JarvisColors.CardBorder))
                .clickable { onClick() }
        ) {
            Icon(
                imageVector = Icons.Default.MoreHoriz,
                contentDescription = "Open module launcher",
                tint = JarvisColors.NeonCyan,
                modifier = Modifier.size(24.dp)
            )
        }
    }
}

/** A single transcript message bubble in the Live Transcript panel. */
@Composable
fun TranscriptMessage(
    sender: String,
    text: String,
    isUser: Boolean,
    accent: Color,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier) {
        Text(
            text = if (isUser) "YOU" else "JARVIS",
            style = MaterialTheme.typography.labelMedium,
            color = if (isUser) accent else JarvisColors.NeonCyan,
            fontWeight = FontWeight.Bold
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = text,
            style = MaterialTheme.typography.bodyMedium,
            color = JarvisColors.TextPrimary,
            maxLines = 3
        )
    }
}

/** Stop AI button – interrupts TTS and clears listening state. */
@Composable
fun StopAiButton(
    onClick: () -> Unit,
    isActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    Button(
        onClick = onClick,
        colors = ButtonDefaults.buttonColors(
            containerColor = if (isActive) JarvisColors.DangerRed else JarvisColors.CardBorder,
            contentColor = if (isActive) JarvisColors.Obsidian else JarvisColors.TextSecondary
        ),
        modifier = modifier
    ) {
        Row(
            verticalAlignment = Alignment.CenterVertically,
            horizontalArrangement = Arrangement.Center
        ) {
            Icon(
                imageVector = Icons.Default.Stop,
                contentDescription = "Stop AI",
                tint = if (isActive) JarvisColors.Obsidian else JarvisColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(6.dp))
            Text(
                text = "STOP AI",
                color = if (isActive) JarvisColors.Obsidian else JarvisColors.TextSecondary,
                fontWeight = FontWeight.Bold,
                fontSize = 11.sp
            )
        }
    }
}

/** Simple feature tile used by the secondary module launcher screen. */
data class DashboardTile(
    val title: String,
    val subtitle: String,
    val icon: ImageVector,
    val route: String,
    val accent: Color = JarvisColors.NeonCyan
)

/** -------------------------------------------------------------------------- */
/**  AI CORE – dominant holographic orb driven only by real OrbStateBus state  */
/** -------------------------------------------------------------------------- */

/** Conversational expression states derived only from real app signals. */
enum class AvatarExpression {
    IDLE,
    LISTENING,
    THINKING,
    CURIOUS,
    SPEAKING,
    HAPPY_STYLE,
    CONFUSED,
    WARNING,
    ERROR,
    VISION_ACTIVE,
    PROCESSING
}

/**
 * Maps real orb/conversation state to an avatar expression. HAPPY_STYLE and
 * CONFUSED are part of the vocabulary but are never triggered without a real
 * sentiment signal, so they are not produced here.
 */
fun expressionFor(state: OrbVisualState, followUpActive: Boolean = false): AvatarExpression = when (state) {
    OrbVisualState.ERROR -> AvatarExpression.ERROR
    OrbVisualState.OFFLINE -> AvatarExpression.WARNING
    OrbVisualState.LISTENING -> if (followUpActive) AvatarExpression.CURIOUS else AvatarExpression.LISTENING
    OrbVisualState.WAKE_WORD -> AvatarExpression.CURIOUS
    OrbVisualState.THINKING, OrbVisualState.REASONING -> AvatarExpression.THINKING
    OrbVisualState.PROCESSING, OrbVisualState.ANALYZING -> AvatarExpression.PROCESSING
    OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> AvatarExpression.SPEAKING
    OrbVisualState.VISION -> AvatarExpression.VISION_ACTIVE
    OrbVisualState.STOPPED, OrbVisualState.IDLE ->
        if (followUpActive) AvatarExpression.CURIOUS else AvatarExpression.IDLE
}

/** Single source for the core status wording so every indicator agrees. */
fun coreStatusLabel(state: OrbVisualState): String = when (state) {
    OrbVisualState.IDLE -> "IDLE"
    OrbVisualState.LISTENING -> "LISTENING"
    OrbVisualState.THINKING -> "THINKING"
    OrbVisualState.PROCESSING -> "PROCESSING"
    OrbVisualState.REASONING -> "REASONING"
    OrbVisualState.RESPONDING -> "RESPONDING"
    OrbVisualState.SPEAKING -> "SPEAKING"
    OrbVisualState.VISION -> "VISION"
    OrbVisualState.ANALYZING -> "ANALYZING"
    OrbVisualState.WAKE_WORD -> "WAKE WORD"
    OrbVisualState.OFFLINE -> "OFFLINE"
    OrbVisualState.ERROR -> "ERROR"
    OrbVisualState.STOPPED -> "STOPPED"
}

/** Connection wording is derived only from the real validated-internet flow. */
fun connectionStatusLabel(hasInternet: Boolean): String =
    if (hasInternet) "ONLINE" else "OFFLINE"

/** Accent color for a core state. ERROR is amber so it never reads as idle. */
fun coreAccentColor(state: OrbVisualState): Color = when (state) {
    OrbVisualState.ERROR -> Color(0xFFFF9B45)
    OrbVisualState.OFFLINE, OrbVisualState.STOPPED -> Color(0xFF6B9AC4)
    OrbVisualState.REASONING -> Color(0xFFB18CFF)
    OrbVisualState.PROCESSING, OrbVisualState.THINKING -> Color(0xFF39A7FF)
    else -> JarvisColors.NeonCyan
}

/** Segment label for an avatar mode. */
fun avatarModeLabel(mode: AssistantAvatarMode): String = when (mode) {
    AssistantAvatarMode.ORB -> "Orb"
    AssistantAvatarMode.FEMALE -> "Female"
    AssistantAvatarMode.MALE -> "Male"
}

/**
 * Procedural glowing bust hologram for the Female/Male avatar modes.
 * Pure Canvas paths: translucent filled silhouette, luminous stroke pass,
 * hair strands that sway with the core rotation, and serene line features.
 * Gender cues come from hair length/shape, jaw width and shoulder spread.
 */
private fun DrawScope.drawHologramBust(
    female: Boolean,
    accent: Color,
    sway: Float,
    expression: AvatarExpression,
    mouthOpen: Float
) {
    val cx = size.width / 2f
    val cy = size.height / 2f
    fun p(x: Float, y: Float) = androidx.compose.ui.geometry.Offset(
        cx + (x - 0.5f) * size.width * 0.94f,
        cy + (y - 0.5f) * size.height * 0.94f
    )
    val glowBrush = Brush.linearGradient(
        colors = listOf(Color.White.copy(alpha = 0.95f), accent),
        start = p(0.5f, 0.15f),
        end = p(0.5f, 0.95f)
    )

    fun buildPath(): androidx.compose.ui.graphics.Path {
        val path = androidx.compose.ui.graphics.Path()
        if (female) {
            // Outer flowing hair and shoulders silhouette
            path.moveTo(p(0.50f, 0.15f).x, p(0.50f, 0.15f).y)
            path.cubicTo(p(0.37f, 0.15f).x, p(0.37f, 0.15f).y, p(0.305f, 0.27f).x, p(0.305f, 0.27f).y, p(0.315f, 0.45f).x, p(0.315f, 0.45f).y)
            path.cubicTo(p(0.325f, 0.57f).x, p(0.325f, 0.57f).y, p(0.29f, 0.69f).x, p(0.29f, 0.69f).y, p(0.315f, 0.82f).x, p(0.315f, 0.82f).y)
            path.cubicTo(p(0.28f, 0.90f).x, p(0.28f, 0.90f).y, p(0.22f, 0.93f).x, p(0.22f, 0.93f).y, p(0.20f, 0.97f).x, p(0.20f, 0.97f).y)
            path.quadraticBezierTo(p(0.50f, 1.02f).x, p(0.50f, 1.02f).y, p(0.80f, 0.97f).x, p(0.80f, 0.97f).y)
            path.cubicTo(p(0.78f, 0.93f).x, p(0.78f, 0.93f).y, p(0.72f, 0.90f).x, p(0.72f, 0.90f).y, p(0.685f, 0.82f).x, p(0.685f, 0.82f).y)
            path.cubicTo(p(0.71f, 0.69f).x, p(0.71f, 0.69f).y, p(0.675f, 0.57f).x, p(0.675f, 0.57f).y, p(0.685f, 0.45f).x, p(0.685f, 0.45f).y)
            path.cubicTo(p(0.695f, 0.27f).x, p(0.695f, 0.27f).y, p(0.63f, 0.15f).x, p(0.63f, 0.15f).y, p(0.50f, 0.15f).x, p(0.50f, 0.15f).y)
            path.close()
        } else {
            // Shorter hair silhouette with broader shoulders
            path.moveTo(p(0.50f, 0.17f).x, p(0.50f, 0.17f).y)
            path.cubicTo(p(0.40f, 0.17f).x, p(0.40f, 0.17f).y, p(0.365f, 0.28f).x, p(0.365f, 0.28f).y, p(0.385f, 0.42f).x, p(0.385f, 0.42f).y)
            path.lineTo(p(0.405f, 0.56f).x, p(0.405f, 0.56f).y)
            path.cubicTo(p(0.33f, 0.70f).x, p(0.33f, 0.70f).y, p(0.20f, 0.82f).x, p(0.20f, 0.82f).y, p(0.16f, 0.97f).x, p(0.16f, 0.97f).y)
            path.quadraticBezierTo(p(0.50f, 1.02f).x, p(0.50f, 1.02f).y, p(0.84f, 0.97f).x, p(0.84f, 0.97f).y)
            path.cubicTo(p(0.80f, 0.82f).x, p(0.80f, 0.82f).y, p(0.67f, 0.70f).x, p(0.67f, 0.70f).y, p(0.595f, 0.56f).x, p(0.595f, 0.56f).y)
            path.lineTo(p(0.615f, 0.42f).x, p(0.615f, 0.42f).y)
            path.cubicTo(p(0.635f, 0.28f).x, p(0.635f, 0.28f).y, p(0.60f, 0.17f).x, p(0.60f, 0.17f).y, p(0.50f, 0.17f).x, p(0.50f, 0.17f).y)
            path.close()
        }
        return path
    }

    val silhouette = buildPath()
    // Translucent fill, wide glow stroke, then crisp luminous stroke.
    drawPath(silhouette, color = accent.copy(alpha = 0.10f))
    drawPath(silhouette, color = accent.copy(alpha = 0.18f), style = Stroke(width = 6.dp.toPx(), cap = StrokeCap.Round))
    drawPath(silhouette, brush = glowBrush, style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round))

    val featureAlpha = 0.85f
    val browWidth = if (female) 1.4.dp.toPx() else 2.2.dp.toPx()
    // Expression-driven brows: curious/thinking raise, warning/error angle inward.
    val leftBrowY = when (expression) {
        AvatarExpression.CURIOUS, AvatarExpression.THINKING -> 0.424f
        AvatarExpression.WARNING, AvatarExpression.ERROR -> 0.448f
        else -> 0.44f
    }
    val rightBrowY = when (expression) {
        AvatarExpression.THINKING -> 0.44f
        AvatarExpression.WARNING, AvatarExpression.ERROR -> 0.448f
        else -> 0.44f
    }
    drawLine(Color.White.copy(alpha = featureAlpha), p(0.435f, leftBrowY), p(0.475f, leftBrowY - 0.008f), browWidth, StrokeCap.Round)
    drawLine(Color.White.copy(alpha = featureAlpha), p(0.525f, rightBrowY - 0.008f), p(0.565f, rightBrowY), browWidth, StrokeCap.Round)
    // Serene eyes; thinking gaze drops slightly, listening/curious gaze lifts.
    val eyeDY = when (expression) {
        AvatarExpression.THINKING, AvatarExpression.PROCESSING -> 0.008f
        AvatarExpression.LISTENING, AvatarExpression.CURIOUS -> -0.004f
        else -> 0f
    }
    drawArc(Color.White.copy(alpha = featureAlpha), 20f, 140f, false, topLeft = p(0.43f, 0.455f + eyeDY), size = androidx.compose.ui.geometry.Size(size.width * 0.045f, size.height * 0.05f), style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
    drawArc(Color.White.copy(alpha = featureAlpha), 20f, 140f, false, topLeft = p(0.52f, 0.455f + eyeDY), size = androidx.compose.ui.geometry.Size(size.width * 0.045f, size.height * 0.05f), style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round))
    // Nose hint
    drawLine(Color.White.copy(alpha = 0.6f), p(0.50f, 0.49f), p(0.497f, 0.555f), 1.3.dp.toPx(), StrokeCap.Round)
    // Mouth: lip-sync oval while speaking, wider smile for happy style, flat when confused.
    when (expression) {
        AvatarExpression.SPEAKING -> {
            val open = mouthOpen.coerceIn(0f, 1f)
            drawOval(
                color = Color.White.copy(alpha = featureAlpha),
                topLeft = p(0.474f, 0.598f - 0.02f * open),
                size = androidx.compose.ui.geometry.Size(size.width * 0.052f, size.height * (0.018f + 0.045f * open)),
                style = Stroke(width = 1.5.dp.toPx())
            )
        }
        AvatarExpression.HAPPY_STYLE -> drawArc(
            Color.White.copy(alpha = featureAlpha), 15f, 150f, false,
            topLeft = p(0.468f, 0.572f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.064f, size.height * 0.07f),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        )
        AvatarExpression.CONFUSED -> drawLine(
            Color.White.copy(alpha = featureAlpha),
            p(0.475f, 0.612f), p(0.525f, 0.606f), 1.5.dp.toPx(), StrokeCap.Round
        )
        else -> drawArc(
            Color.White.copy(alpha = featureAlpha), 15f, 150f, false,
            topLeft = p(0.472f, 0.585f),
            size = androidx.compose.ui.geometry.Size(size.width * 0.056f, size.height * 0.045f),
            style = Stroke(width = 1.5.dp.toPx(), cap = StrokeCap.Round)
        )
    }

    // Hair strands sway gently with the core rotation.
    val strandCount = if (female) 5 else 3
    repeat(strandCount) { index ->
        val side = if (index % 2 == 0) -1f else 1f
        val depth = (index / 2).toFloat()
        val startX = 0.5f + side * (0.05f + depth * 0.035f)
        val startY = if (female) 0.20f else 0.22f
        val endX = 0.5f + side * (if (female) 0.17f + depth * 0.02f else 0.11f) + sway * side * 0.012f
        val endY = if (female) 0.80f - depth * 0.07f else 0.42f
        val ctrlX = 0.5f + side * (if (female) 0.20f else 0.13f)
        val strand = androidx.compose.ui.graphics.Path().apply {
            moveTo(p(startX, startY).x, p(startX, startY).y)
            quadraticBezierTo(p(ctrlX, 0.48f).x, p(ctrlX, 0.48f).y, p(endX, endY).x, p(endX, endY).y)
        }
        drawPath(strand, color = accent.copy(alpha = 0.55f), style = Stroke(width = 1.4.dp.toPx(), cap = StrokeCap.Round))
    }
}

/**
 * Pure-Canvas holographic AI core: rotating segmented rings, orbit particles,
 * radial waveform bars and a breathing center driven by the real orb state and
 * microphone RMS level. No raster image is used, so the core is never a static
 * picture inside a card. Low-power mode slows rotation and drops particles.
 */
@Composable
fun JarvisAiCore(
    state: OrbVisualState,
    rmsLevel: Float,
    lowPower: Boolean,
    avatarMode: AssistantAvatarMode = AssistantAvatarMode.ORB,
    followUpActive: Boolean = false,
    modifier: Modifier = Modifier
) {
    val transition = rememberInfiniteTransition(label = "ai_core")
    val rotationDuration = when {
        lowPower -> 16_000
        state == OrbVisualState.PROCESSING ||
            state == OrbVisualState.REASONING ||
            state == OrbVisualState.ANALYZING -> 1_600
        state == OrbVisualState.LISTENING ||
            state == OrbVisualState.SPEAKING ||
            state == OrbVisualState.RESPONDING ||
            state == OrbVisualState.THINKING -> 3_200
        state == OrbVisualState.OFFLINE || state == OrbVisualState.STOPPED -> 24_000
        else -> 7_000
    }
    val rotation by transition.animateFloat(
        initialValue = 0f,
        targetValue = 360f,
        animationSpec = infiniteRepeatable(
            animation = tween(durationMillis = rotationDuration, easing = LinearEasing),
            repeatMode = RepeatMode.Restart
        ),
        label = "core_rotation"
    )
    val breath by transition.animateFloat(
        initialValue = 0.92f,
        targetValue = 1.08f,
        animationSpec = infiniteRepeatable(
            animation = tween(if (lowPower) 3_000 else 1_600, easing = LinearEasing),
            repeatMode = RepeatMode.Reverse
        ),
        label = "core_breath"
    )
    val accent = coreAccentColor(state)

    Box(
        modifier = modifier.semantics {
            contentDescription = "JARVIS AI core, ${state.name.lowercase()}"
        }
    ) {
        Canvas(modifier = Modifier.fillMaxSize()) {
            val center = androidx.compose.ui.geometry.Offset(size.width / 2f, size.height / 2f)
            val radius = minOf(size.width, size.height) / 2f

            // Outer aura
            drawCircle(
                brush = Brush.radialGradient(
                    colors = listOf(
                        accent.copy(alpha = 0.30f),
                        accent.copy(alpha = 0.08f),
                        Color.Transparent
                    ),
                    center = center,
                    radius = radius * 1.18f
                ),
                radius = radius * 1.18f,
                center = center
            )

            // Outer segmented ring
            rotate(rotation) {
                val r = radius * 0.94f
                drawArc(
                    brush = Brush.sweepGradient(
                        listOf(accent, Color.Transparent, accent.copy(alpha = 0.6f), Color.Transparent)
                    ),
                    startAngle = -90f,
                    sweepAngle = 300f,
                    useCenter = false,
                    topLeft = androidx.compose.ui.geometry.Offset(center.x - r, center.y - r),
                    size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                    style = Stroke(width = 3.dp.toPx(), cap = StrokeCap.Round)
                )
            }

            // Counter-rotating dashed ring
            rotate(-rotation * 1.35f) {
                val r = radius * 0.78f
                repeat(6) { segment ->
                    drawArc(
                        color = accent.copy(alpha = 0.55f),
                        startAngle = segment * 60f,
                        sweepAngle = 38f,
                        useCenter = false,
                        topLeft = androidx.compose.ui.geometry.Offset(center.x - r, center.y - r),
                        size = androidx.compose.ui.geometry.Size(r * 2f, r * 2f),
                        style = Stroke(width = 2.dp.toPx(), cap = StrokeCap.Round)
                    )
                }
            }

            // Orbit particles
            val particleCount = if (lowPower) 5 else 12
            repeat(particleCount) { index ->
                val angle = Math.toRadians(rotation.toDouble() + index * 360.0 / particleCount)
                val orbit = radius * (0.86f + 0.04f * kotlin.math.sin(rotation * 0.05f + index))
                drawCircle(
                    color = accent.copy(alpha = 0.85f),
                    radius = (if (lowPower) 1.6f else 2.4f).dp.toPx(),
                    center = androidx.compose.ui.geometry.Offset(
                        center.x + kotlin.math.cos(angle).toFloat() * orbit,
                        center.y + kotlin.math.sin(angle).toFloat() * orbit
                    )
                )
            }

            // Radial waveform bars fed by real microphone RMS while listening.
            val strength = when (state) {
                OrbVisualState.LISTENING -> 0.25f + rmsLevel.coerceIn(0f, 1f) * 0.75f
                OrbVisualState.SPEAKING, OrbVisualState.RESPONDING -> 0.5f
                OrbVisualState.PROCESSING, OrbVisualState.ANALYZING -> 0.45f
                OrbVisualState.REASONING -> 0.4f
                OrbVisualState.THINKING -> 0.3f
                OrbVisualState.ERROR -> 0.2f
                else -> 0.12f
            }
            if (strength > 0.13f) {
                repeat(36) { index ->
                    val angle = Math.toRadians((index * 10f).toDouble())
                    val wave = 0.6f + 0.4f * kotlin.math.sin(index * 0.9f + rotation * 0.12f)
                    val inner = radius * 0.58f
                    val outer = inner + radius * 0.2f * strength * wave.toFloat()
                    drawLine(
                        color = accent.copy(alpha = 0.55f),
                        start = androidx.compose.ui.geometry.Offset(
                            center.x + kotlin.math.cos(angle).toFloat() * inner,
                            center.y + kotlin.math.sin(angle).toFloat() * inner
                        ),
                        end = androidx.compose.ui.geometry.Offset(
                            center.x + kotlin.math.cos(angle).toFloat() * outer,
                            center.y + kotlin.math.sin(angle).toFloat() * outer
                        ),
                        strokeWidth = 1.6.dp.toPx(),
                        cap = StrokeCap.Round
                    )
                }
            }

            // Scanning sweep for vision/processing work
            if (state == OrbVisualState.VISION ||
                state == OrbVisualState.ANALYZING ||
                state == OrbVisualState.PROCESSING
            ) {
                rotate(rotation) {
                    drawLine(
                        color = accent.copy(alpha = 0.35f),
                        start = center,
                        end = androidx.compose.ui.geometry.Offset(center.x + radius * 0.92f, center.y),
                        strokeWidth = 1.5.dp.toPx()
                    )
                }
            }

            // Center: geometric orb core, or the selected holographic avatar bust.
            if (avatarMode == AssistantAvatarMode.ORB) {
                drawCircle(
                    brush = Brush.radialGradient(
                        colors = listOf(Color.White, accent, accent.copy(alpha = 0.15f), Color.Transparent),
                        center = center,
                        radius = radius * 0.46f * breath
                    ),
                    radius = radius * 0.46f * breath,
                    center = center
                )
                drawCircle(
                    color = Color.White.copy(alpha = 0.9f),
                    radius = radius * 0.13f * breath,
                    center = center
                )
            } else {
                val sway = kotlin.math.sin(Math.toRadians(rotation.toDouble())).toFloat()
                drawHologramBust(
                    female = avatarMode == AssistantAvatarMode.FEMALE,
                    accent = accent,
                    sway = sway,
                    expression = expressionFor(state, followUpActive),
                    mouthOpen = if (state == OrbVisualState.SPEAKING || state == OrbVisualState.RESPONDING) {
                        0.35f + 0.65f * rmsLevel.coerceIn(0f, 1f)
                    } else {
                        0f
                    }
                )
            }

            if (state == OrbVisualState.ERROR) {
                val d = radius * 0.15f
                drawLine(
                    JarvisColors.DangerRed,
                    androidx.compose.ui.geometry.Offset(center.x - d, center.y - d),
                    androidx.compose.ui.geometry.Offset(center.x + d, center.y + d),
                    3.dp.toPx()
                )
                drawLine(
                    JarvisColors.DangerRed,
                    androidx.compose.ui.geometry.Offset(center.x + d, center.y - d),
                    androidx.compose.ui.geometry.Offset(center.x - d, center.y + d),
                    3.dp.toPx()
                )
            }
        }
    }
}

/** Angled tag shape used by connected module chips. */
private val ModuleChipShape = GenericShape { size, _ ->
    val cut = size.width * 0.14f
    moveTo(0f, 0f)
    lineTo(size.width - cut, 0f)
    lineTo(size.width, size.height / 2f)
    lineTo(size.width - cut, size.height)
    lineTo(0f, size.height)
    close()
}

/** One connected module chip with its real status line. */
@Composable
private fun ModuleChip(
    module: DashboardModule,
    status: String,
    selected: Boolean,
    onClick: () -> Unit
) {
    Surface(
        onClick = onClick,
        shape = ModuleChipShape,
        color = module.accent.copy(alpha = if (selected) 0.22f else 0.12f),
        border = BorderStroke(1.dp, module.accent.copy(alpha = if (selected) 0.95f else 0.55f)),
        modifier = Modifier.fillMaxSize()
    ) {
        Row(
            modifier = Modifier
                .fillMaxSize()
                .padding(start = 10.dp, end = 18.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Icon(
                imageVector = module.icon,
                contentDescription = null,
                tint = module.accent,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.width(8.dp))
            Column(modifier = Modifier.weight(1f)) {
                Text(
                    text = module.title,
                    color = JarvisColors.TextPrimary,
                    fontSize = 11.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
                Text(
                    text = status,
                    color = JarvisColors.TextSecondary,
                    fontSize = 9.sp,
                    maxLines = 1
                )
            }
            Canvas(Modifier.size(7.dp)) {
                drawCircle(
                    color = module.accent.copy(alpha = if (selected) 1f else 0.5f),
                    radius = size.minDimension / 2f
                )
            }
        }
    }
}

/** Orb / Female / Male avatar selector shown above the AI core. */
@Composable
private fun AvatarModeSegment(
    mode: AssistantAvatarMode,
    onSelect: (AssistantAvatarMode) -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
        color = JarvisColors.GlassSurface,
        border = BorderStroke(1.dp, JarvisColors.GlassBorder),
        modifier = modifier.height(34.dp)
    ) {
        Row(
            modifier = Modifier.fillMaxHeight().padding(3.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            AssistantAvatarMode.entries.forEach { option ->
                val selected = option == mode
                Surface(
                    onClick = { onSelect(option) },
                    shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
                    color = if (selected) JarvisColors.NeonCyan.copy(alpha = 0.28f) else Color.Transparent,
                    modifier = Modifier.width(64.dp).fillMaxHeight()
                ) {
                    Box(contentAlignment = Alignment.Center) {
                        Text(
                            text = avatarModeLabel(option),
                            color = if (selected) JarvisColors.NeonCyan else JarvisColors.TextSecondary,
                            fontSize = 11.sp,
                            fontWeight = if (selected) FontWeight.Bold else FontWeight.Normal,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/**
 * The connected AI-core stage. All geometry is computed in Dp first and only
 * converted to pixels inside the Canvas, so connector lines, chips and the orb
 * always share one coordinate system on every screen density.
 */
@Composable
fun AiCoreStage(
    state: OrbVisualState,
    rmsLevel: Float,
    lowPower: Boolean,
    avatarMode: AssistantAvatarMode,
    onAvatarModeSelected: (AssistantAvatarMode) -> Unit,
    followUpActive: Boolean = false,
    modules: List<DashboardModule>,
    moduleStatuses: Map<String, String>,
    selectedModule: String?,
    onModuleClick: (String) -> Unit,
    onCoreClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    androidx.compose.foundation.layout.BoxWithConstraints(modifier = modifier.fillMaxSize()) {
        val stageWidth = maxWidth
        val stageHeight = maxHeight
        val compact = stageWidth < 340.dp
        val chipWidth = if (compact) 108.dp else 124.dp
        val chipHeight = 52.dp
        val chipGap = 14.dp
        val totalChipHeight = chipHeight * modules.size + chipGap * (modules.size - 1)
        val firstChipY = (stageHeight - totalChipHeight) / 2f
        val orbDiameter = minOf(stageWidth * 0.58f, stageHeight * 0.72f).coerceIn(180.dp, 252.dp)
        val orbCenterX = stageWidth * 0.69f
        val orbCenterY = stageHeight * 0.56f

        // Elbow connector lines from each chip to the orb edge.
        Canvas(modifier = Modifier.fillMaxSize()) {
            val cx = orbCenterX.toPx()
            val cy = orbCenterY.toPx()
            val r = (orbDiameter / 2f).toPx()
            modules.forEachIndexed { index, module ->
                val chipCenterY = (firstChipY + (chipHeight + chipGap) * index + chipHeight / 2f).toPx()
                val start = androidx.compose.ui.geometry.Offset(chipWidth.toPx(), chipCenterY)
                val elbow = androidx.compose.ui.geometry.Offset(start.x + 24.dp.toPx(), chipCenterY)
                val dy = chipCenterY - cy
                val dx = kotlin.math.sqrt((r * r - dy * dy).coerceAtLeast(0f))
                val edge = androidx.compose.ui.geometry.Offset(cx - dx * 0.99f, chipCenterY)
                val selected = selectedModule == module.id
                drawLine(
                    color = module.accent.copy(alpha = 0.35f),
                    start = start,
                    end = elbow,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawLine(
                    color = module.accent.copy(alpha = if (selected) 0.95f else 0.6f),
                    start = elbow,
                    end = edge,
                    strokeWidth = 2.dp.toPx(),
                    cap = StrokeCap.Round
                )
                drawCircle(module.accent.copy(alpha = 0.9f), radius = 3.dp.toPx(), center = start)
                drawCircle(module.accent.copy(alpha = 0.9f), radius = 3.dp.toPx(), center = edge)
            }
            // Faint orbital rings behind the core
            drawCircle(
                color = JarvisColors.CircuitGlow.copy(alpha = 0.35f),
                radius = r * 1.16f,
                center = androidx.compose.ui.geometry.Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
            drawCircle(
                color = JarvisColors.CircuitGlow.copy(alpha = 0.2f),
                radius = r * 1.32f,
                center = androidx.compose.ui.geometry.Offset(cx, cy),
                style = Stroke(width = 1.dp.toPx())
            )
        }

        // Orb / Female / Male segmented control above the avatar.
        AvatarModeSegment(
            mode = avatarMode,
            onSelect = onAvatarModeSelected,
            modifier = Modifier
                .align(Alignment.TopCenter)
                .offset(x = orbCenterX - stageWidth / 2f, y = 6.dp)
        )

        modules.forEachIndexed { index, module ->
            Box(
                modifier = Modifier
                    .offset(x = 0.dp, y = firstChipY + (chipHeight + chipGap) * index)
                    .width(chipWidth)
                    .height(chipHeight)
            ) {
                ModuleChip(
                    module = module,
                    status = moduleStatuses[module.id].orEmpty(),
                    selected = selectedModule == module.id,
                    onClick = { onModuleClick(module.id) }
                )
            }
        }

        Box(
            modifier = Modifier
                .offset(x = orbCenterX - orbDiameter / 2f, y = orbCenterY - orbDiameter / 2f)
                .size(orbDiameter)
                .clip(CircleShape)
                .clickable { onCoreClick() }
        ) {
            JarvisAiCore(
                state = state,
                rmsLevel = rmsLevel,
                lowPower = lowPower,
                avatarMode = avatarMode,
                followUpActive = followUpActive,
                modifier = Modifier.fillMaxSize()
            )
        }

        // Single authoritative state pill under the core.
        val accent = coreAccentColor(state)
        Surface(
            color = accent.copy(alpha = 0.14f),
            shape = androidx.compose.foundation.shape.RoundedCornerShape(50),
            border = BorderStroke(1.dp, accent.copy(alpha = 0.55f)),
            modifier = Modifier.align(Alignment.BottomCenter)
        ) {
            Row(
                verticalAlignment = Alignment.CenterVertically,
                modifier = Modifier.padding(horizontal = 12.dp, vertical = 5.dp)
            ) {
                Canvas(Modifier.size(7.dp)) {
                    drawCircle(accent, radius = size.minDimension / 2f)
                }
                Spacer(Modifier.width(7.dp))
                Text(
                    text = coreStatusLabel(state),
                    color = accent,
                    fontSize = 10.sp,
                    fontWeight = FontWeight.Bold,
                    maxLines = 1
                )
            }
        }
    }
}

/** -------------------------------------------------------------------------- */
/**  PURE NAVIGATION SPECS (unit-testable; icons are bound in the UI layer)    */
/** -------------------------------------------------------------------------- */

/** Pure spec for one core module node. */
data class DashboardModuleSpec(
    val id: String,
    val title: String,
    val route: String,
    val accent: Color
)

/** The six connected core modules in display order. */
fun jarvisCoreModuleSpecs(): List<DashboardModuleSpec> = listOf(
    DashboardModuleSpec("MEMORY", "Memory", JarvisRoutes.USER_MEMORY, JarvisColors.ModuleMemory),
    DashboardModuleSpec("CHAT", "AI Chat", JarvisRoutes.CHAT, JarvisColors.ModuleChat),
    DashboardModuleSpec("SOUL", "Soul", JarvisRoutes.PERSONALIZATION, JarvisColors.ModuleVision),
    DashboardModuleSpec("SETTING", "Setting", JarvisRoutes.PROVIDER_SETTINGS, JarvisColors.ModuleSettings)
)

/** Pure spec for one module-launcher tile. */
data class LauncherTileSpec(
    val title: String,
    val subtitle: String,
    val route: String,
    val accent: Color
)

/** Every secondary feature reachable from the module launcher. */
fun jarvisLauncherTileSpecs(): List<LauncherTileSpec> = listOf(
    LauncherTileSpec("AI Chat", "Streaming LLM conversation", JarvisRoutes.CHAT, JarvisColors.ModuleChat),
    LauncherTileSpec("Voice Console", "EN / BN / HI voice control", JarvisRoutes.VOICE_ASSISTANT, JarvisColors.ModuleVoice),
    LauncherTileSpec("Floating Orb", "System-wide overlay HUD", JarvisRoutes.HOLOGRAPHIC_ORB, JarvisColors.NeonCyan),
    LauncherTileSpec("Automation", "Device controls & actions", JarvisRoutes.PHONE_AUTOMATION, JarvisColors.ModuleAutomation),
    LauncherTileSpec("AI Providers", "7 model hubs & routing", JarvisRoutes.PROVIDER_SETTINGS, JarvisColors.NeonCyan),
    LauncherTileSpec("API Vault", "Keystore AES-256 secrets", JarvisRoutes.API_KEY_MANAGEMENT, JarvisColors.ModuleAutomation),
    LauncherTileSpec("ElevenLabs", "Neural premium voices", JarvisRoutes.ELEVENLABS_SETTINGS, JarvisColors.ModuleVoice),
    LauncherTileSpec("Voice Profiles", "Custom voice IDs", JarvisRoutes.VOICE_PROFILE_MANAGER, JarvisColors.ModuleVoice),
    LauncherTileSpec("Languages", "EN / BN / HI speech & TTS", JarvisRoutes.LANGUAGE_SETTINGS, JarvisColors.NeonCyan),
    LauncherTileSpec("Personalization", "Preferred name & tone", JarvisRoutes.PERSONALIZATION, JarvisColors.ModuleAutomation),
    LauncherTileSpec("Vision Camera", "Face & object detection", JarvisRoutes.VISION_CAMERA, JarvisColors.ModuleVision),
    LauncherTileSpec("Web Research", "Live web search", JarvisRoutes.WEB_RESEARCH, JarvisColors.NeonCyan),
    LauncherTileSpec("Notes & Tasks", "Room storage", JarvisRoutes.NOTES_REMINDERS, JarvisColors.ModuleAutomation),
    LauncherTileSpec("History", "Saved conversations", JarvisRoutes.CONVERSATION_HISTORY, JarvisColors.NeonCyan),
    LauncherTileSpec("User Memory", "Context facts", JarvisRoutes.USER_MEMORY, JarvisColors.ModuleMemory),
    LauncherTileSpec("Permissions", "Consent & access audit", JarvisRoutes.PERMISSION_DASHBOARD, JarvisColors.NeonCyan),
    LauncherTileSpec("Diagnostics", "Service & voice health", JarvisRoutes.SERVICE_DIAGNOSTICS, JarvisColors.ModuleAutomation),
    LauncherTileSpec("Settings Center", "All configuration in one place", JarvisRoutes.SETTINGS_CENTER, JarvisColors.ModuleSettings),
    LauncherTileSpec("About JARVIS", "Architecture & version", JarvisRoutes.ABOUT, JarvisColors.NeonCyan)
)

/** -------------------------------------------------------------------------- */
/**  S2 CHAT PRESENTATION                                                       */
/** -------------------------------------------------------------------------- */

/**
 * Role-distinct chat bubble with an honest provider label and a streaming
 * caret. It renders only the text it is given - no simulated messages.
 */
@Composable
fun ChatBubble(
    role: String,
    content: String,
    modifier: Modifier = Modifier,
    providerLabel: String? = null,
    streaming: Boolean = false
) {
    val isUser = role == "user"
    val accent = if (isUser) JarvisColors.ElectricPurple else JarvisColors.NeonCyan
    val title = if (isUser) "YOU" else providerLabel?.let { "JARVIS · $it" } ?: "JARVIS"
    GlassCard(
        modifier = modifier,
        borderColor = accent.copy(alpha = if (isUser) 0.6f else 0.45f)
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text(
                text = title,
                style = MaterialTheme.typography.labelMedium,
                color = accent,
                maxLines = 1,
                modifier = Modifier.weight(1f)
            )
            if (streaming) {
                Text("▍", color = accent, fontSize = 12.sp)
            }
        }
        Spacer(Modifier.height(4.dp))
        Text(content, style = MaterialTheme.typography.bodyLarge)
    }
}

/** -------------------------------------------------------------------------- */
/**  T1 SHARED DESIGN-SYSTEM COMPONENTS (additive, no behavior changes)         */
/** -------------------------------------------------------------------------- */

/** Section label with a luminous dot and an optional trailing action. */
@Composable
fun HudSectionHeader(
    title: String,
    modifier: Modifier = Modifier,
    trailing: (@Composable () -> Unit)? = null
) {
    Row(
        modifier = modifier
            .fillMaxWidth()
            .padding(bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Canvas(Modifier.size(4.dp)) { drawCircle(JarvisColors.NeonCyan) }
        Spacer(Modifier.width(6.dp))
        Text(
            text = title,
            style = MaterialTheme.typography.labelMedium.copy(color = JarvisColors.TextSecondary),
            maxLines = 1,
            modifier = Modifier.weight(1f)
        )
        trailing?.invoke()
    }
}

@Composable
private fun MetricTileContent(label: String, value: String, accent: Color) {
    Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
        Text(
            text = label,
            style = MaterialTheme.typography.labelSmall.copy(color = JarvisColors.TextSecondary),
            maxLines = 1
        )
        Spacer(Modifier.height(2.dp))
        Text(
            text = value,
            color = accent,
            fontSize = 12.sp,
            fontWeight = FontWeight.Bold,
            maxLines = 1,
            overflow = TextOverflow.Ellipsis
        )
    }
}

/**
 * Compact label/value tile. [onClick] must always navigate somewhere real;
 * when it is null the tile is intentionally non-interactive.
 */
@Composable
fun MetricTile(
    label: String,
    value: String,
    modifier: Modifier = Modifier,
    accent: Color = JarvisColors.NeonCyan,
    onClick: (() -> Unit)? = null
) {
    if (onClick != null) {
        Surface(
            onClick = onClick,
            shape = RoundedCornerShape(12.dp),
            color = JarvisColors.GlassSurface,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.40f)),
            modifier = modifier
        ) {
            MetricTileContent(label, value, accent)
        }
    } else {
        Surface(
            shape = RoundedCornerShape(12.dp),
            color = JarvisColors.GlassSurface,
            border = BorderStroke(1.dp, accent.copy(alpha = 0.40f)),
            modifier = modifier
        ) {
            MetricTileContent(label, value, accent)
        }
    }
}

/** Small presence indicator; [active] must come from real state. */
@Composable
fun StatusDot(
    active: Boolean,
    modifier: Modifier = Modifier,
    activeColor: Color = JarvisColors.SuccessGreen,
    inactiveColor: Color = JarvisColors.TextSecondary,
    label: String? = null
) {
    val color = if (active) activeColor else inactiveColor
    Row(modifier = modifier, verticalAlignment = Alignment.CenterVertically) {
        Canvas(Modifier.size(6.dp)) { drawCircle(color) }
        if (label != null) {
            Spacer(Modifier.width(5.dp))
            Text(label, color = color, fontSize = 9.sp, maxLines = 1)
        }
    }
}

/** Neutral empty state, used instead of fake placeholder data. */
@Composable
fun EmptyState(
    title: String,
    modifier: Modifier = Modifier,
    hint: String = "",
    icon: ImageVector? = null
) {
    Column(
        modifier = modifier
            .fillMaxWidth()
            .padding(vertical = 14.dp),
        horizontalAlignment = Alignment.CenterHorizontally
    ) {
        if (icon != null) {
            Icon(
                imageVector = icon,
                contentDescription = null,
                tint = JarvisColors.TextSecondary,
                modifier = Modifier.size(20.dp)
            )
            Spacer(Modifier.height(6.dp))
        }
        Text(
            text = title,
            color = JarvisColors.TextSecondary,
            fontSize = 12.sp,
            textAlign = TextAlign.Center
        )
        if (hint.isNotBlank()) {
            Spacer(Modifier.height(3.dp))
            Text(
                text = hint,
                color = JarvisColors.TextSecondary.copy(alpha = 0.7f),
                fontSize = 10.sp,
                textAlign = TextAlign.Center
            )
        }
    }
}

/** Inline failure surface; [onRetry] is only shown when a real retry exists. */
@Composable
fun ErrorBanner(
    message: String,
    modifier: Modifier = Modifier,
    onRetry: (() -> Unit)? = null
) {
    Surface(
        shape = RoundedCornerShape(12.dp),
        color = JarvisColors.DangerRed.copy(alpha = 0.10f),
        border = BorderStroke(1.dp, JarvisColors.DangerRed.copy(alpha = 0.50f)),
        modifier = modifier.fillMaxWidth()
    ) {
        Row(
            modifier = Modifier.padding(horizontal = 10.dp, vertical = 8.dp),
            verticalAlignment = Alignment.CenterVertically
        ) {
            Text(
                text = message,
                color = JarvisColors.DangerRed,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier.weight(1f)
            )
            if (onRetry != null) {
                Spacer(Modifier.width(4.dp))
                // 48dp minimum touch target with explicit button semantics.
                Row(
                    modifier = Modifier
                        .sizeIn(minWidth = 48.dp, minHeight = 48.dp)
                        .clickable(role = androidx.compose.ui.semantics.Role.Button) { onRetry() },
                    horizontalArrangement = Arrangement.Center,
                    verticalAlignment = Alignment.CenterVertically
                ) {
                    Text(
                        text = "RETRY",
                        color = JarvisColors.NeonCyan,
                        fontSize = 11.sp,
                        fontWeight = FontWeight.Bold
                    )
                }
            }
        }
    }
}

/** -------------------------------------------------------------------------- */
/**  HOME DASHBOARD LOWER SECTIONS – real state only, no demo values            */
/** -------------------------------------------------------------------------- */

@Composable
private fun DashboardSectionTitle(text: String) {
    Text(
        text = text,
        color = JarvisColors.TextSecondary,
        fontSize = 10.sp,
        fontWeight = FontWeight.Bold,
        modifier = Modifier.padding(bottom = 6.dp)
    )
}

/** One quick-action tile; every tile navigates to a real screen. */
data class QuickActionSpec(
    val title: String,
    val icon: ImageVector,
    val route: String,
    val accent: Color
)

@Composable
fun QuickActionsGrid(
    onAction: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    val actions = remember {
        listOf(
            QuickActionSpec("AI Chat", Icons.Default.Chat, JarvisRoutes.CHAT, JarvisColors.ModuleChat),
            QuickActionSpec("Voice", Icons.Default.Mic, JarvisRoutes.VOICE_ASSISTANT, JarvisColors.ModuleVoice),
            QuickActionSpec("Vision", Icons.Default.PhotoCamera, JarvisRoutes.VISION_CAMERA, JarvisColors.ModuleVision),
            QuickActionSpec("Controls", Icons.Default.Tune, JarvisRoutes.PHONE_AUTOMATION, JarvisColors.ModuleAutomation),
            QuickActionSpec("Notes", Icons.Default.EditNote, JarvisRoutes.NOTES_REMINDERS, JarvisColors.ModuleMemory)
        )
    }
    Column(modifier = modifier.fillMaxWidth()) {
        DashboardSectionTitle("QUICK ACTIONS")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            actions.forEach { action ->
                Surface(
                    onClick = { onAction(action.route) },
                    shape = RoundedCornerShape(14.dp),
                    color = action.accent.copy(alpha = 0.10f),
                    border = BorderStroke(1.dp, action.accent.copy(alpha = 0.45f)),
                    modifier = Modifier.weight(1f)
                ) {
                    Column(
                        horizontalAlignment = Alignment.CenterHorizontally,
                        modifier = Modifier.padding(vertical = 9.dp, horizontal = 2.dp)
                    ) {
                        Icon(
                            imageVector = action.icon,
                            contentDescription = action.title,
                            tint = action.accent,
                            modifier = Modifier.size(17.dp)
                        )
                        Spacer(Modifier.height(4.dp))
                        Text(
                            text = action.title,
                            color = JarvisColors.TextPrimary,
                            fontSize = 9.sp,
                            maxLines = 1
                        )
                    }
                }
            }
        }
    }
}

/** Compact status tile; [onClick] always opens the screen that owns the setting. */
@Composable
private fun StatusTile(
    title: String,
    value: String,
    accent: Color,
    onClick: () -> Unit,
    modifier: Modifier = Modifier
) {
    Surface(
        onClick = onClick,
        shape = RoundedCornerShape(12.dp),
        color = JarvisColors.GlassSurface,
        border = BorderStroke(1.dp, accent.copy(alpha = 0.40f)),
        modifier = modifier
    ) {
        Column(modifier = Modifier.padding(horizontal = 8.dp, vertical = 7.dp)) {
            Text(
                text = title,
                color = JarvisColors.TextSecondary,
                fontSize = 8.sp,
                maxLines = 1
            )
            Spacer(Modifier.height(2.dp))
            Text(
                text = value,
                color = accent,
                fontSize = 11.sp,
                fontWeight = FontWeight.Bold,
                maxLines = 1,
                overflow = TextOverflow.Ellipsis
            )
        }
    }
}

/**
 * System status grid. Every value is supplied by the caller from real app state
 * (provider settings, wake-word service status, network validation, battery).
 */
@Composable
fun SystemStatusCards(
    providerLabel: String,
    termuxLabel: String,
    memoryEnabled: Boolean,
    wakeLabel: String,
    networkLabel: String,
    batteryLabel: String,
    onNavigate: (String) -> Unit,
    modifier: Modifier = Modifier
) {
    Column(modifier = modifier.fillMaxWidth()) {
        DashboardSectionTitle("SYSTEM STATUS")
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StatusTile(
                title = "AI PROVIDER",
                value = providerLabel,
                accent = JarvisColors.NeonCyan,
                onClick = { onNavigate(JarvisRoutes.PROVIDER_SETTINGS) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "TERMUX LLM",
                value = termuxLabel,
                accent = JarvisColors.ModuleAutomation,
                onClick = { onNavigate(JarvisRoutes.PROVIDER_SETTINGS) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "MEMORY",
                value = if (memoryEnabled) "Enabled" else "Disabled",
                accent = JarvisColors.ModuleMemory,
                onClick = { onNavigate(JarvisRoutes.USER_MEMORY) },
                modifier = Modifier.weight(1f)
            )
        }
        Spacer(Modifier.height(8.dp))
        Row(
            horizontalArrangement = Arrangement.spacedBy(8.dp),
            modifier = Modifier.fillMaxWidth()
        ) {
            StatusTile(
                title = "BACKGROUND VOICE",
                value = wakeLabel,
                accent = JarvisColors.ModuleVoice,
                onClick = { onNavigate(JarvisRoutes.VOICE_ASSISTANT) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "NETWORK",
                value = networkLabel,
                accent = JarvisColors.SuccessGreen,
                onClick = { onNavigate(JarvisRoutes.SERVICE_DIAGNOSTICS) },
                modifier = Modifier.weight(1f)
            )
            StatusTile(
                title = "BATTERY",
                value = batteryLabel,
                accent = JarvisColors.NeonCyan,
                onClick = { onNavigate(JarvisRoutes.SERVICE_DIAGNOSTICS) },
                modifier = Modifier.weight(1f)
            )
        }
    }
}

/**
 * Live AI activity. Values come from the chat/view-model state that already
 * drives the orb, so the panel can never disagree with the voice engine.
 */
@Composable
fun LiveAiActivityPanel(
    listening: Boolean,
    partialTranscript: String,
    thinking: Boolean,
    awaitingConfirmation: Boolean,
    speaking: Boolean,
    recentActions: List<String>,
    modifier: Modifier = Modifier
) {
    val label: String
    val accent: Color
    when {
        listening -> { label = "LISTENING"; accent = JarvisColors.ModuleVoice }
        thinking -> { label = "THINKING"; accent = JarvisColors.NeonCyan }
        awaitingConfirmation -> { label = "CONFIRM ACTION"; accent = JarvisColors.ModuleAutomation }
        speaking -> { label = "SPEAKING"; accent = JarvisColors.ModuleChat }
        else -> { label = "IDLE"; accent = JarvisColors.TextSecondary }
    }
    val active = listening || thinking || awaitingConfirmation || speaking

    GlassPanel(
        borderColor = accent.copy(alpha = 0.5f),
        active = active,
        modifier = modifier
    ) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Canvas(Modifier.size(8.dp)) { drawCircle(accent) }
            Spacer(Modifier.width(6.dp))
            Text(
                text = "LIVE AI ACTIVITY",
                color = JarvisColors.TextSecondary,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
            Spacer(Modifier.weight(1f))
            Text(
                text = label,
                color = accent,
                fontSize = 10.sp,
                fontWeight = FontWeight.Bold
            )
        }
        if (listening && partialTranscript.isNotBlank()) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "“${partialTranscript.take(90)}”",
                color = JarvisColors.TextPrimary,
                fontSize = 11.sp,
                maxLines = 2,
                overflow = TextOverflow.Ellipsis
            )
        }
        if (recentActions.isNotEmpty()) {
            Spacer(Modifier.height(6.dp))
            recentActions.take(3).forEach { action ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Canvas(Modifier.size(4.dp)) { drawCircle(JarvisColors.TextSecondary) }
                    Spacer(Modifier.width(6.dp))
                    Text(
                        text = action,
                        color = JarvisColors.TextSecondary,
                        fontSize = 10.sp,
                        maxLines = 1,
                        overflow = TextOverflow.Ellipsis
                    )
                }
            }
        } else if (!active) {
            Spacer(Modifier.height(4.dp))
            Text(
                text = "No recent activity",
                color = JarvisColors.TextSecondary,
                fontSize = 10.sp
            )
        }
    }
}
