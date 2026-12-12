package com.andrewjsohn.malpan.ui.screens

import androidx.compose.runtime.setValue
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.mutableStateOf
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.platform.LocalDensity
import com.andrewjsohn.malpan.ui.components.FitText
import com.andrewjsohn.malpan.ui.components.LocalShowEnglish
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.unit.em
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.Edit
import androidx.compose.material.icons.filled.Fullscreen
import androidx.compose.material.icons.filled.StarBorder
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.snapshotFlow
import androidx.compose.material.icons.automirrored.filled.LastPage
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.accessibleClick
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics
import androidx.compose.ui.text.SpanStyle
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.buildAnnotatedString
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextDecoration
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.text.withStyle
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.hangul.Message
import com.andrewjsohn.malpan.ui.TranslationUi
import com.andrewjsohn.malpan.ui.theme.LocalPalette

/** What the panel can do; kept separate from the view model so screenshot tests can draw it. */
class PanelActions(
    val undo: () -> Unit = {},
    val edit: () -> Unit = {},
    val clear: () -> Unit = {},
    val save: () -> Unit = {},
    val show: () -> Unit = {},
    val speak: () -> Unit = {},
    val openSettings: () -> Unit = {},
    val cursorToEnd: () -> Unit = {},
)

/**
 * The message, always on screen: the Korean being written (the syllable still being composed is underlined in blue),
 * the English staff will hear under it, and buttons to undo, edit, clear, save, show full screen and speak.
 * Tapping the message opens the editor, if [tapToEdit] (a setting, off by default).
 */
@Composable
fun MessagePanel(
    message: Message,
    translation: TranslationUi,
    canUndo: Boolean,
    scale: Float,
    staffLanguageName: String,
    actions: PanelActions,
    modifier: Modifier = Modifier,
    access: Access = Access(),
    /** Sideways screen: the panel is a column down the left, with the buttons in two rows at its foot. */
    side: Boolean = false,
    /** Sideways only: drawn in place of the English and the buttons, under the message (one more group box). */
    slot: (@Composable (Modifier) -> Unit)? = null,
    /** Tapping the message opens the editor. */
    tapToEdit: Boolean = true,
) {
    val slotted = side && slot != null
    val p = LocalPalette.current
    // On a tablet the message is read from further away (from the bed, by staff across the room), and there is room:
    // everything in the panel is bigger.
    val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
    val big = if (tablet) 1.6f else 1f
    Column(
        modifier
            .then(if (side) Modifier.fillMaxHeight() else Modifier.fillMaxWidth())
            .background(p.panel, if (side) RoundedCornerShape(topEnd = 22.dp, bottomEnd = 22.dp) else RoundedCornerShape(bottomStart = 22.dp, bottomEnd = 22.dp))
            .padding(horizontal = if (slotted) PANEL_SLOT_PAD else if (side) 10.dp else 12.dp)
            // With a box under the message, its edges line up with the keys' rows beside it (6 dp around and between).
            .padding(top = 6.dp, bottom = if (slotted) 6.dp else 8.dp),
    ) {
        // Korean message
        val scroll = rememberScrollState()
        // Follow the end of the text as it grows (maxValue is only known after layout, hence the flow).
        LaunchedEffect(scroll) { snapshotFlow { scroll.maxValue }.collect { scroll.scrollTo(it) } }
        // The height the message has to fit into: the box's own (sideways) or its largest (upright).
        val density = LocalDensity.current
        val maxBoxPx = with(density) { (150 * scale * big).dp.roundToPx() }
        var boxPx by remember { mutableStateOf(0) }
        val fitPx = (if (side) boxPx else maxBoxPx) - with(density) { 8.dp.roundToPx() }
        Box(
            Modifier
                .fillMaxWidth()
                .then(if (side) Modifier.weight(1f).padding(bottom = if (slotted) 3.dp else 0.dp) else Modifier.heightIn(min = (86 * scale * big).dp, max = (150 * scale * big).dp))
                .onSizeChanged { boxPx = it.height }
                .clip(RoundedCornerShape(14.dp))
                .then(if (tapToEdit) Modifier.accessibleClick(access, label = "고치기 · Edit") { actions.edit() } else Modifier)
                .testTag("message")
                .verticalScroll(scroll)
                .padding(vertical = 4.dp),
        ) {
            if (message.isEmpty) {
                Text(
                    "여기에 글이 나와요",
                    color = p.textDim,
                    fontSize = (34 * scale * big).sp,
                    // Spaced for its own size: the theme's fixed line height made two big lines overlap.
                    lineHeight = 1.15.em,
                    fontWeight = FontWeight.Medium,
                )
            } else {
                val shown = buildAnnotatedString {
                    append(message.text)
                    withStyle(SpanStyle(color = p.composing, textDecoration = TextDecoration.Underline)) {
                        append(message.composing)
                    }
                    if (message.cycleOpen || message.tail.isNotEmpty()) withStyle(SpanStyle(color = p.composing)) { append("▏") }
                    append(message.tail)
                }
                FitText(
                    shown,
                    style = TextStyle(color = p.text, fontWeight = FontWeight.Bold, lineHeight = 1.05.em),
                    minSp = 26 * scale * (if (tablet) 1.3f else 1f),
                    maxSp = 46 * scale * big,
                    modifier = Modifier.fillMaxWidth().testTag("message-text"),
                    stepSp = 2f,
                    // Long messages wrap onto as many lines as they need, as large as fits the box; past the
                    // smallest size the box scrolls to follow the end.
                    maxLines = Int.MAX_VALUE,
                    fitHeightPx = if (fitPx > 0) fitPx else null,
                )
            }
        }

        if (slotted) {
            // The same height as one row of keys beside it: the message and the box share the height equally.
            slot!!(Modifier.fillMaxWidth().weight(1f).padding(top = 3.dp))
            return@Column
        }
        // What staff will hear (with English turned off, only once there is something to hear)
        if (translation.state != TranslationUi.State.EMPTY || LocalShowEnglish.current) Row(
            Modifier.fillMaxWidth().padding(top = 2.dp, bottom = 6.dp),
            verticalAlignment = Alignment.CenterVertically,
        ) {
            Text(
                staffLanguageName,
                color = p.panel,
                fontSize = (13 * big).sp,
                fontWeight = FontWeight.Bold,
                modifier = Modifier.background(p.textDim, RoundedCornerShape(6.dp)).padding(horizontal = 6.dp, vertical = 2.dp),
            )
            Spacer(Modifier.width(8.dp))
            val (text, dim) = when (translation.state) {
                TranslationUi.State.EMPTY -> "Message for staff appears here" to true
                TranslationUi.State.WORKING -> (translation.text.ifEmpty { "…" }) to true
                TranslationUi.State.DONE -> translation.text to false
                TranslationUi.State.PARTIAL -> translation.text + " …" to false
                TranslationUi.State.NEEDS_PACK -> "번역 언어팩이 필요해요 (설정) · Translation pack needed" to true
            }
            Text(
                text,
                color = if (dim) p.textDim else p.text,
                fontSize = ((if (side) 19 else 22) * scale * (if (tablet) 1.3f else 1f)).sp,
                lineHeight = ((if (side) 23 else 26) * scale * (if (tablet) 1.3f else 1f)).sp,
                fontWeight = if (dim) FontWeight.Normal else FontWeight.SemiBold,
                maxLines = 3,
                overflow = TextOverflow.Ellipsis,
                modifier = Modifier
                    .weight(1f)
                    .testTag("translation")
                    .then(if (translation.state == TranslationUi.State.NEEDS_PACK) Modifier.clickable { actions.openSettings() } else Modifier),
            )
        }

        if (message.tail.isNotEmpty()) {
            // Writing in the middle: one tap puts the cursor back at the end.
            PanelButton(
                Icons.AutoMirrored.Filled.LastPage, "끝으로 가기 · go to end",
                Modifier.fillMaxWidth().height(52.dp).padding(bottom = 6.dp), access = access, onClick = actions.cursorToEnd,
            )
        }
        @Composable
        fun Undo(m: Modifier) = PanelButton(Icons.AutoMirrored.Filled.Undo, "되돌리기", m, enabled = canUndo, access = access, onClick = actions.undo)
        @Composable
        fun Edit(m: Modifier) = PanelButton(Icons.Filled.Edit, "고치기", m, access = access, onClick = actions.edit)
        @Composable
        fun Clear(m: Modifier) = PanelButton(Icons.Filled.DeleteSweep, "새로", m, enabled = !message.isEmpty, access = access, onClick = actions.clear)
        @Composable
        fun Save(m: Modifier) = PanelButton(Icons.Filled.StarBorder, "저장", m, enabled = !message.isEmpty, access = access, onClick = actions.save)
        @Composable
        fun Show(m: Modifier) = PanelButton(Icons.Filled.Fullscreen, "보여주기", m, enabled = !message.isEmpty, access = access, onClick = actions.show)
        @Composable
        fun Speak(m: Modifier) = PanelButton(
            Icons.AutoMirrored.Filled.VolumeUp, "말하기", m,
            enabled = !message.isEmpty, bg = p.speak, fg = p.speakText, access = access, onClick = actions.speak,
        )
        if (side) {
            Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
                Row(Modifier.fillMaxWidth().height(if (tablet) 76.dp else 58.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Undo(Modifier.weight(1f)); Edit(Modifier.weight(1f)); Clear(Modifier.weight(1f))
                }
                Row(Modifier.fillMaxWidth().height(if (tablet) 76.dp else 58.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                    Save(Modifier.weight(1f)); Show(Modifier.weight(1f)); Speak(Modifier.weight(1.4f))
                }
            }
        } else {
            Row(Modifier.fillMaxWidth().height(if (tablet) 80.dp else 64.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                Undo(Modifier.weight(1f)); Edit(Modifier.weight(1f)); Clear(Modifier.weight(1f))
                Save(Modifier.weight(1f)); Show(Modifier.weight(1f)); Speak(Modifier.weight(1.7f))
            }
        }
    }
}

@Composable
fun PanelButton(
    icon: ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bg: Color? = null,
    fg: Color? = null,
    access: Access? = null,
    onClick: () -> Unit,
) {
    val p = LocalPalette.current
    val back = bg ?: p.action
    val front = fg ?: p.actionText
    Column(
        modifier
            .fillMaxHeight()
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) back else back.copy(alpha = 0.35f))
            .border(1.dp, p.border.copy(alpha = 0.4f), RoundedCornerShape(14.dp))
            .then(
                if (access != null) Modifier.accessibleClick(access, enabled, label, onClick)
                else Modifier.clickable(enabled = enabled, onClick = onClick).semantics { role = Role.Button; contentDescription = label },
            )
            .testTag("panel:$label"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val c = if (enabled) front else front.copy(alpha = 0.45f)
        val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
        Icon(icon, null, tint = c, modifier = Modifier.size(if (tablet) 34.dp else 28.dp))
        // Shrinks rather than cutting the word off (large system font sizes made "되돌리기" read "되돌…").
        FitText(
            label,
            style = TextStyle(color = c, fontWeight = FontWeight.Bold, textAlign = androidx.compose.ui.text.style.TextAlign.Center),
            minSp = 8f,
            maxSp = if (tablet) 17f else 13f,
            modifier = Modifier.padding(horizontal = 2.dp),
            maxLines = 1,
            stepSp = 0.5f,
        )
    }
}

/** Screens at least this wide in both directions (smallest width, dp) are tablets: Pixel Tablet is 800. */
const val TABLET_DP = 600

/** Side padding of the panel when it holds a group box (so the panel's width works out the box's width). */
val PANEL_SLOT_PAD = 6.dp
