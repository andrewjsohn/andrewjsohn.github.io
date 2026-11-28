package com.andrewjsohn.memorypoker.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Typography
import androidx.compose.material3.darkColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.Font
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.andrewjsohn.memorypoker.R

/** Night-club palette: near-black, crimson and champagne gold. */
@Immutable
object Palette {
    val Ink = Color(0xFF07070B)
    val Night = Color(0xFF0C0B12)
    val Surface = Color(0xFF15141C)
    val SurfaceHigh = Color(0xFF1D1C26)
    val Stroke = Color(0xFF2B2935)
    val StrokeSoft = Color(0x1FFFFFFF)

    val Gold = Color(0xFFE7C677)
    val GoldBright = Color(0xFFF6DFA0)
    val GoldDeep = Color(0xFFB8913F)
    val Crimson = Color(0xFFD6283F)
    val CrimsonDeep = Color(0xFF7A0E1F)
    val Ember = Color(0xFFFF5A5F)
    val Mint = Color(0xFF41D3A0)

    val Text = Color(0xFFF4F0E8)
    val TextDim = Color(0xFFA7A3B2)
    val TextFaint = Color(0xFF6C6878)

    val CardFace = Color(0xFFFBF8F1)
    val CardFaceEdge = Color(0xFFE6E0D2)
    val CardRed = Color(0xFFD0233A)
    val CardBlack = Color(0xFF16151C)

    val GoldGradient = Brush.linearGradient(listOf(GoldBright, Gold, GoldDeep))
    val CrimsonGradient = Brush.linearGradient(listOf(Color(0xFFE23A50), Crimson, CrimsonDeep))

    /** Distinct player colours (up to 8 players). */
    val Players = listOf(
        Color(0xFFE7C677), // gold
        Color(0xFF4CC2FF), // sky
        Color(0xFFFF6B81), // rose
        Color(0xFF41D3A0), // mint
        Color(0xFFA48BFF), // violet
        Color(0xFFFF9F43), // amber
        Color(0xFFB8E35A), // lime
        Color(0xFFFF7FD1), // pink
    )

    fun player(index: Int): Color = Players[index.mod(Players.size)]
}

val Cinzel = FontFamily(
    Font(R.font.cinzel_semibold, FontWeight.SemiBold),
    Font(R.font.cinzel_bold, FontWeight.Bold),
    Font(R.font.cinzel_black, FontWeight.Black),
)

val Inter = FontFamily(
    Font(R.font.inter_regular, FontWeight.Normal),
    Font(R.font.inter_medium, FontWeight.Medium),
    Font(R.font.inter_semibold, FontWeight.SemiBold),
    Font(R.font.inter_bold, FontWeight.Bold),
    Font(R.font.inter_extrabold, FontWeight.ExtraBold),
)

private val AppTypography = Typography(
    displayLarge = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Black, fontSize = 44.sp, letterSpacing = 0.04.em, lineHeight = 48.sp),
    displayMedium = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 34.sp, letterSpacing = 0.04.em, lineHeight = 40.sp),
    displaySmall = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 28.sp, letterSpacing = 0.03.em, lineHeight = 34.sp),
    headlineMedium = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 24.sp, letterSpacing = 0.03.em, lineHeight = 30.sp),
    headlineSmall = TextStyle(fontFamily = Cinzel, fontWeight = FontWeight.Bold, fontSize = 20.sp, letterSpacing = 0.03.em, lineHeight = 26.sp),
    titleLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 20.sp, lineHeight = 26.sp),
    titleMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 16.sp, lineHeight = 22.sp),
    titleSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, lineHeight = 20.sp),
    bodyLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 16.sp, lineHeight = 24.sp),
    bodyMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 14.sp, lineHeight = 21.sp),
    bodySmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Normal, fontSize = 12.sp, lineHeight = 17.sp),
    labelLarge = TextStyle(fontFamily = Inter, fontWeight = FontWeight.Bold, fontSize = 15.sp, letterSpacing = 0.02.em),
    labelMedium = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 12.sp, letterSpacing = 0.08.em),
    labelSmall = TextStyle(fontFamily = Inter, fontWeight = FontWeight.SemiBold, fontSize = 11.sp, letterSpacing = 0.1.em),
)

private val Scheme = darkColorScheme(
    primary = Palette.Gold,
    onPrimary = Palette.Ink,
    secondary = Palette.Crimson,
    onSecondary = Color.White,
    background = Palette.Night,
    onBackground = Palette.Text,
    surface = Palette.Surface,
    onSurface = Palette.Text,
    surfaceVariant = Palette.SurfaceHigh,
    onSurfaceVariant = Palette.TextDim,
    surfaceContainer = Palette.Surface,
    surfaceContainerHigh = Palette.SurfaceHigh,
    surfaceContainerHighest = Palette.SurfaceHigh,
    outline = Palette.Stroke,
    outlineVariant = Palette.StrokeSoft,
    error = Palette.Ember,
)

@Composable
fun MemoryPokerTheme(content: @Composable () -> Unit) {
    MaterialTheme(colorScheme = Scheme, typography = AppTypography, content = content)
}
