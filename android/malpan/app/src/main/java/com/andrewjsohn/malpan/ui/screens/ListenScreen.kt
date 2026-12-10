package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicText
import androidx.compose.foundation.text.KeyboardActions as TextKeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.text.TextAutoSize
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.filled.Send
import androidx.compose.material.icons.filled.Mic
import androidx.compose.material.icons.filled.Stop
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.ui.ListenUi
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyGrid
import kotlinx.coroutines.flow.Flow
import kotlinx.coroutines.flow.emptyFlow

private val QUICK_REPLIES = listOf(
    Phrase("네", "Yes."), Phrase("아니요", "No."), Phrase("모르겠어요", "I don't know."), Phrase("다시 말해 주세요", "Please say that again."),
)

class ListenActions(
    val toggleMic: () -> Unit = {},
    val language: (String) -> Unit = {},
    val typed: (String) -> Unit = {},
    val staffPhrase: (Phrase) -> Unit = {},
    val speakKorean: (String) -> Unit = {},
    /** The patient's quick answer, spoken to staff. */
    val reply: (Phrase) -> Unit = {},
)

/**
 * The other direction: staff (or family) speak or type, and the patient reads it in big Korean.
 * Staff can also pick a common question with hand-written Korean, which is shown and read out in Korean.
 */
@Composable
fun ListenScreen(
    state: ListenUi,
    staffLanguage: String,
    staffLanguageName: String,
    staffPhrases: List<Phrase>,
    actions: ListenActions,
    modifier: Modifier = Modifier,
    access: Access = Access(),
    signals: Flow<Unit> = emptyFlow(),
) {
    val p = LocalPalette.current
    Column(modifier, verticalArrangement = Arrangement.spacedBy(8.dp)) {
        // What the patient reads
        Box(
            Modifier
                .fillMaxWidth()
                .weight(1.25f)
                .clip(RoundedCornerShape(18.dp))
                .background(p.panel)
                .border(2.dp, p.border, RoundedCornerShape(18.dp))
                .clickable(enabled = state.korean.isNotBlank()) { actions.speakKorean(state.korean) }
                .padding(14.dp),
        ) {
            Column(Modifier.fillMaxSize().verticalScroll(rememberScrollState())) {
                if (state.korean.isBlank() && state.heard.isBlank()) {
                    Text(
                        "직원이 말하면 여기에 한국어로 나와요\nStaff: tap the microphone and speak, or pick a question below.",
                        color = p.textDim, fontSize = 22.sp, lineHeight = 30.sp,
                    )
                } else {
                    BasicText(
                        state.korean.ifBlank { "…" },
                        style = TextStyle(color = p.text, fontWeight = FontWeight.Bold, lineHeight = 52.sp),
                        autoSize = TextAutoSize.StepBased(minFontSize = 28.sp, maxFontSize = 48.sp, stepSize = 2.sp),
                        modifier = Modifier.fillMaxWidth().testTag("listen-korean"),
                    )
                    if (state.heard.isNotBlank() && state.heard != state.korean) {
                        Text(state.heard, color = p.textDim, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp))
                    }
                }
                if (state.error.isNotBlank()) Text(state.error, color = p.danger, fontSize = 20.sp, modifier = Modifier.padding(top = 8.dp))
            }
        }

        // The patient answers right here, with big keys.
        KeyGrid(
            listOf(
                QUICK_REPLIES.map { r ->
                    Key("reply:${r.ko}", r.ko, r.en.removeSuffix("."), maxSp = 30,
                        color = when (r.ko) { "네" -> p.pain[0]; "아니요" -> p.danger; else -> null }) { actions.reply(r) }
                },
            ),
            access,
            Modifier.fillMaxWidth().height(96.dp),
            signals = signals,
        )

        // Microphone and language
        Row(Modifier.fillMaxWidth().height(76.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            val listeningKo = state.language == "ko"
            Box(
                Modifier
                    .weight(2f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(if (state.listening) p.danger else p.speak)
                    .clickable(onClick = actions.toggleMic)
                    .testTag("mic"),
                contentAlignment = Alignment.Center,
            ) {
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Icon(if (state.listening) Icons.Filled.Stop else Icons.Filled.Mic, null, tint = p.speakText, modifier = Modifier.padding(end = 8.dp))
                    Text(
                        if (state.listening) "듣는 중 · Stop" else if (listeningKo) "한국어 듣기" else "Speak ($staffLanguageName)",
                        color = p.speakText, fontSize = 22.sp, fontWeight = FontWeight.Bold,
                    )
                }
            }
            Box(
                Modifier
                    .weight(1f)
                    .fillMaxSize()
                    .clip(RoundedCornerShape(16.dp))
                    .background(p.action)
                    .clickable { actions.language(if (listeningKo) staffLanguage else "ko") },
                contentAlignment = Alignment.Center,
            ) {
                Text(
                    if (listeningKo) "→ $staffLanguageName" else "→ 한국어",
                    color = p.actionText, fontSize = 18.sp, fontWeight = FontWeight.Bold,
                )
            }
        }

        var typed by remember { mutableStateOf("") }
        OutlinedTextField(
            value = typed,
            onValueChange = { typed = it },
            modifier = Modifier.fillMaxWidth().testTag("listen-type"),
            placeholder = { Text(if (state.language == "ko") "한국어로 입력" else "Or type here ($staffLanguageName)") },
            textStyle = TextStyle(fontSize = 20.sp, color = p.text),
            singleLine = true,
            keyboardOptions = KeyboardOptions(imeAction = ImeAction.Send),
            keyboardActions = TextKeyboardActions(onSend = { if (typed.isNotBlank()) { actions.typed(typed); typed = "" } }),
            trailingIcon = {
                IconButton(onClick = { if (typed.isNotBlank()) { actions.typed(typed); typed = "" } }) {
                    Icon(Icons.AutoMirrored.Filled.Send, "Translate")
                }
            },
        )

        Text("Common questions for staff — tap to show and say in Korean", color = p.textDim, fontSize = 15.sp)
        LazyColumn(Modifier.weight(1f).fillMaxWidth(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            items(staffPhrases) { ph ->
                Column(
                    Modifier
                        .fillMaxWidth()
                        .clip(RoundedCornerShape(12.dp))
                        .background(p.key)
                        .border(1.dp, p.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                        .clickable { actions.staffPhrase(ph) }
                        .padding(horizontal = 14.dp, vertical = 10.dp),
                ) {
                    Text(ph.en, color = p.text, fontSize = 19.sp, fontWeight = FontWeight.SemiBold)
                    Text(ph.ko, color = p.textDim, fontSize = 17.sp)
                }
            }
        }
    }
}
