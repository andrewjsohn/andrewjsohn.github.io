package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Alignment
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.graphics.lerp
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.unit.em
import com.andrewjsohn.malpan.ui.PainPage
import com.andrewjsohn.malpan.ui.components.Body
import com.andrewjsohn.malpan.ui.components.BodyFigure
import com.andrewjsohn.malpan.ui.components.FitText
import com.andrewjsohn.malpan.ui.components.LocalShowEnglish
import com.andrewjsohn.malpan.ui.components.subText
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
    val where: (Pain.Where) -> Unit = {},
    val page: (PainPage) -> Unit = {},
    val pickDevice: (Pain.DeviceKind) -> Unit = {},
    val deviceSide: (Pain.Side?) -> Unit = {},
    /** Save the picked line on this side as one of his own, and choose it. */
    val saveDevice: (Pain.Side?) -> Unit = {},
    val flip: () -> Unit = {},
    val back: () -> Unit = {},
    val other: () -> Unit = {},
    val bodyKinds: (Boolean) -> Unit = {},
    /** Step ③: the discomfort words (on) or the pain words. */
    val discomfort: (Boolean) -> Unit = {},
    val level: (Int) -> Unit = {},
    val kind: (Pain.Kind) -> Unit = {},
    val step: (Int) -> Unit = {},
    val reset: () -> Unit = {},
    val speak: () -> Unit = {},
)

/** Below this height (keys area) the front page is split in two (phone sideways). */
val PAIN_SPLIT_HEIGHT = 420.dp

private val SIDE_BLUE = Color(0xFF1E63C6)
private val SIDE_ORANGE = Color(0xFFD9711C)
private val LINE_KEY = Color(0xFFFFE0B2)
/** Step ③'s discomfort words are tinted this way, the pain words are not. */
private val DISCOMFORT_TINT = Color(0xFF6A4FC4)

/** The full list of tubes and lines, in the order of the two lines pages. */
val PAIN_DEVICE_ORDER = listOf(
    Pain.DeviceKind.CENTRAL_LINE, Pain.DeviceKind.PERIPHERAL_IV, Pain.DeviceKind.ARTERIAL, Pain.DeviceKind.ETT,
    Pain.DeviceKind.TRACH, Pain.DeviceKind.NG, Pain.DeviceKind.FOLEY, Pain.DeviceKind.OXYGEN,
    Pain.DeviceKind.CHEST_TUBE, Pain.DeviceKind.DRAIN, Pain.DeviceKind.ECG, Pain.DeviceKind.BP_CUFF,
    Pain.DeviceKind.FINGER_PROBE, Pain.DeviceKind.RESTRAINT, Pain.DeviceKind.WOUND, Pain.DeviceKind.SUBCLAVIAN_LINE,
)

/** What the small picture on a key shows. */
private class Figure(
    val view: Pain.BodyView,
    val zones: Set<Pain.Zone>,
    val device: Pain.DeviceKind? = null,
    val deviceSide: Pain.Side? = null,
    val crop: Rect? = null,
)

/**
 * Pain in three steps: where (a place on his body, or one of his tubes and lines), how much (0–10), what kind. The
 * message is built as you go, in both languages. Every place is a big key with its word and side on it; a small body
 * picture on the key helps find it. Sides are always HIS sides: facing him, his right is on the screen's left.
 */
@Composable
fun PainBoard(
    state: PainUi,
    access: Access,
    actions: PainActions,
    modifier: Modifier = Modifier,
    signals: Flow<Unit> = emptyFlow(),
    devices: List<Pain.Device> = emptyList(),
    mirror: Boolean = false,
    pictures: Boolean = true,
    helper: Boolean = false,
) {
    val p = LocalPalette.current
    val english = LocalShowEnglish.current
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
    fun en(s: String) = if (english) s else ""
    val title = when {
        state.step == 0 && state.page == PainPage.DEVICE_SIDE ->
            "① 어느 쪽?${en("  Which side?")} — ${state.pickDevice?.plain.orEmpty()}"
        state.step == 0 -> "① 어디가 아프거나 불편해요?${en("  Where?")}"
        state.step == 1 -> "② 얼마나 심해요?${en("  How bad?")}"
        discomfortPage(state) -> "③ 어떻게 불편해요?${en("  What kind?")}"
        state.where is Pain.Where.AtDevice && !state.bodyKinds -> "③ 어때요?${en("  What is it like?")}"
        else -> "③ 어떻게 아파요?${en("  What kind?")}"
    }
    Column(modifier) {
        Text(
            title,
            color = p.text,
            fontSize = 22.sp,
            fontWeight = FontWeight.Bold,
            textAlign = TextAlign.Center,
            maxLines = 1,
            modifier = Modifier.fillMaxWidth().padding(bottom = 6.dp),
        )
        BoxWithConstraints(Modifier.weight(1f).fillMaxWidth()) {
            val stripH = if (tablet) 32.dp else 24.dp
            val split = maxHeight - stripH < PAIN_SPLIT_HEIGHT
            val narrow = maxWidth < 500.dp
            // Facing him, his right is on the screen's left (unless the mirror setting is on).
            val frontLeft = if (mirror) Pain.Side.LEFT else Pain.Side.RIGHT
            val bodyMax = if (tablet) 44 else 30

            fun tint(side: Pain.Side?): Color? = when (side) {
                Pain.Side.RIGHT -> lerp(p.key, SIDE_BLUE, 0.12f)
                Pain.Side.LEFT -> lerp(p.key, SIDE_ORANGE, 0.12f)
                null -> null
            }

            fun key(
                id: String, label: String, sub: String?, figure: Figure?, weight: Float = 1f, style: KeyStyle = KeyStyle.PLAIN,
                color: Color? = null, maxSp: Int = bodyMax, top: String? = null, enabled: Boolean = true, measure: String? = null,
                onSelect: () -> Unit,
            ): Key {
                val content: (@Composable (Color) -> Unit)? = if (pictures && figure != null) {
                    { c -> FigureKeyContent(label, sub, c, maxSp, figure, mirror, tablet, top, measure) }
                } else null
                return Key(
                    id, label, sub, weight = weight, style = style, color = color, maxSp = maxSp, enabled = enabled,
                    corner = if (content == null) top else null, content = content,
                    description = listOfNotNull(label, sub, top).joinToString(" "), onSelect = onSelect,
                )
            }

            fun placeKey(spot: Pain.Spot, side: Pain.Side? = null, weight: Float = 1f, crop: Rect? = null, measure: String? = null): Key {
                val place = Pain.Place(spot, side)
                val w = Pain.Where.Body(place)
                val chosen = state.where == w
                val id = "spot:${spot.name}" + (side?.let { ":${it.name}" } ?: "")
                return key(
                    id, place.ko, place.enKey, Figure(spot.view, place.zones(), crop = crop), weight,
                    style = if (chosen) KeyStyle.SELECTED else KeyStyle.PLAIN, color = if (chosen) null else tint(side), measure = measure,
                ) { actions.where(w) }
            }

            /**
             * Sided spot on both sides with a middle key between, in screen order. Both words are sized as the longer
             * one ("오른쪽 …"), so the pair looks the same.
             */
            fun sideRow(spot: Pain.Spot, middle: Key, left: Pain.Side, crop: Rect? = null): List<Key> {
                val longer = listOf(Pain.Place(spot, left).ko, Pain.Place(spot, left.other()).ko).maxBy { it.length }
                return listOf(placeKey(spot, left, crop = crop, measure = longer), middle, placeKey(spot, left.other(), crop = crop, measure = longer))
            }

            fun deviceShortcut(d: Pain.Device): Key {
                val w = Pain.Where.AtDevice(d)
                val chosen = Pain.same(state.where, w)
                return key(
                    "dev:${d.kind.name}:${d.side?.name ?: "NONE"}", d.ko, d.enKey,
                    Figure(Pain.BodyView.FRONT, d.zones(), d.kind, d.side), style = if (chosen) KeyStyle.SELECTED else KeyStyle.PLAIN,
                    color = if (chosen) null else LINE_KEY, maxSp = if (tablet) 48 else 32,
                ) { actions.where(w) }
            }

            // On a phone the action keys are short: the Korean gets the room, the English stays small under it.
            fun action(id: String, label: String, sub: String, enabled: Boolean = true, onSelect: () -> Unit) =
                Key(
                    id, label, sub, style = KeyStyle.ACTION, maxSp = 26, enabled = enabled, onSelect = onSelect,
                    content = if (tablet) null else ({ c -> SmallSubContent(label, sub, c, 26) }),
                )

            val reset = action("reset", "처음부터", "start over", onSelect = actions.reset)
            val toLines = action("toLines", "관·줄 전체 ▶", "all lines") { actions.page(PainPage.DEVICES) }
            val other = action("other", "다른 곳", "spell it", onSelect = actions.other)
            val toLevel = action("toLevel", "얼마나 ▶", "how much") { actions.step(1) }

            val rows = mutableListOf<List<Key>>()
            val weights = mutableListOf<Float>()
            fun add(row: List<Key>, w: Float = 1f) { rows += row; weights += w }
            var strip: Pain.Side? = null // the side on the screen's left, when the side strip is shown
            var stripNote = ""

            when (state.step) {
                0 -> {
                    var page = state.page
                    if (page == PainPage.LOWER && !split) page = PainPage.FRONT
                    if (page == PainPage.DEVICE_SIDE && state.pickDevice == null) page = PainPage.DEVICES
                    when (page) {
                        PainPage.FRONT, PainPage.LOWER -> {
                            strip = frontLeft
                            stripNote = "마주 볼 때${en(" / facing him")}"
                            val upper = page == PainPage.FRONT
                            if (upper) {
                                if (devices.isEmpty()) {
                                    add(listOf(key("lines", "관·줄 ▶", "tubes & lines · 주사줄, 콧줄, 소변줄…", null, color = LINE_KEY, maxSp = if (tablet) 48 else 32) { actions.page(PainPage.DEVICES) }), 1.3f)
                                } else add(devices.take(3).map(::deviceShortcut), 1.3f)
                                add(listOf(key("head", "머리·얼굴 ▶", "head, face", Figure(Pain.BodyView.FRONT, setOf(Pain.Zone.HEAD), crop = Body.HEAD_CROP)) { actions.page(PainPage.HEAD) }))
                                add(sideRow(Pain.Spot.NECK_SIDE, placeKey(Pain.Spot.THROAT, weight = 1.3f), frontLeft))
                                add(sideRow(Pain.Spot.SHOULDER, placeKey(Pain.Spot.CHEST, weight = 1.3f), frontLeft))
                            }
                            if (!split || !upper) {
                                add(sideRow(Pain.Spot.ARM_HAND, placeKey(Pain.Spot.BELLY, weight = 1.3f), frontLeft))
                                add(sideRow(Pain.Spot.LEG_FOOT, placeKey(Pain.Spot.WHOLE, weight = 1.3f), frontLeft))
                            }
                            val toBack = action("toBack", "등 쪽 ⟲", "back view") { actions.page(PainPage.BACK) }
                            val acts = mutableListOf<Key>()
                            // Upright on a phone the row keeps 4 keys: spelling a place is on the lines page.
                            if (!split) acts += reset
                            if (split && !upper) acts += action("up", "위 ▲", "up") { actions.page(PainPage.FRONT) }
                            acts += toBack
                            acts += toLines
                            if (!narrow) acts += other
                            if (split && upper) acts += action("down", "아래 ▼", "arm, leg") { actions.page(PainPage.LOWER) }
                            acts += toLevel
                            add(acts, 0.75f)
                        }
                        PainPage.BACK -> {
                            // From behind, his left is on the screen's left.
                            strip = Pain.Side.LEFT
                            stripNote = "등 쪽${en(" / his back")}"
                            add(listOf(placeKey(Pain.Spot.OCCIPUT), placeKey(Pain.Spot.NAPE)))
                            add(sideRow(Pain.Spot.UPPER_BACK, placeKey(Pain.Spot.UPPER_BACK, weight = 1.3f), Pain.Side.LEFT))
                            add(sideRow(Pain.Spot.LOW_BACK, placeKey(Pain.Spot.LOW_BACK, weight = 1.3f), Pain.Side.LEFT))
                            add(sideRow(Pain.Spot.BUTTOCK, placeKey(Pain.Spot.TAILBONE, weight = 1.3f), Pain.Side.LEFT))
                            add(sideRow(Pain.Spot.HEEL, placeKey(Pain.Spot.REPOSITION, weight = 1.3f), Pain.Side.LEFT))
                            val acts = mutableListOf<Key>()
                            acts += reset
                            acts += action("toFront", "앞쪽 ⟲", "front view") { actions.page(PainPage.FRONT) }
                            acts += toLines
                            if (!narrow) acts += other
                            acts += toLevel
                            add(acts, 0.75f)
                        }
                        PainPage.HEAD -> {
                            strip = frontLeft
                            stripNote = "마주 볼 때${en(" / facing him")}"
                            val c = Body.HEAD_CROP
                            add(sideRow(Pain.Spot.EYE, placeKey(Pain.Spot.FOREHEAD, weight = 1.3f, crop = c), frontLeft, c))
                            add(sideRow(Pain.Spot.EAR, placeKey(Pain.Spot.NOSE, weight = 1.3f, crop = c), frontLeft, c))
                            add(listOf(placeKey(Pain.Spot.MOUTH, crop = c), placeKey(Pain.Spot.MOUTH_INSIDE, weight = 1.3f, crop = c), placeKey(Pain.Spot.HEAD_WHOLE, crop = c)))
                            val occiput = Pain.Where.Body(Pain.Place(Pain.Spot.OCCIPUT))
                            add(
                                listOf(
                                    action("toBody", "◀ 몸 전체", "whole body") { actions.page(PainPage.FRONT) },
                                    Key("spot:OCCIPUT", "뒤통수", "back of head", style = if (state.where == occiput) KeyStyle.SELECTED else KeyStyle.PLAIN, maxSp = 30) { actions.where(occiput) },
                                    toLevel,
                                ),
                                0.75f,
                            )
                        }
                        PainPage.DEVICES, PainPage.DEVICES2 -> {
                            val ownKinds = devices.map { it.kind }.distinct()
                            val order = ownKinds + PAIN_DEVICE_ORDER.filter { it !in ownKinds }
                            val second = page == PainPage.DEVICES2
                            val shown = order.drop(if (second) 8 else 0).take(8)
                            shown.chunked(2).forEach { pair ->
                                add(
                                    pair.map { k ->
                                        val own = devices.filter { it.kind == k }
                                        val one = own.singleOrNull()
                                        val chosen = (state.where as? Pain.Where.AtDevice)?.device?.kind == k
                                        key(
                                            "devkind:${k.name}", one?.ko ?: k.plain, k.en,
                                            Figure(Pain.BodyView.FRONT, one?.zones() ?: Pain.Device(k).zones(), k, one?.side),
                                            style = if (chosen) KeyStyle.SELECTED else KeyStyle.PLAIN,
                                            color = if (chosen) null else if (own.isNotEmpty()) LINE_KEY else null,
                                            maxSp = if (tablet) 40 else 28,
                                            top = if (own.isNotEmpty()) "★ 지금 있음" else null,
                                        ) { actions.pickDevice(k) }
                                    },
                                )
                            }
                            val turn = if (narrow) {
                                listOf(action("turnLines", if (second) "◀ 앞 장" else "다음 장 ▶", if (second) "prev" else "next") { actions.page(if (second) PainPage.DEVICES else PainPage.DEVICES2) })
                            } else listOf(
                                action("prevLines", "◀ 앞 장", "prev", enabled = second) { actions.page(PainPage.DEVICES) },
                                action("nextLines", "다음 장 ▶", "next", enabled = !second) { actions.page(PainPage.DEVICES2) },
                            )
                            add(listOf(action("toBody", "◀ 몸", "body") { actions.page(PainPage.FRONT) }) + turn + other + (if (narrow) listOf(reset) else emptyList()), 0.75f)
                        }
                        PainPage.DEVICE_SIDE -> {
                            strip = frontLeft
                            stripNote = "마주 볼 때${en(" / facing him")}"
                            val k = state.pickDevice!!
                            fun sideKey(s: Pain.Side): Key {
                                val his = devices.any { it.kind == k && it.side == s }
                                return key(
                                    "side:${s.name}", s.ko, "${s.short} · his ${s.en}",
                                    Figure(Pain.BodyView.FRONT, Pain.Device(k, s).zones(), k, s), color = if (his) LINE_KEY else tint(s), maxSp = if (tablet) 64 else 40,
                                    top = if (his) "★ 지금 있음" else null, measure = Pain.Side.RIGHT.ko,
                                ) { actions.deviceSide(s) }
                            }
                            add(
                                listOf(
                                    sideKey(frontLeft), sideKey(frontLeft.other()),
                                    key("side:NONE", "모르겠어요", "not sure", Figure(Pain.BodyView.FRONT, Pain.Device(k).zones(), k, null), maxSp = if (tablet) 44 else 30) { actions.deviceSide(null) },
                                ),
                            )
                            fun saveKey(s: Pain.Side): Key {
                                val saved = devices.any { it.kind == k && it.side == s }
                                return Key(
                                    "save:${s.name}", if (saved) "★ ${s.ko} 저장 지우기" else "☆ ${s.ko} 저장", if (saved) "saved · tap to remove" else "save as his line (${s.short})",
                                    style = KeyStyle.ACTION, maxSp = 26,
                                ) { actions.saveDevice(s) }
                            }
                            add(
                                listOf(
                                    action("toLines", "◀ 관·줄", "back") { actions.page(PainPage.DEVICES) },
                                    saveKey(frontLeft), saveKey(frontLeft.other()),
                                ),
                                0.6f,
                            )
                        }
                    }
                }
                1 -> {
                    listOf(0..3, 4..7, 8..10).forEach { r ->
                        add(
                            r.map { n ->
                                val sub = when (n) { 0 -> "없음"; 5 -> "중간"; 10 -> "최악"; else -> null }
                                Key(
                                    "level:$n", "$n", sub,
                                    color = if (state.level == n) p.selected else p.pain[Pain.band(n)], maxSp = 64,
                                ) { actions.level(n) }
                            },
                        )
                    }
                    add(
                        listOf(
                            action("toPart", if (state.where != null) "◀ 아니요, 다시" else "◀ 어디", if (state.where != null) "no, go back" else "where", onSelect = actions.back),
                            action("flip", "⇄ 반대쪽", "other side", enabled = state.where?.sided == true, onSelect = actions.flip),
                            action("toKind", "어떻게 ▶", "what kind") { actions.step(2) },
                        ),
                        0.9f,
                    )
                }
                else -> {
                    val device = state.where is Pain.Where.AtDevice
                    val lineWords = device && !state.bodyKinds
                    val discomfort = discomfortPage(state)
                    val kinds = painKindsShown(state)
                    val tintColor = lerp(p.key, DISCOMFORT_TINT, if (p.dark) 0.3f else 0.14f)
                    kinds.chunked(2).forEach { r ->
                        add(
                            r.map { k ->
                                val chosen = state.kind == k
                                Key(
                                    "kind:${k.label}", k.label, Pain.kindText(k, state.where).en.removePrefix("It's ").removeSuffix("."),
                                    style = if (chosen) KeyStyle.SELECTED else KeyStyle.PLAIN,
                                    color = if (discomfort && !chosen) tintColor else null, maxSp = 34,
                                ) { actions.kind(k) }
                            },
                        )
                    }
                    val acts = mutableListOf(action("toLevel", "◀ 얼마나", "how much") { actions.step(1) })
                    if (device) {
                        acts += if (lineWords) action("bodyKinds", "다른 느낌 ▶", "other words") { actions.bodyKinds(true) }
                        else action("lineKinds", "◀ 줄 느낌", "line words") { actions.bodyKinds(false) }
                    }
                    if (!lineWords) {
                        acts += if (discomfort) action("painKinds", "◀ 아파요", "pain words") { actions.discomfort(false) }
                        else action("discomfortKinds", "불편해요 ▶", "itchy, stiff…") { actions.discomfort(true) }
                    }
                    if (!device) acts += action("toWhere", "◀ 어디", "where", onSelect = actions.back)
                    add(acts, 0.9f)
                }
            }

            Column(Modifier.fillMaxSize()) {
                strip?.let { SideStrip(it, stripNote, tablet, english, Modifier.fillMaxWidth().height(stripH)) }
                val w = state.where
                if (state.step == 1 && w != null) {
                    ReadBack(w, mirror, tablet, helper, english, state.justSaved, Modifier.fillMaxWidth().height(if (tablet) 120.dp else 84.dp).padding(bottom = 6.dp))
                }
                KeyGrid(rows, access, Modifier.weight(1f).fillMaxWidth().testTag("pain-grid"), rowWeights = weights, signals = signals)
            }
        }
    }
}

private fun sideColor(side: Pain.Side, dark: Boolean) = when (side) {
    Pain.Side.RIGHT -> if (dark) Color(0xFF7FB0FF) else SIDE_BLUE
    Pain.Side.LEFT -> if (dark) Color(0xFFFFA860) else SIDE_ORANGE
}

/** "◀ 환자 오른쪽 R … 환자 왼쪽 L ▶": which of HIS sides is on which side of the screen. */
@Composable
internal fun SideStrip(left: Pain.Side, note: String, tablet: Boolean, english: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val size = if (tablet) 20.sp else 16.sp
    fun word(s: Pain.Side) = "환자 ${s.ko}" + if (english) " ${s.short}" else ""
    Row(modifier.testTag("pain-strip"), verticalAlignment = Alignment.CenterVertically) {
        Text("◀ ${word(left)}", color = sideColor(left, p.dark), fontSize = size, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.testTag("strip-left"))
        Text("($note)", color = p.textDim, fontSize = if (tablet) 15.sp else 12.sp, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.weight(1f))
        Text("${word(left.other())} ▶", color = sideColor(left.other(), p.dark), fontSize = size, fontWeight = FontWeight.Bold, maxLines = 1, modifier = Modifier.testTag("strip-right"))
    }
}

/** A key's word as big as fits, with its English in a small line under it. */
@Composable
private fun SmallSubContent(label: String, sub: String?, color: Color, maxSp: Int) {
    val shownSub = subText(sub, LocalShowEnglish.current)
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.Center) {
        FitText(
            keepWords(label),
            style = TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.05.em, platformStyle = PlatformTextStyle(includeFontPadding = false)),
            minSp = 12f, maxSp = maxSp.toFloat(), modifier = Modifier.weight(1f).fillMaxWidth(), maxLines = if (' ' in label) 2 else 1, stepSp = 2f,
        )
        if (shownSub != null) {
            FitText(
                shownSub,
                style = TextStyle(color = color.copy(alpha = 0.85f), fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                minSp = 9f, maxSp = 12f, modifier = Modifier.fillMaxWidth(), maxLines = 1,
            )
        }
    }
}

/** Lines break only between words ("오른쪽 / 엉덩이"), never inside one ("엉덩 / 이"): a word joiner between letters. */
internal fun keepWords(label: String): String = label.split(" ").joinToString(" ") { w -> w.toList().joinToString("\u2060") }

private fun Color.isWhite() = red > 0.97f && green > 0.97f && blue > 0.97f

/** A body key: the small picture on the left, the word (as big as fits) and the English on the right. */
@Composable
private fun FigureKeyContent(label: String, sub: String?, color: Color, maxSp: Int, figure: Figure, mirror: Boolean, tablet: Boolean, top: String?, measure: String? = null) {
    val p = LocalPalette.current
    val hot = if (color.isWhite()) Color(0xFFFFC400) else p.pain[3]
    val shownSub = subText(sub, LocalShowEnglish.current)
    BoxWithConstraints(Modifier.fillMaxSize()) {
        // Small keys show only the word: the picture must never make the letters small.
        val show = maxHeight >= 56.dp && maxWidth >= 150.dp
        // A tall key (the side page) has the picture above the word, big enough to check the side from across the bed.
        val stacked = show && (maxHeight > maxWidth * 1.5f || maxHeight > 250.dp)
        val crop = figure.crop ?: Body.WHOLE
        val figW = minOf(maxWidth * (if (tablet) 0.34f else 0.28f), maxHeight * (crop.width / crop.height) * 1.15f)
        val words: @Composable (Modifier) -> Unit = { m ->
            Column(m, verticalArrangement = Arrangement.Center) {
                if (top != null) {
                    Text(top, color = color, fontSize = if (tablet) 15.sp else 12.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, maxLines = 1, modifier = Modifier.fillMaxWidth())
                }
                FitText(
                    keepWords(label),
                    style = TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 1.05.em, platformStyle = PlatformTextStyle(includeFontPadding = false)),
                    minSp = 12f,
                    maxSp = maxSp.toFloat(),
                    modifier = Modifier.weight(1f).fillMaxWidth(),
                    maxLines = if (' ' in label) 3 else 1,
                    stepSp = 2f,
                    measure = measure?.let(::keepWords),
                )
                if (shownSub != null) {
                    FitText(
                        shownSub,
                        style = TextStyle(color = color.copy(alpha = 0.85f), fontWeight = FontWeight.Medium, textAlign = TextAlign.Center),
                        minSp = 10f,
                        maxSp = if (tablet) 17f else 14f,
                        modifier = Modifier.fillMaxWidth(),
                        maxLines = 2,
                    )
                }
            }
        }
        val fig: @Composable (Modifier) -> Unit = { m ->
            BodyFigure(
                figure.view, figure.zones, figure.device, figure.deviceSide, figure.crop,
                mirror = mirror && figure.view == Pain.BodyView.FRONT, outline = color, hot = hot, modifier = m,
            )
        }
        if (stacked) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                fig(Modifier.weight(0.6f).fillMaxWidth().padding(top = 4.dp))
                words(Modifier.weight(0.4f).fillMaxWidth())
            }
        } else {
            Row(Modifier.fillMaxSize(), verticalAlignment = Alignment.CenterVertically) {
                if (show) fig(Modifier.width(figW).fillMaxHeight().padding(vertical = 2.dp))
                words(Modifier.weight(1f).fillMaxHeight())
            }
        }
    }
}

/** Step ② read-back: the chosen place on the figure and in words, for the helper to check with him. */
@Composable
private fun ReadBack(where: Pain.Where, mirror: Boolean, tablet: Boolean, helper: Boolean, english: Boolean, justSaved: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val name = Pain.placeName(where)
    val device = (where as? Pain.Where.AtDevice)?.device
    // Head, face and neck places (and lines there) are shown on the head close-up, so the ring is big enough to check.
    val spot = when (where) { is Pain.Where.Body -> where.place.spot; is Pain.Where.AtDevice -> where.device.kind.spot }
    val head = spot.area == Pain.Area.HEAD || spot == Pain.Spot.NECK_SIDE || spot == Pain.Spot.THROAT
    Row(
        modifier.clip(RoundedCornerShape(14.dp)).background(p.panel).padding(horizontal = 8.dp, vertical = 4.dp).testTag("pain-readback"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        BodyFigure(
            where.view, where.zones(), device?.kind, device?.side, if (head) Body.HEAD_CROP else null,
            mirror = mirror && where.view == Pain.BodyView.FRONT, outline = p.text, hot = p.pain[3],
            modifier = Modifier.width(if (head) (if (tablet) 100.dp else 70.dp) else (if (tablet) 90.dp else 48.dp)).fillMaxHeight(),
        )
        Column(Modifier.weight(1f).fillMaxHeight().padding(start = 10.dp), verticalArrangement = Arrangement.Center) {
            FitText(
                "${name.ko} — 맞아요?",
                style = TextStyle(color = p.text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Start),
                minSp = 14f, maxSp = if (tablet) 30f else 22f, modifier = Modifier.fillMaxWidth().weight(1.4f), maxLines = 2,
            )
            if (english) {
                FitText(
                    "${name.en} — right?",
                    style = TextStyle(color = p.textDim, fontWeight = FontWeight.Medium, textAlign = TextAlign.Start),
                    minSp = 10f, maxSp = if (tablet) 18f else 14f, modifier = Modifier.fillMaxWidth().weight(0.7f),
                )
            }
            if (justSaved) {
                FitText(
                    "★ 이 환자의 줄로 저장됨 · 설정에서 지울 수 있어요" + if (english) "  (saved · remove in Settings)" else "",
                    style = TextStyle(color = p.textDim, fontWeight = FontWeight.Bold, textAlign = TextAlign.Start),
                    minSp = 10f, maxSp = 15f, modifier = Modifier.fillMaxWidth().weight(0.7f).testTag("pain-saved"), maxLines = 1,
                )
            }
            if (helper) {
                FitText(
                    "보호자: 그 자리 근처를 가리키며 '여기?' 하고 꼭 쥐는지 보세요. 줄·붕대는 만지지 마세요.",
                    style = TextStyle(color = p.textDim, textAlign = TextAlign.Start),
                    minSp = 10f, maxSp = 15f, modifier = Modifier.fillMaxWidth().weight(0.9f), maxLines = 2,
                )
            }
        }
    }
}

/** Whether step ③ shows the discomfort words (not for a line's own words). */
internal fun discomfortPage(state: PainUi): Boolean =
    state.discomfort && !(state.where is Pain.Where.AtDevice && !state.bodyKinds)

/** The words step ③ shows: a line's own words, the pain words, or the discomfort words. */
internal fun painKindsShown(state: PainUi): List<Pain.Kind> = when {
    state.where is Pain.Where.AtDevice && !state.bodyKinds -> Pain.deviceKinds
    // After a feeling was chosen first, itchy is said with the family's word (간지러워요), as on the feelings screen.
    state.discomfort -> Pain.discomfortKindsFor(state.where).let { l -> if (state.feeling != null) l.map { if (it.label == "가려워요") Pain.itchy else it } else l }
    else -> Pain.kinds
}
