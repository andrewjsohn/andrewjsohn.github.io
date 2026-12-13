package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.BlurOn
import androidx.compose.material.icons.filled.ChatBubble
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.FlashOn
import androidx.compose.material.icons.filled.FolderOpen
import androidx.compose.material.icons.filled.PanTool
import androidx.compose.material.icons.filled.SentimentDissatisfied
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.material3.Text
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.sp
import androidx.compose.material3.Icon
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.gaze.LookItem
import com.andrewjsohn.malpan.ui.MainViewModel.HomeChoice
import com.andrewjsohn.malpan.ui.PainBig
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.Body
import com.andrewjsohn.malpan.ui.components.BodyFigure
import com.andrewjsohn.malpan.ui.components.BoardItems
import com.andrewjsohn.malpan.ui.components.FitText
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyStyle
import com.andrewjsohn.malpan.ui.components.LocalShowEnglish
import com.andrewjsohn.malpan.ui.components.SameSizeLines
import com.andrewjsohn.malpan.ui.components.subText
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

/*
 * The big-box boards for a helper pointing for him, laid out exactly like the group keyboard (same boxes, same
 * ◀뒤로 / 전체 지우기 column): 처음 (home: frequent phrases, spell it, where it hurts or is uncomfortable), 자주 쓰는 말 (the family's
 * frequent phrases) and the pain board's "where" (regions, then places).
 */

/** What the side buttons of a big-box board do, and whether they can. */
class BigBoardActions(
    val open: (Int) -> Unit = {},
    val back: () -> Unit = {},
    val clearAll: () -> Unit = {},
)

/**
 * Splits a board's box keys between the grid and the box under the message ([panel]: sideways with that setting on):
 * the last box goes under the message, as on the letters.
 */
fun panelSplit(keys: List<Key>, panel: Boolean): Pair<List<Key>, Key?> =
    if (!panel) keys to null
    else if (keys.size >= 2) keys.dropLast(1) to keys.last()
    else keys to Key("panel:blank", "", enabled = false) {}

/** A big-box board: [keys] in the group keyboard's layout for [boxes] boxes ([shown] of them here). */
@Composable
fun BigBoard(
    keys: List<Key>,
    boxes: Int,
    shown: Int,
    canBack: Boolean,
    backHome: Boolean,
    canClear: Boolean,
    access: Access,
    actions: BigBoardActions,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
    wide: Boolean = false,
) {
    GroupBoxes(
        keys, shown.coerceAtMost(boxes), groupBackKey(canBack || backHome, backHome, access, actions.back),
        groupClearKey(canClear, wide, actions.clearAll), access, modifier, signals, wide, fill = true,
    )
}

// ---------------------------------------------------------------- 처음 (home)

/** The 처음 board's three boxes: frequent phrases, spell it, where it hurts or is uncomfortable. */
fun homeKeys(choose: (HomeChoice) -> Unit, mirror: Boolean): List<Key> = listOf(
    // A no-break space keeps "쓰는 말" together: 자주 / 쓰는 말 on two lines, never 자주 쓰는 / 말.
    Key(
        "home:phrases", "자주 쓰는 말", "frequent phrases", description = "자주 쓰는 말 · Frequent phrases",
        content = { c -> HomeBoxContent("자주 쓰는\u00A0말", "frequent phrases", c) { m -> Icon(Icons.Filled.ChatBubble, null, m, tint = c.copy(alpha = 0.85f)) } },
    ) { choose(HomeChoice.PHRASES) },
    Key(
        "home:spell", "글자로 쓰기", "spell it", style = KeyStyle.CONSONANT, description = "글자로 쓰기 · Spell it",
        content = { c ->
            HomeBoxContent("글자로 쓰기", "spell it", c) { m ->
                FitText("ㄱㄴㄷ", TextStyle(color = c.copy(alpha = 0.85f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), 20f, 400f, m)
            }
        },
    ) { choose(HomeChoice.SPELL) },
    // A no-break space keeps "불편한 곳" together: 아프거나 / 불편한 곳, never 아프거나 불편한 / 곳.
    Key(
        "home:pain", "아프거나 불편한 곳", "pain or discomfort", color = null, description = "아프거나 불편한 곳 · Pain or discomfort",
        content = { c ->
            val hot = LocalPalette.current.pain[3]
            HomeBoxContent("아프거나 불편한\u00A0곳", "pain or discomfort", c) { m ->
                BodyFigure(Pain.BodyView.FRONT, emptySet(), null, null, null, mirror, outline = c, hot = hot, modifier = m)
            }
        },
    ) { choose(HomeChoice.PAIN) },
)

/** A home box: its picture above (beside, in a wide box) and its name as big as fits, the English small under it. */
@Composable
private fun HomeBoxContent(
    label: String,
    sub: String,
    color: Color,
    labelLines: Int = 2,
    /** The picture's share of an upright box (the rest is the words). */
    pictureShare: Float = 0.5f,
    picture: @Composable (Modifier) -> Unit,
) {
    val shownSub = subText(sub, LocalShowEnglish.current)
    val style = TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.05.em, platformStyle = PlatformTextStyle(includeFontPadding = false))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val words: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.Center) {
                FitText(keepParts(label), style, 16f, 140f, Modifier.fillMaxWidth().weight(1f), maxLines = labelLines, stepSp = 2f, wholeWords = true)
                if (shownSub != null) FitText(shownSub, TextStyle(color = color.copy(alpha = 0.85f), textAlign = TextAlign.Center), 10f, 30f, Modifier.fillMaxWidth().weight(0.22f))
            }
        }
        if (maxWidth > maxHeight * 1.4f) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                picture(Modifier.weight(0.35f).fillMaxHeight().padding(8.dp))
                words(Modifier.weight(0.65f).fillMaxHeight())
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                picture(Modifier.weight(pictureShare).fillMaxWidth().padding(top = 10.dp, bottom = 6.dp))
                words(Modifier.weight(1f - pictureShare).fillMaxWidth())
            }
        }
    }
}

// ---------------------------------------------------------------- 자주 쓰는 말 (frequent phrases)

/** Groups of frequent phrases (that open into more) are tinted this way, and marked ▸. */
internal val GROUP_TINT = Color(0xFF2E9E6B)

private val LookItem.isGroup: Boolean get() = (data as? Phrase)?.group == true

/** A group's name on the board: "대소변 ▸" (the ▸ never alone on a line). */
private fun groupLabel(label: String) = "$label\u00A0▸"

/**
 * Box [i] of the frequent-phrases board: its phrases as big lines (one phrase: huge, with its English). A group (it
 * opens into more phrases) is tinted green, with ▸ after its name; alone in a box it also gets an open-folder picture.
 */
@Composable
fun quickBoxKey(groups: List<List<LookItem>>, i: Int, open: (Int) -> Unit): Key {
    val p = LocalPalette.current
    val tint = lerp(p.key, GROUP_TINT, if (p.dark) 0.35f else 0.2f)
    val items = groups.getOrNull(i).orEmpty()
    if (items.isEmpty()) return Key("q$i:empty", "", enabled = false) {}
    val one = items.singleOrNull()
    val label = items.joinToString(" · ") { if (it.isGroup) groupLabel(it.label) else it.label }
    val id = "g$i:" + items.joinToString(",") { it.id }
    val description = (if (one == null) "묶음 ${i + 1}: " else "") + items.joinToString(" · ") { if (it.isGroup) "${it.label} (더 있어요 · opens)" else it.label }
    if (one != null && one.isGroup) {
        return Key(
            id = id, label = label, sub = one.sub.ifEmpty { null }, color = tint, description = description,
            content = { c ->
                // A small folder, so the name has the room (never broken in the middle of a word: wholeWords).
                HomeBoxContent(groupLabel(one.label), one.sub, c, labelLines = 3, pictureShare = 0.28f) { m -> Icon(Icons.Filled.FolderOpen, null, m, tint = c.copy(alpha = 0.75f)) }
            },
        ) { open(i) }
    }
    val marked = items.indices.filter { items[it].isGroup }.toSet()
    return Key(
        id = id,
        label = label,
        sub = one?.sub?.ifEmpty { null },
        style = KeyStyle.PLAIN,
        description = description,
        content = { c ->
            if (marked.isEmpty()) BoardItems(items, { c }, c.copy(alpha = 0.8f))
            else SameSizeLines(items.map { l -> keepParts(if (l.isGroup) groupLabel(l.label) else l.label) }, c, marked = marked, markColor = tint)
        },
    ) { open(i) }
}

/** The 손글씨 box's id (its test tag is "key:quick:write"). */
const val QUICK_WRITE = "quick:write"

/** The 손글씨 box is blue, like nothing else on the board. */
private val WRITE_TINT = Color(0xFF2F6FE0)

/**
 * The frequent-phrases board's 손글씨 box (first, top left, at the top of every level): a big pencil and
 * "손글씨 쓰기 / write by hand"; it opens the 쓰기 (handwriting) page.
 */
@Composable
fun quickWriteKey(write: () -> Unit): Key {
    val p = LocalPalette.current
    return Key(
        QUICK_WRITE, "손글씨 쓰기", "write by hand", color = lerp(p.key, WRITE_TINT, if (p.dark) 0.4f else 0.22f),
        description = "손글씨 쓰기 · Write by hand",
        content = { c ->
            HomeBoxContent("손글씨 쓰기", "write by hand", c, pictureShare = 0.42f) { m ->
                Icon(Icons.Filled.Draw, null, m, tint = lerp(c, WRITE_TINT, 0.5f))
            }
        },
        onSelect = write,
    )
}

/**
 * Where he is on the frequent-phrases board, inside a group: "자주 쓰는 말 › 추워요·더워요 › 추워요", in a thin line
 * above the boxes.
 */
@Composable
fun QuickCrumbs(crumbs: List<Phrase>, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    val english = LocalShowEnglish.current
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
    val last = crumbs.lastOrNull() ?: return
    Row(modifier.semantics(mergeDescendants = true) {}.testTag("quick-crumb"), verticalAlignment = Alignment.CenterVertically) {
        Text(
            (listOf("자주 쓰는 말") + crumbs.map { it.ko }).joinToString(" › ") + " ›",
            color = p.text, fontSize = if (tablet) 20.sp else 16.sp, fontWeight = FontWeight.Bold, maxLines = 1,
            overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f, fill = false),
        )
        if (english && last.en.isNotBlank()) {
            Text("  (${last.en})", color = p.textDim, fontSize = if (tablet) 15.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
        }
    }
}

// ---------------------------------------------------------------- pain: where, in big boxes

private val SIDE_TINT_BLUE = Color(0xFF1E63C6)
private val SIDE_TINT_ORANGE = Color(0xFFD9711C)
private val LINE_COLOR = Color(0xFFFFE0B2)

/** Box [i] of the pain board's big "where": a region, a place, or several places, with a body picture. */
@Composable
fun painBoxKey(groups: List<List<LookItem>>, i: Int, mirror: Boolean, open: (Int) -> Unit): Key {
    val p = LocalPalette.current
    val items = groups.getOrNull(i).orEmpty()
    if (items.isEmpty()) return Key("p$i:empty", "", enabled = false) {}
    val one = items.singleOrNull()
    (one?.data as? PainBig.Box.Feeling)?.let { return feelingKey(it.feeling, "g$i:${one.id}") { open(i) } }
    val side = (one?.data as? PainBig.Box.Place)?.where?.side
    val isLine = items.all { (it.data as? PainBig.Box.Place)?.where is Pain.Where.AtDevice || it.data == PainBig.Box.AllLines }
    val color = when {
        isLine -> LINE_COLOR
        side == Pain.Side.RIGHT -> lerp(p.key, SIDE_TINT_BLUE, 0.12f)
        side == Pain.Side.LEFT -> lerp(p.key, SIDE_TINT_ORANGE, 0.12f)
        else -> null
    }
    return Key(
        id = "g$i:" + items.joinToString(",") { it.id },
        label = items.joinToString(" · ") { it.label },
        sub = one?.sub?.ifEmpty { null },
        color = color,
        description = (if (one == null) "묶음 ${i + 1}: " else "") + items.joinToString(" · ") { it.label },
        content = { c -> PainBoxContent(items, c, mirror) },
    ) { open(i) }
}

/** The picture for what is in a pain box: the region, or the places (on the head close-up for head and neck). */
@Composable
private fun PainBoxContent(items: List<LookItem>, color: Color, mirror: Boolean) {
    val p = LocalPalette.current
    val hot = if (color.red > 0.97f && color.green > 0.97f && color.blue > 0.97f) Color(0xFFFFC400) else p.pain[3]
    val boxes = items.map { it.data }
    val region = boxes.singleOrNull() as? PainBig.Box.Region
    val places = boxes.filterIsInstance<PainBig.Box.Place>()
    val view = region?.view ?: places.firstOrNull()?.where?.view ?: Pain.BodyView.FRONT
    val zones = region?.zones ?: places.filter { it.where.view == view }.flatMap { it.where.zones() }.toSet()
    val device = region?.device ?: places.firstNotNullOfOrNull { (it.where as? Pain.Where.AtDevice)?.device }
    val crop = if (region?.headCrop == true || (places.isNotEmpty() && places.size == boxes.size && places.all { it.headCrop })) Body.HEAD_CROP else null
    val showFigure = region != null || places.isNotEmpty()
    val sub = subText(items.singleOrNull()?.sub, LocalShowEnglish.current)
    val style = TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.05.em, platformStyle = PlatformTextStyle(includeFontPadding = false))
    BoxWithConstraints(Modifier.fillMaxSize()) {
        val words: @Composable (Modifier) -> Unit = { m ->
            if (items.size == 1) {
                Column(m, verticalArrangement = Arrangement.Center) {
                    FitText(keepParts(items[0].label), style, 14f, 120f, Modifier.fillMaxWidth().weight(1f), maxLines = 2, stepSp = 2f, wholeWords = true)
                    if (sub != null) FitText(sub, TextStyle(color = color.copy(alpha = 0.85f), textAlign = TextAlign.Center), 10f, 26f, Modifier.fillMaxWidth().weight(0.22f), maxLines = 2)
                }
            } else {
                SameSizeLines(items.map { keepParts(it.label) }, color, m)
            }
        }
        val figure: @Composable (Modifier) -> Unit = { m ->
            BodyFigure(view, zones, device?.kind, device?.side, crop, mirror = mirror && view == Pain.BodyView.FRONT, outline = color, hot = hot, modifier = m)
        }
        if (!showFigure) {
            words(Modifier.fillMaxSize())
        } else if (maxWidth > maxHeight * 0.9f) {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                figure(Modifier.weight(if (crop != null) 0.4f else 0.3f).fillMaxHeight().padding(vertical = 4.dp))
                words(Modifier.weight(0.7f).fillMaxHeight().padding(start = 4.dp))
            }
        } else {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                figure(Modifier.weight(0.45f).fillMaxWidth().padding(top = 6.dp))
                words(Modifier.weight(0.55f).fillMaxWidth())
            }
        }
    }
}

/** Each feeling's colour and picture: pain red (a jolt), discomfort purple (a frown), numb blue (tingling), itchy amber (a hand). */
private fun feelingLook(f: Pain.Feeling): Pair<Color, ImageVector> = when (f) {
    Pain.Feeling.PAIN -> Color(0xFFD83A34) to Icons.Filled.FlashOn
    Pain.Feeling.DISCOMFORT -> Color(0xFF6A4FC4) to Icons.Filled.SentimentDissatisfied
    Pain.Feeling.NUMB -> Color(0xFF1E7FC6) to Icons.Filled.BlurOn
    Pain.Feeling.ITCHY -> Color(0xFFE0A100) to Icons.Filled.PanTool
}

/** A feelings box (아파요, 불편해요, 저려요, 간지러워요): its picture, the word as big as fits, the English under it. */
@Composable
private fun feelingKey(f: Pain.Feeling, id: String, onSelect: () -> Unit): Key {
    val p = LocalPalette.current
    val (hue, icon) = feelingLook(f)
    return Key(
        id, f.ko, f.en, color = lerp(p.key, hue, if (p.dark) 0.35f else 0.2f), description = "${f.ko} · ${f.en}",
        content = { c -> HomeBoxContent(f.ko, f.en, c, labelLines = 1) { m -> Icon(icon, null, m, tint = lerp(c, hue, 0.55f)) } },
        onSelect = onSelect,
    )
}

/**
 * The pain board in big boxes: first the feelings, then "where". The feelings and the regions fill the boxes like
 * the letter boxes; after a feeling a thin line above says it ("어디가 저려요?"), and inside a region the side strip
 * (환자 오른쪽 / 왼쪽, with the feeling in its middle) takes that line's place.
 */
@Composable
fun PainBigBoard(
    keys: List<Key>,
    places: List<LookItem>,
    deep: Boolean,
    boxes: Int,
    shown: Int,
    canClear: Boolean,
    access: Access,
    actions: BigBoardActions,
    mirror: Boolean,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
    wide: Boolean = false,
    /** What he feels, once chosen (the boxes then are the regions or places). */
    feeling: Pain.Feeling? = null,
    /** True on the feelings screen itself: ◀뒤로 goes home. */
    atStart: Boolean = !deep,
) {
    val english = LocalShowEnglish.current
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
    // Sided places shown: which of his sides is on which side of the screen.
    val sided = places.mapNotNull { (it.data as? PainBig.Box.Place)?.where }
    // Only places with a side count: 뒷목 (a back-view place) beside 오른쪽 목 is still the front, facing him.
    val back = sided.filter { it.sided }.any { it.view == Pain.BodyView.BACK }
    val strip = deep && sided.any { it.sided }
    val stripH = if (tablet) 32.dp else 24.dp
    Column(modifier.testTag("pain-big")) {
        if (strip) {
            val left = if (back) Pain.Side.LEFT else if (mirror) Pain.Side.LEFT else Pain.Side.RIGHT
            val view = if (back) "등 쪽${if (english) " / his back" else ""}" else "마주 볼 때${if (english) " / facing him" else ""}"
            val note = if (feeling != null) "${feeling.ko} · $view" else view
            SideStrip(left, note, tablet, english, Modifier.fillMaxWidth().height(stripH))
        } else if (feeling != null) {
            FeelingTitle(feeling, tablet, english, Modifier.fillMaxWidth().height(stripH))
        }
        BigBoard(
            keys, boxes, shown, canBack = true, backHome = atStart, canClear = canClear, access = access, actions = actions,
            modifier = Modifier.weight(1f).fillMaxWidth().testTag("pain-grid"), signals = signals, wide = wide,
        )
    }
}

/** "어디가 저려요?  Where is it numb?" in the feeling's colour: the feeling he chose, above the regions. */
@Composable
private fun FeelingTitle(f: Pain.Feeling, tablet: Boolean, english: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val hue = feelingLook(f).first
    Row(modifier.semantics(mergeDescendants = true) {}.testTag("pain-feeling"), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.Center) {
        Text(
            f.askKo, color = if (p.dark) lerp(hue, Color.White, 0.35f) else lerp(hue, Color.Black, 0.25f),
            fontSize = if (tablet) 20.sp else 16.sp, fontWeight = FontWeight.Bold, maxLines = 1,
        )
        if (english) Text("  ${f.askEn}", color = p.textDim, fontSize = if (tablet) 15.sp else 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/**
 * Lines break only between words or after a "·" ("머리·얼굴·/목", never "머리·얼/굴·목"): a word joiner between the
 * letters of each part, and a zero-width space after each "·".
 */
internal fun keepParts(label: String): String =
    label.split(" ").joinToString(" ") { w -> w.split("·").joinToString("·\u200B") { part -> part.toList().joinToString("\u2060") } }
