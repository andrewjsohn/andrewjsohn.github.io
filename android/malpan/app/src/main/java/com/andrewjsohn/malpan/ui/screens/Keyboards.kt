package com.andrewjsohn.malpan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.andrewjsohn.malpan.hangul.Cheonjiin
import com.andrewjsohn.malpan.hangul.Message
import com.andrewjsohn.malpan.ui.JamoPage
import com.andrewjsohn.malpan.ui.components.Access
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

private fun Key.reweighted(w: Float) = Key(id, label, sub, w, style, color, enabled, maxSp, align, description, corner, preview, onSelect)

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
