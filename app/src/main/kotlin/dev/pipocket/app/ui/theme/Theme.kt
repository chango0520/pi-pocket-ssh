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

// Pi Pocket's signature obsidian-zinc palette with restrained mint-teal accent.
val SlateBg = Color(0xFF0E0E10)
val SlateSurface = Color(0xFF161619)
val SlateSurfaceHigh = Color(0xFF202025)
val SlateBorder = Color(0xFF2A2A32)
val EmeraldAccent = Color(0xFF6FD4C3)
val AccentSoft = Color(0xFF152D29)
val IndigoAccent = Color(0xFF8EC5FC)
val AmberWarn = Color(0xFFE8B86D)
val AmberSoft = Color(0xFF2B2214)
val RoseError = Color(0xFFE87A88)
val RoseSoft = Color(0xFF2B171B)
val TextPrimary = Color(0xFFF4F4F5)
val TextSecondary = Color(0xFF9898A3)
val TextMuted = Color(0xFF6E6E7A)

// Radius and spacing ladders inspired by compact mobile chat ergonomics (6/10/14/20/28 + pill).
object AppRadius {
    val xs = 6.dp
    val sm = 10.dp
    val md = 14.dp
    val lg = 20.dp
    val xl = 28.dp
}

object AppSpace {
    val xs = 4.dp
    val sm = 8.dp
    val md = 12.dp
    val lg = 16.dp
    val xl = 20.dp
    val xxl = 24.dp
    val gutter = 16.dp
    val inTurn = 8.dp
    val betweenTurns = 24.dp
}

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
    extraSmall = RoundedCornerShape(AppRadius.xs),
    small = RoundedCornerShape(AppRadius.sm),
    medium = RoundedCornerShape(AppRadius.md),
    large = RoundedCornerShape(AppRadius.lg),
    extraLarge = RoundedCornerShape(AppRadius.xl),
)

private val AppTypography = Typography(
    titleLarge = TextStyle(fontSize = 22.sp, fontWeight = FontWeight.Bold, letterSpacing = (-0.4).sp, color = TextPrimary),
    titleMedium = TextStyle(fontSize = 16.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.2).sp, color = TextPrimary),
    bodyMedium = TextStyle(fontSize = 14.sp, lineHeight = 21.sp, color = TextPrimary),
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
