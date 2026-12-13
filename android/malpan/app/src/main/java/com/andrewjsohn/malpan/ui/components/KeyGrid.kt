package com.andrewjsohn.malpan.ui.components

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.tween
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
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Immutable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.foundation.systemGestureExclusion
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.SelectOn
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import com.andrewjsohn.malpan.ui.theme.Palette
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow
import kotlin.math.hypot

/** False when the small English under keys is turned off (settings): see [subText]. */
val LocalShowEnglish = staticCompositionLocalOf { true }

/**
 * A key's small second line as it should be shown: whole when English is on; otherwise only its Korean parts
 * ("한 단계 · back a step" → "한 단계"), and nothing when it is only English ("Speak", "head").
 */
fun subText(sub: String?, english: Boolean): String? {
    if (sub == null || english) return sub
    return sub.split("·").map { it.trim() }
        .filter { part -> part.isNotEmpty() && !(part.any { it in 'a'..'z' || it in 'A'..'Z' } && part.none { it in '가'..'힣' || it in 'ㄱ'..'ㆎ' }) }
        .joinToString(" · ").ifEmpty { null }
}

/** The extra row every grid shows while scanning: switch screen, undo, clear, help. Empty when not provided. */
val LocalScanNav = staticCompositionLocalOf<List<Key>> { emptyList() }

enum class KeyStyle { PLAIN, CONSONANT, VOWEL, ACTION, SPEAK, DANGER, SELECTED }

/** One big key. [label] is drawn as large as fits; [sub] is a smaller line under it (usually the English). */
@Immutable
class Key(
    val id: String,
    val label: String,
    val sub: String? = null,
    val weight: Float = 1f,
    val style: KeyStyle = KeyStyle.PLAIN,
    val color: Color? = null,
    val enabled: Boolean = true,
    /** Largest label size; long labels shrink to fit. */
    val maxSp: Int = 96,
    val align: TextAlign = TextAlign.Center,
    val description: String? = null,
    /** A small hint in the top corner (e.g. the other letters a 천지인 key cycles to). */
    val corner: String? = null,
    /** What the word will look like if this key is chosen (shown in the big preview), e.g. "물 자" for ㅏ. */
    val preview: String? = null,
    /** Drawn in place of [label] and [sub] (which still name the key for the preview, speech and accessibility). */
    val content: (@Composable (color: Color) -> Unit)? = null,
    val onSelect: () -> Unit,
)

/** The touch settings that matter to [KeyGrid]. */
@Immutable
data class Access(
    val selectOn: SelectOn = SelectOn.RELEASE,
    val holdMs: Int = 0,
    val repeatGuardMs: Int = 350,
    val scan: ScanMode = ScanMode.OFF,
    val scanMs: Int = 1500,
    val haptics: Boolean = true,
    /** Refuse a press while two places touch the screen at once (see [Settings.multiTouchGuard]). */
    val multiTouchGuard: Boolean = true,
) {
    /**
     * The same settings for the caregiver's small buttons (tabs, message panel buttons, the 쓰기 strip): with
     * [Settings.smallButtonsInstant] on, no hold time, so they respond at once. The two-touch guard stays: a knuckle
     * landing on one of them while a finger is on a key must not clear, speak or show the message.
     */
    fun forCaregiver(s: Settings): Access = if (s.smallButtonsInstant) copy(holdMs = 0) else this

    companion object {
        fun of(s: Settings) = Access(s.selectOn, s.holdMs, s.repeatGuardMs, s.scan, s.scanMs, s.haptics, s.multiTouchGuard)

        /** With [SelectOn.PRESS] and the two-touch guard, how long a touch waits before choosing, to see whether a second one follows. */
        const val SETTLE_MS = 90
    }
}

/**
 * A grid of big keys made for weak or shaky fingers.
 *
 * - The whole grid is one touch target: there are no dead gaps, and a touch between keys goes to the nearest one.
 * - With [SelectOn.RELEASE] the key under the finger lights up and is chosen when the finger lifts, so a finger that
 *   lands on the wrong key can slide to the right one first.
 * - With a hold time (the shortest press that counts), a bar fills on the key under the finger: with
 *   [SelectOn.RELEASE] the key is chosen on lift only if the finger has been on it that long (a brush is ignored); with
 *   [SelectOn.PRESS] it is chosen once the bar is full.
 * - With [Access.multiTouchGuard], nothing is chosen while two places touch the screen (a finger and a knuckle): a
 *   second touch cancels the press, and a press begun while another touch is down is ignored. "Touches" then waits
 *   [Access.SETTLE_MS] before choosing, so a second touch landing just after the first is caught too.
 * - Touches right after a choice are ignored ([Access.repeatGuardMs]), so a tremor doesn't type twice.
 * - Scanning: rows, then keys, light up in turn and any touch anywhere on the grid (or a switch press arriving on
 *   [signals]) picks the lit one. In step mode a swipe moves the light and a tap picks.
 */
@Composable
fun KeyGrid(
    rows: List<List<Key>>,
    access: Access,
    modifier: Modifier = Modifier,
    rowWeights: List<Float>? = null,
    gap: Dp = 6.dp,
    signals: Flow<Unit> = emptyFlow(),
    /**
     * Lay [rows] out as columns instead: each "row" is a column (its weight a share of the width) and its keys stack
     * down it (each key's weight a share of the height). Scanning still goes row (column) first, then key.
     */
    transpose: Boolean = false,
) {
    val p = LocalPalette.current
    val view = LocalView.current
    // While scanning, every grid ends with the navigation row (other screens, undo, clear, help) so a
    // one-signal user can reach everything, not only this grid's keys.
    val nav = LocalScanNav.current
    val allRows = if (access.scan != ScanMode.OFF && nav.isNotEmpty()) rows + listOf(nav) else rows
    val baseWeights = rowWeights ?: List(rows.size) { 1f }
    val weights = if (allRows.size > rows.size) baseWeights + 0.8f else baseWeights
    @Suppress("NAME_SHADOWING") val rows = allRows
    val currentRows by rememberUpdatedState(rows)
    val currentWeights by rememberUpdatedState(weights)
    val structure = rows.map { r -> r.map { it.id } }

    var pressed by remember { mutableStateOf<Pair<Int, Int>?>(null) }
    var dwellToken by remember { mutableIntStateOf(0) }
    val dwell = remember { Animatable(0f) }
    // "Long ago", so the very first touch is never taken for a repeat (uptime can be small just after boot).
    var lastFire by remember { mutableStateOf(Long.MIN_VALUE / 4) }
    var lastSignal by remember { mutableStateOf(Long.MIN_VALUE / 4) }
    var gridOrigin by remember { mutableStateOf(Offset.Zero) }
    var gridSize by remember { mutableStateOf(Size.Zero) }

    // Scanning state: level 0 = rows, 1 = keys in [scanRow]. Reset whenever the keys change.
    var scanLevel by remember { mutableIntStateOf(0) }
    var scanRow by remember { mutableIntStateOf(firstRow(rows)) }
    var scanKey by remember { mutableIntStateOf(0) }
    var scanLoops by remember { mutableIntStateOf(0) }
    var scanTick by remember { mutableIntStateOf(0) }
    val singleRow = rows.count { r -> r.any { it.enabled } } == 1
    val currentSingleRow by rememberUpdatedState(singleRow)

    // The big preview (if on): shared by every grid; this grid's own token, so it only ever hides its own key.
    val preview = LocalKeyPreview.current
    val touchGuard = LocalTouchGuard.current
    val previewOwner = remember { Any() }
    // The key under the finger that has just been chosen: the preview stops showing it (and it isn't read out)
    // until the finger moves to another key, since what it would make has now been made.
    var chosen by remember { mutableStateOf<Pair<Int, Int>?>(null) }

    fun fire(r: Int, k: Int, guard: Boolean = true) {
        val key = currentRows.getOrNull(r)?.getOrNull(k) ?: return
        if (!key.enabled) return
        val now = SystemClock.uptimeMillis()
        if (guard && now - lastFire < access.repeatGuardMs) return
        lastFire = now
        chosen = r to k
        // At once, not a frame later: reading the key aloud must not cut off speech the key itself starts.
        preview?.hide(previewOwner)
        if (access.haptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
        key.onSelect()
    }

    fun scanReset() {
        scanLevel = if (currentSingleRow) 1 else 0
        scanRow = firstRow(currentRows)
        scanKey = firstKey(currentRows.getOrNull(scanRow))
        scanLoops = 0
    }

    fun scanAdvance() {
        val rs = currentRows
        if (scanLevel == 0) {
            scanRow = nextRow(rs, scanRow)
        } else {
            val row = rs.getOrNull(scanRow) ?: return scanReset()
            val next = nextKey(row, scanKey)
            if (next <= scanKey) {
                scanLoops++
                if (scanLoops >= 2 && !currentSingleRow) { scanLevel = 0; scanLoops = 0; return }
            }
            scanKey = next
        }
    }

    fun scanSignal() {
        val rs = currentRows
        val row = rs.getOrNull(scanRow) ?: return scanReset()
        if (scanLevel == 0) {
            val enabled = row.indices.filter { row[it].enabled }
            if (enabled.size == 1) { fire(scanRow, enabled[0], guard = false); scanReset() } else {
                scanLevel = 1; scanKey = firstKey(row); scanLoops = 0
            }
        } else {
            fire(scanRow, scanKey, guard = false)
            scanReset()
        }
        scanTick++
    }

    /** A scanning "pick", from a touch or a switch; ignored if it comes too soon after the last one (tremor, bounce). */
    fun guardedSignal() {
        val now = SystemClock.uptimeMillis()
        if (now - lastSignal < maxOf(access.repeatGuardMs, 150)) return
        lastSignal = now
        scanSignal()
    }

    LaunchedEffect(structure, access.scan) {
        pressed = null
        dwell.snapTo(0f)
        if (access.scan != ScanMode.OFF) scanReset()
    }
    val onSignal by rememberUpdatedState({ guardedSignal() })

    LaunchedEffect(structure, access.scan, access.scanMs, scanTick) {
        if (access.scan != ScanMode.AUTO) return@LaunchedEffect
        while (true) {
            delay(access.scanMs.toLong())
            scanAdvance()
        }
    }

    LaunchedEffect(signals, access.scan) {
        signals.collect { if (access.scan != ScanMode.OFF) onSignal() }
    }

    LaunchedEffect(pressed, dwellToken) {
        dwell.snapTo(0f)
        if (pressed != null && access.holdMs > 0) dwell.animateTo(1f, tween(access.holdMs, easing = LinearEasing))
    }

    // Tell the big preview (if one is on) which key the finger is resting on, and where that key is.
    if (preview != null) {
        val owner = previewOwner
        val at = pressed?.takeIf { it != chosen }
        val pointedKey = at?.let { (r, k) -> rows.getOrNull(r)?.getOrNull(k) }
        val gapPx = with(LocalDensity.current) { gap.toPx() }
        LaunchedEffect(preview, pointedKey, at, gridOrigin, gridSize) {
            if (at == null || pointedKey == null || gridSize == Size.Zero) {
                preview.hide(owner)
            } else {
                val local = keyBounds(rows, weights, gridSize.width, gridSize.height, gapPx, at.first, at.second, transpose)
                preview.show(owner, PointedKey(pointedKey, local.translate(gridOrigin), if (access.holdMs > 0) ({ dwell.value }) else null))
            }
        }
        DisposableEffect(preview) { onDispose { preview.hide(owner) } }
    }

    Box(
        modifier
            .onGloballyPositioned {
                gridOrigin = it.positionInRoot()
                gridSize = Size(it.size.width.toFloat(), it.size.height.toFloat())
            }
            // Keep Android's edge back-gesture from stealing a slide-to-correct that starts on an edge key.
            .systemGestureExclusion()
            .pointerInput(structure, access, transpose) {
                val gapPx = gap.toPx()
                fun hit(o: Offset): Pair<Int, Int>? {
                    if (o.x < 0 || o.y < 0 || o.x > size.width || o.y > size.height) return null
                    return hitTest(currentRows, currentWeights, size.width.toFloat(), size.height.toFloat(), gapPx, o, transpose)
                }
                awaitEachGesture {
                    val down = awaitFirstDown(requireUnconsumed = false)
                    down.consume()
                    if (access.scan == ScanMode.AUTO) {
                        // Any touch is the signal, taken the moment the finger lands (what is lit then is picked).
                        guardedSignal()
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            if (!ch.pressed) break
                        }
                        return@awaitEachGesture
                    }
                    if (access.scan == ScanMode.STEP) {
                        // A swipe moves the light; a tap picks.
                        var moved = 0f
                        while (true) {
                            val ev = awaitPointerEvent()
                            val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                            ch.consume()
                            moved = maxOf(moved, hypot(ch.position.x - down.position.x, ch.position.y - down.position.y))
                            if (!ch.pressed) break
                        }
                        if (moved > 48.dp.toPx()) scanAdvance() else guardedSignal()
                        return@awaitEachGesture
                    }

                    var cur = hit(down.position)
                    chosen = null
                    // Two places touching (here or anywhere on the screen): this press is never chosen.
                    fun crowded(ev: PointerEvent) = access.multiTouchGuard &&
                        (touchGuard?.crowded == true || ev.changes.count { it.pressed } > 1)
                    var spoiled = crowded(currentEvent)
                    fun spoil(at: Long) {
                        spoiled = true
                        pressed = null
                        preview?.hide(previewOwner)
                        touchGuard?.refused(at)
                    }
                    pressed = cur
                    if (spoiled) spoil(down.uptimeMillis)
                    try {
                    // When the finger came onto the key it is on: by the clock (for waiting) and by the touch's own time
                    // (for how long it was held when it lifts).
                    var enteredAt = SystemClock.uptimeMillis()
                    var enteredAtEvent = down.uptimeMillis
                    var lastAt = down.uptimeMillis
                    var fired = false
                    val press = access.selectOn == SelectOn.PRESS
                    // With "touches": the hold time, or (with the two-touch guard) a moment to see whether a second
                    // touch follows; nothing to wait for with "lifts".
                    val waitMs = when {
                        !press -> 0
                        access.holdMs > 0 -> access.holdMs
                        access.multiTouchGuard -> Access.SETTLE_MS
                        else -> 0
                    }
                    if (press && waitMs == 0 && cur != null && !spoiled) {
                        fire(cur.first, cur.second); fired = true
                    }
                    while (true) {
                        val waiting = waitMs > 0 && !fired && cur != null && !spoiled
                        val ev = if (waiting) {
                            val left = waitMs - (SystemClock.uptimeMillis() - enteredAt)
                            if (left <= 0) null else withTimeoutOrNull(left) { awaitPointerEvent() }
                        } else awaitPointerEvent()
                        if (ev == null) {
                            if (access.multiTouchGuard && touchGuard?.crowded == true) spoil(lastAt)
                            else cur?.let { fire(it.first, it.second) }
                            fired = true
                            continue
                        }
                        val ch = ev.changes.firstOrNull { it.id == down.id } ?: break
                        lastAt = ch.uptimeMillis
                        if (!spoiled && crowded(ev)) spoil(ch.uptimeMillis)
                        if (!ch.pressed) {
                            val c = cur
                            if (!fired && !spoiled && c != null) {
                                // "Lifts": chosen now if the finger was on this key long enough. "Touches" with the
                                // two-touch guard, lifted before the settle time: chosen now (a quick tap still counts).
                                val held = ch.uptimeMillis - enteredAtEvent
                                if (!press && held >= access.holdMs) fire(c.first, c.second)
                                else if (press && access.holdMs == 0) fire(c.first, c.second)
                            }
                            break
                        }
                        ch.consume()
                        if (spoiled) continue
                        val h = hit(ch.position)
                        if (h != cur) {
                            cur = h
                            chosen = null
                            enteredAt = SystemClock.uptimeMillis()
                            enteredAtEvent = ch.uptimeMillis
                            pressed = h
                            dwellToken++
                            // Sliding onto another key after a hold-choice lets the next key be chosen by holding too.
                            if (press && access.holdMs > 0) fired = false
                        }
                    }
                    } finally {
                        pressed = null
                        preview?.hide(previewOwner)
                    }
                }
            },
    ) {
        @Composable
        fun cells(r: Int, row: List<Key>, cellModifier: (Key) -> Modifier) = row.forEachIndexed { k, key ->
            val isPressed = pressed == (r to k)
            val keyLit = access.scan != ScanMode.OFF && scanLevel == 1 && scanRow == r && scanKey == k
            KeyCell(
                key = key,
                pressed = isPressed,
                lit = keyLit,
                dwell = if (isPressed && access.holdMs > 0) dwell.value else 0f,
                p = p,
                modifier = cellModifier(key),
            )
        }
        fun litBorder(r: Int) = if (access.scan != ScanMode.OFF && scanLevel == 0 && scanRow == r) {
            Modifier.border(5.dp, p.scan, RoundedCornerShape(18.dp)).padding(3.dp)
        } else Modifier
        if (transpose) {
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(gap)) {
                rows.forEachIndexed { r, row ->
                    Column(
                        Modifier.weight(weights.getOrElse(r) { 1f }).fillMaxHeight().then(litBorder(r)),
                        verticalArrangement = Arrangement.spacedBy(gap),
                    ) { cells(r, row) { Modifier.weight(it.weight).fillMaxWidth() } }
                }
            }
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(gap)) {
            rows.forEachIndexed { r, row ->
                Row(
                    Modifier.weight(weights.getOrElse(r) { 1f }).fillMaxWidth().then(litBorder(r)),
                    horizontalArrangement = Arrangement.spacedBy(gap),
                ) { cells(r, row) { Modifier.weight(it.weight).fillMaxHeight() } }
            }
        }
    }
}

@Composable
private fun KeyCell(key: Key, pressed: Boolean, lit: Boolean, dwell: Float, p: Palette, modifier: Modifier) {
    val (bg, fg) = when {
        pressed || lit -> p.pressed to Color.White
        key.color != null -> key.color to (if (key.color.luminance() > 0.45f) Color.Black else Color.White)
        else -> when (key.style) {
            KeyStyle.PLAIN -> p.key to p.keyText
            KeyStyle.CONSONANT -> p.consonant to p.keyText
            KeyStyle.VOWEL -> p.vowel to p.keyText
            KeyStyle.ACTION -> p.action to p.actionText
            KeyStyle.SPEAK -> p.speak to p.speakText
            KeyStyle.DANGER -> p.danger to p.dangerText
            KeyStyle.SELECTED -> p.selected to p.selectedText
        }
    }
    val shape = RoundedCornerShape(16.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (key.enabled) bg else bg.copy(alpha = 0.35f))
            .then(
                when {
                    lit -> Modifier.border(6.dp, p.scan, shape)
                    pressed -> Modifier.border(4.dp, p.scan, shape)
                    else -> Modifier.border(1.5.dp, p.border.copy(alpha = 0.5f), shape)
                },
            )
            .drawBehind {
                if (dwell > 0f) drawRect(p.scan.copy(alpha = 0.55f), size = Size(size.width * dwell, size.height))
            }
            .testTag("key:${key.id}")
            .semantics {
                role = Role.Button
                contentDescription = key.description ?: listOfNotNull(key.label, key.sub, key.corner).joinToString(" ")
                onClick { if (key.enabled) key.onSelect(); true }
                if (!key.enabled) disabled()
            }
            .padding(horizontal = 6.dp, vertical = 4.dp),
        contentAlignment = Alignment.Center,
    ) {
        val color = if (key.enabled) fg else fg.copy(alpha = 0.5f)
        if (key.corner != null) {
            Text(
                key.corner,
                color = color.copy(alpha = 0.8f),
                fontSize = 17.sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopEnd).padding(end = 4.dp, top = 2.dp),
            )
        }
        if (key.content != null) {
            Box(Modifier.fillMaxSize()) { key.content.invoke(color) }
        } else Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
            FitText(
                key.label,
                style = TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = key.align, lineHeight = 1.05.em, platformStyle = PlatformTextStyle(includeFontPadding = false)),
                minSp = 12f,
                maxSp = key.maxSp.toFloat(),
                modifier = Modifier.weight(1f).fillMaxWidth(),
                maxLines = if (' ' in key.label || '\n' in key.label) 3 else 1,
                stepSp = 2f,
                // A label kept in whole words (word joiners between its letters, see keepParts) shrinks rather than
                // breaking inside a word.
                wholeWords = '\u2060' in key.label,
            )
            val sub = subText(key.sub, LocalShowEnglish.current)
            if (sub != null) {
                FitText(
                    sub,
                    style = TextStyle(color = color.copy(alpha = 0.85f), fontWeight = FontWeight.Medium, textAlign = key.align),
                    minSp = 10f,
                    maxSp = 18f,
                    modifier = Modifier.fillMaxWidth(),
                    maxLines = 2,
                )
            }
        }
    }
}

private fun Color.luminance(): Float = 0.2126f * red + 0.7152f * green + 0.0722f * blue

private fun firstRow(rows: List<List<Key>>): Int = rows.indexOfFirst { r -> r.any { it.enabled } }.coerceAtLeast(0)

private fun nextRow(rows: List<List<Key>>, from: Int): Int {
    if (rows.isEmpty()) return 0
    var i = from
    repeat(rows.size) {
        i = (i + 1) % rows.size
        if (rows[i].any { it.enabled }) return i
    }
    return from
}

private fun firstKey(row: List<Key>?): Int = row?.indexOfFirst { it.enabled }?.coerceAtLeast(0) ?: 0

private fun nextKey(row: List<Key>, from: Int): Int {
    if (row.isEmpty()) return 0
    var i = from
    repeat(row.size) {
        i = (i + 1) % row.size
        if (row[i].enabled) return i
    }
    return from
}

/**
 * Which key a point belongs to. Rows and keys are laid out by weight with [gap] between them; a point in a gap goes
 * to the nearer neighbour, so there is nowhere on the grid that does nothing.
 */
internal fun hitTest(rows: List<List<Key>>, rowWeights: List<Float>, width: Float, height: Float, gap: Float, o: Offset, transpose: Boolean = false): Pair<Int, Int>? {
    if (rows.isEmpty()) return null
    if (transpose) return hitTest(rows, rowWeights, height, width, gap, Offset(o.y, o.x))
    val r = band(List(rows.size) { rowWeights.getOrElse(it) { 1f } }, height, gap, o.y)
    val row = rows[r]
    if (row.isEmpty()) return null
    val k = band(row.map { it.weight }, width, gap, o.x)
    return r to k
}

/** Where key [k] of row [r] is drawn, in the grid's own coordinates (px). Matches the layout in [KeyGrid]. */
internal fun keyBounds(rows: List<List<Key>>, rowWeights: List<Float>, width: Float, height: Float, gap: Float, r: Int, k: Int, transpose: Boolean = false): Rect {
    if (transpose) return keyBounds(rows, rowWeights, height, width, gap, r, k).let { Rect(it.top, it.left, it.bottom, it.right) }
    val (top, bottom) = bandSpan(List(rows.size) { rowWeights.getOrElse(it) { 1f } }, height, gap, r)
    val (left, right) = bandSpan(rows[r].map { it.weight }, width, gap, k)
    return Rect(left, top, right, bottom)
}

/** Start and end of weighted band [i] along a [length] split into bands with [gap] between them. */
internal fun bandSpan(weights: List<Float>, length: Float, gap: Float, i: Int): Pair<Float, Float> {
    val total = weights.sum()
    val usable = length - gap * (weights.size - 1)
    var edge = 0f
    for (j in 0 until i) edge += usable * weights[j] / total + gap
    return edge to edge + usable * weights[i] / total
}

/** Index of the weighted band containing [pos], counting half of each gap to the band on either side. */
internal fun band(weights: List<Float>, length: Float, gap: Float, pos: Float): Int {
    val total = weights.sum()
    val usable = length - gap * (weights.size - 1)
    var edge = 0f
    for (i in weights.indices) {
        val end = edge + usable * weights[i] / total
        if (pos < end + gap / 2 || i == weights.lastIndex) return i
        edge = end + gap
    }
    return weights.lastIndex
}
