package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.TextButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.FilterQuality
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.LipPhrase
import com.andrewjsohn.malpan.data.LipTake
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.lips.LipCodec
import com.andrewjsohn.malpan.lips.LipController
import com.andrewjsohn.malpan.lips.LipController.Mode
import com.andrewjsohn.malpan.lips.MouthPlayer
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.FitText
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyGrid
import com.andrewjsohn.malpan.ui.components.KeyStyle
import com.andrewjsohn.malpan.ui.components.accessibleClick
import com.andrewjsohn.malpan.ui.theme.LocalPalette

/** The helper's buttons in 입모양 mode. */
class LipsActions(
    val mode: (Mode) -> Unit = {},
    val replay: () -> Unit = {},
    val freeze: () -> Unit = {},
    val live: () -> Unit = {},
    val step: (Int) -> Unit = {},
    val speed: (Float) -> Unit = {},
    val mirror: (Boolean) -> Unit = {},
    val teach: (String, String) -> Unit = { _, _ -> },
    val record: () -> Unit = {},
    val stop: () -> Unit = {},
    /** Deletes a take: the phrase, the take's place, and the take itself (nothing happens if it is no longer there). */
    val deleteTake: (String, Int, LipTake) -> Unit = { _, _, _ -> },
    val deletePhrase: (String) -> Unit = {},
    val checkAccuracy: () -> Unit = {},
    val listen: () -> Unit = {},
    val choose: (LipPhrase) -> Unit = {},
    val undo: () -> Unit = {},
    val askCamera: () -> Unit = {},
    val close: () -> Unit = {},
)

private val LIP_RED = Color(0xFFC62828)

/**
 * 입모양 (lips) mode. 보기: his mouth, live and large, with slow replay of the last seconds, for the helper to read his
 * lips. 가르치기 / 읽기 (experimental): phrases taught by having him mouth them, then recognised among themselves.
 */
@Composable
fun LipsScreen(
    c: LipController,
    player: MouthPlayer<ImageBitmap>,
    live: ImageBitmap?,
    message: String,
    mirror: Boolean,
    candidates: List<Phrase>,
    camera: LookCamera,
    access: Access,
    small: Access,
    wide: Boolean,
    actions: LipsActions,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    Column(modifier.fillMaxSize().background(p.bg).safeDrawingPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TopBar(c, message, camera, small, wide, actions)
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                !camera.permitted -> CameraCard(camera, small, actions)
                camera.error != null -> Card {
                    LipNote("문제가 생겼어요 · Something went wrong", camera.error)
                    LipButton("닫기 · Close", p.action, p.actionText, small, Modifier.fillMaxWidth().height(60.dp), onClick = actions.close)
                }
                else -> {
                    val view: @Composable (Modifier) -> Unit = { m -> MouthView(c, player, live, mirror, m) }
                    when (c.mode) {
                        Mode.WATCH -> Watch(c, player, mirror, small, wide, view, actions)
                        Mode.TEACH -> Teach(c, candidates, small, wide, view, actions)
                        Mode.READ -> Read(c, access, small, wide, view, actions)
                    }
                }
            }
        }
    }
}

@Composable
private fun TopBar(c: LipController, message: String, camera: LookCamera, small: Access, wide: Boolean, actions: LipsActions) {
    val p = LocalPalette.current
    val tabs: @Composable (Modifier) -> Unit = { m ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            for ((mode, label) in listOf(Mode.WATCH to "보기\nWatch", Mode.TEACH to "가르치기\nTeach", Mode.READ to "읽기\nRead")) {
                val on = c.mode == mode
                LipButton(
                    label, if (on) p.selected else p.action, if (on) p.selectedText else p.actionText, small,
                    Modifier.weight(1f).fillMaxHeight().testTag("lips-mode:$mode"),
                ) { actions.mode(mode) }
            }
        }
    }
    val status: @Composable (Modifier) -> Unit = { m ->
        val (text, color) = when {
            !camera.permitted -> "카메라 꺼짐 · camera off" to p.textDim
            c.face -> "입 보여요 ✓ · mouth found" to p.speak
            else -> "얼굴이 안 보여요 · no face" to p.danger
        }
        Box(m.clip(RoundedCornerShape(12.dp)).background(p.panel).padding(6.dp).testTag("lips-status"), contentAlignment = Alignment.Center) {
            FitText(text, TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), 10f, 17f, Modifier.fillMaxWidth(), maxLines = 2)
        }
    }
    val msg: @Composable (Modifier) -> Unit = { m ->
        Row(m, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            Box(
                Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(12.dp)).background(p.panel).padding(horizontal = 10.dp),
                contentAlignment = Alignment.CenterStart,
            ) {
                FitText(
                    message.ifEmpty { "…" }, TextStyle(color = if (message.isEmpty()) p.textDim else p.text, fontWeight = FontWeight.Bold),
                    12f, 30f, Modifier.fillMaxWidth().testTag("lips-message"),
                )
            }
            LipButton("↶ 되돌리기", p.action, p.actionText, small, Modifier.width(if (wide) 150.dp else 120.dp).fillMaxHeight(), onClick = actions.undo)
        }
    }
    val close: @Composable (Modifier) -> Unit = { m ->
        LipButton("✕ 닫기\nClose", p.action, p.actionText, small, m.testTag("lips-close"), onClick = actions.close)
    }
    if (wide) {
        Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            close(Modifier.width(130.dp).fillMaxHeight())
            tabs(Modifier.weight(1.5f).fillMaxHeight())
            msg(Modifier.weight(1.2f).fillMaxHeight())
            status(Modifier.width(130.dp).fillMaxHeight())
        }
    } else {
        Column(verticalArrangement = Arrangement.spacedBy(6.dp)) {
            Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                close(Modifier.width(110.dp).fillMaxHeight())
                msg(Modifier.weight(1f).fillMaxHeight())
            }
            Row(Modifier.fillMaxWidth().height(52.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                tabs(Modifier.weight(1f).fillMaxHeight())
                status(Modifier.width(96.dp).fillMaxHeight())
            }
        }
    }
}

/** His mouth: live, or the replay / frozen picture, as large as fits at 5 : 3. */
@Composable
private fun MouthView(c: LipController, player: MouthPlayer<ImageBitmap>, live: ImageBitmap?, mirror: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val shown = player.shown ?: live
    val replaying = player.state != MouthPlayer.State.LIVE
    Box(modifier, contentAlignment = Alignment.Center) {
        val shape = RoundedCornerShape(18.dp)
        Box(
            Modifier.aspectRatio(5f / 3f, matchHeightConstraintsFirst = false).clip(shape).background(Color.Black)
                .border(if (replaying) 6.dp else 0.dp, if (replaying) Color(0xFFFFC400) else Color.Transparent, shape)
                .testTag("lips-view"),
            contentAlignment = Alignment.Center,
        ) {
            if (shown != null) {
                Image(
                    shown, "입 모양 · his mouth",
                    Modifier.fillMaxSize().graphicsLayer { scaleX = if (mirror) -1f else 1f },
                    contentScale = ContentScale.Crop, filterQuality = FilterQuality.Medium,
                )
            } else {
                Text("카메라 준비 중… · Starting the camera…", color = Color.White, fontSize = 20.sp)
            }
            // What is on screen: live, a slow replay, or a held picture.
            val badge = when (player.state) {
                MouthPlayer.State.LIVE -> "● 실시간 · live"
                MouthPlayer.State.REPLAY -> "다시 보기 ${speedLabel(player.speed)} · replay"
                MouthPlayer.State.FROZEN -> "멈춤 ${player.index + 1}/${player.frames.size} · paused"
            }
            Text(
                badge, color = Color.White, fontSize = 16.sp, fontWeight = FontWeight.Bold,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp).clip(RoundedCornerShape(8.dp))
                    .background(if (replaying) Color(0xCC7A5A00) else Color(0x99000000)).padding(horizontal = 8.dp, vertical = 3.dp)
                    .testTag("lips-badge"),
            )
            if (!replaying && !c.face && shown != null) {
                Text(
                    "얼굴이 보이게 태블릿을 맞춰 주세요\nTurn the tablet so his face is seen",
                    color = Color.White, fontSize = 22.sp, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center,
                    modifier = Modifier.align(Alignment.BottomCenter).padding(12.dp).clip(RoundedCornerShape(10.dp))
                        .background(Color(0xCCB3261E)).padding(horizontal = 14.dp, vertical = 8.dp).testTag("lips-no-face"),
                )
            }
        }
    }
}

private fun speedLabel(s: Float) = when (s) { 0.25f -> "¼×"; 0.5f -> "½×"; else -> "1×" }

@Composable
private fun Watch(
    c: LipController, player: MouthPlayer<ImageBitmap>, mirror: Boolean, small: Access, wide: Boolean,
    view: @Composable (Modifier) -> Unit, actions: LipsActions,
) {
    val p = LocalPalette.current
    val frozen = player.state == MouthPlayer.State.FROZEN
    val controls: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            val h = Modifier.fillMaxWidth().weight(1f)
            if (player.state == MouthPlayer.State.REPLAY) {
                LipButton("● 실시간 · Live", p.speak, p.speakText, small, h.testTag("lips-live"), onClick = actions.live)
            } else {
                LipButton("▶ 다시 보기 (마지막 6초) · Replay", Color(0xFFFFC400), Color.Black, small, h.testTag("lips-replay"), onClick = actions.replay)
            }
            if (player.state == MouthPlayer.State.FROZEN) {
                LipButton("● 실시간 · Live", p.speak, p.speakText, small, h.testTag("lips-live"), onClick = actions.live)
            } else {
                LipButton("❚❚ 멈춤 · Pause", p.action, p.actionText, small, h.testTag("lips-freeze"), onClick = actions.freeze)
            }
            Row(h, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (s in listOf(0.25f, 0.5f, 1f)) {
                    val on = player.speed == s
                    LipButton(
                        speedLabel(s), if (on) p.selected else p.action, if (on) p.selectedText else p.actionText, small,
                        Modifier.weight(1f).fillMaxHeight().testTag("lips-speed:$s"),
                    ) { actions.speed(s) }
                }
            }
            Row(h, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                val canStep = player.state != MouthPlayer.State.LIVE
                LipButton("◀ 한 장", p.action, p.actionText, small, Modifier.weight(1f).fillMaxHeight().testTag("lips-prev"), enabled = canStep) { actions.step(-1) }
                LipButton("한 장 ▶", p.action, p.actionText, small, Modifier.weight(1f).fillMaxHeight().testTag("lips-next"), enabled = canStep) { actions.step(1) }
            }
            LipButton(
                if (mirror) "좌우 반전: 거울처럼 · mirrored" else "좌우 반전: 그대로 · as others see",
                p.action, p.actionText, small, h.testTag("lips-mirror"),
            ) { actions.mirror(!mirror) }
            Text(
                if (frozen) "◀ ▶ 로 한 장씩 봐요. · Step one picture at a time."
                else "입모양을 보고 무슨 말인지 읽어 주세요. 마지막 6초만 메모리에 있고 저장되지 않아요. · For you to read his lips. Only the last 6 s are kept, in memory; nothing is saved.",
                color = p.textDim, fontSize = 14.sp,
            )
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            view(Modifier.weight(2.4f).fillMaxHeight())
            controls(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(10.dp)) {
            view(Modifier.fillMaxWidth())
            controls(Modifier.fillMaxWidth().weight(1f))
        }
    }
}

/** The mouth-moving meter: how much his mouth moves now (the mark is where a capture starts). */
@Composable
private fun Meter(c: LipController, modifier: Modifier) {
    val p = LocalPalette.current
    Row(modifier.height(30.dp), verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Text(if (c.moving) "입 움직임 ●" else "입 움직임", color = if (c.moving) LIP_RED else p.textDim, fontSize = 15.sp, fontWeight = FontWeight.Bold)
        Box(Modifier.weight(1f).height(16.dp).clip(RoundedCornerShape(8.dp)).background(p.action).testTag("lips-meter")) {
            Box(Modifier.fillMaxHeight().fillMaxWidth((c.level / 2f).coerceIn(0f, 1f)).background(if (c.moving) LIP_RED else p.speak))
            Box(Modifier.fillMaxHeight().fillMaxWidth(0.5f).padding(end = 0.dp)) {
                Box(Modifier.align(Alignment.CenterEnd).width(2.dp).fillMaxHeight().background(p.text))
            }
        }
    }
}

private fun hintText(h: LipController.Hint?): String? = when (h) {
    null -> null
    LipController.Hint.SAVED -> "✓ 저장했어요 · Take saved"
    LipController.Hint.TOO_SHORT -> "너무 짧았어요. 문장 전체를 천천히 입으로 말해 보게 해 주세요. · Too short: have him mouth the whole phrase, slowly."
    LipController.Hint.NO_MOVEMENT -> "입 움직임이 없었어요. 다시 해 보세요. · No mouth movement was seen. Try again."
    LipController.Hint.FACE_LOST -> "얼굴을 놓쳤어요. 태블릿을 맞추고 다시 해 보세요. · His face was lost. Aim the tablet and try again."
    LipController.Hint.NOTHING_MATCHED -> "못 읽었어요. 다시 해 보세요. · Couldn't read that. Try again."
}

@Composable
private fun Teach(
    c: LipController, candidates: List<Phrase>, small: Access, wide: Boolean,
    view: @Composable (Modifier) -> Unit, actions: LipsActions,
) {
    val p = LocalPalette.current
    var picking by remember { mutableStateOf(false) }
    val left: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            view(if (wide) Modifier.fillMaxWidth().weight(1f, fill = false) else Modifier.fillMaxWidth().height(150.dp))
            Meter(c, Modifier.fillMaxWidth())
            val t = c.teaching
            Box(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(p.panel).padding(12.dp)) {
                Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                    if (t == null) {
                        Text("가르칠 문장을 골라 주세요 · Choose a phrase to teach", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    } else {
                        FitText(t.first, TextStyle(color = p.text, fontWeight = FontWeight.Bold), 16f, 34f, Modifier.fillMaxWidth().testTag("lips-teaching"))
                        if (t.second.isNotBlank()) Text(t.second, color = p.textDim, fontSize = 16.sp)
                        Row(Modifier.fillMaxWidth().height(if (wide) 64.dp else 54.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                            if (c.recording) {
                                LipButton("■ 멈춤 · Stop", p.danger, Color.White, small, Modifier.weight(1f).fillMaxHeight().testTag("lips-stop"), onClick = actions.stop)
                            } else {
                                LipButton("● 녹화 · Record", LIP_RED, Color.White, small, Modifier.weight(1f).fillMaxHeight().testTag("lips-record"), onClick = actions.record)
                            }
                        }
                        val status = when {
                            c.recording && c.moving -> "입모양을 보는 중… · Capturing…"
                            c.recording -> "이제 입모양으로 말하게 해 주세요 · Have him mouth it now"
                            else -> hintText(c.hint) ?: "2–3번 녹화해 주세요 · Record him mouthing it 2–3 times"
                        }
                        Text(
                            status, color = if (c.hint == LipController.Hint.SAVED || c.recording) p.speak else p.text, fontSize = if (wide) 16.sp else 14.sp,
                            maxLines = if (wide) 3 else 2, modifier = Modifier.testTag("lips-hint"),
                        )
                    }
                }
            }
        }
    }
    val right: @Composable (Modifier) -> Unit = { m ->
        Column(m.clip(RoundedCornerShape(14.dp)).background(p.panel).padding(12.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            if (picking) {
                Picker(candidates, small, { ko, en -> actions.teach(ko, en); picking = false }) { picking = false }
                return@Column
            }
            Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                Text("가르친 문장 ${c.taughtCount}개 · ${c.taughtCount} taught", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).testTag("lips-taught"))
                Text("실험 · experimental", color = Color.Black, fontSize = 13.sp, fontWeight = FontWeight.Bold, modifier = Modifier.clip(RoundedCornerShape(6.dp)).background(Color(0xFFFFC400)).padding(horizontal = 6.dp, vertical = 2.dp))
            }
            // (Upright, the same is said under 녹화, to leave room for the list.)
            if (wide) Text(
                "가르친 문장만 알아봐요. 문장마다 2–3번 녹화해 주세요. · It only recognises the phrases taught here. Record each 2–3 times.",
                color = p.textDim, fontSize = 14.sp,
            )
            LipButton("+ 문장 고르기 · Choose a phrase", p.selected, p.selectedText, small, Modifier.fillMaxWidth().height(54.dp).testTag("lips-pick")) { picking = true }
            Column(Modifier.weight(1f).fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                for (ph in c.phrases) TaughtRow(ph, c.teaching?.first == ph.ko, small, actions)
            }
            Row(Modifier.fillMaxWidth().height(54.dp), horizontalArrangement = Arrangement.spacedBy(8.dp), verticalAlignment = Alignment.CenterVertically) {
                LipButton(
                    "정확도 확인 · Check accuracy", p.action, p.actionText, small, Modifier.weight(1f).fillMaxHeight().testTag("lips-check"),
                    enabled = c.taughtCount >= 2 && !c.checking, onClick = actions.checkAccuracy,
                )
                val acc = c.accuracy
                val text = when {
                    c.checking -> "확인 중… · checking…"
                    acc == null -> ""
                    acc.second == 0 -> "문장마다 2번 이상 녹화해야 해요 · Needs 2+ takes per phrase"
                    else -> "${acc.second}개 중 ${acc.first}개 맞음 · ${acc.first} of ${acc.second} right"
                }
                if (text.isNotEmpty()) Text(text, color = p.text, fontSize = 17.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f).testTag("lips-accuracy"))
            }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            left(Modifier.weight(1f).fillMaxHeight())
            right(Modifier.weight(1f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            left(Modifier.fillMaxWidth())
            right(Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun TaughtRow(ph: LipPhrase, current: Boolean, small: Access, actions: LipsActions) {
    val p = LocalPalette.current
    // Takes are hard to record with him: deleting asks first.
    var askPhrase by remember { mutableStateOf(false) }
    var askTake by remember { mutableStateOf<Pair<Int, LipTake>?>(null) }
    Column(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).background(if (current) p.consonant else p.bg).padding(8.dp)
            .testTag("lips-phrase:${ph.ko}"),
        verticalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
            LipButton("삭제", p.danger, Color.White, small, Modifier.width(70.dp).height(48.dp).testTag("lips-delete:${ph.ko}")) { askPhrase = true }
            Column(Modifier.weight(1f)) {
                Text(ph.ko, color = p.text, fontSize = 19.sp, fontWeight = FontWeight.Bold)
                Text("${ph.takes.size}번 녹화${if (ph.en.isNotBlank()) " · " + ph.en else ""}", color = p.textDim, fontSize = 14.sp)
            }
            LipButton("가르치기", p.selected, p.selectedText, small, Modifier.width(96.dp).height(48.dp).testTag("lips-teach:${ph.ko}")) { actions.teach(ph.ko, ph.en) }
        }
        if (ph.takes.isNotEmpty()) {
            // One small button per take (tap to delete it, after asking), in a row of LipCodec.MAX_TAKES places.
            Row(Modifier.fillMaxWidth().height(42.dp), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                for (i in 0 until maxOf(LipCodec.MAX_TAKES, ph.takes.size)) {
                    val t = ph.takes.getOrNull(i)
                    if (t == null) Box(Modifier.weight(1f)) else LipButton(
                        "${i + 1}: ${"%.1f".format(LipCodec.ms(t) / 1000f)}s ✕", p.action, p.actionText, small,
                        Modifier.weight(1f).fillMaxHeight().testTag("lips-take:${ph.ko}:$i"),
                    ) { askTake = i to t }
                }
            }
        }
    }
    if (askPhrase) AlertDialog(
        onDismissRequest = { askPhrase = false },
        title = { Text("“${ph.ko}” 녹화 ${ph.takes.size}개를 지울까요? · Delete this phrase and its ${ph.takes.size} takes?") },
        text = { Text("지우면 되돌릴 수 없어요. · This can't be undone.") },
        confirmButton = {
            TextButton(onClick = { askPhrase = false; actions.deletePhrase(ph.ko) }, Modifier.testTag("lips-delete-ok")) {
                Text("지우기 · Delete", fontSize = 18.sp, color = p.danger)
            }
        },
        dismissButton = { TextButton(onClick = { askPhrase = false }) { Text("취소 · Cancel", fontSize = 18.sp) } },
    )
    askTake?.let { (i, t) ->
        AlertDialog(
            onDismissRequest = { askTake = null },
            title = { Text("“${ph.ko}” ${i + 1}번째 녹화를 지울까요? · Delete take ${i + 1}?") },
            text = { Text("지우면 되돌릴 수 없어요. · This can't be undone.") },
            confirmButton = {
                TextButton(onClick = { askTake = null; actions.deleteTake(ph.ko, i, t) }, Modifier.testTag("lips-delete-ok")) {
                    Text("지우기 · Delete", fontSize = 18.sp, color = p.danger)
                }
            },
            dismissButton = { TextButton(onClick = { askTake = null }) { Text("취소 · Cancel", fontSize = 18.sp) } },
        )
    }
}

/** Choosing a phrase to teach: from the frequent phrases and 내 문장, or a new one typed in. */
@Composable
private fun Picker(candidates: List<Phrase>, small: Access, pick: (String, String) -> Unit, cancel: () -> Unit) {
    val p = LocalPalette.current
    var ko by remember { mutableStateOf("") }
    var en by remember { mutableStateOf("") }
    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
        Row(verticalAlignment = Alignment.CenterVertically) {
            Text("문장 고르기 · Choose a phrase", color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            LipButton("취소 · Cancel", p.action, p.actionText, small, Modifier.width(120.dp).height(48.dp), onClick = cancel)
        }
        Row(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalAlignment = Alignment.CenterVertically) {
            OutlinedTextField(ko, { ko = it }, Modifier.weight(1f).testTag("lips-new-ko"), label = { Text("새 문장 (한국어)") }, singleLine = true)
            OutlinedTextField(en, { en = it }, Modifier.weight(1f).testTag("lips-new-en"), label = { Text("English") }, singleLine = true)
            LipButton("추가 · Add", p.speak, p.speakText, small, Modifier.width(96.dp).height(56.dp).testTag("lips-new-add"), enabled = ko.isNotBlank()) { pick(ko, en) }
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(4.dp)) {
        for (ph in candidates) {
            Row(
                Modifier.fillMaxWidth().heightIn(min = 52.dp).clip(RoundedCornerShape(10.dp)).background(p.bg)
                    .accessibleClick(small, label = ph.ko) { pick(ph.ko, ph.en) }.padding(horizontal = 10.dp, vertical = 6.dp)
                    .testTag("lips-candidate:${ph.ko}"),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Text(ph.ko, color = p.text, fontSize = 19.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
                if (ph.en.isNotBlank()) Text(ph.en, color = p.textDim, fontSize = 14.sp, modifier = Modifier.weight(1f))
            }
        }
    }
}

@Composable
private fun Read(c: LipController, access: Access, small: Access, wide: Boolean, view: @Composable (Modifier) -> Unit, actions: LipsActions) {
    val p = LocalPalette.current
    val left: @Composable (Modifier) -> Unit = { m ->
        Column(m, verticalArrangement = Arrangement.spacedBy(8.dp)) {
            view(if (wide) Modifier.fillMaxWidth().weight(1f, fill = false) else Modifier.fillMaxWidth().height(150.dp))
            Meter(c, Modifier.fillMaxWidth())
            if (c.canRead) {
                Row(Modifier.fillMaxWidth().height(60.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    LipButton("↻ 다시 · Try again", p.action, p.actionText, small, Modifier.weight(1f).fillMaxHeight().testTag("lips-again"), onClick = actions.listen)
                    if (c.listening && c.moving) {
                        LipButton("■ 지금 읽기 · Read now", p.speak, p.speakText, small, Modifier.weight(1f).fillMaxHeight().testTag("lips-read-now"), onClick = actions.stop)
                    }
                }
            }
            if (c.canRead && c.fewTakes) Text(
                "문장마다 2번 이상 녹화하면 더 정확해요. · Recording each phrase 2+ times makes it more accurate.",
                color = p.text, fontSize = 15.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("lips-few-takes"),
            )
            Text(
                "실험: 가르친 문장 ${c.taughtCount}개 중에서만 골라요. 정확하지 않을 수 있어요. · Experimental: it only chooses among the ${c.taughtCount} taught phrases, and may be wrong.",
                color = p.textDim, fontSize = 14.sp,
            )
        }
    }
    val right: @Composable (Modifier) -> Unit = { m ->
        Box(m) {
            when {
                !c.canRead -> Card {
                    LipNote(
                        "읽으려면 문장을 2개 이상 가르쳐야 해요 · Reading needs at least 2 taught phrases",
                        "가르치기에서 환자분이 자주 하고 싶은 말을 골라 입모양으로 2–3번씩 녹화해 주세요. 지금 ${c.taughtCount}개. · " +
                            "In Teach, pick phrases he often wants and record him mouthing each 2–3 times. Taught now: ${c.taughtCount}.",
                    )
                    LipButton("가르치기로 · Go to Teach", p.selected, p.selectedText, small, Modifier.fillMaxWidth().height(60.dp).testTag("lips-go-teach")) { actions.mode(Mode.TEACH) }
                }
                c.results.isNotEmpty() -> {
                    val keys = c.results.mapIndexed { i, r ->
                        listOf(
                            Key(
                                "lips-result:$i", r.phrase.ko,
                                "${r.confidence.ko} · ${r.confidence.en}${if (r.phrase.en.isNotBlank()) " — " + r.phrase.en else ""}",
                                // All alike: none looks already chosen.
                                style = KeyStyle.PLAIN,
                                maxSp = 60,
                            ) { actions.choose(r.phrase) },
                        )
                    }
                    KeyGrid(keys, access, Modifier.fillMaxSize().testTag("lips-results"))
                }
                else -> Card {
                    Text(
                        if (c.moving) "입모양을 보는 중… · Watching…" else "입모양으로 말해 주세요 · Mouth a phrase",
                        color = p.text, fontSize = 30.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("lips-listening"),
                    )
                    Text(hintText(c.hint) ?: "입을 다물고 잠시 멈추면 읽어요. · It reads once his mouth is still for a moment.", color = p.textDim, fontSize = 17.sp)
                }
            }
        }
    }
    if (wide) {
        Row(Modifier.fillMaxSize(), horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            left(Modifier.weight(1f).fillMaxHeight())
            right(Modifier.weight(1.5f).fillMaxHeight())
        }
    } else {
        Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(8.dp)) {
            left(Modifier.fillMaxWidth())
            right(Modifier.fillMaxWidth().weight(1f))
        }
    }
}

@Composable
private fun CameraCard(camera: LookCamera, small: Access, actions: LipsActions) {
    val p = LocalPalette.current
    Card {
        LipNote(
            "입모양 보기는 앞 카메라를 써요 · Lips mode uses the front camera",
            "사진은 몇 초 동안 태블릿 메모리에만 있고 저장되거나 보내지지 않아요. · " +
                "Pictures stay in this tablet's memory for a few seconds and are never saved or sent.",
        )
        if (camera.denied) LipNote(
            "카메라 권한이 거부됐어요 · Camera permission was refused",
            "설정 → 애플리케이션 → 말판 → 권한에서 카메라를 허용해 주세요. · Allow it in Android Settings → Apps → 말판 → Permissions.",
        )
        LipButton("카메라 허용 · Allow camera", p.speak, p.speakText, small, Modifier.fillMaxWidth().height(64.dp).testTag("lips-allow"), onClick = actions.askCamera)
    }
}

@Composable
private fun Card(content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Box(Modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 720.dp).fillMaxWidth().clip(RoundedCornerShape(20.dp)).background(p.panel).padding(20.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp),
        ) { content() }
    }
}

@Composable
private fun LipNote(title: String, detail: String) {
    val p = LocalPalette.current
    Column {
        Text(title, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = p.textDim, fontSize = 16.sp)
    }
}

/** A caregiver's button that follows the touch settings for caregiver buttons (two-touch guard, repeat guard). */
@Composable
private fun LipButton(
    label: String, bg: Color, fg: Color, access: Access, modifier: Modifier = Modifier, enabled: Boolean = true, onClick: () -> Unit,
) {
    Box(
        modifier.clip(RoundedCornerShape(14.dp)).background(if (enabled) bg else bg.copy(alpha = 0.35f))
            .accessibleClick(access, enabled = enabled, label = label, onClick = onClick).padding(horizontal = 10.dp),
        contentAlignment = Alignment.Center,
    ) {
        FitText(
            label, TextStyle(color = if (enabled) fg else fg.copy(alpha = 0.5f), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
            11f, 22f, Modifier.fillMaxWidth(), maxLines = 2,
        )
    }
}
