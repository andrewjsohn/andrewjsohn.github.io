package com.andrewjsohn.malpan.ui.screens

import android.os.SystemClock
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.material3.Button
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateListOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathEffect
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke as DrawStroke
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.Stroke
import com.andrewjsohn.malpan.ui.InkUi
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyGrid
import com.andrewjsohn.malpan.ui.components.KeyStyle
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import kotlinx.coroutines.delay

class DrawActions(
    val read: (List<Stroke>, Float, Float) -> Unit = { _, _, _ -> },
    val choose: (String) -> Unit = {},
    val clearCandidates: () -> Unit = {},
    val backspace: () -> Unit = {},
    val space: () -> Unit = {},
    val speak: () -> Unit = {},
    val download: () -> Unit = {},
)

/**
 * Finger writing: draw Korean letters on the pad and the phone reads them (on the phone itself, no internet needed once
 * the handwriting pack is downloaded). The best guesses come up as big keys; tap one to add it.
 */
@Composable
fun DrawScreen(
    ink: InkUi,
    packReady: Boolean?,
    pauseMs: Int,
    access: Access,
    actions: DrawActions,
    modifier: Modifier = Modifier,
    /** Sideways screen: the pad on the left, guesses and buttons on the right. */
    wide: Boolean = false,
) {
    val p = LocalPalette.current
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val times = remember { mutableStateListOf<List<Long>>() }
    var live by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var version by remember { mutableIntStateOf(0) }
    val currentActions by rememberUpdatedState(actions)

    fun clearPad() { strokes.clear(); times.clear(); live = emptyList(); version++ }

    // Read the writing once the finger has been off the pad for a moment.
    LaunchedEffect(version) {
        if (strokes.isEmpty()) return@LaunchedEffect
        delay(pauseMs.toLong())
        val data = strokes.indices.map { i -> Stroke(strokes[i].indices.map { j -> Triple(strokes[i][j].x, strokes[i][j].y, times[i][j]) }) }
        currentActions.read(data, padSize.width.toFloat(), padSize.height.toFloat())
    }

    @Composable
    fun Candidates(m: Modifier) {
        val candidates = ink.candidates
        val top = if (candidates.isEmpty()) {
            listOf(
                Key(
                    "hint", if (ink.reading) "읽는 중…" else if (wide) "왼쪽에 손가락으로 쓰세요" else "아래에 손가락으로 쓰세요",
                    if (wide) "Write on the left with a finger" else "Write below with a finger",
                    enabled = false, maxSp = 30,
                ) {},
            )
        } else {
            candidates.mapIndexed { i, c ->
                Key("cand$i", c, style = KeyStyle.SELECTED, maxSp = 48) { currentActions.choose(c); clearPad() }
            }
        }
        KeyGrid(listOf(top), access, m)
    }

    @Composable
    fun Pad(m: Modifier) {
        Box(
            m
                .clip(RoundedCornerShape(18.dp))
                .background(p.panel)
                .border(2.dp, p.border, RoundedCornerShape(18.dp))
                .onSizeChanged { padSize = it }
                .systemGestureExclusion()
                .testTag("drawpad")
                .pointerInput(Unit) {
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        val pts = mutableListOf(down.position)
                        val ts = mutableListOf(SystemClock.uptimeMillis())
                        live = pts.toList()
                        version++ // a new stroke postpones reading
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            if (!ch.pressed) break
                            pts += ch.position
                            ts += SystemClock.uptimeMillis()
                            live = pts.toList()
                        }
                        live = emptyList()
                        // A brush or a dot is almost always a slip (Hangul has no dot strokes): drop it.
                        val length = pts.zipWithNext { a, b -> (b - a).getDistance() }.sum()
                        if (length >= 8.dp.toPx()) {
                            strokes += pts.toList()
                            times += ts.toList()
                        }
                        version++
                    }
                },
        ) {
            Canvas(Modifier.fillMaxSize()) {
                // Faint guide: a centre cross, so letters are written a good size.
                val guide = p.border.copy(alpha = 0.25f)
                val dash = PathEffect.dashPathEffect(floatArrayOf(18f, 18f))
                drawLine(guide, Offset(size.width / 2, 0f), Offset(size.width / 2, size.height), 3f, pathEffect = dash)
                drawLine(guide, Offset(0f, size.height / 2), Offset(size.width, size.height / 2), 3f, pathEffect = dash)
                val w = 14.dp.toPx()
                (strokes + listOf(live)).forEach { s ->
                    if (s.isEmpty()) return@forEach
                    val path = Path().apply { moveTo(s[0].x, s[0].y); s.drop(1).forEach { lineTo(it.x, it.y) } }
                    drawPath(path, p.text, style = DrawStroke(w, cap = StrokeCap.Round, join = StrokeJoin.Round))
                }
            }
            if (packReady == false) {
                Column(
                    Modifier.align(Alignment.Center).padding(20.dp),
                    horizontalAlignment = Alignment.CenterHorizontally,
                    verticalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    Text(
                        "손글씨 인식 언어팩(약 20MB)이 필요해요\nHandwriting pack needed (about 20 MB)",
                        color = p.text, fontSize = 20.sp, textAlign = TextAlign.Center, fontWeight = FontWeight.SemiBold,
                    )
                    Button(onClick = actions.download) { Text("지금 받기 · Download", fontSize = 20.sp) }
                }
            }
        }

    }

    val undoStroke = Key("undoStroke", "한 획 지우기", "undo stroke", style = KeyStyle.ACTION, maxSp = 26, enabled = strokes.isNotEmpty()) {
        strokes.removeAt(strokes.lastIndex); times.removeAt(times.lastIndex); version++
        if (strokes.isEmpty()) currentActions.clearCandidates()
    }
    val clear = Key("clearpad", "다시 쓰기", "clear pad", style = KeyStyle.ACTION, maxSp = 26) { clearPad(); currentActions.clearCandidates() }
    val back = Key("back", "⌫", "지우기", style = KeyStyle.DANGER, onSelect = actions.backspace)
    val space = Key("space", "띄어쓰기", "space", style = KeyStyle.ACTION, maxSp = 28, onSelect = actions.space)
    val speak = Key("speak", "말하기", "Speak", weight = 1.4f, style = KeyStyle.SPEAK, maxSp = 34, onSelect = actions.speak)

    if (wide) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pad(Modifier.weight(1.45f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Candidates(Modifier.fillMaxWidth().weight(1f))
                KeyGrid(listOf(listOf(undoStroke, clear), listOf(back, space), listOf(speak)), access, Modifier.fillMaxWidth().weight(2.2f))
            }
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Candidates(Modifier.fillMaxWidth().weight(0.9f))
            Pad(Modifier.weight(3.0f).fillMaxWidth())
            KeyGrid(listOf(listOf(undoStroke, clear, back), listOf(space, speak)), access, Modifier.fillMaxWidth().weight(1.7f))
        }
    }
}
