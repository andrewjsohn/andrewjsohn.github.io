package com.andrewjsohn.malpan.ui.theme

import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.darkColorScheme
import androidx.compose.material3.lightColorScheme
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.Color

/** High-contrast colours. Consonant and vowel keys have different colours so the two groups are easy to tell apart. */
@Immutable
data class Palette(
    val dark: Boolean,
    val bg: Color,
    val panel: Color,
    val text: Color,
    val textDim: Color,
    val key: Color,
    val keyText: Color,
    val consonant: Color,
    val vowel: Color,
    val action: Color,
    val actionText: Color,
    val speak: Color,
    val speakText: Color,
    val danger: Color,
    val dangerText: Color,
    val selected: Color,
    val selectedText: Color,
    val pressed: Color,
    val scan: Color,
    val composing: Color,
    val pain: List<Color>,
    val border: Color,
)

val LightPalette = Palette(
    dark = false,
    bg = Color(0xFFEDEAE3),
    panel = Color(0xFFFFFFFF),
    text = Color(0xFF111111),
    textDim = Color(0xFF4A4A4A),
    key = Color(0xFFFFFFFF),
    keyText = Color(0xFF111111),
    consonant = Color(0xFFDCEBFF),
    vowel = Color(0xFFFFE9C2),
    action = Color(0xFFD9D6CF),
    actionText = Color(0xFF111111),
    speak = Color(0xFF0B7A3B),
    speakText = Color(0xFFFFFFFF),
    danger = Color(0xFFB3261E),
    dangerText = Color(0xFFFFFFFF),
    selected = Color(0xFF1F4FB8),
    selectedText = Color(0xFFFFFFFF),
    pressed = Color(0xFF1F4FB8),
    scan = Color(0xFFFFC400),
    composing = Color(0xFF1F4FB8),
    pain = listOf(Color(0xFF2E9E4F), Color(0xFF9CC63B), Color(0xFFF2A516), Color(0xFFD7372B)),
    border = Color(0xFF8A877F),
)

val DarkPalette = Palette(
    dark = true,
    bg = Color(0xFF0E1013),
    panel = Color(0xFF1B1F25),
    text = Color(0xFFFFFFFF),
    textDim = Color(0xFFC9CDD3),
    key = Color(0xFF262B33),
    keyText = Color(0xFFFFFFFF),
    consonant = Color(0xFF1D3557),
    vowel = Color(0xFF4A3510),
    action = Color(0xFF3A3F47),
    actionText = Color(0xFFFFFFFF),
    speak = Color(0xFF15A04F),
    speakText = Color(0xFFFFFFFF),
    danger = Color(0xFFE0483E),
    dangerText = Color(0xFFFFFFFF),
    selected = Color(0xFF5B8CFF),
    selectedText = Color(0xFF000000),
    pressed = Color(0xFF5B8CFF),
    scan = Color(0xFFFFD43B),
    composing = Color(0xFF8DB4FF),
    pain = listOf(Color(0xFF2E9E4F), Color(0xFF9CC63B), Color(0xFFF2A516), Color(0xFFE0483E)),
    border = Color(0xFF6B717A),
)

val LocalPalette = staticCompositionLocalOf { LightPalette }

@Composable
fun MalpanTheme(dark: Boolean, content: @Composable () -> Unit) {
    val p = if (dark) DarkPalette else LightPalette
    val scheme = if (dark) {
        darkColorScheme(primary = p.selected, background = p.bg, surface = p.panel, onSurface = p.text, onBackground = p.text)
    } else {
        lightColorScheme(primary = p.selected, background = p.bg, surface = p.panel, onSurface = p.text, onBackground = p.text)
    }
    CompositionLocalProvider(LocalPalette provides p) {
        MaterialTheme(colorScheme = scheme, content = content)
    }
}
