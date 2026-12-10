package com.andrewjsohn.malpan.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.wrapContentHeight
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.runtime.Composable
import androidx.compose.runtime.Stable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.drawBehind
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.layout.positionInRoot
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.PlatformTextStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.IntOffset
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.em
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.KeyPreview
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import kotlin.math.roundToInt

/** The key a finger is resting on, and where that key is on screen (in root coordinates, px). */
@Stable
class PointedKey(
    val key: Key,
    val bounds: Rect,
    /** How far a hold-to-choose has got (0–1), or null when there is no hold time. Read while drawing. */
    val progress: (() -> Float)? = null,
)

/**
 * Shared between every [KeyGrid] on screen and the layer that draws the big preview: a grid says which key the
 * finger is on, the layer shows it. One owner at a time, so a grid that goes away can't hide another grid's key.
 */
@Stable
class KeyPreviewState {
    var pointed by mutableStateOf<PointedKey?>(null)
        private set
    private var owner: Any? = null

    fun show(owner: Any, key: PointedKey) {
        this.owner = owner
        pointed = key
    }

    fun hide(owner: Any) {
        if (this.owner === owner) {
            this.owner = null
            pointed = null
        }
    }
}

/** Provided where a big preview (or reading the pointed key aloud) is turned on; null otherwise. */
val LocalKeyPreview = staticCompositionLocalOf<KeyPreviewState?> { null }

/**
 * Where to put a [bubble]-sized preview for a key at [key], inside an [area] of the given size (all px):
 * above the key if it fits, otherwise beside it on the side with more room, otherwise at the top. It never covers
 * the key itself when there is any other place, and always stays inside the area.
 */
internal fun placeBubble(key: Rect, bubble: Size, area: Size, gap: Float): Offset {
    fun clampX(x: Float) = x.coerceIn(0f, (area.width - bubble.width).coerceAtLeast(0f))
    fun clampY(y: Float) = y.coerceIn(0f, (area.height - bubble.height).coerceAtLeast(0f))
    val above = key.top - gap - bubble.height
    if (above >= 0f) return Offset(clampX(key.center.x - bubble.width / 2), above)
    val roomLeft = key.left - gap
    val roomRight = area.width - key.right - gap
    val y = clampY(key.center.y - bubble.height / 2)
    if (roomLeft >= bubble.width || roomRight >= bubble.width) {
        return if (roomLeft >= roomRight) Offset(key.left - gap - bubble.width, y) else Offset(key.right + gap, y)
    }
    val below = key.bottom + gap
    if (below + bubble.height <= area.height) return Offset(clampX(key.center.x - bubble.width / 2), below)
    return Offset(clampX(key.center.x - bubble.width / 2), 0f)
}

/** The words to say for a key: its Korean letters, or else its Korean subtitle (⌫ → 지우기). */
internal fun spokenLabel(key: Key): String? {
    fun korean(s: String?) = s?.filter { it.isHangulOrDigit() || it == ' ' }?.trim()?.ifBlank { null }
    return korean(key.label) ?: korean(key.sub)
}

private fun Char.isHangulOrDigit() = this in '가'..'힣' || this in 'ㄱ'..'ㆎ' || isDigit()

/**
 * Draws the big copy of the pointed key: its letter as large as the bubble allows, the English under it, and what
 * the word will become if it is chosen (ㅏ after 물 ㅈ → "물 자"). Draws nothing when no key is pointed at.
 * Touches pass through: the bubble only appears while a finger is already on a key.
 */
@Composable
fun KeyPreviewLayer(state: KeyPreviewState, mode: KeyPreview, messageArea: Rect?, modifier: Modifier = Modifier) {
    if (mode == KeyPreview.OFF) return
    val p = LocalPalette.current
    val density = LocalDensity.current
    var origin by remember { mutableStateOf(Offset.Zero) }
    var areaSize by remember { mutableStateOf(Size.Zero) }
    Box(
        modifier
            .fillMaxSize()
            .onGloballyPositioned {
                origin = it.positionInRoot()
                areaSize = Size(it.size.width.toFloat(), it.size.height.toFloat())
            },
    ) {
        val pointed = state.pointed ?: return@Box
        if (areaSize == Size.Zero) return@Box
        val gap = with(density) { 14.dp.toPx() }
        val keyRect = pointed.bounds.translate(-origin)
        val (topLeft, side) = when {
            mode == KeyPreview.MESSAGE_AREA && messageArea != null -> {
                val area = messageArea.translate(-origin)
                val side = (minOf(area.width, area.height) * 0.94f).coerceAtLeast(with(density) { 120.dp.toPx() })
                Offset(area.center.x - side / 2, area.center.y - side / 2) to side
            }
            else -> {
                val short = minOf(areaSize.width, areaSize.height)
                val side = (short * 0.58f).coerceIn(with(density) { 160.dp.toPx() }, with(density) { 300.dp.toPx() })
                placeBubble(keyRect, Size(side, side), areaSize, gap) to side
            }
        }
        val key = pointed.key
        val shape = RoundedCornerShape(28.dp)
        val sideDp = with(density) { side.toDp() }
        Box(
            Modifier
                .offset { IntOffset(topLeft.x.roundToInt(), topLeft.y.roundToInt()) }
                .size(sideDp)
                .shadow(18.dp, shape)
                .clip(shape)
                .background(p.panel)
                .border(6.dp, p.scan, shape)
                .drawBehind {
                    val f = pointed.progress?.invoke() ?: 0f
                    if (f > 0f) drawRect(p.scan.copy(alpha = 0.45f), size = Size(size.width * f, size.height))
                }
                .testTag("key-preview")
                .padding(horizontal = 12.dp, vertical = 10.dp),
            contentAlignment = Alignment.Center,
        ) {
            Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                BasicText(
                    key.label,
                    modifier = Modifier.weight(1f).fillMaxWidth().wrapContentHeight(Alignment.CenterVertically),
                    style = TextStyle(
                        color = p.text, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center, lineHeight = 0.95.em,
                        platformStyle = PlatformTextStyle(includeFontPadding = false),
                    ),
                    autoSize = TextAutoSize.StepBased(minFontSize = 14.sp, maxFontSize = 400.sp, stepSize = 4.sp),
                    maxLines = if (' ' in key.label || '\n' in key.label) 3 else 1,
                )
                val result = key.preview
                if (result != null && result != key.label) {
                    BasicText(
                        "→ $result",
                        modifier = Modifier.fillMaxWidth().height(sideDp * 0.2f),
                        style = TextStyle(color = p.composing, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                        autoSize = TextAutoSize.StepBased(minFontSize = 12.sp, maxFontSize = 54.sp, stepSize = 2.sp),
                        maxLines = 1,
                    )
                } else if (key.sub != null) {
                    BasicText(
                        key.sub,
                        modifier = Modifier.fillMaxWidth().height(sideDp * 0.16f),
                        style = TextStyle(color = p.textDim, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center),
                        autoSize = TextAutoSize.StepBased(minFontSize = 10.sp, maxFontSize = 34.sp, stepSize = 2.sp),
                        maxLines = 1,
                    )
                }
            }
        }
    }
}
