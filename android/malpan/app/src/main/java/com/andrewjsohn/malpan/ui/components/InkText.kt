package com.andrewjsohn.malpan.ui.components

import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.Canvas
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.TextMeasurer
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.drawText
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.unit.Density
import androidx.compose.ui.unit.sp

/*
 * Letters sized by their drawn shape rather than by the font's line box.
 *
 * A Korean font gives every line about one and a half times the letter size of height, and a single jamo (ㄱ, ㅏ)
 * fills only about half of that, so text fitted the usual way leaves most of a box empty. Here the letter's own
 * outline is measured and made to fill the box, which roughly doubles how big the letters can be.
 */

private const val REF_SP = 100f

/** Every letter is sized at least as if it were as big as ㅁ, so thin or flat ones (ㅣ, ㅡ) don't balloon. */
private const val REFERENCE = "ㅁ"

/**
 * Where [layout] actually puts ink, in pixels from its top-left corner: found by drawing it once off screen and
 * looking for coloured pixels. (Asking the font for the letter's outline isn't relied on: some systems answer with
 * the whole line box instead.)
 */
internal fun inkBounds(layout: TextLayoutResult): Rect? {
    val w = layout.size.width
    val h = layout.size.height
    if (w <= 0 || h <= 0) return null
    val img = ImageBitmap(w, h)
    layout.multiParagraph.paint(Canvas(img), color = Color.Black)
    val px = IntArray(w * h)
    img.readPixels(px)
    var l = w; var t = h; var r = -1; var b = -1
    for (y in 0 until h) for (x in 0 until w) {
        if ((px[y * w + x] ushr 24) > 40) {
            if (x < l) l = x
            if (x > r) r = x
            if (y < t) t = y
            if (y > b) b = y
        }
    }
    return if (r < 0) null else Rect(l.toFloat(), t.toFloat(), r + 1f, b + 1f)
}

/** The ink of [text] at [REF_SP]. */
private fun TextMeasurer.inkAtRef(text: String, style: TextStyle, density: Density): Rect? {
    if (text.isBlank()) return null
    return inkBounds(measure(text, style.copy(fontSize = REF_SP.sp), softWrap = false, maxLines = 1, density = density))
}

/**
 * The one size (in sp) at which every one of [texts] fits a [wPx] × [hPx] space with a small margin, so letters
 * side by side in a box are drawn the same size.
 */
@Composable
fun rememberInkSize(texts: List<String>, style: TextStyle, wPx: Float, hPx: Float, minSp: Float = 10f, maxSp: Float = 600f): Float {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    return remember(texts, style, wPx, hPx, density, fonts, minSp, maxSp) {
        val ref = measurer.inkAtRef(REFERENCE, style, density)
        val sizes = texts.mapNotNull { t ->
            val ink = measurer.inkAtRef(t, style, density) ?: return@mapNotNull null
            val w = maxOf(ink.width, ref?.width ?: 0f)
            val h = maxOf(ink.height, ref?.height ?: 0f)
            REF_SP * minOf(wPx * 0.8f / w, hPx * 0.8f / h)
        }
        (sizes.minOrNull() ?: minSp).coerceIn(minSp, maxSp)
    }
}

/** [text] drawn at [sizeSp] with its outline centred in the space (parts past the space are still drawn). */
@Composable
fun InkText(text: String, style: TextStyle, sizeSp: Float, modifier: Modifier = Modifier) {
    val measurer = rememberTextMeasurer(cacheSize = 0)
    val density = LocalDensity.current
    val fonts = LocalFontFamilyResolver.current
    val layout = remember(text, style, sizeSp, density, fonts) {
        measurer.measure(text, style.copy(fontSize = sizeSp.sp), softWrap = false, maxLines = 1, density = density, fontFamilyResolver = fonts)
    }
    val ink = remember(layout) { inkBounds(layout) ?: Rect(0f, 0f, layout.size.width.toFloat(), layout.size.height.toFloat()) }
    androidx.compose.foundation.Canvas(modifier) {
        drawText(layout, topLeft = Offset(size.width / 2 - ink.center.x, size.height / 2 - ink.center.y))
    }
}
