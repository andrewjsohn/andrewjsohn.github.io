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
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Home
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.onLongClick
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import com.andrewjsohn.malpan.ui.components.FitText
import com.andrewjsohn.malpan.ui.components.LocalShowEnglish
import androidx.compose.material3.Icon
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import com.andrewjsohn.malpan.hangul.Message
import com.andrewjsohn.malpan.ui.TranslationUi
import com.andrewjsohn.malpan.ui.components.accessibleClick
import com.andrewjsohn.malpan.ui.components.LocalTouchGuard
import androidx.compose.ui.input.pointer.PointerEvent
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
    /** Show the 말하기 (speak) key. */
    speak: Boolean = true,
    /**
     * The roomy layout (the page has the whole screen, no tabs or message panel beside it): a much bigger pad, the
     * guesses as a stack of big keys (best first), and the editing keys in a compact block under them.
     */
    roomy: Boolean = false,
) {
    val p = LocalPalette.current
    val strokes = remember { mutableStateListOf<List<Offset>>() }
    val times = remember { mutableStateListOf<List<Long>>() }
    var live by remember { mutableStateOf<List<Offset>>(emptyList()) }
    var padSize by remember { mutableStateOf(IntSize.Zero) }
    var version by remember { mutableIntStateOf(0) }
    val currentActions by rememberUpdatedState(actions)
    val touchGuard = LocalTouchGuard.current
    val guardOn = access.multiTouchGuard

    fun clearPad() { strokes.clear(); times.clear(); live = emptyList(); version++ }

    // Read the writing once the finger has been off the pad for a moment.
    LaunchedEffect(version) {
        if (strokes.isEmpty()) return@LaunchedEffect
        delay(pauseMs.toLong())
        val data = strokes.indices.map { i -> Stroke(strokes[i].indices.map { j -> Triple(strokes[i][j].x, strokes[i][j].y, times[i][j]) }) }
        currentActions.read(data, padSize.width.toFloat(), padSize.height.toFloat())
    }

    // A phone held sideways is short: the editing keys under the guesses keep only their Korean, so it stays big, and
    // only the best three guesses are shown, so each gets a taller row.
    val short = roomy && wide && LocalConfiguration.current.screenHeightDp < 500

    /** The roomy page before anything is written: the Korean and its English together, in the middle of the guess area. */
    @Composable
    fun Hint(m: Modifier) {
        val ko = if (ink.reading) "읽는 중…" else if (wide) "왼쪽에 손가락으로 쓰세요" else "아래에 손가락으로 쓰세요"
        val enText = if (ink.reading) "Reading…" else if (wide) "Write on the left with a finger" else "Write below with a finger"
        Box(m) { Column(
            Modifier
                .fillMaxSize()
                .clip(RoundedCornerShape(16.dp))
                .background(p.key.copy(alpha = 0.35f))
                .border(1.5.dp, p.border.copy(alpha = 0.5f), RoundedCornerShape(16.dp))
                .semantics(mergeDescendants = true) { contentDescription = "$ko $enText" }
                .testTag("key:hint")
                .padding(horizontal = 12.dp, vertical = 8.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterVertically),
        ) {
            FitText(
                keepParts(ko),
                style = TextStyle(color = p.keyText.copy(alpha = 0.6f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.1.em),
                minSp = 14f, maxSp = 40f, maxLines = 3, stepSp = 2f, wholeWords = true,
                modifier = Modifier.fillMaxWidth().weight(1f, fill = false),
            )
            if (LocalShowEnglish.current) Text(
                enText, color = p.keyText.copy(alpha = 0.5f), fontSize = 18.sp, lineHeight = 21.sp, textAlign = TextAlign.Center,
                maxLines = 2, overflow = TextOverflow.Ellipsis, modifier = Modifier.fillMaxWidth(),
            )
        } }
    }

    @Composable
    fun Candidates(m: Modifier) {
        // The usual layout keeps the four guesses it always had, in one row; the roomy one stacks up to five.
        val candidates = ink.candidates.take(if (!roomy) 4 else if (short) 3 else ink.candidates.size)
        if (roomy && candidates.isEmpty()) { Hint(m.testTag("draw-guesses")); return }
        val top = if (candidates.isEmpty()) {
            listOf(
                Key(
                    "hint", if (ink.reading) "읽는 중…" else if (wide) "왼쪽에 손가락으로 쓰세요" else "아래에 손가락으로 쓰세요",
                    if (ink.reading) "Reading…" else if (wide) "Write on the left with a finger" else "Write below with a finger",
                    enabled = false, maxSp = if (roomy) 40 else 30,
                ) {},
            )
        } else {
            candidates.mapIndexed { i, c ->
                Key("cand$i", c, style = KeyStyle.SELECTED, maxSp = 48, description = c) { currentActions.choose(c); clearPad() }
            }
        }
        if (!roomy) { KeyGrid(listOf(top), access, m.testTag("draw-guesses")); return }
        // Roomy: the best guess first and biggest (blue, a ★ in its corner); the others plain, below or beside it.
        // Whole words only: a guess of several words wraps between them, never inside one.
        val keys = candidates.mapIndexed { i, c ->
            Key(
                "cand$i", keepParts(c), weight = if (i == 0 && !wide) 1.4f else 1f,
                style = if (i == 0) KeyStyle.SELECTED else KeyStyle.PLAIN, maxSp = if (i == 0) 96 else 80,
                corner = if (i == 0) "★" else null, description = c,
            ) { currentActions.choose(c); clearPad() }
        }
        if (wide) {
            KeyGrid(keys.map { listOf(it) }, access, m.testTag("draw-guesses"), rowWeights = keys.indices.map { if (it == 0) 1.35f else 1f })
        } else {
            // Upright: two rows (the best two, then the rest).
            val rows = listOf(keys.take(2), keys.drop(2)).filter { it.isNotEmpty() }
            KeyGrid(rows, access, m.testTag("draw-guesses"))
        }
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
                .pointerInput(guardOn) {
                    // Two places touching (a finger and a knuckle): the stroke in progress is dropped, and none is
                    // started until every touch has lifted.
                    fun crowded(ev: PointerEvent) = guardOn && (touchGuard?.crowded == true || ev.changes.count { it.pressed } > 1)
                    awaitEachGesture {
                        val down = awaitFirstDown()
                        down.consume()
                        var spoiled = crowded(currentEvent)
                        val pts = mutableListOf(down.position)
                        val ts = mutableListOf(SystemClock.uptimeMillis())
                        version++ // any touch on the pad postpones reading, even a refused one
                        if (spoiled) touchGuard?.refused(down.uptimeMillis) else live = pts.toList()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            if (!spoiled && crowded(ev)) {
                                spoiled = true
                                live = emptyList()
                                touchGuard?.refused(ch.uptimeMillis)
                            }
                            if (!ch.pressed) break
                            if (spoiled) continue
                            pts += ch.position
                            ts += SystemClock.uptimeMillis()
                            live = pts.toList()
                        }
                        live = emptyList()
                        // (Reading what was already written waits until this touch has lifted.)
                        if (spoiled) { version++; return@awaitEachGesture }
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

    fun en(s: String) = if (short) null else s
    // On a short screen the editing keys are never bigger than the guesses above them.
    val editSp = if (short) 20 else 26
    val undoStroke = Key("undoStroke", "한 획 지우기", en("undo stroke"), style = KeyStyle.ACTION, maxSp = editSp, enabled = strokes.isNotEmpty()) {
        strokes.removeAt(strokes.lastIndex); times.removeAt(times.lastIndex); version++
        if (strokes.isEmpty()) currentActions.clearCandidates()
    }
    val clear = Key("clearpad", "다시 쓰기", en("clear pad"), style = KeyStyle.ACTION, maxSp = editSp) { clearPad(); currentActions.clearCandidates() }
    val back = Key("back", "⌫", if (short) null else "지우기", description = "지우기", style = KeyStyle.DANGER, onSelect = actions.backspace)
    val space = Key("space", "띄어쓰기", en("space"), style = KeyStyle.ACTION, maxSp = if (short) editSp else 28, onSelect = actions.space)
    val speakKey = Key("speak", "말하기", "Speak", weight = 1.4f, style = KeyStyle.SPEAK, maxSp = 34, onSelect = actions.speak)

    if (roomy) {
        val edit = Modifier.testTag("draw-edit-keys")
        if (wide) {
            // The pad gets about 63% of the width; guesses take most of the column beside it.
            Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Pad(Modifier.weight(1.7f).fillMaxHeight())
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Candidates(Modifier.fillMaxWidth().weight(3f))
                    KeyGrid(listOf(listOf(undoStroke, clear), listOf(back, space)), access, edit.fillMaxWidth().weight(if (short) 1.5f else 1.15f))
                    if (speak) KeyGrid(listOf(listOf(speakKey)), access, Modifier.fillMaxWidth().weight(0.6f))
                }
            }
        } else {
            Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
                Candidates(Modifier.fillMaxWidth().weight(1.45f))
                Pad(Modifier.weight(4f).fillMaxWidth())
                KeyGrid(listOf(listOf(undoStroke, clear, back, space)), access, edit.fillMaxWidth().weight(0.62f))
                if (speak) KeyGrid(listOf(listOf(speakKey)), access, Modifier.fillMaxWidth().weight(0.5f))
            }
        }
    } else if (wide) {
        Row(modifier, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Pad(Modifier.weight(1.45f).fillMaxHeight())
            Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Candidates(Modifier.fillMaxWidth().weight(1f))
                val rows = listOf(listOf(undoStroke, clear), listOf(back, space)) + if (speak) listOf(listOf(speakKey)) else emptyList()
                KeyGrid(rows, access, Modifier.fillMaxWidth().weight(if (speak) 2.2f else 1.5f))
            }
        }
    } else {
        Column(modifier, verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Candidates(Modifier.fillMaxWidth().weight(0.9f))
            Pad(Modifier.weight(3.0f).fillMaxWidth())
            KeyGrid(listOf(listOf(undoStroke, clear, back), if (speak) listOf(space, speakKey) else listOf(space)), access, Modifier.fillMaxWidth().weight(1.7f))
        }
    }
}

/** What the slim strip above the roomy 쓰기 page can do. */
class DrawStripActions(
    val home: () -> Unit = {},
    /** Opens the editor on a long press on the message; null: the message does nothing when touched. */
    val edit: (() -> Unit)? = {},
    val settings: () -> Unit = {},
    /** Starts Look mode (the 눈 button); null when that button is turned off in settings. */
    val look: (() -> Unit)? = null,
)

/**
 * The thin line along the top of the roomy 쓰기 page, in place of the tabs and the message panel: the message on one
 * line (its start gives way with "…" so the end being written stays in sight), the English small under it, then 눈 (if
 * turned on), 설정 and ◀ 처음 at the right end. The buttons sit above the guesses, not above the pad, and the message
 * opens the editor only on a long press: a stroke started a little too high never leaves the page or opens anything.
 */
@Composable
fun DrawStrip(
    message: Message,
    translation: TranslationUi,
    access: Access,
    actions: DrawStripActions,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
    val height = if (tablet) 76.dp else 58.dp
    Row(
        modifier
            .fillMaxWidth()
            .height(height)
            .background(p.panel, RoundedCornerShape(bottomStart = 18.dp, bottomEnd = 18.dp))
            .padding(horizontal = 6.dp, vertical = 5.dp)
            .testTag("draw-strip"),
        horizontalArrangement = Arrangement.spacedBy(10.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Column(
            Modifier
                .weight(1f)
                .fillMaxHeight()
                .clip(RoundedCornerShape(12.dp))
                .then(
                    actions.edit?.let { edit ->
                        Modifier
                            .pointerInput(Unit) { detectTapGestures(onLongPress = { edit() }) }
                            .semantics { onLongClick("고치기 · Edit") { edit(); true } }
                    } ?: Modifier,
                )
                .testTag("draw-message")
                .padding(horizontal = 8.dp),
            verticalArrangement = Arrangement.Center,
        ) {
            val english = when (translation.state) {
                TranslationUi.State.DONE -> translation.text
                TranslationUi.State.PARTIAL -> translation.text + " …"
                TranslationUi.State.WORKING -> translation.text
                else -> ""
            }.takeIf { !message.isEmpty && it.isNotBlank() }
            val koSp = if (english != null) (if (tablet) 34 else 24) else (if (tablet) 42 else 30)
            if (message.isEmpty) {
                Text("여기에 글이 나와요", color = p.textDim, fontSize = koSp.sp, fontWeight = FontWeight.Medium, maxLines = 1, overflow = TextOverflow.Ellipsis)
            } else {
                val shown = buildAnnotatedString {
                    append(message.text)
                    withStyle(SpanStyle(color = p.composing, textDecoration = TextDecoration.Underline)) { append(message.composing) }
                    if (message.cycleOpen || message.tail.isNotEmpty()) withStyle(SpanStyle(color = p.composing)) { append("▏") }
                    append(message.tail)
                }
                Text(
                    shown, color = p.text, fontSize = koSp.sp, lineHeight = (koSp * 1.15f).sp, fontWeight = FontWeight.Bold,
                    maxLines = 1, softWrap = false, overflow = TextOverflow.StartEllipsis, modifier = Modifier.fillMaxWidth().testTag("draw-message-text"),
                )
            }
            if (english != null) Text(
                english, color = p.textDim, fontSize = (if (tablet) 17 else 13).sp, lineHeight = (if (tablet) 19 else 15).sp,
                maxLines = 1, softWrap = false, overflow = TextOverflow.StartEllipsis, modifier = Modifier.fillMaxWidth().testTag("draw-translation"),
            )
        }
        val small = Modifier.width(if (tablet) 92.dp else 64.dp)
        if (actions.look != null) StripButton(Icons.Filled.Visibility, "눈", "눈 · Look", access, small.testTag("draw-look"), actions.look)
        StripButton(Icons.Filled.Settings, "설정", "설정 · Settings", access, small.testTag("draw-settings"), actions.settings)
        StripButton(Icons.Filled.Home, "◀ 처음", "처음 · Home", access, Modifier.width(if (tablet) 150.dp else 104.dp).testTag("draw-home"), actions.home)
    }
}

@Composable
private fun StripButton(icon: ImageVector, label: String, description: String, access: Access, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
    Row(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(p.action)
            .border(1.dp, p.border.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .accessibleClick(access, label = description, onClick = onClick)
            .padding(horizontal = 6.dp),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (label.startsWith("◀")) {
            Text(label, color = p.actionText, fontSize = (if (tablet) 26 else 19).sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false)
        } else {
            Icon(icon, null, tint = p.actionText, modifier = Modifier.size(if (tablet) 28.dp else 22.dp))
            Text(label, color = p.actionText, fontSize = (if (tablet) 17 else 13).sp, fontWeight = FontWeight.Bold, maxLines = 1, softWrap = false, modifier = Modifier.padding(start = 3.dp))
        }
    }
}
