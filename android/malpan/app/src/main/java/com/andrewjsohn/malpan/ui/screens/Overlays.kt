package com.andrewjsohn.malpan.ui.screens

import com.andrewjsohn.malpan.ui.components.FitText
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Redo
import androidx.compose.material.icons.automirrored.filled.Undo
import androidx.compose.material.icons.automirrored.filled.VolumeUp
import androidx.compose.material.icons.filled.Close
import androidx.compose.material.icons.filled.DeleteSweep
import androidx.compose.material.icons.filled.ScreenRotation
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextRange
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.TextFieldValue
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.Words
import com.andrewjsohn.malpan.ui.TranslationUi
import com.andrewjsohn.malpan.ui.theme.LocalPalette

class EditActions(
    val setText: (String) -> Unit = {},
    val undo: () -> Unit = {},
    val redo: () -> Unit = {},
    val done: () -> Unit = {},
    val speak: () -> Unit = {},
    /** Removes word [index] of [text] and goes back to the big keys with the cursor there. */
    val writeAt: (String, Int) -> Unit = { _, _ -> },
)

/**
 * Fixing the message. Every word is a big button: tap one, then delete it, move it, or retype it. A helper can also
 * edit anything in the text box with the phone's own keyboard. Undo and redo work for every change.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun EditScreen(
    text: String,
    translation: TranslationUi,
    canUndo: Boolean,
    canRedo: Boolean,
    actions: EditActions,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    var field by remember { mutableStateOf(TextFieldValue(text, TextRange(text.length))) }
    // Keep the box in step when the text changes from outside (undo, redo, word buttons).
    LaunchedEffect(text) {
        if (field.text != text) field = TextFieldValue(text, TextRange(text.length))
    }
    var selected by remember { mutableIntStateOf(-1) }
    val words = Words.split(text)
    if (selected >= words.size) selected = -1
    val focus = remember { FocusRequester() }

    @Composable
    fun Header() {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("고치기 · Edit", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            BigButton("완료 · Done", p.selected, p.selectedText, Modifier.width(HEADER_BUTTON_WIDTH).height(60.dp), onClick = actions.done)
        }
    }

    @Composable
    fun Field(minHeight: androidx.compose.ui.unit.Dp) {
        OutlinedTextField(
            value = field,
            onValueChange = {
                field = it
                if (it.text != text) actions.setText(it.text)
            },
            textStyle = TextStyle(fontSize = 30.sp, fontWeight = FontWeight.Bold, color = p.text, lineHeight = 38.sp),
            modifier = Modifier.fillMaxWidth().heightIn(min = minHeight).focusRequester(focus).testTag("edit-field"),
            placeholder = { Text("여기에 쓰세요 · Type here", fontSize = 24.sp) },
        )
        Text(
            when (translation.state) {
                TranslationUi.State.EMPTY -> ""
                TranslationUi.State.NEEDS_PACK -> "(번역 언어팩 필요 · translation pack needed)"
                else -> translation.text
            },
            color = p.textDim, fontSize = 20.sp,
        )
    }

    @Composable
    fun WordChips(m: Modifier) {
        Text("단어를 누르세요 · Tap a word to change it", color = p.textDim, fontSize = 17.sp)
        Column(m.fillMaxWidth().verticalScroll(rememberScrollState())) {
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                words.forEachIndexed { i, w ->
                    val on = i == selected
                    Box(
                        Modifier
                            .clip(RoundedCornerShape(14.dp))
                            .background(if (on) p.selected else p.key)
                            .border(2.dp, if (on) p.scan else p.border.copy(alpha = 0.6f), RoundedCornerShape(14.dp))
                            .clickable {
                                selected = if (on) -1 else i
                                if (!on) Words.ranges(text).getOrNull(i)?.let { r ->
                                    field = field.copy(selection = TextRange(r.first, r.last + 1))
                                }
                            }
                            .heightIn(min = 64.dp)
                            .padding(horizontal = 18.dp, vertical = 10.dp)
                            .testTag("word:$i"),
                        contentAlignment = Alignment.Center,
                    ) {
                        Text(w, color = if (on) p.selectedText else p.keyText, fontSize = 30.sp, fontWeight = FontWeight.Bold)
                    }
                }
            }
        }
    }

    val on = selected >= 0

    @Composable
    fun WordButtons(row: @Composable (List<@Composable (Modifier) -> Unit>) -> Unit) = row(
        listOf(
            { m -> BigButton("단어 지우기", p.danger, p.dangerText, m.fillMaxHeight(), enabled = on) {
                actions.setText(Words.delete(text, selected)); selected = -1
            } },
            { m -> BigButton("◀ 앞으로", p.action, p.actionText, m.fillMaxHeight(), enabled = on && selected > 0) {
                val (t, at) = Words.move(text, selected, -1); actions.setText(t); selected = at
            } },
            { m -> BigButton("뒤로 ▶", p.action, p.actionText, m.fillMaxHeight(), enabled = on && selected < words.size - 1) {
                val (t, at) = Words.move(text, selected, 1); actions.setText(t); selected = at
            } },
            { m -> BigButton("여기에 쓰기", p.speak, p.speakText, m.fillMaxHeight(), enabled = on) {
                // Remove the word and go back to the big keys (or finger writing) with the cursor in its place.
                actions.writeAt(text, selected); selected = -1
            } },
            { m -> IconBigButton(Icons.AutoMirrored.Filled.Undo, "되돌리기", m, enabled = canUndo, onClick = actions.undo) },
            { m -> IconBigButton(Icons.AutoMirrored.Filled.Redo, "다시", m, enabled = canRedo, onClick = actions.redo) },
            { m -> IconBigButton(Icons.Filled.DeleteSweep, "모두 지우기", m, enabled = text.isNotEmpty()) {
                actions.setText(""); selected = -1
            } },
            { m -> IconBigButton(Icons.AutoMirrored.Filled.VolumeUp, "말하기", m, enabled = text.isNotBlank(), bg = p.speak, fg = p.speakText, onClick = actions.speak) },
        ),
    )

    BoxWithConstraints(modifier.fillMaxSize().background(p.bg).safeDrawingPadding().padding(12.dp)) {
        if (maxWidth > maxHeight) {
            // Sideways: the message and its words on the left, the buttons in a block on the right.
            Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(12.dp)) {
                Column(Modifier.weight(1.5f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    Header()
                    Field(84.dp)
                    WordChips(Modifier.weight(1f))
                }
                Column(Modifier.weight(1f).fillMaxHeight(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    WordButtons { buttons ->
                        buttons.chunked(2).forEach { pair ->
                            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                                pair.forEach { it(Modifier.weight(1f)) }
                            }
                        }
                    }
                }
            }
        } else {
            Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
                Header()
                Field(120.dp)
                WordChips(Modifier.weight(1f))
                WordButtons { buttons ->
                    val weights = listOf(1.3f, 1f, 1f, 1.2f, 1f, 1f, 1f, 1.2f)
                    buttons.indices.chunked(4).forEach { idx ->
                        Row(Modifier.fillMaxWidth().height(72.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            idx.forEach { i -> buttons[i](Modifier.weight(weights[i])) }
                        }
                    }
                }
            }
        }
    }
}

class ShowActions(
    val speakStaff: () -> Unit = {},
    val speakKorean: () -> Unit = {},
    val close: () -> Unit = {},
)

/** The message full screen, as big as it fits, to hold up for staff. Can be turned upside down for someone opposite. */
@Composable
fun ShowScreen(korean: String, english: String, staffLanguageName: String, actions: ShowActions, modifier: Modifier = Modifier) {
    val p = LocalPalette.current
    var flipped by remember { mutableStateOf(false) }
    Column(
        modifier
            .fillMaxSize()
            .background(Color.White)
            .safeDrawingPadding()
            .padding(16.dp),
    ) {
        Column(Modifier.weight(1f).fillMaxWidth().rotate(if (flipped) 180f else 0f)) {
            FitText(
                english.ifBlank { "(no translation yet)" },
                style = TextStyle(color = Color.Black, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                minSp = 24f,
                maxSp = 80f,
                modifier = Modifier.weight(1.3f).fillMaxWidth().testTag("show-english"),
                stepSp = 2f,
            )
            Spacer(Modifier.height(12.dp))
            Box(Modifier.fillMaxWidth().height(2.dp).background(Color(0xFFBBBBBB)))
            Spacer(Modifier.height(12.dp))
            FitText(
                korean,
                style = TextStyle(color = Color(0xFF333333), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                minSp = 22f,
                maxSp = 64f,
                modifier = Modifier.weight(1f).fillMaxWidth(),
                stepSp = 2f,
            )
        }
        Row(Modifier.fillMaxWidth().height(76.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            IconBigButton(Icons.AutoMirrored.Filled.VolumeUp, staffLanguageName, Modifier.weight(1.3f), bg = p.speak, fg = p.speakText, onClick = actions.speakStaff)
            IconBigButton(Icons.AutoMirrored.Filled.VolumeUp, "한국어", Modifier.weight(1f), onClick = actions.speakKorean)
            IconBigButton(Icons.Filled.ScreenRotation, "뒤집기", Modifier.weight(1f)) { flipped = !flipped }
            IconBigButton(Icons.Filled.Close, "닫기", Modifier.weight(1f), onClick = actions.close)
        }
    }
}

/**
 * Width of a button beside a screen's title. A [BigButton] sizes its label to the space it is given, so without a
 * width it would take the whole row and squeeze the title into a sliver.
 */
val HEADER_BUTTON_WIDTH = 190.dp

@Composable
fun BigButton(
    label: String,
    bg: Color,
    fg: Color,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    onClick: () -> Unit,
) {
    Box(
        modifier
            .clip(RoundedCornerShape(14.dp))
            .background(if (enabled) bg else bg.copy(alpha = 0.35f))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 12.dp),
        contentAlignment = Alignment.Center,
    ) {
        FitText(
            label,
            style = TextStyle(color = if (enabled) fg else fg.copy(alpha = 0.5f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            minSp = 11f,
            maxSp = 19f,
            modifier = Modifier,
            maxLines = 1,
        )
    }
}

@Composable
fun IconBigButton(
    icon: androidx.compose.ui.graphics.vector.ImageVector,
    label: String,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    bg: Color? = null,
    fg: Color? = null,
    onClick: () -> Unit,
) = PanelButton(icon, label, modifier, enabled, bg, fg, onClick = onClick)
