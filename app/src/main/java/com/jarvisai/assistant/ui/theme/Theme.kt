package com.jarvisai.assistant.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

object JarvisColors {
    // Core palette - deep black and dark navy
    val Obsidian = Color(0xFF03050C)
    val SurfaceDark = Color(0xFF0A0F1F)
    val CardDark = Color(0xCC0E162B)
    val CardBorder = Color(0xFF1E3256)
    val NeonCyan = Color(0xFF57D7FF)
    val ElectricPurple = Color(0xFF8B5CF6)
    val PlasmaGlow = Color(0xFF38BDF8)
    val TextPrimary = Color(0xFFF1F5F9)
    val TextSecondary = Color(0xFF94A3B8)
    val SuccessGreen = Color(0xFF22C55E)
    val WarningAmber = Color(0xFFF59E0B)
    val DangerRed = Color(0xFFEF4444)

    // Circuit board / technical grid
    val CircuitGrid = Color(0x1A1E3256)       // subtle grid lines
    val CircuitGlow = Color(0x3357D7FF)       // luminous grid accent

    // Module neon accents (Archer AI inspired)
    val ModuleMemory = Color(0xFF22D3EE)      // cyan
    val ModuleChat = Color(0xFFF97316)        // orange
    val ModuleVision = Color(0xFF34D399)      // emerald green
    val ModuleAutomation = Color(0xFFA855F7)  // violet
    val ModuleVoice = Color(0xFF57D7FF)       // cyan
    val ModuleSettings = Color(0xFFF1F5F9)    // white/gray

    // Glass panel refinements
    val GlassSurface = Color(0x8C0E162B)
    val GlassBorder = Color(0x4D1E3256)
    val GlassBorderActive = Color(0x8057D7FF)

    // Status
    val StatusOnline = Color(0xFF22C55E)
    val StatusOffline = Color(0xFFEF4444)

    // Brain / cognitive presentation states (mapped from real app state only)
    val BrainIdle = Color(0xFF57D7FF)
    val BrainListening = Color(0xFF22D3EE)
    val BrainHearing = Color(0xFF7EE7FF)
    val BrainThinking = Color(0xFF8B5CF6)
    val BrainExecuting = Color(0xFFF59E0B)
    val BrainSpeaking = Color(0xFF38BDF8)
    val BrainPaused = Color(0xFF94A3B8)
    val BrainStopped = Color(0xFF475569)
    val BrainError = Color(0xFFEF4444)
}

/** Spacing scale (dp) shared by every JARVIS screen. */
object JarvisSpacing {
    val Xxs = 2.dp
    val Xs = 4.dp
    val Sm = 8.dp
    val Md = 12.dp
    val Lg = 16.dp
    val Xl = 24.dp
    val Xxl = 32.dp
}

/** Corner shapes: pills keep the 50% radius, panels are gently rounded. */
object JarvisShapes {
    val Chip = RoundedCornerShape(50)
    val Tile = RoundedCornerShape(12.dp)
    val Card = RoundedCornerShape(18.dp)
    val Sheet = RoundedCornerShape(24.dp)
}

/**
 * Motion durations in milliseconds. They only time transitions between real
 * states (listening, thinking, speaking, error); nothing animates on its own.
 */
object JarvisMotion {
    const val TAP_MS = 120
    const val PANEL_MS = 240
    const val STATE_MS = 400
    const val PULSE_MS = 900

    /** Slower, cheaper pulse in low-power mode. */
    fun pulseMs(lowPower: Boolean): Int = if (lowPower) PULSE_MS * 2 else PULSE_MS
}

private val JarvisDarkColorScheme = darkColorScheme(
    primary = JarvisColors.NeonCyan,
    onPrimary = JarvisColors.Obsidian,
    secondary = JarvisColors.ElectricPurple,
    onSecondary = Color.White,
    tertiary = JarvisColors.PlasmaGlow,
    background = JarvisColors.Obsidian,
    onBackground = JarvisColors.TextPrimary,
    surface = JarvisColors.SurfaceDark,
    onSurface = JarvisColors.TextPrimary,
    surfaceVariant = JarvisColors.CardDark,
    onSurfaceVariant = JarvisColors.TextSecondary,
    error = JarvisColors.DangerRed,
    outline = JarvisColors.CardBorder
)

private val JarvisTypography = Typography(
    headlineLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Bold,
        fontSize = 28.sp,
        letterSpacing = 0.8.sp,
        color = JarvisColors.TextPrimary
    ),
    headlineMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 22.sp,
        letterSpacing = 0.5.sp,
        color = JarvisColors.TextPrimary
    ),
    titleMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.SemiBold,
        fontSize = 16.sp,
        letterSpacing = 0.3.sp,
        color = JarvisColors.TextPrimary
    ),
    bodyLarge = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 15.sp,
        lineHeight = 22.sp,
        color = JarvisColors.TextPrimary
    ),
    bodyMedium = TextStyle(
        fontFamily = FontFamily.SansSerif,
        fontWeight = FontWeight.Normal,
        fontSize = 13.sp,
        lineHeight = 18.sp,
        color = JarvisColors.TextSecondary
    ),
    labelMedium = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 11.sp,
        letterSpacing = 1.1.sp,
        color = JarvisColors.NeonCyan
    ),
    labelSmall = TextStyle(
        fontFamily = FontFamily.Monospace,
        fontWeight = FontWeight.Medium,
        fontSize = 10.sp,
        letterSpacing = 1.0.sp,
        color = JarvisColors.TextSecondary
    )
)

@Composable
fun JarvisTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = JarvisDarkColorScheme,
        typography = JarvisTypography,
        content = content
    )
}
