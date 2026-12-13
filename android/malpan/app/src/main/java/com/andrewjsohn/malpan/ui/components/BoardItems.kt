package com.andrewjsohn.malpan.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.style.LineHeightStyle
import androidx.compose.ui.unit.em
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.foundation.text.BasicText
import androidx.compose.ui.platform.LocalFontFamilyResolver
import androidx.compose.ui.text.AnnotatedString
import androidx.compose.ui.text.rememberTextMeasurer
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Constraints
import com.andrewjsohn.malpan.gaze.LookItem
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Lines exactly as tall as the letters' size (no space above or below), so a letter can fill its cell. */
private val TIGHT = LineHeightStyle(LineHeightStyle.Alignment.Center, LineHeightStyle.Trim.Both)

/** True for a plain letter; words and actions get a frame (and their small name) so they stand apart from letters. */
private val GAP = 6.dp

private fun letterStyle(color: Color) = TextStyle(
    color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
    lineHeight = 1.em, lineHeightStyle = TIGHT, platformStyle = PlatformTextStyle(includeFontPadding = false),
)

private val LookItem.isLetter get() = kind == LookItem.Kind.CONSONANT || kind == LookItem.Kind.VOWEL

/**
 * What is in one group box: a single choice drawn as large as fits (with its small name under it), or several laid
 * out in rows and columns shaped like the box.
 */
@Composable
fun BoardItems(items: List<LookItem>, color: (LookItem) -> Color, dim: Color, modifier: Modifier = Modifier) {
    if (items.isNotEmpty() && items.all { it.kind == LookItem.Kind.PHRASE }) return PhraseLines(items, color, dim, modifier)
    when (items.size) {
        0 -> {}
        1 -> {
            val it = items[0]
            val sub = subText(it.sub, LocalShowEnglish.current).orEmpty()
            Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                val style = letterStyle(color(it))
                if (it.isLetter) {
                    BoxWithConstraints(Modifier.fillMaxWidth().weight(1f)) {
                        val px = with(LocalDensity.current) { maxWidth.toPx() to maxHeight.toPx() }
                        InkText(it.label, style, rememberInkSize(listOf(it.label), style, px.first, px.second), Modifier.fillMaxSize())
                    }
                } else {
                    FitText(it.label, style, 20f, 300f, Modifier.fillMaxWidth().weight(1f))
                }
                if (sub.isNotEmpty()) FitText(sub, TextStyle(color = dim, textAlign = TextAlign.Center), 12f, 34f, Modifier.fillMaxWidth().weight(0.25f))
            }
        }
        else -> BoxWithConstraints(modifier.fillMaxSize()) {
            val n = items.size
            val cols = ceil(sqrt(n * maxWidth.value / maxHeight.value.coerceAtLeast(1f))).roundToInt().coerceIn(1, n)
            val rows = ceil(n / cols.toFloat()).roundToInt()
            // All letters in the box share one size: the largest at which each fits its cell.
            val gapPx = with(LocalDensity.current) { GAP.toPx() }
            val cellW = (constraints.maxWidth - gapPx * (cols - 1)) / cols
            val cellH = (constraints.maxHeight - gapPx * (rows - 1)) / rows
            val letterSp = rememberInkSize(items.filter { it.isLetter }.map { it.label }, letterStyle(dim), cellW, cellH)
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(GAP)) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(GAP)) {
                        for (col in 0 until cols) {
                            val it = items.getOrNull(r * cols + col)
                            val framed = it != null && !it.isLetter
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .then(if (framed) Modifier.border(2.dp, color(it!!).copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(3.dp) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (it != null) {
                                    if (!framed) {
                                        InkText(it.label, letterStyle(color(it)), letterSp, Modifier.fillMaxSize())
                                    } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                                        FitText(it.label, letterStyle(color(it)), 10f, 400f, Modifier.fillMaxWidth().weight(1f))
                                        val sub = subText(it.sub, LocalShowEnglish.current).orEmpty()
                                        if (framed && sub.isNotEmpty() && sub != it.label) {
                                            FitText(sub, TextStyle(color = dim, textAlign = TextAlign.Center), 8f, 18f, Modifier.fillMaxWidth().weight(0.35f))
                                        }
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

/** Breaks only between words, never inside one: a word joiner between the letters of each word. */
private fun wordsOnly(s: String) = s.split(" ").joinToString(" ") { w -> w.toList().joinToString("\u2060") }

/**
 * Sentences in a box: one sentence as big as fits (on up to three lines, its English under it); several as a list,
 * one framed line each, all at the same (largest fitting) size, in their order.
 */
@Composable
private fun PhraseLines(items: List<LookItem>, color: (LookItem) -> Color, dim: Color, modifier: Modifier) {
    if (items.size == 1) {
        val style = TextStyle(
            fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.08.em,
            platformStyle = PlatformTextStyle(includeFontPadding = false),
        )
        val it = items[0]
        val sub = subText(it.sub, LocalShowEnglish.current).orEmpty()
        Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
            FitText(wordsOnly(it.label), style.copy(color = color(it)), 16f, 160f, Modifier.fillMaxWidth().weight(1f), maxLines = 3, stepSp = 2f)
            if (sub.isNotEmpty()) FitText(sub, TextStyle(color = dim, textAlign = TextAlign.Center), 12f, 30f, Modifier.fillMaxWidth().weight(0.2f), maxLines = 2)
        }
        return
    }
    SameSizeLines(items.map { wordsOnly(it.label) }, color(items[0]), modifier)
}

/**
 * Several short lines (sentences, places) one under another, a thin rule between them, all at one size: the
 * largest at which every one of them fits its line on at most two lines.
 */
@Composable
fun SameSizeLines(labels: List<String>, color: Color, modifier: Modifier = Modifier, marked: Set<Int> = emptySet(), markColor: Color = Color.Transparent) {
    val style = TextStyle(
        color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.08.em,
        platformStyle = PlatformTextStyle(includeFontPadding = false),
    )
    BoxWithConstraints(modifier.fillMaxSize()) {
        val density = LocalDensity.current
        val measurer = rememberTextMeasurer(cacheSize = 0)
        val fonts = LocalFontFamilyResolver.current
        val n = labels.size.coerceAtLeast(1)
        val padH = with(density) { 12.dp.roundToPx() }  // the line's own padding
        val padV = with(density) { 6.dp.roundToPx() }
        val gapPx = with(density) { GAP.roundToPx() }
        val cellW = (constraints.maxWidth - padH).coerceAtLeast(1)
        val cellH = ((constraints.maxHeight - gapPx * (n - 1)) / n - padV).coerceAtLeast(1)
        val fontSp = remember(labels, cellW, cellH, density, fonts) {
            labels.minOfOrNull { l ->
                fitFontSize(12f, 120f, 2f) { sp ->
                    measurer.measure(
                        AnnotatedString(l), style.copy(fontSize = sp.sp), TextOverflow.Clip, softWrap = true, maxLines = 2,
                        constraints = Constraints(maxWidth = cellW, maxHeight = cellH), density = density, fontFamilyResolver = fonts,
                    )
                }
            } ?: 12f
        }
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(GAP)) {
            labels.forEachIndexed { i, l ->
                // A thin rule between lines (no frames: the box's own edge must stay the clearest line on screen).
                val rule = color.copy(alpha = 0.3f)
                // A marked line (a group that opens) sits on its own tinted band.
                val mark = i in marked
                Box(
                    Modifier.weight(1f).fillMaxWidth()
                        .drawBehind { if (i > 0) drawLine(rule, Offset(size.width * 0.1f, -GAP.toPx() / 2), Offset(size.width * 0.9f, -GAP.toPx() / 2), strokeWidth = 2.dp.toPx()) }
                        .then(if (mark) Modifier.clip(RoundedCornerShape(10.dp)).background(markColor) else Modifier)
                        .padding(horizontal = 6.dp, vertical = 3.dp),
                    contentAlignment = Alignment.Center,
                ) {
                    BasicText(l, Modifier.fillMaxWidth(), style = style.copy(fontSize = fontSp.sp), maxLines = 2, softWrap = true, overflow = TextOverflow.Clip)
                }
            }
        }
    }
}
