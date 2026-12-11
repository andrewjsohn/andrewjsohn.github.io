package com.andrewjsohn.malpan.ui.components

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
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import com.andrewjsohn.malpan.gaze.LookItem
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** True for a plain letter; words and actions get a frame (and their small name) so they stand apart from letters. */
private val LookItem.isLetter get() = kind == LookItem.Kind.CONSONANT || kind == LookItem.Kind.VOWEL

/**
 * What is in one group box: a single choice drawn as large as fits (with its small name under it), or several laid
 * out in rows and columns shaped like the box.
 */
@Composable
fun BoardItems(items: List<LookItem>, color: (LookItem) -> Color, dim: Color, modifier: Modifier = Modifier) {
    when (items.size) {
        0 -> {}
        1 -> {
            val it = items[0]
            val sub = subText(it.sub, LocalShowEnglish.current).orEmpty()
            Column(modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                FitText(it.label, TextStyle(color = color(it), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), 20f, 300f, Modifier.fillMaxWidth().weight(1f))
                if (sub.isNotEmpty()) FitText(sub, TextStyle(color = dim, textAlign = TextAlign.Center), 12f, 34f, Modifier.fillMaxWidth().weight(0.25f))
            }
        }
        else -> BoxWithConstraints(modifier.fillMaxSize()) {
            val n = items.size
            val cols = ceil(sqrt(n * maxWidth.value / maxHeight.value.coerceAtLeast(1f))).roundToInt().coerceIn(1, n)
            val rows = ceil(n / cols.toFloat()).roundToInt()
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (r in 0 until rows) {
                    Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        for (col in 0 until cols) {
                            val it = items.getOrNull(r * cols + col)
                            val framed = it != null && !it.isLetter
                            Box(
                                Modifier.weight(1f).fillMaxHeight()
                                    .then(if (framed) Modifier.border(2.dp, color(it!!).copy(alpha = 0.6f), RoundedCornerShape(10.dp)).padding(3.dp) else Modifier),
                                contentAlignment = Alignment.Center,
                            ) {
                                if (it != null) {
                                    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
                                        FitText(
                                            it.label,
                                            TextStyle(color = color(it), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                                            10f, 120f, Modifier.fillMaxWidth().weight(1f),
                                        )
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
