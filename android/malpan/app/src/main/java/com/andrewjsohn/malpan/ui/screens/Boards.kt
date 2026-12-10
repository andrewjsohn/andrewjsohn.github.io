package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.Category
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.ui.PainUi
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyGrid
import com.andrewjsohn.malpan.ui.components.KeyStyle
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

const val PHRASES_PER_PAGE = 5

class PhraseActions(
    val open: (String?) -> Unit = {},
    val page: (Int) -> Unit = {},
    val choose: (Phrase) -> Unit = {},
    val help: () -> Unit = {},
)

/**
 * Ready-made sentences. First a page of topics (with 네 / 아니요 always at the top), then the topic's sentences, five
 * to a page. Pages instead of scrolling, because scrolling is hard with weak fingers.
 */
@Composable
fun PhraseBoard(
    categories: List<Category>,
    recent: Category,
    open: String?,
    phrases: List<Phrase>,
    page: Int,
    access: Access,
    actions: PhraseActions,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
) {
    val p = LocalPalette.current
    val rows = mutableListOf<List<Key>>()
    val weights = mutableListOf<Float>()
    if (open == null) {
        val answers = categories.firstOrNull { it.id == DefaultPhrases.ANSWERS }?.phrases.orEmpty()
        val yes = answers.firstOrNull { it.ko == "네" } ?: Phrase("네", "Yes.")
        val no = answers.firstOrNull { it.ko == "아니요" } ?: Phrase("아니요", "No.")
        rows += listOf(
            Key("yes", "네", "Yes", color = p.pain[0], maxSp = 64) { actions.choose(yes) },
            Key("no", "아니요", "No", color = p.danger, maxSp = 64) { actions.choose(no) },
            Key("help", "도와\n주세요!", "Help!", weight = 0.8f, color = Color(0xFFFFC400), maxSp = 34, description = "도와주세요 · Help (alarm)", onSelect = actions.help),
        )
        weights += 1.3f
        val topics = categories + recent
        topics.chunked(2).forEach { pair ->
            rows += pair.map { c ->
                Key("cat:${c.id}", c.ko, c.en, style = KeyStyle.PLAIN, maxSp = 36) { actions.open(c.id) }
            }
            weights += 1f
        }
    } else {
        val pages = ((phrases.size + PHRASES_PER_PAGE - 1) / PHRASES_PER_PAGE).coerceAtLeast(1)
        val pg = page.coerceIn(0, pages - 1)
        val shown = phrases.drop(pg * PHRASES_PER_PAGE).take(PHRASES_PER_PAGE)
        if (shown.isEmpty()) {
            val hint = if (open == DefaultPhrases.SAVED) "비어 있어요. 글을 쓰고 ★저장을 누르세요" else "아직 없어요"
            rows += listOf(Key("empty", hint, if (open == DefaultPhrases.SAVED) "Empty. Write a message and tap Save." else "Nothing yet", enabled = false, maxSp = 28) {})
            weights += 1f
        }
        shown.forEachIndexed { i, ph ->
            rows += listOf(Key("ph$i", ph.ko, ph.en.ifBlank { null }, maxSp = 40) { actions.choose(ph) })
            weights += 1f
        }
        // Keep rows the same height on a short last page.
        repeat(PHRASES_PER_PAGE - maxOf(shown.size, 1)) { rows += listOf(Key("pad$it", "", enabled = false) {}); weights += 1f }
        rows += listOf(
            Key("topics", "◀ 주제", "Topics", style = KeyStyle.ACTION, maxSp = 30) { actions.open(null) },
            Key("prev", "◀ 이전", "${pg + 1} / $pages", style = KeyStyle.ACTION, enabled = pg > 0, maxSp = 30) { actions.page(pg - 1) },
            Key("next", "다음 ▶", "more", style = KeyStyle.ACTION, enabled = pg < pages - 1, maxSp = 30) { actions.page(pg + 1) },
        )
        weights += 0.9f
    }
    KeyGrid(rows.filter { it.isNotEmpty() }, access, modifier, rowWeights = weights, signals = signals)
}

class PainActions(
    val part: (Pain.Part) -> Unit = {},
    val level: (Int) -> Unit = {},
    val kind: (Pain.Kind) -> Unit = {},
    val step: (Int) -> Unit = {},
    val reset: () -> Unit = {},
    val speak: () -> Unit = {},
)

/** Pain in three taps: where, how much (0–10), what kind. The message is built as you go, in both languages. */
@Composable
fun PainBoard(
    state: PainUi,
    access: Access,
    actions: PainActions,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
) {
    val p = LocalPalette.current
    val titles = listOf("① 어디가 아파요?  Where?", "② 얼마나 아파요?  How much?", "③ 어떻게 아파요?  What kind?")
    Column(modifier) {
        Text(
            titles[state.step],
            color = p.text,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        )
        val rows = mutableListOf<List<Key>>()
        when (state.step) {
            0 -> {
                Pain.parts.chunked(4).forEach { r ->
                    rows += r.map { part ->
                        Key(
                            "part:${part.ko}", part.ko, part.en,
                            style = if (state.part == part) KeyStyle.SELECTED else KeyStyle.PLAIN, maxSp = 40,
                        ) { actions.part(part) }
                    }
                }
                rows += listOf(
                    Key("reset", "처음부터", "start over", style = KeyStyle.ACTION, maxSp = 28, onSelect = actions.reset),
                    Key("toLevel", "얼마나 ▶", "how much", style = KeyStyle.ACTION, maxSp = 30) { actions.step(1) },
                )
            }
            1 -> {
                listOf(0..3, 4..7, 8..10).forEach { r ->
                    rows += r.map { n ->
                        val sub = when (n) { 0 -> "안 아픔"; 5 -> "중간"; 10 -> "최악"; else -> null }
                        Key(
                            "level:$n", "$n", sub,
                            color = if (state.level == n) p.selected else p.pain[Pain.band(n)], maxSp = 64,
                        ) { actions.level(n) }
                    }
                }
                rows += listOf(
                    Key("toPart", "◀ 어디", "where", style = KeyStyle.ACTION, maxSp = 30) { actions.step(0) },
                    Key("toKind", "어떻게 ▶", "what kind", style = KeyStyle.ACTION, maxSp = 30) { actions.step(2) },
                )
            }
            else -> {
                Pain.kinds.chunked(2).forEach { r ->
                    rows += r.map { k ->
                        Key(
                            "kind:${k.label}", k.label, k.en.removePrefix("It's ").removeSuffix("."),
                            style = if (state.kind == k) KeyStyle.SELECTED else KeyStyle.PLAIN, maxSp = 34,
                        ) { actions.kind(k) }
                    }
                }
                rows += listOf(
                    Key("toLevel", "◀ 얼마나", "how much", style = KeyStyle.ACTION, maxSp = 30) { actions.step(1) },
                    Key("speak", "말하기", "Speak", style = KeyStyle.SPEAK, maxSp = 34, onSelect = actions.speak),
                )
            }
        }
        KeyGrid(rows, access, Modifier.weight(1f).fillMaxWidth(), signals = signals)
    }
}
