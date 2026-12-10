package com.andrewjsohn.malpan.ui.screens

import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import com.andrewjsohn.malpan.hangul.Cheonjiin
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

private fun numberRows(a: KeyboardActions, back: Key): List<List<Key>> = listOf(
    listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("?", "0", "."),
).map { r -> r.map { d -> Key("n$d", d) { a.type(d) } } } + listOf(listOf(backspaceKey(a), back, speakKey(a)))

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
) {
    val a = actions
    val rows = mutableListOf<List<Key>>()
    if (suggestions.isNotEmpty()) rows += suggestionRow(suggestions, a)
    if (numbers) {
        rows += numberRows(a, Key("hangul", "한글", "Korean", style = KeyStyle.ACTION, maxSp = 36) { a.cjNumbers(false) })
    } else {
        fun stroke(c: Char, name: String) = Key("s$c", c.toString(), name, style = KeyStyle.VOWEL, description = "$c") { a.stroke(c) }
        fun cons(i: Int): Key {
            val g = Cheonjiin.consonantKeys[i]
            return Key("c$i", g.take(1), g.drop(1).toList().joinToString(" "), style = KeyStyle.CONSONANT, description = g) { a.consonantKey(i) }
        }
        rows += listOf(stroke(Cheonjiin.PERSON, "ㅣ"), stroke(Cheonjiin.HEAVEN, "ㆍ"), stroke(Cheonjiin.EARTH, "ㅡ"))
        rows += listOf(cons(0), cons(1), cons(2))
        rows += listOf(cons(3), cons(4), cons(5))
        rows += listOf(
            Key("punct", ". ?", "! ,", style = KeyStyle.ACTION, maxSp = 44, onSelect = a.punctuation),
            cons(6),
            if (cycleOpen) Key("next", "다음", "▶ next", style = KeyStyle.SELECTED, maxSp = 40, onSelect = a.cjSpace)
            else Key("space", "띄어쓰기", "space", style = KeyStyle.ACTION, maxSp = 32, onSelect = a.cjSpace),
        )
        rows += listOf(
            backspaceKey(a),
            Key("num", "123", "숫자", style = KeyStyle.ACTION, maxSp = 40) { a.cjNumbers(true) },
            speakKey(a),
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
) {
    val a = actions
    fun c(ch: Char) = Key("j$ch", ch.toString(), style = KeyStyle.CONSONANT) { a.jamo(ch) }
    fun v(ch: Char) = Key("j$ch", ch.toString(), style = KeyStyle.VOWEL) { a.jamo(ch) }
    fun go(id: String, label: String, sub: String, to: JamoPage) = Key(id, label, sub, style = KeyStyle.ACTION, maxSp = 34) { a.page(to) }
    val actionRow = listOf(
        backspaceKey(a),
        Key("space", "띄어쓰기", "space", style = KeyStyle.ACTION, maxSp = 28, onSelect = a.space),
        if (page == JamoPage.NUMBERS) go("toHangul", "한글", "Korean", JamoPage.CONSONANTS) else go("toNum", "123", "숫자", JamoPage.NUMBERS),
        speakKey(a, 1.3f),
    )
    val rows = mutableListOf<List<Key>>()
    if (suggestions.isNotEmpty()) rows += suggestionRow(suggestions, a)
    when (page) {
        JamoPage.CONSONANTS -> {
            rows += "ㄱㄴㄷㄹ".map(::c)
            rows += "ㅁㅂㅅㅇ".map(::c)
            rows += "ㅈㅊㅋㅌ".map(::c)
            rows += listOf(c('ㅍ'), c('ㅎ'), go("toDouble", "ㄲㅆ", "쌍자음", JamoPage.DOUBLES), go("toVowel", "ㅏ▶", "모음", JamoPage.VOWELS))
        }
        JamoPage.DOUBLES -> {
            rows += "ㄲㄸㅃ".map(::c)
            rows += listOf(c('ㅆ'), c('ㅉ'), go("toCons", "◀ㄱ", "자음", JamoPage.CONSONANTS))
        }
        JamoPage.VOWELS -> {
            rows += "ㅏㅑㅓㅕ".map(::v)
            rows += "ㅗㅛㅜㅠ".map(::v)
            rows += "ㅡㅣㅐㅔ".map(::v)
            rows += listOf(go("toCons", "◀ㄱ", "자음", JamoPage.CONSONANTS), v('ㅘ'), v('ㅝ'), go("toMore", "ㅚ…", "모음 더", JamoPage.MORE_VOWELS))
        }
        JamoPage.MORE_VOWELS -> {
            rows += "ㅒㅖㅙ".map(::v)
            rows += "ㅚㅞㅟ".map(::v)
            rows += listOf(v('ㅢ'), go("toVowel", "◀ㅏ", "모음", JamoPage.VOWELS), go("toCons", "◀ㄱ", "자음", JamoPage.CONSONANTS))
        }
        JamoPage.NUMBERS -> {
            listOf(listOf("1", "2", "3"), listOf("4", "5", "6"), listOf("7", "8", "9"), listOf("?", "0", "."))
                .forEach { r -> rows += r.map { d -> Key("n$d", d) { a.type(d) } } }
        }
    }
    rows += actionRow
    val weights = rows.mapIndexed { i, _ -> if (i == 0 && suggestions.isNotEmpty()) 0.75f else 1f }
    KeyGrid(rows, access, modifier, rowWeights = weights, signals = signals)
}
