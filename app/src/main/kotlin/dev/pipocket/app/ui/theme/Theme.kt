package dev.pipocket.app.ui.theme

import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Shapes
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

// Pi-inspired neutral obsidian-zinc palette with restrained mint-teal accent.
val SlateBg = Color(0xFF0E0E10)
val SlateSurface = Color(0xFF161619)
val SlateSurfaceHigh = Color(0xFF202025)
val SlateBorder = Color(0xFF2A2A32)
val EmeraldAccent = Color(0xFF6FD4C3)
val AccentSoft = Color(0xFF152D29)
val IndigoAccent = Color(0xFF8EC5FC)
val AmberWarn = Color(0xFFE8B86D)
val RoseError = Color(0xFFE87A88)
val TextPrimary = Color(0xFFF4F4F5)
val TextSecondary = Color(0xFF9898A3)
val TextMuted = Color(0xFF6E6E7A)

private val DarkScheme = darkColorScheme(
    primary = EmeraldAccent,
    onPrimary = Color(0xFF0B1F1C),
    primaryContainer = AccentSoft,
    onPrimaryContainer = EmeraldAccent,
    secondary = IndigoAccent,
    onSecondary = Color(0xFF0A1926),
    background = SlateBg,
    onBackground = TextPrimary,
    surface = SlateSurface,
    onSurface = TextPrimary,
    surfaceVariant = SlateSurfaceHigh,
    onSurfaceVariant = TextSecondary,
    error = RoseError,
    onError = Color(0xFF2A090F),
    outline = SlateBorder,
    outlineVariant = Color(0xFF222228),
)

private val AppShapes = Shapes(
    extraSmall = RoundedCornerShape(8.dp),
    small = RoundedCornerShape(12.dp),
    medium = RoundedCornerShape(16.dp),
    large = RoundedCornerShape(22.dp),
    extraLarge = RoundedCornerShape(28.dp),
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = TextPrimary),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, color = TextPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 20.sp, color = TextPrimary),
    bodySmall = TextStyle(fontSize = 12.sp, lineHeight = 16.sp, color = TextSecondary),
    labelMedium = TextStyle(fontSize = 12.sp, fontWeight = FontWeight.Medium, color = TextPrimary),
)

@Composable
fun PiPocketTheme(content: @Composable () -> Unit) {
    MaterialTheme(
        colorScheme = DarkScheme,
        shapes = AppShapes,
        typography = AppTypography,
        content = content,
    )
}

