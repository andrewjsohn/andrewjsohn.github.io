package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.gaze.FaceStatus
import com.andrewjsohn.malpan.gaze.LookController
import com.andrewjsohn.malpan.gaze.LookItem
import com.andrewjsohn.malpan.ui.components.FitText
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import kotlin.math.ceil
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** The helper's buttons in look mode. */
class LookActions(
    val confirm: () -> Unit = {},
    /** Opens a box directly (the helper taps it), without the camera. */
    val open: (Int) -> Unit = {},
    val back: () -> Unit = {},
    val undo: () -> Unit = {},
    val recalibrate: () -> Unit = {},
    val start: () -> Unit = {},
    val setBoxes: (Int) -> Unit = {},
    val askCamera: () -> Unit = {},
    val close: () -> Unit = {},
)

/** What the camera side is doing, for the helper. */
class LookCamera(val permitted: Boolean, val denied: Boolean = false, val error: String? = null)

private val LOOK_YELLOW = Color(0xFFFFC400)

/**
 * Look mode: the screen is split into a few huge boxes. The camera works out which box he is looking at and lights it;
 * when he squeezes the helper's hand, the helper presses ✓ (or a switch) and that box opens, until one letter is left.
 */
@Composable
fun LookScreen(
    c: LookController,
    groups: List<List<LookItem>>,
    deep: Boolean,
    message: String,
    camera: LookCamera,
    actions: LookActions,
    modifier: Modifier = Modifier,
) {
    val p = LocalPalette.current
    Column(modifier.fillMaxSize().background(p.bg).safeDrawingPadding().padding(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        TopStrip(c, message, camera, Modifier.fillMaxWidth().weight(0.2f))
        Box(Modifier.fillMaxWidth().weight(1f)) {
            when {
                !camera.permitted -> Card {
                    Note("눈으로 고르기는 앞 카메라를 써요 · Look mode uses the front camera", "Pictures stay on this phone and are never saved.")
                    if (camera.denied) {
                        Note("카메라 권한이 거부됐어요 · Camera permission was refused", "Allow it in Android Settings → Apps → 말판 → Permissions.")
                    }
                    BigButton("카메라 허용 · Allow camera", p.speak, p.speakText, Modifier.fillMaxWidth().height(64.dp), onClick = actions.askCamera)
                }
                camera.error != null -> Card {
                    Note("문제가 생겼어요 · Something went wrong", camera.error)
                    BigButton("닫기 · Close", p.action, p.actionText, Modifier.fillMaxWidth().height(60.dp), onClick = actions.close)
                }
                c.phase == LookController.Phase.RESULT -> Result(c, actions)
                c.phase == LookController.Phase.CALIBRATE -> Boxes(c.boxes) { i, m -> CalibrationBox(c, i, m) }
                else -> Boxes(c.boxes) { i, m ->
                    LookBox(groups.getOrNull(i).orEmpty(), lit = c.looked == i, modifier = m.testTag("look-box:$i").clickable(enabled = i < groups.size) { actions.open(i) })
                }
            }
        }
        HelperBar(c, deep, camera, actions)
    }
}

@Composable
private fun TopStrip(c: LookController, message: String, camera: LookCamera, modifier: Modifier) {
    val p = LocalPalette.current
    Row(modifier, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        Box(
            Modifier.weight(1f).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(p.panel).padding(horizontal = 14.dp),
            contentAlignment = Alignment.CenterStart,
        ) {
            if (c.phase == LookController.Phase.CALIBRATE && camera.permitted) {
                FitText(
                    "맞추기 ${c.step + 1}/${c.steps} · 노란 칸을 보게 한 뒤 ✓ — Have him look at the yellow box, then press ✓",
                    TextStyle(color = p.text, fontWeight = FontWeight.Bold), 12f, 26f, Modifier.fillMaxWidth(), maxLines = 2,
                )
            } else {
                FitText(
                    message.ifEmpty { "…" },
                    TextStyle(color = if (message.isEmpty()) p.textDim else p.text, fontWeight = FontWeight.Bold),
                    16f, 60f, Modifier.fillMaxWidth().testTag("look-message"),
                )
            }
        }
        val (text, color) = when {
            !camera.permitted -> "카메라 꺼짐 · camera off" to p.textDim
            c.face == FaceStatus.OK -> "얼굴 ✓ · ${c.fps} fps" to p.speak
            c.face == FaceStatus.EYES_CLOSED -> "눈 감음 · eyes shut" to p.textDim
            else -> "얼굴이 안 보여요 · no face" to p.danger
        }
        Box(
            Modifier.width(150.dp).fillMaxHeight().clip(RoundedCornerShape(14.dp)).background(p.panel).padding(8.dp).testTag("look-status"),
            contentAlignment = Alignment.Center,
        ) {
            FitText(text, TextStyle(color = color, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), 10f, 18f, Modifier.fillMaxWidth(), maxLines = 2)
        }
    }
}

/** The big boxes, in rows and columns. */
@Composable
private fun Boxes(count: Int, box: @Composable (Int, Modifier) -> Unit) {
    val (rows, cols) = LookController.grid(count)
    // Wide gaps: a glance that lands between two boxes is less likely to light the wrong one.
    Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(16.dp)) {
        for (r in 0 until rows) {
            Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(28.dp)) {
                for (col in 0 until cols) {
                    val i = r * cols + col
                    if (i < count) box(i, Modifier.weight(1f).fillMaxHeight()) else Box(Modifier.weight(1f))
                }
            }
        }
    }
}

@Composable
private fun CalibrationBox(c: LookController, i: Int, modifier: Modifier) {
    val p = LocalPalette.current
    val on = c.target == i
    Box(
        modifier
            .clip(RoundedCornerShape(22.dp))
            .background(if (on) LOOK_YELLOW else p.panel)
            .testTag(if (on) "look-target" else "look-box:$i"),
        contentAlignment = Alignment.Center,
    ) {
        if (on) {
            Column(Modifier.fillMaxSize().padding(12.dp), horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.Center) {
                FitText("여기를 보세요", TextStyle(color = Color.Black, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), 18f, 64f, Modifier.fillMaxWidth().weight(1f))
                FitText(
                    if (c.recording) "보는 중… · recording" else "Look here",
                    TextStyle(color = Color.Black, textAlign = TextAlign.Center), 12f, 30f, Modifier.fillMaxWidth().weight(0.5f),
                )
                if (c.recording) {
                    Box(Modifier.fillMaxWidth(0.8f).height(14.dp).clip(RoundedCornerShape(7.dp)).background(Color.Black.copy(alpha = 0.2f))) {
                        Box(Modifier.fillMaxHeight().fillMaxWidth(c.progress.coerceIn(0f, 1f)).background(Color.Black))
                    }
                }
            }
        }
    }
}

/** One box in use: its letters (or one big letter), lit with a thick yellow frame while he looks at it. */
@Composable
private fun LookBox(items: List<LookItem>, lit: Boolean, modifier: Modifier) {
    val p = LocalPalette.current
    val shape = RoundedCornerShape(22.dp)
    Box(
        modifier
            .clip(shape)
            .background(if (lit) LOOK_YELLOW.copy(alpha = 0.28f) else p.panel)
            .border(if (lit) 10.dp else 2.dp, if (lit) LOOK_YELLOW else p.border.copy(alpha = 0.4f), shape)
            .padding(14.dp),
        contentAlignment = Alignment.Center,
    ) {
        when (items.size) {
            0 -> {}
            1 -> {
                val it = items[0]
                Column(Modifier.fillMaxSize(), horizontalAlignment = Alignment.CenterHorizontally) {
                    FitText(it.label, TextStyle(color = colorOf(it), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), 20f, 300f, Modifier.fillMaxWidth().weight(1f))
                    if (it.sub.isNotEmpty()) FitText(it.sub, TextStyle(color = p.textDim, textAlign = TextAlign.Center), 12f, 34f, Modifier.fillMaxWidth().weight(0.25f))
                }
            }
            else -> BoxWithConstraints(Modifier.fillMaxSize()) {
                val n = items.size
                val cols = ceil(sqrt(n * maxWidth.value / maxHeight.value.coerceAtLeast(1f))).roundToInt().coerceIn(1, n)
                val rows = ceil(n / cols.toFloat()).roundToInt()
                Column(Modifier.fillMaxSize(), verticalArrangement = Arrangement.spacedBy(6.dp)) {
                    for (r in 0 until rows) {
                        Row(Modifier.fillMaxWidth().weight(1f), horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                            for (col in 0 until cols) {
                                val it = items.getOrNull(r * cols + col)
                                Box(Modifier.weight(1f).fillMaxHeight(), contentAlignment = Alignment.Center) {
                                    if (it != null) {
                                        FitText(
                                            it.label,
                                            TextStyle(color = colorOf(it), fontWeight = FontWeight.Bold, textAlign = TextAlign.Center),
                                            10f, 120f, Modifier.fillMaxWidth(),
                                        )
                                    }
                                }
                            }
                        }
                    }
                }
            }
        }
    }
}

@Composable
private fun colorOf(it: LookItem): Color {
    val p = LocalPalette.current
    return when (it.kind) {
        LookItem.Kind.CONSONANT, LookItem.Kind.VOWEL -> p.text
        LookItem.Kind.WORD -> p.selected
        LookItem.Kind.BACKSPACE -> p.danger
        LookItem.Kind.SPEAK -> p.speak
        else -> p.textDim
    }
}

@Composable
private fun Result(c: LookController, actions: LookActions) {
    val p = LocalPalette.current
    val score = c.score
    val pct = score?.let { (it * 100).roundToInt() }
    val (verdict, detail) = when {
        score == null -> "결과 없음" to "Calibration finished without a score."
        score >= 0.9f -> "잘 돼요 · Good" to "His gaze is easy to tell apart at ${c.boxes} boxes. Start, or try more boxes later for fewer steps."
        score >= 0.75f -> "쓸 만해요 · Usable" to "Some looks may light the wrong box. Fewer boxes, or moving the phone straight in front of his eyes, should help."
        else -> "어려워요 · Hard to tell apart" to "Try fewer boxes, more light on his face, or the phone closer and straight in front of his eyes."
    }
    Card {
        Text("맞춘 정도 · Accuracy: ${pct ?: "–"}%", color = p.text, fontSize = 34.sp, fontWeight = FontWeight.Bold, modifier = Modifier.testTag("look-score"))
        Note(verdict, detail)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
            BigButton("시작 · Start", p.speak, p.speakText, Modifier.weight(1.3f).height(64.dp), onClick = actions.start)
            BigButton("다시 맞추기 · Again", p.action, p.actionText, Modifier.weight(1f).height(64.dp), onClick = actions.recalibrate)
            if (c.boxes > 2) {
                val fewer = LookController.CHOICES.last { it < c.boxes }
                BigButton("$fewer 칸으로 · $fewer boxes", p.action, p.actionText, Modifier.weight(1f).height(64.dp)) { actions.setBoxes(fewer) }
            }
        }
    }
}

@Composable
private fun HelperBar(c: LookController, deep: Boolean, camera: LookCamera, actions: LookActions) {
    val p = LocalPalette.current
    val calibrating = c.phase == LookController.Phase.CALIBRATE
    Row(Modifier.fillMaxWidth().height(62.dp), horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        val m = Modifier.weight(1f).fillMaxHeight()
        if (calibrating) {
            BigButton("◀ 다시 · Redo", p.action, p.actionText, m, enabled = c.recording || c.step > 0, onClick = actions.back)
        } else {
            BigButton("◀ 뒤로 · Back", p.action, p.actionText, m, enabled = deep, onClick = actions.back)
            BigButton("↶ 되돌리기 · Undo", p.action, p.actionText, m, onClick = actions.undo)
            BigButton("◎ 다시 맞추기", if (c.drifted) LOOK_YELLOW else p.action, if (c.drifted) Color.Black else p.actionText, m, onClick = actions.recalibrate)
        }
        val next = LookController.CHOICES.let { it[(it.indexOf(c.boxes) + 1) % it.size] }
        BigButton("${c.boxes}칸 → $next · boxes", p.action, p.actionText, m) { actions.setBoxes(next) }
        BigButton("✕ 닫기 · Close", p.action, p.actionText, m, onClick = actions.close)
        BigButton(
            when {
                calibrating && c.recording -> "보는 중…"
                c.phase == LookController.Phase.RESULT -> "✓ 시작 · Start"
                else -> "✓ 확인 · Confirm"
            },
            p.speak, p.speakText, Modifier.weight(1.6f).fillMaxHeight().testTag("look-confirm"),
            enabled = camera.permitted && camera.error == null && !(calibrating && c.recording),
            onClick = actions.confirm,
        )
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
private fun Note(title: String, detail: String) {
    val p = LocalPalette.current
    Column(Modifier.heightIn(min = 0.dp)) {
        Text(title, color = p.text, fontSize = 22.sp, fontWeight = FontWeight.Bold)
        Text(detail, color = p.textDim, fontSize = 16.sp)
    }
}
