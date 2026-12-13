package com.andrewjsohn.malpan.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.Switch
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.andrewjsohn.malpan.data.KeyPreview
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.QuickTree
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.ui.graphics.lerp
import androidx.compose.material3.OutlinedTextField
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.TextStyle
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.ScreenOrientation
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.SelectOn
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.ui.PacksUi
import com.andrewjsohn.malpan.ui.theme.LocalPalette

class SettingsActions(
    val update: ((Settings) -> Settings) -> Unit = {},
    val download: () -> Unit = {},
    val openVoiceSettings: () -> Unit = {},
    val managePhrases: () -> Unit = {},
    val startLook: () -> Unit = {},
    val startLips: () -> Unit = {},
    val clearHistory: () -> Unit = {},
    val close: () -> Unit = {},
    // 자주 쓰는 말 (frequent phrases). The first List<Int> is the group being edited (its path; [] is the top level).
    val addQuick: (List<Int>, Phrase) -> Unit = { _, _ -> },
    val addQuickGroup: (List<Int>, Phrase) -> Unit = { _, _ -> },
    val editQuick: (List<Int>, Int, Phrase) -> Unit = { _, _, _ -> },
    val deleteQuick: (List<Int>, Int) -> Unit = { _, _ -> },
    val moveQuick: (List<Int>, Int, Int) -> Unit = { _, _, _ -> },
    /** Item i of the list at the first path, into the group at the second (or [] for the top level). */
    val moveQuickTo: (Int, List<Int>, List<Int>) -> Unit = { _, _, _ -> },
    val addMessageToQuick: (List<Int>) -> Unit = {},
    val addExampleQuickGroups: () -> Unit = {},
    val resetQuick: () -> Unit = {},
    // 백업 · Backup: save everything to a file, or bring it back from one.
    val backup: () -> Unit = {},
    val restore: () -> Unit = {},
)

/** Settings, for the family or carer. Every choice is a row of big buttons. */
@OptIn(ExperimentalLayoutApi::class)
@Composable
fun SettingsScreen(
    s: Settings,
    packs: PacksUi,
    koreanVoice: Boolean,
    staffVoice: Boolean,
    languages: List<Pair<String, String>>,
    actions: SettingsActions,
    modifier: Modifier = Modifier,
    /** The message now, for "add the message" to the frequent phrases. */
    message: String = "",
) {
    val p = LocalPalette.current
    val set = actions.update
    var pickLanguage by remember { mutableStateOf(false) }
    val staffName = languages.firstOrNull { it.first == s.staffLanguage }?.second ?: s.staffLanguage

    // On a tablet, lines this long would be hard to read: the settings keep to a column in the middle.
    Column(modifier.fillMaxSize().background(p.bg).safeDrawingPadding().wrapContentWidth(Alignment.CenterHorizontally).widthIn(max = 960.dp)) {
        Row(Modifier.fillMaxWidth().padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text("설정 · Settings", color = p.text, fontSize = 26.sp, fontWeight = FontWeight.Bold, modifier = Modifier.weight(1f))
            BigButton("닫기 · Close", p.selected, p.selectedText, Modifier.width(HEADER_BUTTON_WIDTH).heightIn(min = 56.dp), onClick = actions.close)
        }
        Column(
            Modifier.fillMaxSize().verticalScroll(rememberScrollState()).padding(horizontal = 12.dp).padding(bottom = 24.dp),
            verticalArrangement = Arrangement.spacedBy(14.dp),
        ) {
            Section("언어팩 · Language packs") {
                Status("번역 (한국어 ↔ $staffName) · Translation", packs.translation)
                Status("손글씨 (한국어) · Handwriting", packs.handwriting)
                Status("한국어 목소리 · Korean voice", koreanVoice)
                Status("$staffName voice", staffVoice)
                Text(
                    "All translation and handwriting run on this phone. Packs download once (about 30 MB + 20 MB), then work offline.",
                    color = p.textDim, fontSize = 15.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(
                        if (packs.downloading) "받는 중… · Downloading" else "언어팩 받기 · Download",
                        p.speak, p.speakText, Modifier.weight(1f).heightIn(min = 60.dp), enabled = !packs.downloading,
                        onClick = actions.download,
                    )
                    BigButton("목소리 설정 · Voices", p.action, p.actionText, Modifier.weight(1f).heightIn(min = 60.dp), onClick = actions.openVoiceSettings)
                }
                if (packs.failed) Text("받지 못했어요. 인터넷 연결을 확인하세요 · Download failed, check the connection.", color = p.danger, fontSize = 16.sp)
            }

            Section("처음 화면 · Home board") {
                Text(
                    "처음 (home) asks first what he wants to say: 자주 쓰는 말 (a frequent phrase from your list below), " +
                        "글자로 쓰기 (spell it), or 아프거나 불편한 곳 (pain or discomfort). Its boxes are the same size as the group " +
                        "keyboard's. ◀뒤로 at the top of a board comes back here.",
                    color = p.textDim, fontSize = 15.sp,
                )
                Toggle("앱을 열면 처음 화면 · Open the app on the home board", s.startOnHome) { v -> set { it.copy(startOnHome = v) } }
            }

            Section("자주 쓰는 말 · Frequent phrases") {
                Toggle("자주 쓰는 말에 손글씨 칸 · A box on the frequent phrases board that opens handwriting", s.quickWriteBox) { v ->
                    set { it.copy(quickWriteBox = v) }
                }
                Text(
                    "The first box (top left, at every level) is a pencil, 손글씨 쓰기: it goes straight to the 쓰기 page to write " +
                        "by hand; the phrases share the other boxes. (Not while switch scanning is on.)",
                    color = p.textDim, fontSize = 15.sp,
                )
                QuickPhraseSettings(s.quickPhrases, message, actions)
            }

            Section("직원 언어 · Staff language") {
                BigButton("$staffName  (바꾸기 · change)", p.key, p.keyText, Modifier.fillMaxWidth().heightIn(min = 60.dp)) { pickLanguage = true }
            }

            Section("글자판 · Letter keyboard") {
                Choice(
                    listOf(
                        "천지인 (12 keys)" to KeyboardKind.CHEONJIIN, "큰 글자 (all letters)" to KeyboardKind.BIG_JAMO,
                        "묶음 · groups (narrow down)" to KeyboardKind.GROUPS,
                    ),
                    s.keyboard,
                ) { v -> set { it.copy(keyboard = v) } }
                Toggle("큰 글자·묶음: 자음/모음 자동 전환 · Flip consonants/vowels automatically", s.autoFlip) { v -> set { it.copy(autoFlip = v) } }
            }

            Section("짚어 주기 · Pointing for him (helper mode)") {
                Text(
                    "For when he can't press the keys himself: slide your finger slowly across the keys. When he squeezes " +
                        "your hand or nods at the right one, lift your finger to choose it. A big copy of the key under " +
                        "your finger shows what you are pointing at, since your finger hides the key.",
                    color = p.textDim, fontSize = 15.sp,
                )
                val tryOn = s.helperModeOn
                Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                    BigButton(
                        if (tryOn) "켜져 있어요 ✓ · On" else "한 번에 켜기 · Try it",
                        p.speak, p.speakText, Modifier.weight(1f).heightIn(min = 64.dp), enabled = !tryOn,
                    ) { set { it.withHelperMode() } }
                    BigButton(
                        "원래대로 · Back to normal", p.action, p.actionText, Modifier.weight(1f).heightIn(min = 64.dp),
                        enabled = s.beforeHelper != null || s.orientation != ScreenOrientation.PORTRAIT || s.keyPreview != KeyPreview.OFF || s.speakPointed,
                    ) { set { it.withoutHelperMode() } }
                }
                Label("글자 고르기 · How he picks letters")
                Choice(
                    listOf("큰 글자 · every letter" to KeyboardKind.BIG_JAMO, "묶음 · groups, narrowed down" to KeyboardKind.GROUPS),
                    s.keyboard,
                ) { v -> set { it.copy(keyboard = v) } }
                if (s.keyboard == KeyboardKind.GROUPS) {
                    Text(
                        "Groups: the letters are split into a few big boxes. Point at each box in turn; when he squeezes " +
                            "your hand, lift your finger. That box's letters spread out over the boxes, and so on until " +
                            "one letter is left. 뒤로 goes back a step if a box was wrong; 전체 지우기 clears the whole " +
                            "message (the message's undo brings it back).",
                        color = p.textDim, fontSize = 15.sp,
                    )
                    Label("묶음 수 · Number of boxes")
                    Choice(listOf("4칸 · 4" to 4, "5칸 · 5" to 5, "6칸 · 6" to 6, "8칸 · 8" to 8), s.groupBoxes) { v -> set { it.copy(groupBoxes = v) } }
                    Toggle("물음표·말하기도 묶음에 · Also put ? and Speak in the boxes", s.groupAskSpeak) { v -> set { it.copy(groupAskSpeak = v) } }
                    Toggle("왼쪽 아래도 묶음 칸으로 · Sideways: use the bottom-left (English and message buttons) for one more box", s.groupPanelBox) { v -> set { it.copy(groupPanelBox = v) } }
                    Text(
                        "With this on, the last box sits under the message instead of the English line and the buttons " +
                            "(undo, edit, speak…). 5 boxes then gives 4 big boxes beside the message and 1 under it. " +
                            "Delete and space are in the boxes (Speak only if asked for above); tapping the message still opens editing.",
                        color = p.textDim, fontSize = 14.sp,
                    )
                }
                Text(
                    "Try it: turns the screen sideways (the keys get most of the screen), uses the big-letter keyboard " +
                        "(or the groups, if chosen above), " +
                        "shows the big copy above your finger, and chooses a key only when you lift (no scanning, and no hold time over 0.2 s). " +
                        "Back to normal puts all of those back as they were.",
                    color = p.textDim, fontSize = 14.sp,
                )
                Label("화면 방향 · Screen")
                Choice(
                    listOf("세로 · upright" to ScreenOrientation.PORTRAIT, "가로 · sideways" to ScreenOrientation.LANDSCAPE, "자동 · turn with phone (if auto-rotate is on)" to ScreenOrientation.AUTO),
                    s.orientation,
                ) { v -> set { it.copy(orientation = v) } }
                if (LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP) {
                    Text(
                        "On a tablet, Android (16 and later) doesn't let apps turn the screen: it follows how the tablet " +
                            "is held or docked, and the letters fit either way.",
                        color = p.textDim, fontSize = 15.sp,
                    )
                }
                Label("짚은 글자 크게 보기 · Big copy of the key under your finger")
                Choice(
                    listOf("끔 · off" to KeyPreview.OFF, "손가락 위 · above finger" to KeyPreview.NEAR_FINGER, "글 칸에 · over the message" to KeyPreview.MESSAGE_AREA),
                    s.keyPreview,
                ) { v -> set { it.copy(keyPreview = v) } }
                Toggle("짚은 글자 소리 내기 · Say the key under your finger (Korean)", s.speakPointed) { v -> set { it.copy(speakPointed = v) } }
                if (s.selectOn == SelectOn.PRESS) {
                    Text(
                        "Works best with \"lifts\" in Touch below: with \"touches\", a key is chosen the moment you point at it.",
                        color = p.danger, fontSize = 15.sp,
                    )
                }
                if (s.holdMs > Settings.HELPER_MAX_HOLD_MS) {
                    Text(
                        "The hold time (Touch below) is long for pointing: rest on each key until its bar fills before lifting. " +
                            "Helper mode keeps 0.2 s or less.",
                        color = p.danger, fontSize = 15.sp,
                    )
                } else if (s.holdMs > 0) {
                    Text(
                        "Hold time ${s.holdMs / 1000f} s (Touch below): rest on the key a moment before you lift; a quick slide past is ignored.",
                        color = p.textDim, fontSize = 15.sp,
                    )
                }
                if (s.scan != ScanMode.OFF) {
                    Text("Scanning is on, so pointing is off. Turn Scanning off below to point.", color = p.danger, fontSize = 15.sp)
                }
            }

            Section("눈으로 고르기 · Look to choose (camera, test)") {
                Text(
                    "For when pointing is too hard: the front camera follows where he looks. The screen is split into a " +
                        "few huge boxes and the one he looks at lights up. When he squeezes your hand, press ✓ (on " +
                        "screen, a Bluetooth switch or camera-shutter remote, or volume up); that box opens, until one " +
                        "letter is left. Volume down steps back. First, a short calibration: he looks at each box in " +
                        "turn while you press ✓.",
                    color = p.textDim, fontSize = 15.sp,
                )
                Label("칸 수 · Number of boxes (fewer = easier to tell apart, more = fewer steps)")
                Choice(listOf("2칸 · 2 (easiest)" to 2, "3칸 · 3" to 3, "4칸 · 4" to 4, "6칸 · 6" to 6), s.lookBoxes) { v -> set { it.copy(lookBoxes = v) } }
                Toggle("탭 옆에 '눈' 버튼 · Show the 눈 (look) button with the tabs", s.lookButton) { v -> set { it.copy(lookButton = v) } }
                Toggle("보는 칸 읽어 주기 · Say the box he looks at (when it holds one choice)", s.lookSpeak) { v -> set { it.copy(lookSpeak = v) } }
                BigButton("눈으로 고르기 시작 · Start look mode", p.speak, p.speakText, Modifier.fillMaxWidth().heightIn(min = 64.dp), onClick = actions.startLook)
                Text(
                    "Set the phone up sideways on a stand, about an arm's length away and straight in front of his eyes, " +
                        "with his face lit and upright to the camera. Pictures stay on the phone and are never saved.",
                    color = p.textDim, fontSize = 14.sp,
                )
            }

            Section("입모양 · Lips (camera)") {
                Text(
                    "He can mouth words but makes no sound (tracheostomy). 보기 shows his mouth large, live, with a slow " +
                        "replay of the last 6 seconds, so you can read his lips. 가르치기 / 읽기 (experimental): teach it his " +
                        "own phrases by recording him mouthing each 2–3 times; it then guesses among those phrases only. " +
                        "Pictures stay in memory for a few seconds and are never saved or sent; only numbers describing " +
                        "the mouth's movement are saved for taught phrases.",
                    color = p.textDim, fontSize = 15.sp,
                )
                Toggle("탭 옆에 '입모양' 버튼 · Show the 입모양 (lips) button with the tabs", s.lipButton) { v -> set { it.copy(lipButton = v) } }
                Toggle("입모양 좌우 반전 (거울처럼) · Mouth view mirrored", s.lipMirror) { v -> set { it.copy(lipMirror = v) } }
                BigButton("입모양 시작 · Open lips mode", p.speak, p.speakText, Modifier.fillMaxWidth().heightIn(min = 64.dp), onClick = actions.startLips)
            }

            Section("누르기 · Touch (for weak fingers)") {
                Label("언제 고를까요? · Choose a key when the finger…")
                Choice(listOf("뗄 때 · lifts (slide to fix)" to SelectOn.RELEASE, "닿을 때 · touches" to SelectOn.PRESS), s.selectOn) { v ->
                    set { it.copy(selectOn = v) }
                }
                Label("누르고 있어야 하는 시간 · Shortest press that counts")
                Choice(
                    listOf("없음 off" to 0, "0.1초" to 100, "0.2초" to 200, "0.3초" to 300, "0.6초" to 600, "1초" to 1000, "1.5초" to 1500),
                    s.holdMs,
                ) { v -> set { it.copy(holdMs = v) } }
                Text(
                    if (s.selectOn == SelectOn.PRESS) "A touch shorter than this is ignored; a key is chosen once the finger has rested on it this long (a bar fills)."
                    else "A touch shorter than this is ignored: a bar fills on the key under the finger, and lifting chooses it only once the bar is full.",
                    color = p.textDim, fontSize = 14.sp,
                )
                Label("떨림 방지: 다시 누름 무시 · Ignore repeat touches for")
                Choice(listOf("없음" to 0, "0.2초" to 200, "0.35초" to 350, "0.6초" to 600, "1초" to 1000), s.repeatGuardMs) { v ->
                    set { it.copy(repeatGuardMs = v) }
                }
                Toggle("두 군데 동시에 닿으면 무시 · Ignore a press while two places touch the screen", s.multiTouchGuard) { v -> set { it.copy(multiTouchGuard = v) } }
                Text(
                    "E.g. a finger on a key and a knuckle resting elsewhere: nothing is chosen until both lift; then press again with one finger." +
                        if (s.selectOn == SelectOn.PRESS) " With \"touches\", a key waits a moment (0.09 s) to see whether a second touch follows." else "",
                    color = p.textDim, fontSize = 14.sp,
                )
                Toggle("작은 버튼은 바로 · Small buttons (tabs, message buttons) respond at once", s.smallButtonsInstant) { v -> set { it.copy(smallButtonsInstant = v) } }
                Text(
                    "The caregiver's buttons (the tabs, 되돌리기 고치기 새로 저장 보여주기 말하기, and 처음 설정 눈 on the 쓰기 page) ignore the hold time; the big keys always follow it. Two touches at once are refused on both.",
                    color = p.textDim, fontSize = 14.sp,
                )
                Toggle("진동 · Vibrate on each key", s.haptics) { v -> set { it.copy(haptics = v) } }
            }

            Section("스캔 · Scanning (one-signal access)") {
                Text(
                    "Keys light up in turn; touch anywhere (or press a switch) to pick. Step mode: swipe to move, tap to pick.",
                    color = p.textDim, fontSize = 15.sp,
                )
                Choice(listOf("끔 off" to ScanMode.OFF, "자동 auto" to ScanMode.AUTO, "한 칸씩 step" to ScanMode.STEP), s.scan) { v ->
                    set { it.copy(scan = v) }
                }
                Label("속도 · Speed")
                Choice(listOf("0.8초" to 800, "1.2초" to 1200, "1.5초" to 1500, "2초" to 2000, "3초" to 3000), s.scanMs) { v -> set { it.copy(scanMs = v) } }
                Toggle("스위치·키보드 (Space/Enter) · Bluetooth switch", s.switchKeys) { v -> set { it.copy(switchKeys = v) } }
                Toggle("볼륨 버튼 · Volume buttons", s.volumeKeys) { v -> set { it.copy(volumeKeys = v) } }
            }

            Section("화면 · Display") {
                Label("글 크기 · Message text size")
                Choice(listOf("작게" to 0.85f, "보통" to 1f, "크게" to 1.2f, "아주 크게" to 1.45f), s.messageScale) { v -> set { it.copy(messageScale = v) } }
                Toggle("영어 작은 글씨 · Small English under keys and phrases", s.showEnglish) { v -> set { it.copy(showEnglish = v) } }
                Toggle("어두운 화면 · Dark screen", s.dark) { v -> set { it.copy(dark = v) } }
                Toggle("화면 켜 두기 · Keep screen on", s.keepScreenOn) { v -> set { it.copy(keepScreenOn = v) } }
                Toggle("글을 누르면 고치기 화면 · Touching the message opens the editor", s.tapMessageToEdit) { v -> set { it.copy(tapMessageToEdit = v) } }
            }

            Section("소리 · Sound") {
                Toggle("문장을 누르면 바로 말하기 · Speak a phrase as soon as it's tapped", s.phraseSpeaksNow) { v ->
                    set { it.copy(phraseSpeaksNow = v) }
                }
                Toggle("누른 글자 읽어 주기 · Read each letter aloud in Korean", s.speakKeys) { v -> set { it.copy(speakKeys = v) } }
                Label("말 속도 · Speech speed")
                Choice(listOf("느리게" to 0.7f, "조금 느리게" to 0.9f, "보통" to 1.0f, "빠르게" to 1.2f), s.speechRate) { v -> set { it.copy(speechRate = v) } }
            }

            Section("손글씨 · Handwriting") {
                Label("손을 떼고 기다리는 시간 · Wait after writing before reading")
                Choice(listOf("0.6초" to 600, "0.9초" to 900, "1.3초" to 1300, "2초" to 2000), s.inkPauseMs) { v -> set { it.copy(inkPauseMs = v) } }
                Text(
                    "쓰기 화면 넓게: the 쓰기 page hides the tabs and the message panel, so he gets a much bigger pad and bigger " +
                        "guesses; the message stays in a thin line at the top, with ◀ 처음 to leave the page.",
                    color = p.textDim, fontSize = 15.sp,
                )
                Toggle("쓰기 화면 넓게 · Writing page: hide the tabs and message panel", s.drawFullScreen) { v -> set { it.copy(drawFullScreen = v) } }
                Toggle("쓰기 화면에 말하기 버튼 · Speak button on the writing page", s.drawSpeak) { v -> set { it.copy(drawSpeak = v) } }
            }

            Section("아픔·불편 판 · Pain & discomfort board") {
                PainDeviceSettings(s.painDevices) { list -> set { it.copy(painDevices = list) } }
                Toggle("그림 보이기 · Small body pictures on the keys", s.painPictures) { v -> set { it.copy(painPictures = v) } }
                Toggle("짚어 주기·묶음: 큰 칸으로 고르기 · Helper mode or groups: choose where in big boxes (region, then place)", s.painBigBoxes) { v -> set { it.copy(painBigBoxes = v) } }
                Label("그림 좌우 · Which way the body faces")
                Choice(
                    listOf("마주 보기 · facing him (his right on the left)" to false, "거울 · mirror (his right on the right)" to true),
                    s.bodyMirror,
                ) { v -> set { it.copy(bodyMirror = v) } }
                Text(
                    "Sides on the pain board are always HIS sides. Facing him, his right is on the screen's left. On day one, " +
                        "ask him to show a known side (\"오른손 어디?\") and pick the way that matches how you both read it.",
                    color = p.textDim, fontSize = 14.sp,
                )
            }

            Section("문장 · Phrases") {
                BigButton("문장 관리 (추가·순서·삭제) · Edit phrases", p.key, p.keyText, Modifier.fillMaxWidth().heightIn(min = 60.dp), onClick = actions.managePhrases)
                BigButton("최근 기록 지우기 · Clear recent", p.action, p.actionText, Modifier.fillMaxWidth().heightIn(min = 56.dp), onClick = actions.clearHistory)
            }

            Section("백업 · Backup") {
                Text(
                    "자주 쓰는 말, 그의 관·줄, 내 문장과 설정을 파일로 저장해요. 앱을 지웠다가 다시 깔아야 할 때 복원하세요. · " +
                        "Saves the frequent phrases, his lines, 내 문장 and settings to a file (keep it in Drive or Downloads). " +
                        "If the app ever has to be uninstalled and installed again, restore from it.",
                    color = p.textDim, fontSize = 15.sp,
                )
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    BigButton("백업 · Back up", p.key, p.keyText, Modifier.weight(1f).heightIn(min = 60.dp).testTag("backup"), onClick = actions.backup)
                    BigButton("복원 · Restore", p.key, p.keyText, Modifier.weight(1f).heightIn(min = 60.dp).testTag("restore"), onClick = actions.restore)
                }
            }

            Section("도움말 · Tips") {
                Text(
                    """
                    • Hold the phone close to his hand, or prop it on the bed table. Bigger keys: use 천지인 (12 keys).
                    • If tapping lands on the wrong key, keep "lifts" on: he can slide to the right key before lifting.
                    • If his finger shakes or taps twice, raise "Ignore repeat touches" or add a hold time.
                    • If pointing is too hard, turn on Scanning: any touch anywhere picks the lit key. A Bluetooth
                      button switch can be paired as a keyboard and used instead.
                    • If he can only squeeze a hand or nod: turn on "Pointing for him" above, slide your finger over the
                      letters, and lift it when he signals. The big copy shows the key your finger is covering.
                    • Ask the speech-language pathologist about Switch Access or eye-gaze if touch stops working.
                    • To stop the app being closed by accident: Android Settings → Security → App pinning.
                    • This app does not replace a medical interpreter for consent, diagnosis or other important talks.
                    """.trimIndent(),
                    color = p.text, fontSize = 16.sp, lineHeight = 23.sp,
                )
            }
        }
    }

    if (pickLanguage) {
        AlertDialog(
            onDismissRequest = { pickLanguage = false },
            confirmButton = { TextButton(onClick = { pickLanguage = false }) { Text("Cancel") } },
            title = { Text("Staff language") },
            text = {
                LazyColumn(Modifier.heightIn(max = 420.dp)) {
                    items(languages) { (code, name) ->
                        Text(
                            name,
                            fontSize = 20.sp,
                            fontWeight = if (code == s.staffLanguage) FontWeight.Bold else FontWeight.Normal,
                            modifier = Modifier.fillMaxWidth().clickable {
                                set { it.copy(staffLanguage = code) }
                                pickLanguage = false
                            }.padding(vertical = 10.dp),
                        )
                    }
                }
            },
        )
    }
}

@Composable
private fun Section(title: String, content: @Composable () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier
            .fillMaxWidth()
            .clip(RoundedCornerShape(16.dp))
            .background(p.panel)
            .padding(14.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp),
    ) {
        Text(title, color = p.text, fontSize = 21.sp, fontWeight = FontWeight.Bold)
        content()
    }
}

@Composable
private fun Label(text: String) = Text(text, color = LocalPalette.current.textDim, fontSize = 16.sp)

@Composable
private fun Status(label: String, ok: Boolean?) {
    val p = LocalPalette.current
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            when (ok) { true -> "✓"; false -> "✗"; null -> "…" },
            color = when (ok) { true -> p.speak; false -> p.danger; null -> p.textDim },
            fontSize = 22.sp, fontWeight = FontWeight.Bold, modifier = Modifier.padding(end = 10.dp),
        )
        Text(label, color = p.text, fontSize = 17.sp)
    }
}

@Composable
private fun Toggle(label: String, value: Boolean, onChange: (Boolean) -> Unit) {
    Row(
        Modifier.fillMaxWidth().clickable { onChange(!value) }.heightIn(min = 56.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Text(label, color = LocalPalette.current.text, fontSize = 17.sp, modifier = Modifier.weight(1f).padding(end = 8.dp))
        Switch(checked = value, onCheckedChange = onChange)
    }
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun <T> Choice(options: List<Pair<String, T>>, value: T, onChoose: (T) -> Unit) {
    val p = LocalPalette.current
    FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
        options.forEach { (label, v) ->
            val on = v == value
            Box(
                Modifier
                    .clip(RoundedCornerShape(12.dp))
                    .background(if (on) p.selected else p.key)
                    .border(2.dp, if (on) p.selected else p.border.copy(alpha = 0.5f), RoundedCornerShape(12.dp))
                    .clickable { onChoose(v) }
                    .heightIn(min = 52.dp)
                    .padding(horizontal = 14.dp, vertical = 10.dp),
                contentAlignment = Alignment.Center,
            ) {
                Text(label, color = if (on) p.selectedText else p.keyText, fontSize = 17.sp, fontWeight = FontWeight.SemiBold)
            }
        }
    }
}

/**
 * His own tubes and lines: each becomes a one-press key at the top of the pain board. Add, choose the side, give it
 * the family's own word, reorder, remove.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun PainDeviceSettings(devices: List<Pain.Device>, onChange: (List<Pain.Device>) -> Unit) {
    val p = LocalPalette.current
    var adding by remember { mutableStateOf(false) }
    var addKind by remember { mutableStateOf<Pain.DeviceKind?>(null) }
    fun add(d: Pain.Device) {
        if (devices.none { it.kind == d.kind && it.side == d.side }) onChange(devices + d.copy(addedAt = System.currentTimeMillis()))
        adding = false; addKind = null
    }
    Label("이 환자의 관·줄 · Patient's tubes & lines (the first 3 are one-press keys on the pain board)")
    if (devices.isEmpty()) {
        Text(
            "아직 없어요 · None yet. Start with the line that bothers him most, for example his central line on the right " +
                "side of the neck:",
            color = p.text, fontSize = 16.sp,
        )
        BigButton(
            "+ 오른쪽 목 주사줄 · Add right-neck central line", p.speak, p.speakText,
            Modifier.fillMaxWidth().heightIn(min = 60.dp).testTag("add-neck-line"),
        ) { add(Pain.Device(Pain.DeviceKind.CENTRAL_LINE, Pain.Side.RIGHT)) }
    }
    val now = System.currentTimeMillis()
    devices.forEachIndexed { i, d ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bg).padding(10.dp).testTag("device-row-$i"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text(d.ko, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                    val days = if (d.addedAt > 0) ((now - d.addedAt) / 86_400_000L).coerceAtLeast(0) else null
                    Text(
                        "${d.kind.formal} · ${d.kind.en}" + when (days) { null -> ""; 0L -> " · 오늘 추가"; else -> " · ${days}일 전 추가" },
                        color = p.textDim, fontSize = 14.sp,
                    )
                }
                BigButton("▲", p.key, p.keyText, Modifier.width(56.dp).heightIn(min = 52.dp), enabled = i > 0) {
                    onChange(devices.toMutableList().apply { add(i - 1, removeAt(i)) })
                }
                BigButton("▼", p.key, p.keyText, Modifier.padding(start = 6.dp).width(56.dp).heightIn(min = 52.dp), enabled = i < devices.lastIndex) {
                    onChange(devices.toMutableList().apply { add(i + 1, removeAt(i)) })
                }
                BigButton("삭제", p.danger, p.dangerText, Modifier.padding(start = 6.dp).width(72.dp).heightIn(min = 52.dp)) {
                    onChange(devices.filterIndexed { j, _ -> j != i })
                }
            }
            if (d.kind.sided) {
                Choice(listOf("오른쪽 · his right" to Pain.Side.RIGHT, "왼쪽 · his left" to Pain.Side.LEFT, "— · not sure" to null), d.side) { v ->
                    // Never two of the same line on the same side.
                    if (devices.withIndex().none { (j, x) -> j != i && x.kind == d.kind && x.side == v }) {
                        onChange(devices.mapIndexed { j, x -> if (j == i) x.copy(side = v) else x })
                    }
                }
            }
            var word by remember(i, d.kind, d.side) { mutableStateOf(d.word.orEmpty()) }
            OutlinedTextField(
                value = word,
                onValueChange = { v ->
                    word = v
                    onChange(devices.mapIndexed { j, x -> if (j == i) x.copy(word = v.trim().ifEmpty { null }) else x })
                },
                label = { Text("우리 집 말 · Own word (instead of \"${d.kind.word}\")") },
                singleLine = true,
                textStyle = TextStyle(fontSize = 18.sp, color = p.text),
                modifier = Modifier.fillMaxWidth(),
            )
        }
    }
    if (!adding) {
        BigButton("+ 추가 · Add a tube or line", p.key, p.keyText, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("add-device")) { adding = true }
    } else {
        val k = addKind
        if (k == null) {
            Label("어떤 관·줄? · Which one?")
            FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                PAIN_DEVICE_ORDER.forEach { kind ->
                    BigButton("${kind.plain} · ${kind.en}", p.key, p.keyText, Modifier.heightIn(min = 52.dp)) {
                        if (kind.sided) addKind = kind else add(Pain.Device(kind))
                    }
                }
            }
        } else {
            Label("${k.plain}: 어느 쪽? · Which of his sides?")
            Choice<Any>(listOf("오른쪽 · his right" to Pain.Side.RIGHT, "왼쪽 · his left" to Pain.Side.LEFT, "모름 · not sure" to "none"), Unit) { v ->
                add(Pain.Device(k, v as? Pain.Side))
            }
        }
        BigButton("취소 · Cancel", p.action, p.actionText, Modifier.fillMaxWidth().heightIn(min = 52.dp)) { adding = false; addKind = null }
    }
    Text(
        "The usual words (목 주사줄, 콧줄, 소변줄…) are plain ward words: 간호사에게 확인하세요 (check with the nurses) and " +
            "type the word they use as the own word. When staff take a line out or put a new one in, update this list.",
        color = p.textDim, fontSize = 14.sp,
    )
}

/**
 * 자주 쓰는 말: the family's own list, shown in big boxes from the home board in this order, with groups (묶음) that
 * open into more phrases (and further groups). One level is shown at a time, with where it is above it
 * (자주 쓰는 말 › 대소변): reorder, change, delete, open a group, move something into another group or up, add a
 * phrase, a group or the message as it is now.
 */
@OptIn(ExperimentalLayoutApi::class)
@Composable
private fun QuickPhraseSettings(phrases: List<Phrase>, message: String, actions: SettingsActions) {
    val p = LocalPalette.current
    var openPath by remember { mutableStateOf(emptyList<Int>()) }
    // After a delete or a move the group shown may be gone: show as far down as still exists.
    val path = QuickTree.validPath(phrases, openPath)
    val level = QuickTree.at(phrases, path).orEmpty()
    val crumbs = QuickTree.groupsOn(phrases, path)
    var editing by remember { mutableStateOf<Int?>(null) }
    /** null: not adding; false: adding a phrase; true: adding a group. */
    var adding by remember { mutableStateOf<Boolean?>(null) }
    // Delete and reset ask first: the list is the family's own work and one stray tap must not lose it.
    var confirmDelete by remember { mutableStateOf<Int?>(null) }
    var moving by remember { mutableStateOf<Int?>(null) }
    var confirmReset by remember { mutableStateOf(false) }
    fun go(to: List<Int>) { openPath = to; editing = null; adding = null }
    val groupBg = lerp(p.bg, GROUP_TINT, if (p.dark) 0.25f else 0.14f)

    Text(
        "His most-used sentences, in big boxes (자주 쓰는 말 on the home board). Keep each level short: about 12–18, in the " +
            "order you want them. With 6 boxes, each box holds three in a row, so put sentences that belong together next to " +
            "each other. A 묶음 (group) is one box that opens into its own sentences: for example 대소변 → 소변 보고 싶어요, " +
            "변기 빼 주세요, 다 했어요. Groups can hold groups.",
        color = p.textDim, fontSize = 15.sp,
    )

    // Where we are: 자주 쓰는 말 › 대소변 (each part opens that level), and ◀ 위로 to go up one.
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(p.bg).padding(horizontal = 10.dp, vertical = 6.dp).testTag("quick-crumbs"),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        FlowRow(Modifier.weight(1f), verticalArrangement = Arrangement.Center) {
            val names = listOf("자주 쓰는 말") + crumbs.map { it.ko }
            names.forEachIndexed { k, name ->
                val here = k == names.lastIndex
                Text(
                    name, color = if (here) p.text else p.selected, fontSize = 20.sp, fontWeight = FontWeight.Bold,
                    modifier = Modifier.heightIn(min = 48.dp).clickable(enabled = !here) { go(path.take(k)) }.padding(vertical = 10.dp).testTag("quick-crumb-$k"),
                )
                if (!here) Text("  ›  ", color = p.textDim, fontSize = 20.sp, modifier = Modifier.padding(vertical = 10.dp))
            }
        }
        if (path.isNotEmpty()) {
            BigButton("◀ 위로 · Up", p.action, p.actionText, Modifier.padding(start = 8.dp).width(170.dp).heightIn(min = 56.dp).testTag("quick-up")) { go(path.dropLast(1)) }
        }
    }

    @Composable
    fun PhraseFields(start: Phrase, group: Boolean, done: String, onDone: (Phrase) -> Unit, onCancel: () -> Unit) {
        var ko by remember(start) { mutableStateOf(start.ko) }
        var en by remember(start) { mutableStateOf(start.en) }
        OutlinedTextField(
            value = ko, onValueChange = { ko = it }, label = { Text(if (group) "묶음 이름 · Group name (Korean)" else "한국어 · Korean") }, singleLine = true,
            textStyle = TextStyle(fontSize = 20.sp, color = p.text), modifier = Modifier.fillMaxWidth().testTag("quick-ko"),
        )
        OutlinedTextField(
            value = en, onValueChange = { en = it }, label = { Text(if (group) "English name (small, under it; optional)" else "English (for staff; optional)") }, singleLine = true,
            textStyle = TextStyle(fontSize = 18.sp, color = p.text), modifier = Modifier.fillMaxWidth().testTag("quick-en"),
        )
        Row(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            BigButton(done, p.speak, p.speakText, Modifier.weight(1f).heightIn(min = 56.dp).testTag("quick-done"), enabled = ko.isNotBlank()) { onDone(Phrase(ko.trim(), en.trim())) }
            BigButton("취소 · Cancel", p.action, p.actionText, Modifier.weight(1f).heightIn(min = 56.dp), onClick = onCancel)
        }
    }

    level.forEachIndexed { i, ph ->
        Column(
            Modifier.fillMaxWidth().clip(RoundedCornerShape(12.dp)).background(if (ph.group) groupBg else p.bg).padding(10.dp).testTag("quick-row-$i"),
            verticalArrangement = Arrangement.spacedBy(8.dp),
        ) {
            if (editing == i) {
                PhraseFields(ph, ph.group, "저장 · Save", { actions.editQuick(path, i, it); editing = null }) { editing = null }
            } else BoxWithConstraints(Modifier.fillMaxWidth()) {
                val words: @Composable (Modifier) -> Unit = { m ->
                    Column(if (ph.group) m.clickable { go(path + i) } else m) {
                        Text((if (ph.group) "▸ " else "") + ph.ko, color = p.text, fontSize = 20.sp, fontWeight = FontWeight.Bold)
                        if (ph.en.isNotBlank()) Text(ph.en, color = p.textDim, fontSize = 14.sp)
                        if (ph.group) {
                            val n = QuickTree.leafCount(ph)
                            val g = QuickTree.groupCount(ph)
                            Text(
                                "묶음 · 말 ${n}개" + (if (g > 0) ", 묶음 ${g}개" else "") + " · group: $n phrase${if (n == 1) "" else "s"}" + (if (g > 0) " in $g group${if (g == 1) "" else "s"} inside" else ""),
                                color = p.textDim, fontSize = 14.sp,
                            )
                        }
                    }
                }
                val buttons: @Composable () -> Unit = {
                    BigButton("▲", p.key, p.keyText, Modifier.width(60.dp).heightIn(min = 56.dp).testTag("quick-up-$i"), enabled = i > 0) { actions.moveQuick(path, i, -1); editing = null }
                    BigButton("▼", p.key, p.keyText, Modifier.width(60.dp).heightIn(min = 56.dp).testTag("quick-down-$i"), enabled = i < level.lastIndex) { actions.moveQuick(path, i, 1); editing = null }
                    if (ph.group) BigButton("열기 ▸", p.selected, p.selectedText, Modifier.width(100.dp).heightIn(min = 56.dp).testTag("quick-open-$i")) { go(path + i) }
                    BigButton("고치기", p.action, p.actionText, Modifier.width(92.dp).heightIn(min = 56.dp).testTag("quick-edit-$i")) { editing = i; adding = null }
                    BigButton("옮기기", p.action, p.actionText, Modifier.width(92.dp).heightIn(min = 56.dp).testTag("quick-move-$i")) { moving = i; editing = null }
                    BigButton("삭제", p.danger, p.dangerText, Modifier.width(80.dp).heightIn(min = 56.dp).testTag("quick-delete-$i")) { confirmDelete = i; editing = null }
                }
                // Wide (a tablet): words and buttons on one line. Narrower: the buttons on their own line(s) under the words.
                if (maxWidth >= 760.dp) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
                        words(Modifier.weight(1f))
                        buttons()
                    }
                } else {
                    Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        words(Modifier.fillMaxWidth())
                        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp), verticalArrangement = Arrangement.spacedBy(8.dp)) { buttons() }
                    }
                }
            }
        }
    }
    if (level.isEmpty()) {
        Text(
            if (path.isEmpty()) "비어 있어요 · The list is empty." else "이 묶음은 비어 있어요 · This group is empty (it is not shown on the board until it has a phrase).",
            color = p.text, fontSize = 16.sp,
        )
    }
    val where = if (crumbs.isEmpty()) "" else " → ${crumbs.last().ko}"
    when (adding) {
        false -> PhraseFields(Phrase(""), false, "추가 · Add", { actions.addQuick(path, it); adding = null }) { adding = null }
        true -> PhraseFields(Phrase(""), true, "묶음 만들기 · Create group", { actions.addQuickGroup(path, it); adding = null }) { adding = null }
        null -> {
            Column(verticalArrangement = Arrangement.spacedBy(8.dp)) {
                BigButton("+ 말 추가 · Add a phrase$where", p.key, p.keyText, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("quick-add")) { adding = false; editing = null }
                BigButton("+ 묶음 추가 · Add a group$where", p.key, p.keyText, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("quick-add-group")) { adding = true; editing = null }
                BigButton(
                    "+ 지금 메시지 넣기 · Add the message" + (if (message.isNotBlank()) ": \u201c${message.trim().take(20)}\u201d" else "") + where,
                    p.key, p.keyText, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("quick-add-message"),
                    enabled = message.isNotBlank() && level.none { !it.group && it.ko == message.trim() },
                ) { actions.addMessageToQuick(path) }
            }
        }
    }
    if (path.isEmpty()) {
        val missing = QuickTree.examples.filter { e -> phrases.none { it.group && it.ko == e.ko } }
        BigButton(
            if (missing.isEmpty()) "예시 묶음 있음 · Example groups are in the list"
            else "예시 묶음 넣기 · Add example groups (${missing.joinToString(", ") { it.ko }})",
            p.key, p.keyText, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("quick-examples"), enabled = missing.isNotEmpty(),
            onClick = actions.addExampleQuickGroups,
        )
        Text("Adds them at the end; nothing in your list is changed. Edit or delete them like anything else.", color = p.textDim, fontSize = 14.sp)
    }
    BigButton("기본 목록으로 · Reset the whole list to the default", p.action, p.actionText, Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("quick-reset")) { confirmReset = true; editing = null; adding = null }
    Text(
        "The ☆ 저장 button beside the message saves to 내 문장 only; use + 지금 메시지 넣기 above to put the message here.",
        color = p.textDim, fontSize = 14.sp,
    )
    confirmDelete?.let { i ->
        val ph = level.getOrNull(i)
        if (ph != null) AlertDialog(
            onDismissRequest = { confirmDelete = null },
            title = { Text(if (ph.group) "이 묶음을 지울까요? · Delete this group?" else "이 말을 지울까요? · Delete this phrase?") },
            text = {
                if (ph.group) {
                    val n = QuickTree.leafCount(ph)
                    val g = QuickTree.groupCount(ph)
                    Text(
                        "“${ph.ko}” 묶음과 그 안의 말 ${n}개" + (if (g > 0) "(묶음 ${g}개 포함)" else "") + "가 모두 지워져요. · " +
                            "The group and the $n phrase${if (n == 1) "" else "s"} inside it will be deleted.",
                        fontSize = 18.sp, modifier = Modifier.testTag("quick-delete-text"),
                    )
                } else Text("“${ph.ko}”", fontSize = 20.sp)
            },
            confirmButton = { TextButton(onClick = { actions.deleteQuick(path, i); confirmDelete = null }, Modifier.testTag("quick-delete-ok")) { Text("지우기 · Delete", fontSize = 18.sp) } },
            dismissButton = { TextButton(onClick = { confirmDelete = null }) { Text("취소 · Cancel", fontSize = 18.sp) } },
        )
    }
    moving?.let { i ->
        val ph = level.getOrNull(i)
        if (ph != null) {
            val self = path + i
            // Anywhere but where it is now, and (for a group) not into itself.
            val dests = (listOf(emptyList<Int>() to "맨 위 · Top level") + QuickTree.allGroups(phrases).map { (gp, _) ->
                gp to QuickTree.groupsOn(phrases, gp).joinToString(" › ") { it.ko }
            }).filter { (gp, _) -> gp != path && !(gp.size >= self.size && gp.subList(0, self.size) == self) }
            AlertDialog(
                onDismissRequest = { moving = null },
                title = { Text("“${ph.ko}” 어디로 옮길까요? · Move to…") },
                text = {
                    Column(Modifier.heightIn(max = 460.dp).verticalScroll(rememberScrollState()), verticalArrangement = Arrangement.spacedBy(8.dp)) {
                        if (dests.isEmpty()) Text("옮길 곳이 없어요. 먼저 묶음을 만드세요. · Nowhere to move it: add a group first.", fontSize = 17.sp)
                        dests.forEach { (gp, name) ->
                            BigButton(
                                if (gp.isEmpty()) name else "▸ $name", if (gp.isEmpty()) p.key else groupBg, p.keyText,
                                Modifier.fillMaxWidth().heightIn(min = 56.dp).testTag("quick-move-to-" + gp.joinToString(".").ifEmpty { "top" }),
                            ) { actions.moveQuickTo(i, path, gp); moving = null }
                        }
                    }
                },
                confirmButton = {},
                dismissButton = { TextButton(onClick = { moving = null }) { Text("취소 · Cancel", fontSize = 18.sp) } },
            )
        }
    }
    if (confirmReset) AlertDialog(
        onDismissRequest = { confirmReset = false },
        title = { Text("기본 목록으로 바꿀까요? · Reset the list?") },
        text = { Text("지금 목록은 묶음까지 모두 지워져요. · Your own list (everything added, changed and reordered, groups included) will be replaced by the default list.") },
        confirmButton = { TextButton(onClick = { actions.resetQuick(); confirmReset = false; go(emptyList()) }, Modifier.testTag("quick-reset-ok")) { Text("바꾸기 · Reset", fontSize = 18.sp) } },
        dismissButton = { TextButton(onClick = { confirmReset = false }) { Text("취소 · Cancel", fontSize = 18.sp) } },
    )
}
