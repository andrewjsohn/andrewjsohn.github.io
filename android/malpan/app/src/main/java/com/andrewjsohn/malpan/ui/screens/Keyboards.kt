package com.andrewjsohn.malpan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.unit.Dp
import com.andrewjsohn.malpan.hangul.Cheonjiin
import com.andrewjsohn.malpan.hangul.Message
import com.andrewjsohn.malpan.ui.JamoPage
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.gaze.LookItem
import com.andrewjsohn.malpan.gaze.LookPage
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.BoardItems
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyGrid
import com.andrewjsohn.malpan.ui.components.KeyStyle
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/** Everything the keyboards can do; the view model supplies these. */
class KeyboardActions(
    val jamo: (Char) -> Unit = {},
    val stroke: (Char) -> Unit = {},
    val consonantKey: (Int) -> Unit = {},
    val cjSpace: () -> Unit = {},
    val space: () -> Unit = {},
    val punctuation: () -> Unit = {},
    val type: (String) -> Unit = {},
    val backspace: () -> Unit = {},
    val speak: () -> Unit = {},
    val suggestion: (String) -> Unit = {},
    val page: (JamoPage) -> Unit = {},
    val cjNumbers: (Boolean) -> Unit = {},
)

private fun suggestionRow(suggestions: List<String>, a: KeyboardActions): List<Key> =
    suggestions.mapIndexed { i, w -> Key("sug$i", w, style = KeyStyle.SELECTED, maxSp = 40) { a.suggestion(w) } }

private fun backspaceKey(a: KeyboardActions) = Key("back", "⌫", "지우기", style = KeyStyle.DANGER, description = "한 글자 지우기 · Delete", onSelect = a.backspace)
private fun speakKey(a: KeyboardActions, weight: Float = 1.2f) =
    Key("speak", "말하기", "Speak", weight = weight, style = KeyStyle.SPEAK, maxSp = 36, onSelect = a.speak)

private fun digitRows(a: KeyboardActions): List<List<Key>> = listOf(
    listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("?", "0", "."),
).map { r -> r.map { d -> Key("n$d", d) { a.type(d) } } }

/** What the word before the cursor becomes if [change] is applied, for the big key preview. */
private fun previewOf(message: Message?, change: (Message) -> Message): String? =
    message?.let { change(it).lastWord.takeLast(6).ifEmpty { null } }

/**
 * Lays out letter rows plus action keys (delete, space, speak…). Upright, the actions are one row along the bottom.
 * Sideways ([wide]) there is little height, so the actions become a column on the right instead and the letters get
 * the full height: each row gets its share of the actions (the last rows first), and keys are re-weighted so every
 * row fills the same width.
 */
internal fun arrange(letters: List<List<Key>>, actions: List<Key>, wide: Boolean): List<List<Key>> {
    if (!wide || letters.isEmpty()) return letters + listOf(actions)
    val n = letters.size
    val counts = IntArray(n)
    if (actions.size <= n) {
        for (i in 0 until actions.size) counts[n - actions.size + i] = 1
    } else {
        val base = actions.size / n
        val extra = actions.size % n
        for (i in 0 until n) counts[i] = base + if (i >= n - extra) 1 else 0
    }
    var next = 0
    val rows = letters.mapIndexed { i, row ->
        val add = actions.subList(next, next + counts[i]).map { it.reweighted(1f) }
        next += counts[i]
        row + add
    }
    val width = rows.maxOf { r -> r.sumOf { it.weight.toDouble() } }.toFloat()
    return rows.map { r ->
        val sum = r.sumOf { it.weight.toDouble() }.toFloat()
        if (sum == width) r else r.map { it.reweighted(it.weight * width / sum) }
    }
}

internal fun Key.reweighted(w: Float) = Key(id, label, sub, w, style, color, enabled, maxSp, align, description, corner, preview, content, onSelect)

/**
 * The 천지인 keypad: three vowel strokes and seven consonant keys, twelve keys in all, so each is huge.
 * Press a consonant key again to change it (ㄱ → ㅋ → ㄲ); "다음" ends that, so the same key can start a new letter.
 */
@Composable
fun CheonjiinKeyboard(
    suggestions: List<String>,
    cycleOpen: Boolean,
    numbers: Boolean,
    access: Access,
    actions: KeyboardActions,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
    /** Sideways screen: action keys go in a column on the right. */
    wide: Boolean = false,
    /** The message, so the big preview can show what each key would make. */
    message: Message? = null,
) {
    val a = actions
    val rows = mutableListOf<List<Key>>()
    if (suggestions.isNotEmpty()) rows += suggestionRow(suggestions, a)
    if (numbers) {
        rows += arrange(
            digitRows(a),
            listOf(backspaceKey(a), Key("hangul", "한글", "Korean", style = KeyStyle.ACTION, maxSp = 36) { a.cjNumbers(false) }, speakKey(a)),
            wide,
        )
    } else {
        fun stroke(c: Char, name: String) =
            Key("s$c", c.toString(), style = KeyStyle.VOWEL, description = name, preview = previewOf(message) { Cheonjiin.stroke(it, c) }) { a.stroke(c) }
        fun cons(i: Int): Key {
            val g = Cheonjiin.consonantKeys[i]
            return Key(
                "c$i", g.take(1), style = KeyStyle.CONSONANT, description = g, corner = g.drop(1),
                preview = previewOf(message) { Cheonjiin.consonant(it, i) },
            ) { a.consonantKey(i) }
        }
        val letters = listOf(
            listOf(stroke(Cheonjiin.PERSON, "인 ㅣ"), stroke(Cheonjiin.HEAVEN, "천 ㆍ"), stroke(Cheonjiin.EARTH, "지 ㅡ")),
            listOf(cons(0), cons(1), cons(2)),
            listOf(cons(3), cons(4), cons(5)),
            listOf(
                Key("punct", ". ?", "! ,", style = KeyStyle.ACTION, maxSp = 44, onSelect = a.punctuation),
                cons(6),
                if (cycleOpen) Key("next", "다음", "▶ next", style = KeyStyle.SELECTED, maxSp = 40, onSelect = a.cjSpace)
                else Key("space", "띄어쓰기", "space", style = KeyStyle.ACTION, maxSp = 32, onSelect = a.cjSpace),
            ),
        )
        rows += arrange(
            letters,
            listOf(backspaceKey(a), Key("num", "123", "숫자", style = KeyStyle.ACTION, maxSp = 40) { a.cjNumbers(true) }, speakKey(a)),
            wide,
        )
    }
    val weights = rows.mapIndexed { i, _ -> if (i == 0 && suggestions.isNotEmpty()) 0.75f else 1f }
    KeyGrid(rows, access, modifier, rowWeights = weights, signals = signals)
}

/**
 * Big letters: every consonant or vowel has its own key. After a consonant the vowels come up, and after a vowel the
 * consonants, so each page has few, large keys.
 */
@Composable
fun JamoKeyboard(
    page: JamoPage,
    suggestions: List<String>,
    access: Access,
    actions: KeyboardActions,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
    /** Sideways screen: action keys go in a column on the right. */
    wide: Boolean = false,
    /** The message, so the big preview can show what each key would make. */
    message: Message? = null,
) {
    val a = actions
    fun c(ch: Char) = Key("j$ch", ch.toString(), style = KeyStyle.CONSONANT, preview = previewOf(message) { it.typeJamo(ch) }) { a.jamo(ch) }
    fun v(ch: Char) = Key("j$ch", ch.toString(), style = KeyStyle.VOWEL, preview = previewOf(message) { it.typeJamo(ch) }) { a.jamo(ch) }
    fun go(id: String, label: String, sub: String, to: JamoPage) = Key(id, label, sub, style = KeyStyle.ACTION, maxSp = 34) { a.page(to) }
    val actionRow = listOf(
        backspaceKey(a),
        Key("space", "띄어쓰기", "space", style = KeyStyle.ACTION, maxSp = 28, onSelect = a.space),
        if (page == JamoPage.NUMBERS) go("toHangul", "한글", "Korean", JamoPage.CONSONANTS) else go("toNum", "123", "숫자", JamoPage.NUMBERS),
        speakKey(a, 1.3f),
    )
    val letters = mutableListOf<List<Key>>()
    when (page) {
        JamoPage.CONSONANTS -> {
            letters += "ㄱㄴㄷㄹ".map(::c)
            letters += "ㅁㅂㅅㅇ".map(::c)
            letters += "ㅈㅊㅋㅌ".map(::c)
            letters += listOf(c('ㅍ'), c('ㅎ'), go("toDouble", "ㄲㅆ", "쌍자음", JamoPage.DOUBLES), go("toVowel", "ㅏ▶", "모음", JamoPage.VOWELS))
        }
        JamoPage.DOUBLES -> {
            letters += "ㄲㄸㅃ".map(::c)
            letters += listOf(c('ㅆ'), c('ㅉ'), go("toCons", "◀ㄱ", "자음", JamoPage.CONSONANTS))
        }
        JamoPage.VOWELS -> {
            letters += "ㅏㅑㅓㅕ".map(::v)
            letters += "ㅗㅛㅜㅠ".map(::v)
            letters += "ㅡㅣㅐㅔ".map(::v)
            letters += listOf(go("toCons", "◀ㄱ", "자음", JamoPage.CONSONANTS), v('ㅘ'), v('ㅝ'), go("toMore", "ㅚ…", "모음 더", JamoPage.MORE_VOWELS))
        }
        JamoPage.MORE_VOWELS -> {
            letters += "ㅒㅖㅙ".map(::v)
            letters += "ㅚㅞㅟ".map(::v)
            letters += listOf(v('ㅢ'), go("toVowel", "◀ㅏ", "모음", JamoPage.VOWELS), go("toCons", "◀ㄱ", "자음", JamoPage.CONSONANTS))
        }
        JamoPage.NUMBERS -> {
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("?", "0", "."))
                .forEach { r -> letters += r.map { d -> Key("n$d", d) { a.type(d) } } }
        }
    }
    val rows = mutableListOf<List<Key>>()
    if (suggestions.isNotEmpty()) rows += suggestionRow(suggestions, a)
    rows += arrange(letters, actionRow, wide)
    val weights = rows.mapIndexed { i, _ -> if (i == 0 && suggestions.isNotEmpty()) 0.75f else 1f }
    KeyGrid(rows, access, modifier, rowWeights = weights, signals = signals)
}

/** Width of the back / clear-all column sideways, as a share of one box: narrow, so the boxes get the room. */
const val GROUP_SIDE_WEIGHT = 0.45f

/**
 * Sideways with a box under the message: the panel width that makes that box exactly as wide as the boxes in the
 * grid. [width] is the whole screen's; [rail] is the tabs' strip, [gap] the keys' gap (also the grid's padding).
 */
fun groupPanelWidth(width: Dp, shownInGrid: Int, rail: Dp, gap: Dp, pad: Dp): Dp {
    val cols = groupGrid(shownInGrid, wide = true).second
    // Grid: width - rail - panel - 2·gap padding, holding cols boxes + the side column with cols gaps between them;
    // panel = box + 2·pad.
    val box = (width - rail - pad * 2 - gap * 2 - gap * cols) / (cols + GROUP_SIDE_WEIGHT + 1)
    return box + pad * 2
}

/** What the group keyboard's keys do. */
class GroupActions(
    val open: (Int) -> Unit = {},
    val back: () -> Unit = {},
    val clearAll: () -> Unit = {},
)

/** Rows and columns for [n] group boxes: two rows sideways (room for the buttons on the right), two columns upright. */
internal fun groupGrid(n: Int, wide: Boolean): Pair<Int, Int> =
    if (wide) { val rows = if (n <= 3) 1 else 2; rows to (n + rows - 1) / rows } else { val cols = if (n <= 1) 1 else 2; (n + cols - 1) / cols to cols }

/**
 * Letters in groups, for a helper pointing for him: the letters (and suggested words, space, delete…) are split into
 * a few big boxes. Choosing a box splits what is in it across the boxes again, until a single thing is chosen.
 * "Back a step" undoes a wrong box; "Clear all" empties the message and starts again.
 *
 * Built on [KeyGrid], so pointing works exactly as on the other keyboards: slide, and lift to choose; the big preview
 * and saying the pointed box work too, and so does scanning.
 */
/** Box [i] of the group keyboard as a key: what is in it, drawn in its own small grid. */
internal fun groupBoxKey(groups: List<List<LookItem>>, i: Int, page: LookPage, message: Message?, open: (Int) -> Unit): Key {
    val items = groups.getOrNull(i).orEmpty()
    if (items.isEmpty()) return Key("g$i:empty", "", enabled = false) {}
    val one = items.singleOrNull()
    val style = when (one?.kind) {
        null -> if (page == LookPage.CONSONANTS) KeyStyle.CONSONANT else KeyStyle.VOWEL
        LookItem.Kind.CONSONANT -> KeyStyle.CONSONANT
        LookItem.Kind.VOWEL -> KeyStyle.VOWEL
        LookItem.Kind.WORD -> KeyStyle.SELECTED
        LookItem.Kind.SPEAK -> KeyStyle.SPEAK
        LookItem.Kind.BACKSPACE -> KeyStyle.DANGER
        else -> KeyStyle.ACTION
    }
    val letter = one?.takeIf { it.kind == LookItem.Kind.CONSONANT || it.kind == LookItem.Kind.VOWEL }
    return Key(
        // The id names what is inside, so a new set of groups counts as new keys (scanning starts over).
        id = "g$i:" + items.joinToString(",") { it.id },
        // What the preview shows and "say the pointed key" reads: the page switch is named (모음/자음), not
        // shown as a letter, since choosing it types nothing.
        label = items.joinToString(" ") { if (it.kind == LookItem.Kind.FLIP) it.sub else it.label },
        sub = one?.sub?.ifEmpty { null },
        style = style,
        description = (if (one == null) "묶음 ${i + 1}: " else "") + items.joinToString(" ") { if (it.sub.isEmpty()) it.label else "${it.label} ${it.sub}" },
        preview = letter?.let { l -> previewOf(message) { it.typeJamo(l.value[0]) } },
        content = { color -> BoardItems(items, { color }, color.copy(alpha = 0.8f)) },
    ) { open(i) }
}

@Composable
fun GroupKeyboard(
    groups: List<List<LookItem>>,
    boxes: Int,
    page: LookPage,
    /** Back a step: inside a group, or right after a pick (which it takes back). */
    canBack: Boolean,
    canClear: Boolean,
    access: Access,
    actions: GroupActions,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
    wide: Boolean = false,
    message: Message? = null,
    /** How many of the boxes are laid out here; the rest (the last box) is drawn elsewhere (the side panel). */
    shown: Int = boxes,
    /** At the top with nothing to take back: ◀뒤로 goes to the 처음 (home) board. */
    backHome: Boolean = false,
) {
    fun box(i: Int) = groupBoxKey(groups, i, page, message, actions.open)
    GroupBoxes(
        List(shown) { box(it) }, shown, groupBackKey(canBack || backHome, backHome, access, actions.back),
        groupClearKey(canClear, wide, actions.clearAll), access, modifier, signals, wide,
    )
}

/**
 * The group keyboard's ◀뒤로: one step back, or at the top of a board ([home]) back to the 처음 board. While scanning
 * it always counts as a key, so the row with "clear all" never holds one key alone (a row with one key is chosen by a
 * single press).
 */
fun groupBackKey(canBack: Boolean, home: Boolean, access: Access, onBack: () -> Unit) = Key(
    // Disabled (on 처음 itself) it promises no step to go back to.
    "groupBack", "◀뒤로", when { home -> "처음으로 · home"; canBack -> "한 단계 · back a step"; else -> null }, style = KeyStyle.ACTION,
    enabled = canBack || access.scan != ScanMode.OFF, maxSp = 40,
    description = if (home) "처음으로 · Home" else "한 단계 뒤로 · Back a step", onSelect = onBack,
)

/** Sideways the buttons are narrow: "전체 지우기" breaks between its words. */
fun groupClearKey(canClear: Boolean, wide: Boolean, onClear: () -> Unit) = Key(
    "groupClear", if (wide) "전체\n지우기" else "전체 지우기", "clear all", style = KeyStyle.DANGER, enabled = canClear, maxSp = 34,
    description = "전체 지우기 · Clear all", onSelect = onClear,
)

/**
 * Big boxes laid out exactly like the group keyboard's: [slots] is how many letter boxes the area holds (the grid is
 * [groupGrid] of it), with ◀뒤로 and 전체 지우기 in a narrow column on the right sideways, or along the bottom upright.
 *
 * With [fill] (the 처음, phrase and pain boards), fewer boxes than slots get the room of the empty ones: sideways, up
 * to a row's worth of boxes become full-height columns (each as wide as a letter box, twice as tall); upright, a
 * column's worth become full-width rows. Without it (the letters), the boxes keep their places and the rest are blank.
 */
@Composable
fun GroupBoxes(
    boxes: List<Key>,
    slots: Int,
    back: Key,
    clear: Key,
    access: Access,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
    wide: Boolean = false,
    fill: Boolean = false,
) {
    val (rows, cols) = groupGrid(slots.coerceAtLeast(1), wide)
    val n = boxes.size
    fun blank(i: Int) = Key("blank$i", "", enabled = false) {}
    // The letters' last row may be short (its boxes a little wider, as always); the other boards keep every box the
    // same size, with blank places at the end.
    fun grid(r: Int, c: Int): List<List<Key>> = List(r) { row ->
        List(c) { col -> row * c + col }.filter { fill || it < n }.map { boxes.getOrNull(it) ?: blank(it) }
    }
    if (wide) {
        val side = listOf(back, clear).map { it.reweighted(GROUP_SIDE_WEIGHT) }
        if (fill && rows == 2 && n in 1..cols) {
            // One tall box per column, the buttons stacked in the last column (a box's weight: how many columns it spans).
            val columns = boxes.map { listOf(it) } + listOf(listOf(back.reweighted(1f), clear.reweighted(1f)))
            KeyGrid(columns, access, modifier, rowWeights = boxes.map { it.weight } + GROUP_SIDE_WEIGHT, signals = signals, transpose = true)
            return
        }
        val c = if (fill) (if (rows == 1) n.coerceAtLeast(1) else (n.coerceAtLeast(1) + rows - 1) / rows) else cols
        val boxRows = grid(rows, c)
        val all = if (rows == 1) listOf(boxRows[0] + side) else boxRows.mapIndexed { r, row -> if (r < 2) row + side[r] else row }
        KeyGrid(all, access, modifier, rowWeights = List(all.size) { 1f }, signals = signals)
    } else {
        val r = if (fill) (if (n <= rows) n.coerceAtLeast(1) else (n + cols - 1) / cols) else rows
        val c = if (fill && n <= rows) 1 else cols
        val all = grid(r, c) + listOf(listOf(back, clear))
        KeyGrid(all, access, modifier, rowWeights = List(r) { 1f } + 0.4f * r / rows, signals = signals)
    }
}
