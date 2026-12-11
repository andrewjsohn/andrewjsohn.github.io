package com.andrewjsohn.malpan.ui.components

import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.text.BasicText
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import androidx.compose.ui.unit.sp
import kotlin.math.floor

/**
 * Text drawn as large as fits its space, between [minSp] and [maxSp].
 *
 * Used instead of Compose's built-in auto-size, whose answer is worked out again inside the text layout whenever
 * Android reloads fonts, which can happen when the app comes back from the background. Letters then came back
 * small. Here the size is chosen from the space alone, once for each size of space, and the text is then drawn at
 * that fixed size.
 */
@Composable
fun FitText(
    text: AnnotatedString,
    style: TextStyle,
    minSp: Float,
    maxSp: Float,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    stepSp: Float = 1f,
    /** Size the text as if it were this one (to give a pair of keys the same size); [text] itself when null. */
    measure: AnnotatedString? = null,
    /** The height to fit into, in px, when the text's own space has no limit (inside a scrolling box). */
    fitHeightPx: Int? = null,
    /**
     * True: a size only fits if every line ends where a break is allowed (a space or a zero-width space), so a word
     * too long for its line is made smaller rather than broken in the middle ("대소|변 ▸").
     */
    wholeWords: Boolean = false,
) {
    BoxWithConstraints(modifier, contentAlignment = Alignment.Center) {
        val measurer = rememberTextMeasurer(cacheSize = 0)
        val density = LocalDensity.current
        val fonts = LocalFontFamilyResolver.current
        val maxW = constraints.maxWidth
        val maxH = fitHeightPx?.coerceAtLeast(1) ?: constraints.maxHeight
        val size = remember(text, measure, style, minSp, maxSp, maxLines, stepSp, maxW, maxH, density, fonts, wholeWords) {
            fitFontSize(minSp, maxSp, stepSp, wholeWords) { sp ->
                measurer.measure(
                    measure ?: text, style.copy(fontSize = sp.sp), TextOverflow.Clip, softWrap = maxLines > 1, maxLines = maxLines,
                    constraints = Constraints(maxWidth = maxW, maxHeight = maxH), density = density, fontFamilyResolver = fonts,
                )
            }
        }
        BasicText(
            text, Modifier.fillMaxWidth(), style = style.copy(fontSize = size.sp),
            maxLines = maxLines, softWrap = maxLines > 1, overflow = TextOverflow.Clip,
        )
    }
}

@Composable
fun FitText(
    text: String,
    style: TextStyle,
    minSp: Float,
    maxSp: Float,
    modifier: Modifier = Modifier,
    maxLines: Int = 1,
    stepSp: Float = 1f,
    measure: String? = null,
    wholeWords: Boolean = false,
) = FitText(
    remember(text) { AnnotatedString(text) }, style, minSp, maxSp, modifier, maxLines, stepSp, remember(measure) { measure?.let(::AnnotatedString) },
    wholeWords = wholeWords,
)

/**
 * The largest size from [minSp] up to [maxSp], in steps of [stepSp] from [minSp], at which [layout] shows all of
 * the text (no line cut off, nothing wider or taller than the space). [minSp] if even that doesn't fit.
 */
internal fun fitFontSize(minSp: Float, maxSp: Float, stepSp: Float, wholeWords: Boolean = false, layout: (Float) -> TextLayoutResult): Float {
    fun fits(sp: Float) = layout(sp).let { !it.hasVisualOverflow && (!wholeWords || breaksBetweenWords(it)) }
    if (maxSp <= minSp || fits(maxSp)) return maxOf(maxSp, minSp)
    // Sizes minSp + i·step for i in 0..steps; minSp is used even if it doesn't fit. Bigger never fits better.
    val steps = floor((maxSp - minSp) / stepSp).toInt()
    var lo = 0
    var hi = steps + 1
    while (hi - lo > 1) {
        val mid = (lo + hi) / 2
        if (fits(minSp + mid * stepSp)) lo = mid else hi = mid
    }
    return minSp + lo * stepSp
}

/** True when every line but the last ends at an allowed break: after a space, a zero-width space or a new line. */
internal fun breaksBetweenWords(r: TextLayoutResult): Boolean {
    val text = r.layoutInput.text.text
    for (i in 0 until r.lineCount - 1) {
        val end = r.getLineEnd(i)
        if (end <= 0 || end >= text.length) continue
        val before = text[end - 1]
        val at = text[end]
        if (before != ' ' && before != '\u200B' && before != '\n' && at != ' ' && at != '\n') return false
    }
    return true
}
