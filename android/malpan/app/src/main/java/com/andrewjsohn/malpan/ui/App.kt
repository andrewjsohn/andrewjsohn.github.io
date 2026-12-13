package com.andrewjsohn.malpan.ui

import android.Manifest
import android.content.Intent
import android.content.pm.PackageManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.style.TextAlign
import com.andrewjsohn.malpan.ui.components.FitText
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Draw
import androidx.compose.material.icons.filled.Face
import androidx.compose.material.icons.filled.Forum
import androidx.compose.material.icons.filled.Hearing
import androidx.compose.material.icons.filled.Home
import com.andrewjsohn.malpan.ui.screens.BigBoard
import com.andrewjsohn.malpan.ui.screens.BigBoardActions
import com.andrewjsohn.malpan.ui.screens.PainBigBoard
import com.andrewjsohn.malpan.ui.screens.QuickCrumbs
import com.andrewjsohn.malpan.ui.screens.homeKeys
import com.andrewjsohn.malpan.ui.screens.painBoxKey
import com.andrewjsohn.malpan.ui.screens.panelSplit
import com.andrewjsohn.malpan.ui.screens.quickBoxKey
import com.andrewjsohn.malpan.ui.screens.quickWriteKey
import com.andrewjsohn.malpan.ui.screens.QUICK_WRITE
import androidx.compose.material.icons.filled.Keyboard
import androidx.compose.material.icons.filled.LocalHospital
import androidx.compose.material.icons.filled.Settings
import androidx.compose.material.icons.filled.Visibility
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.foundation.layout.imePadding
import androidx.compose.ui.input.pointer.pointerInput
import android.app.Activity
import android.content.res.Configuration
import androidx.compose.foundation.layout.WindowInsets
import androidx.compose.foundation.layout.safeDrawing
import androidx.compose.foundation.layout.exclude
import androidx.compose.foundation.layout.ime
import androidx.compose.runtime.key
import androidx.compose.runtime.movableContentOf
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.windowInsetsPadding
import androidx.compose.foundation.layout.systemGestures
import androidx.compose.ui.unit.LayoutDirection
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.layout.boundsInRoot
import androidx.compose.ui.layout.onSizeChanged
import androidx.compose.ui.unit.IntSize
import androidx.compose.ui.layout.onGloballyPositioned
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import com.andrewjsohn.malpan.data.KeyPreview
import com.andrewjsohn.malpan.gaze.LocalGazeSource
import com.andrewjsohn.malpan.gaze.LookController
import com.andrewjsohn.malpan.gaze.LookItem
import com.andrewjsohn.malpan.gaze.LookNav
import com.andrewjsohn.malpan.gaze.LookPage
import com.andrewjsohn.malpan.ui.screens.LookActions
import com.andrewjsohn.malpan.ui.screens.LookCamera
import com.andrewjsohn.malpan.ui.screens.LookScreen
import com.andrewjsohn.malpan.ui.screens.LipsActions
import com.andrewjsohn.malpan.ui.screens.LipsScreen
import com.andrewjsohn.malpan.lips.LipController
import com.andrewjsohn.malpan.lips.LocalLipSource
import com.andrewjsohn.malpan.lips.MouthPlayer
import com.andrewjsohn.malpan.lips.MouthReel
import androidx.compose.runtime.withFrameMillis
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.ui.graphics.ImageBitmap
import androidx.lifecycle.compose.currentStateAsState
import kotlinx.coroutines.launch
import com.andrewjsohn.malpan.ui.components.KeyPreviewLayer
import com.andrewjsohn.malpan.ui.components.KeyPreviewState
import com.andrewjsohn.malpan.ui.components.LocalKeyPreview
import com.andrewjsohn.malpan.ui.components.LocalShowEnglish
import com.andrewjsohn.malpan.ui.components.spokenLabel
import kotlinx.coroutines.delay
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyStyle
import com.andrewjsohn.malpan.ui.components.LocalScanNav
import com.andrewjsohn.malpan.ui.components.accessibleClick
import com.andrewjsohn.malpan.ui.components.LocalTouchGuard
import com.andrewjsohn.malpan.ui.components.TouchGuard
import com.andrewjsohn.malpan.ui.components.TwoTouchesNotice
import com.andrewjsohn.malpan.ui.components.observeTouches
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.runtime.collectAsState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.content.ContextCompat
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.MlKitTranslator
import com.andrewjsohn.malpan.speech.Listener
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.screens.CheonjiinKeyboard
import com.andrewjsohn.malpan.ui.screens.DrawActions
import com.andrewjsohn.malpan.ui.screens.DrawScreen
import com.andrewjsohn.malpan.ui.screens.DrawStrip
import com.andrewjsohn.malpan.ui.screens.DrawStripActions
import com.andrewjsohn.malpan.ui.screens.EditActions
import com.andrewjsohn.malpan.ui.screens.EditScreen
import com.andrewjsohn.malpan.ui.screens.GroupActions
import com.andrewjsohn.malpan.ui.screens.GroupKeyboard
import com.andrewjsohn.malpan.ui.screens.groupBoxKey
import com.andrewjsohn.malpan.ui.screens.groupGrid
import com.andrewjsohn.malpan.ui.screens.keepParts
import com.andrewjsohn.malpan.ui.screens.reweighted
import com.andrewjsohn.malpan.ui.screens.groupPanelWidth
import com.andrewjsohn.malpan.ui.screens.PANEL_SLOT_PAD
import com.andrewjsohn.malpan.ui.components.KeyGrid
import com.andrewjsohn.malpan.ui.screens.JamoKeyboard
import com.andrewjsohn.malpan.ui.screens.KeyboardActions
import com.andrewjsohn.malpan.ui.screens.ListenActions
import com.andrewjsohn.malpan.ui.screens.ListenScreen
import com.andrewjsohn.malpan.ui.screens.MessagePanel
import com.andrewjsohn.malpan.ui.screens.TABLET_DP
import com.andrewjsohn.malpan.ui.screens.PainActions
import com.andrewjsohn.malpan.ui.screens.PainBoard
import com.andrewjsohn.malpan.ui.screens.PanelActions
import com.andrewjsohn.malpan.ui.screens.PhraseActions
import com.andrewjsohn.malpan.ui.screens.PhraseBoard
import com.andrewjsohn.malpan.ui.screens.PhraseManager
import com.andrewjsohn.malpan.ui.screens.PhraseManagerActions
import com.andrewjsohn.malpan.ui.screens.SettingsActions
import com.andrewjsohn.malpan.ui.screens.SettingsScreen
import com.andrewjsohn.malpan.ui.screens.ShowActions
import com.andrewjsohn.malpan.ui.screens.ShowScreen
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import com.andrewjsohn.malpan.ui.theme.MalpanTheme
import java.util.Locale

fun languageName(code: String): String =
    Locale.forLanguageTag(code).getDisplayLanguage(Locale.ENGLISH).ifBlank { code }

@Composable
fun MalpanApp(vm: MainViewModel) {
    val data by vm.data.collectAsState()
    val s = data.settings
    MalpanTheme(dark = s.dark) { CompositionLocalProvider(LocalShowEnglish provides s.showEnglish) {
        val view = LocalView.current
        DisposableEffect(s.keepScreenOn) {
            view.keepScreenOn = s.keepScreenOn
            onDispose { view.keepScreenOn = false }
        }
        // Sideways, the status and navigation bars are hidden so the keys get the whole height (swipe from an
        // edge to bring them back for a moment).
        val landscape = LocalConfiguration.current.orientation == Configuration.ORIENTATION_LANDSCAPE
        DisposableEffect(landscape) {
            val window = (view.context as? Activity)?.window
            if (window != null) {
                val bars = WindowCompat.getInsetsController(window, view)
                bars.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
                if (landscape) bars.hide(WindowInsetsCompat.Type.systemBars()) else bars.show(WindowInsetsCompat.Type.systemBars())
            }
            onDispose {}
        }
        val overlay by vm.overlay.collectAsState()
        val tab by vm.tab.collectAsState()
        BackHandler {
            // The back gesture never closes the app by accident: it only steps back inside it.
            if (overlay != Overlay.NONE) vm.close() else if (tab != Tab.HOME) vm.goHome()
        }
        // Every touch on the screen is counted here first, so a key can refuse a press while two places touch.
        val touchGuard = remember { TouchGuard() }
        Box(Modifier.fillMaxSize().background(LocalPalette.current.bg).observeTouches(touchGuard)) {
            CompositionLocalProvider(LocalTouchGuard provides touchGuard) { MainScreen(vm) }
            TwoTouchesNotice(touchGuard)
            if (overlay != Overlay.NONE) {
                // Full-screen layers swallow every touch, so nothing reaches the keys underneath.
                Box(Modifier.fillMaxSize().pointerInput(Unit) {
                    awaitEachGesture {
                        awaitFirstDown(requireUnconsumed = false)
                        do {
                            val e = awaitPointerEvent()
                        } while (e.changes.any { it.pressed })
                    }
                })
            }
            when (overlay) {
                Overlay.NONE -> {}
                Overlay.EDIT -> EditOverlay(vm)
                Overlay.SHOW -> ShowOverlay(vm)
                Overlay.SETTINGS -> SettingsOverlay(vm)
                Overlay.LOOK -> LookOverlay(vm)
                Overlay.LIPS -> LipsOverlay(vm)
                Overlay.PHRASES_MANAGER -> PhraseManager(
                    data.categories,
                    PhraseManagerActions(
                        add = vm::addPhrase, edit = vm::editPhrase, delete = vm::deletePhrase, move = vm::movePhrase,
                        reset = vm::resetPhrases, suggestEnglish = vm::suggestEnglish, close = { vm.open(Overlay.SETTINGS) },
                    ),
                )
            }
        }
    } }
}

@Composable
private fun MainScreen(vm: MainViewModel) {
    val p = LocalPalette.current
    val data by vm.data.collectAsState()
    val s = data.settings
    val message by vm.message.collectAsState()
    val translation by vm.translation.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val tab by vm.tab.collectAsState()
    val access = Access.of(s)
    // The caregiver's small buttons (tabs, the message panel's buttons, the 쓰기 strip): at once, by default.
    val small = access.forCaregiver(s)
    val nav = if (s.scan == ScanMode.OFF) emptyList() else listOf(
        Key("nav:next", "화면 ▶", "next screen", style = KeyStyle.SELECTED, maxSp = 30) { vm.setTab(nextScanTab(tab)) },
        Key("nav:undo", "되돌리기", "undo", style = KeyStyle.ACTION, maxSp = 26, onSelect = vm::undo),
        Key("nav:clear", "새로", "clear", style = KeyStyle.ACTION, maxSp = 30, onSelect = vm::clear),
        Key("nav:help", "도와주세요", "Help!", color = androidx.compose.ui.graphics.Color(0xFFFFC400), maxSp = 26, onSelect = vm::help),
    )

    val previewState = remember { KeyPreviewState() }
    val previewOn = s.keyPreview != KeyPreview.OFF || s.speakPointed
    var panelRect by remember { mutableStateOf<Rect?>(null) }
    val panelActions = PanelActions(
        undo = vm::undo, edit = { vm.open(Overlay.EDIT) }, clear = vm::clear, save = vm::saveMessage,
        show = { vm.open(Overlay.SHOW) }, speak = vm::speak, openSettings = { vm.open(Overlay.SETTINGS) },
        cursorToEnd = vm::cursorToEnd,
    )
    // Group keyboard sideways, if chosen: the last box goes under the message instead of the panel's buttons.
    val groupNav = vm.groupNav
    // The 처음, phrase and pain boards do the same with their last box.
    val bigKeys = bigBoardKeys(vm, tab)
    val panelSlot: (@Composable (Modifier) -> Unit)? = if (tab == Tab.LETTERS && groupPanelBox(s, wide = true)) {
        { m -> KeyGrid(listOf(listOf(groupBoxKey(groupNav.groups, groupNav.boxes - 1, groupNav.page, message, vm::openGroup))), access, m.testTag("panel-box")) }
    } else if (bigKeys != null && groupPanelBox(s, wide = true)) {
        val last = bigPanelSplit(bigKeys, panel = true).second!!
        val slot: @Composable (Modifier) -> Unit = { m -> KeyGrid(listOf(listOf(last)), access, m.testTag("panel-box")) }
        slot
    } else null
    @Composable
    fun Panel(modifier: Modifier, side: Boolean) = MessagePanel(
        message = message,
        translation = translation,
        canUndo = canUndo,
        scale = s.messageScale,
        staffLanguageName = s.staffLanguage.uppercase(),
        actions = panelActions,
        modifier = modifier.onGloballyPositioned { panelRect = it.boundsInRoot() },
        access = small,
        side = side,
        slot = panelSlot,
        tapToEdit = s.tapMessageToEdit,
    )
    if (s.speakPointed) PointedSpeech(previewState, vm::speakPointed)
    // The tab's content is moved, not rebuilt, when the phone turns: half-written handwriting, text typed on the
    // Listen screen and a running microphone all survive the switch between the two layouts.
    val onLook: (() -> Unit)? = if (s.lookButton) ({ vm.open(Overlay.LOOK) }) else null
    val onLips: (() -> Unit)? = if (s.lipButton) ({ vm.open(Overlay.LIPS) }) else null
    val tabContent = remember(vm) {
        movableContentOf { t: Tab, a: Access, w: Boolean -> TabContent(vm, t, a, w) }
    }

    CompositionLocalProvider(LocalScanNav provides nav, LocalKeyPreview provides (if (previewOn) previewState else null)) {
        // The screen's size is measured here and read in the main composition, not with BoxWithConstraints: the tab's
        // content is moved between the two layouts when the phone turns, and Compose crashes moving it inside a
        // subcomposition (as BoxWithConstraints is).
        val config = LocalConfiguration.current
        val density = LocalDensity.current
        var measured by remember { mutableStateOf(IntSize.Zero) }
        val maxWidth = if (measured.width > 0) with(density) { measured.width.toDp() } else config.screenWidthDp.dp
        val maxHeight = if (measured.height > 0) with(density) { measured.height.toDp() } else config.screenHeightDp.dp
        Box(Modifier.fillMaxSize().onSizeChanged { measured = it }) {
            // Sideways: tabs down the left edge, then the message, and the keys get the rest (most) of the screen.
            val wide = maxWidth > maxHeight
            // The 쓰기 page, roomy (the default): no tabs and no message panel, only a slim strip with the message
            // and ◀ 처음 along the top, so the pad and the guesses get the whole screen. The same movable content is
            // used, so half-written strokes survive turning the screen and switching layouts.
            val roomyDraw = tab == Tab.DRAW && roomyDraw(s)
            if (roomyDraw) {
                val strip: @Composable () -> Unit = {
                    DrawStrip(
                        message, translation, small,
                        DrawStripActions(home = vm::goHome, edit = if (s.tapMessageToEdit) ({ vm.open(Overlay.EDIT) }) else null, settings = { vm.open(Overlay.SETTINGS) }, look = onLook),
                    )
                }
                val insets = if (wide) Modifier.windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))
                else Modifier.statusBarsPadding().navigationBarsPadding()
                // Sideways the bars are hidden and the pad would reach the left edge, where a stroke starting near it
                // is taken as the system Back gesture (Android only keeps 200dp of an edge for the app). So the pad
                // keeps clear of that edge: at least the system's gesture zone, and never less than 28dp.
                val gestureLeft = with(density) { WindowInsets.systemGestures.getLeft(this, LayoutDirection.Ltr).toDp() }
                val start = if (wide) maxOf(gestureLeft, 28.dp) else 8.dp
                Column(Modifier.fillMaxSize().then(insets).imePadding()) {
                    strip()
                    // A clear gap under the strip, so a stroke started a little too high still lands on the pad.
                    Box(Modifier.weight(1f).fillMaxWidth().padding(start = start, top = 14.dp, end = 8.dp, bottom = 8.dp)) { tabContent(tab, access, wide) }
                }
            } else if (wide) {
                // Narrow enough that the keys come out bigger than when upright.
                val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
                val panelWidth = when {
                    // The box under the message is as wide as the boxes beside it.
                    panelSlot != null -> groupPanelWidth(maxWidth, groupNav.boxes - 1, rail = TAB_RAIL_WIDTH, gap = 6.dp, pad = PANEL_SLOT_PAD)
                    tablet -> (maxWidth * 0.27f).coerceIn(240.dp, 420.dp)
                    else -> (maxWidth * 0.24f).coerceIn(190.dp, 300.dp)
                }
                // The on-screen keyboard (typing on the Listen screen) only squeezes the tab's content, not the
                // tabs and the message beside it.
                Row(Modifier.fillMaxSize().windowInsetsPadding(WindowInsets.safeDrawing.exclude(WindowInsets.ime))) {
                    TabRail(tab, small, vm::setTab, onLook, onLips) { vm.open(Overlay.SETTINGS) }
                    Panel(Modifier.width(panelWidth), side = true)
                    Box(Modifier.weight(1f).fillMaxHeight().imePadding().padding(6.dp)) { tabContent(tab, access, true) }
                }
            } else {
                Column(Modifier.fillMaxSize().statusBarsPadding().navigationBarsPadding().imePadding()) {
                    Panel(Modifier, side = false)
                    Box(Modifier.weight(1f).fillMaxWidth().padding(horizontal = 8.dp, vertical = 8.dp)) { tabContent(tab, access, false) }
                    TabBar(tab, small, vm::setTab, onLook, onLips) { vm.open(Overlay.SETTINGS) }
                }
            }
            KeyPreviewLayer(previewState, s.keyPreview, if (tab == Tab.DRAW && roomyDraw(s)) null else panelRect)
        }
    }
}

private val TAB_RAIL_WIDTH = 70.dp

/** The 쓰기 page takes the whole screen (chosen in settings; not while scanning, which keeps the usual layout). */
private fun roomyDraw(s: com.andrewjsohn.malpan.data.Settings) = s.drawFullScreen && s.scan == ScanMode.OFF

/** Whether the group keyboard puts its last box in the side panel (sideways, chosen in settings, not scanning). */
private fun groupPanelBox(s: com.andrewjsohn.malpan.data.Settings, wide: Boolean) =
    wide && s.keyboard == KeyboardKind.GROUPS && s.groupPanelBox && s.scan == ScanMode.OFF

/** Says the key under the finger, once the finger has rested on it briefly (so a quick slide across doesn't chatter). */
@Composable
private fun PointedSpeech(state: KeyPreviewState, speak: (String) -> Unit) {
    val key = state.pointed?.key
    LaunchedEffect(key?.id, key?.label) {
        if (key == null) return@LaunchedEffect
        delay(180)
        // Still resting on it (not lifted or chosen meanwhile)?
        if (state.pointed?.key?.let { it.id == key.id && it.label == key.label } == true) spokenLabel(key)?.let(speak)
    }
}

@Composable
private fun TabContent(vm: MainViewModel, tab: Tab, access: Access, wide: Boolean) {
    val data by vm.data.collectAsState()
    val s = data.settings
    when (tab) {
        Tab.HOME, Tab.QUICK -> BigTab(vm, tab, access, wide)
        Tab.LETTERS -> LettersTab(vm, access, wide)
        Tab.DRAW -> {
            val ink by vm.ink.collectAsState()
            val packs by vm.packs.collectAsState()
            DrawScreen(
                ink = ink, packReady = packs.handwriting, pauseMs = s.inkPauseMs, access = access.copy(scan = ScanMode.OFF),
                actions = DrawActions(
                    read = vm::readInk, choose = vm::chooseInk, clearCandidates = vm::clearInk, backspace = vm::backspace,
                    space = vm::space, speak = vm::speak, download = vm::downloadPacksNow,
                ),
                modifier = Modifier.fillMaxSize(),
                wide = wide,
                speak = s.drawSpeak,
                roomy = roomyDraw(s),
            )
        }
        Tab.PHRASES -> {
            val cat by vm.category.collectAsState()
            val page by vm.phrasePage.collectAsState()
            PhraseBoard(
                categories = data.categories, recent = vm.recentCategory(data), open = cat, phrases = vm.phrasesOf(cat).let {
                    if (cat == MainViewModel.RECENT) data.history else it
                },
                page = page, access = access,
                actions = PhraseActions(open = vm::openCategory, page = vm::setPhrasePage, choose = vm::choosePhrase, help = vm::help),
                modifier = Modifier.fillMaxSize(), signals = vm.signals,
            )
        }
        Tab.PAIN -> {
            val pain by vm.pain.collectAsState()
            if (painBigShown(s, pain)) BigTab(vm, tab, access, wide) else PainBoard(
                pain, access,
                PainActions(
                    where = vm::painWhere, page = vm::painPage, pickDevice = vm::painPickDevice, deviceSide = vm::painDeviceSide,
                    saveDevice = vm::painSaveDevice, flip = vm::painFlipSide, back = vm::painBack, other = vm::painOther,
                    bodyKinds = vm::painBodyKinds, discomfort = vm::painDiscomfort, level = vm::painLevel, kind = vm::painKind, step = vm::painStep,
                    reset = vm::painReset, speak = vm::speak,
                ),
                Modifier.fillMaxSize(), signals = vm.signals,
                devices = s.painDevices, mirror = s.bodyMirror, pictures = s.painPictures, helper = s.helperModeOn,
            )
        }
        Tab.LISTEN -> ListenTab(vm, access, wide)
    }
}

/** Screens a scanning user steps through with the "화면 ▶" key (finger writing needs a finger, so it is left out). */
fun nextScanTab(t: Tab): Tab = when (t) {
    Tab.LETTERS -> Tab.PHRASES
    Tab.PHRASES -> Tab.PAIN
    Tab.PAIN -> Tab.LISTEN
    Tab.LISTEN -> Tab.HOME
    else -> Tab.LETTERS
}

private const val QUICK_EMPTY = "quick:empty"

/** A big-box board's keys between the grid and the box under the message; the empty-list note stays in the grid. */
private fun bigPanelSplit(keys: List<Key>, panel: Boolean): Pair<List<Key>, Key?> =
    if (panel && keys.any { it.id == QUICK_EMPTY }) keys to Key("panel:blank", "", enabled = false) {} else panelSplit(keys, panel)

/** Whether the pain board shows "where" as big boxes now (step ①, not on the full lines pages). */
private fun painBigShown(s: com.andrewjsohn.malpan.data.Settings, pain: PainUi) =
    s.painBig && pain.step == 0 && pain.page != PainPage.DEVICES && pain.page != PainPage.DEVICES2 && pain.page != PainPage.DEVICE_SIDE

/** The boxes of the big-box board on [tab] (처음, frequent phrases, or the pain board's big "where"); null if none. */
@Composable
private fun bigBoardKeys(vm: MainViewModel, tab: Tab): List<Key>? {
    val data by vm.data.collectAsState()
    val s = data.settings
    return when (tab) {
        Tab.HOME -> homeKeys(vm::chooseHome, s.bodyMirror)
        Tab.QUICK -> vm.quickNav.groups.let { g ->
            // The 손글씨 box first (top left), at the top of every level; not inside a box of phrases opened, where every
            // box is for those phrases.
            val write = if (MainViewModel.quickWriteShown(s) && !vm.quickNav.deep) listOf(quickWriteKey(vm::quickWrite)) else emptyList()
            // Every phrase deleted in Settings: one box that says so, instead of a board of nothing.
            write + if (g.isEmpty()) listOf(Key(QUICK_EMPTY, keepParts("목록이 비어 있어요"), "설정 › 자주 쓰는 말에서 추가 · Add phrases in Settings", enabled = false) {})
            else List(g.size) { quickBoxKey(g, it, vm::openQuick) }
        }
        Tab.PAIN -> {
            val pain by vm.pain.collectAsState()
            if (!painBigShown(s, pain)) null else vm.painNav.groups.let { g -> List(g.size) { painBoxKey(g, it, s.bodyMirror, vm::openPainBox) } }
        }
        else -> null
    }
}

/** 처음, 자주 쓰는 말, and the pain board's big "where": big boxes laid out like the group keyboard's. */
@Composable
private fun BigTab(vm: MainViewModel, tab: Tab, access: Access, wide: Boolean) {
    val data by vm.data.collectAsState()
    val s = data.settings
    val message by vm.message.collectAsState()
    val keys = bigBoardKeys(vm, tab) ?: return
    val panel = groupPanelBox(s, wide)
    val boxes = s.groupBoxes
    val shown = if (panel) boxes - 1 else boxes
    // The empty-list note spans the boxes' columns, so ◀뒤로 and 전체 지우기 keep their usual width.
    // (Beside the 손글씨 box, one column fewer.)
    val noteSpan = groupGrid(shown, wide).second - keys.count { it.id == QUICK_WRITE }
    val grid = bigPanelSplit(keys, panel).first.map { if (it.id == QUICK_EMPTY) it.reweighted(noteSpan.toFloat().coerceAtLeast(1f)) else it }
    val hasMessage = message.display.isNotEmpty()
    val m = Modifier.fillMaxSize()
    when (tab) {
        Tab.HOME -> BigBoard(
            grid, boxes, shown, canBack = false, backHome = false, canClear = hasMessage, access = access,
            actions = BigBoardActions(clearAll = vm::homeClearAll), modifier = m.testTag("home-board"), signals = vm.signals, wide = wide,
        )
        Tab.QUICK -> {
            val nav = vm.quickNav
            val canTakeBack by vm.canTakeBackQuick.collectAsState()
            val crumbs by vm.quickCrumbs.collectAsState()
            val inGroup = crumbs.isNotEmpty()
            val tablet = LocalConfiguration.current.smallestScreenWidthDp >= TABLET_DP
            Column(m) {
                // Inside a group, a thin line above the boxes says which.
                if (inGroup) QuickCrumbs(crumbs, Modifier.fillMaxWidth().height(if (tablet) 32.dp else 24.dp))
                BigBoard(
                    grid, boxes, shown, canBack = true, backHome = !nav.deep && !canTakeBack && !inGroup,
                    canClear = hasMessage || nav.deep || inGroup, access = access,
                    actions = BigBoardActions(open = vm::openQuick, back = vm::quickBack, clearAll = vm::quickClearAll),
                    modifier = Modifier.weight(1f).fillMaxWidth().testTag("quick-board"), signals = vm.signals, wide = wide,
                )
            }
        }
        else -> {
            val nav = vm.painNav
            val pain by vm.pain.collectAsState()
            // Levels: the feelings (1), the regions (2), a region's places (3 and on).
            PainBigBoard(
                grid, nav.groups.flatten(), nav.depth > 2, boxes, shown, canClear = hasMessage || nav.deep, access = access,
                actions = BigBoardActions(open = vm::openPainBox, back = vm::painBoxBack, clearAll = vm::painClearAll),
                mirror = s.bodyMirror, modifier = m, signals = vm.signals, wide = wide,
                feeling = pain.feeling.takeIf { nav.deep }, atStart = !nav.deep,
            )
        }
    }
}

@Composable
private fun LettersTab(vm: MainViewModel, access: Access, wide: Boolean) {
    val data by vm.data.collectAsState()
    val message by vm.message.collectAsState()
    val suggestions by vm.suggestions.collectAsState()
    val actions = remember(vm) {
        KeyboardActions(
            jamo = vm::typeJamo, stroke = vm::cjStroke, consonantKey = vm::cjConsonant, cjSpace = vm::cjSpace, space = vm::space,
            punctuation = vm::punctuation, type = vm::type, backspace = vm::backspace, speak = vm::speak,
            suggestion = vm::chooseSuggestion, page = vm::setJamoPage, cjNumbers = vm::setCjNumbers,
        )
    }
    if (data.settings.keyboard == KeyboardKind.GROUPS) {
        val nav = vm.groupNav
        val boxes = data.settings.groupBoxes
        LaunchedEffect(boxes) { nav.resize(boxes) }
        // (Whenever the message changes, the view model starts the groups again from the top, with the new words.)
        val canTakeBack by vm.canTakeBackPick.collectAsState()
        val groupActions = remember(vm) { GroupActions(open = vm::openGroup, back = vm::groupBack, clearAll = vm::groupClearAll) }
        GroupKeyboard(
            groups = nav.groups, boxes = nav.boxes, page = nav.page, canBack = nav.deep || canTakeBack, backHome = !nav.deep && !canTakeBack,
            canClear = message.display.isNotEmpty() || nav.deep, access = access, actions = groupActions,
            modifier = Modifier.fillMaxSize(), signals = vm.signals, wide = wide, message = message,
            shown = if (groupPanelBox(data.settings, wide)) nav.boxes - 1 else nav.boxes,
        )
    } else if (data.settings.keyboard == KeyboardKind.CHEONJIIN) {
        val numbers by vm.cjNumbers.collectAsState()
        CheonjiinKeyboard(suggestions, message.cycleOpen, numbers, access, actions, Modifier.fillMaxSize(), vm.signals, wide, message)
    } else {
        val page by vm.jamoPage.collectAsState()
        JamoKeyboard(page, suggestions, access, actions, Modifier.fillMaxSize(), vm.signals, wide, message)
    }
}

@Composable
private fun ListenTab(vm: MainViewModel, access: Access, wide: Boolean) {
    val context = LocalContext.current
    val state by vm.listen.collectAsState()
    val data by vm.data.collectAsState()
    val listener = remember { Listener(context) }
    DisposableEffect(Unit) { onDispose { listener.stop(); vm.listening(false) } }
    val callback = remember(vm) {
        object : Listener.Callback {
            override fun onPartial(text: String) = vm.heard(text, final = false)
            override fun onFinal(text: String) = vm.heard(text, final = true)
            override fun onError(message: String) = vm.listenError(message)
            override fun onListening(listening: Boolean) = vm.listening(listening)
        }
    }
    val start = { listener.start(Locale.forLanguageTag(vm.listen.value.language).toLanguageTag(), callback) }
    val permission = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        if (ok) start() else vm.listenError("마이크 권한이 필요해요 · Microphone permission needed")
    }
    val staff = data.settings.staffLanguage
    ListenScreen(
        state = state,
        staffLanguage = staff,
        staffLanguageName = languageName(staff),
        staffPhrases = DefaultPhrases.staffQuestions,
        actions = ListenActions(
            toggleMic = {
                when {
                    state.listening -> { listener.stop(); vm.listening(false) }
                    !listener.available -> vm.listenError("이 휴대폰에서는 음성 인식을 쓸 수 없어요 · Speech recognition unavailable")
                    ContextCompat.checkSelfPermission(context, Manifest.permission.RECORD_AUDIO) == PackageManager.PERMISSION_GRANTED -> start()
                    else -> permission.launch(Manifest.permission.RECORD_AUDIO)
                }
            },
            language = { listener.stop(); vm.listening(false); vm.setListenLanguage(it) },
            reply = vm::choosePhrase,
            typed = { vm.heard(it, final = true) },
            staffPhrase = vm::showStaffPhrase,
            speakKorean = { vm.speakText(it, Locale.KOREAN) },
        ),
        modifier = Modifier.fillMaxSize(),
        access = access,
        signals = vm.signals,
        wide = wide,
    )
}

@Composable
private fun TabBar(tab: Tab, access: Access, onTab: (Tab) -> Unit, onLook: (() -> Unit)?, onLips: (() -> Unit)?, onSettings: () -> Unit) {
    val p = LocalPalette.current
    Row(
        Modifier.fillMaxWidth().height(74.dp).background(p.panel).padding(horizontal = 6.dp, vertical = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp),
    ) {
        TabItem(Icons.Filled.Home, "처음", tab == Tab.HOME || tab == Tab.QUICK, access, Modifier.weight(1f)) { onTab(Tab.HOME) }
        TabItem(Icons.Filled.Keyboard, "글자", tab == Tab.LETTERS, access, Modifier.weight(1f)) { onTab(Tab.LETTERS) }
        TabItem(Icons.Filled.Draw, "쓰기", tab == Tab.DRAW, access, Modifier.weight(1f)) { onTab(Tab.DRAW) }
        TabItem(Icons.Filled.Forum, "문장", tab == Tab.PHRASES, access, Modifier.weight(1f)) { onTab(Tab.PHRASES) }
        TabItem(Icons.Filled.LocalHospital, "아픔·불편", tab == Tab.PAIN, access, Modifier.weight(1f)) { onTab(Tab.PAIN) }
        TabItem(Icons.Filled.Hearing, "듣기", tab == Tab.LISTEN, access, Modifier.weight(1f)) { onTab(Tab.LISTEN) }
        if (onLook != null) TabItem(Icons.Filled.Visibility, "눈", false, access, Modifier.weight(0.7f), onClick = onLook)
        if (onLips != null) TabItem(Icons.Filled.Face, "입모양", false, access, Modifier.weight(0.8f), onClick = onLips)
        TabItem(Icons.Filled.Settings, "설정", false, access, Modifier.weight(0.7f), onClick = onSettings)
    }
}

/** The tabs as a column down the left edge, for a sideways screen. */
@Composable
private fun TabRail(tab: Tab, access: Access, onTab: (Tab) -> Unit, onLook: (() -> Unit)?, onLips: (() -> Unit)?, onSettings: () -> Unit) {
    val p = LocalPalette.current
    Column(
        Modifier.fillMaxHeight().width(TAB_RAIL_WIDTH).background(p.panel).padding(horizontal = 4.dp, vertical = 5.dp),
        verticalArrangement = Arrangement.spacedBy(5.dp),
    ) {
        TabItem(Icons.Filled.Home, "처음", tab == Tab.HOME || tab == Tab.QUICK, access, Modifier.weight(1f)) { onTab(Tab.HOME) }
        TabItem(Icons.Filled.Keyboard, "글자", tab == Tab.LETTERS, access, Modifier.weight(1f)) { onTab(Tab.LETTERS) }
        TabItem(Icons.Filled.Draw, "쓰기", tab == Tab.DRAW, access, Modifier.weight(1f)) { onTab(Tab.DRAW) }
        TabItem(Icons.Filled.Forum, "문장", tab == Tab.PHRASES, access, Modifier.weight(1f)) { onTab(Tab.PHRASES) }
        TabItem(Icons.Filled.LocalHospital, "아픔·불편", tab == Tab.PAIN, access, Modifier.weight(1f)) { onTab(Tab.PAIN) }
        TabItem(Icons.Filled.Hearing, "듣기", tab == Tab.LISTEN, access, Modifier.weight(1f)) { onTab(Tab.LISTEN) }
        if (onLook != null) TabItem(Icons.Filled.Visibility, "눈", false, access, Modifier.weight(0.8f), onClick = onLook)
        if (onLips != null) TabItem(Icons.Filled.Face, "입모양", false, access, Modifier.weight(0.8f), onClick = onLips)
        TabItem(Icons.Filled.Settings, "설정", false, access, Modifier.weight(0.8f), onClick = onSettings)
    }
}

@Composable
private fun TabItem(icon: ImageVector, label: String, on: Boolean, access: Access, modifier: Modifier, onClick: () -> Unit) {
    val p = LocalPalette.current
    Column(
        modifier
            .fillMaxHeight()
            .fillMaxWidth()
            .clip(RoundedCornerShape(14.dp))
            .background(if (on) p.selected else p.panel)
            .accessibleClick(access, label = label, onClick = onClick)
            .testTag("tab:$label"),
        horizontalAlignment = Alignment.CenterHorizontally,
        verticalArrangement = Arrangement.Center,
    ) {
        val c = if (on) p.selectedText else p.text
        // A phone sideways is short: with eight tabs down the side, each gets a little smaller.
        val short = LocalConfiguration.current.screenHeightDp < 500
        Icon(icon, null, tint = c, modifier = Modifier.size(if (short) 22.dp else 26.dp))
        // A longer name ("아픔·불편") shrinks to fit the tab rather than being cut off.
        val sp = if (short) 13f else 15f
        FitText(
            label, TextStyle(color = c, fontWeight = FontWeight.Bold, textAlign = TextAlign.Center), 9f, sp,
            Modifier.fillMaxWidth().height((sp * 1.4f).dp),
        )
    }
}

@Composable
private fun EditOverlay(vm: MainViewModel) {
    val message by vm.message.collectAsState()
    val translation by vm.translation.collectAsState()
    val canUndo by vm.canUndo.collectAsState()
    val canRedo by vm.canRedo.collectAsState()
    EditScreen(
        text = message.display,
        translation = translation,
        canUndo = canUndo,
        canRedo = canRedo,
        actions = EditActions(setText = vm::setText, undo = vm::undo, redo = vm::redo, done = vm::close, speak = vm::speak, writeAt = vm::writeAt),
    )
}

@Composable
private fun ShowOverlay(vm: MainViewModel) {
    val message by vm.message.collectAsState()
    val translation by vm.translation.collectAsState()
    val data by vm.data.collectAsState()
    ShowScreen(
        korean = message.display,
        // Only the English of exactly this message; "…" while it is still being translated.
        english = if (translation.source == message.display.trim() && translation.state != TranslationUi.State.WORKING) translation.text else "…",
        staffLanguageName = languageName(data.settings.staffLanguage),
        actions = ShowActions(
            speakStaff = vm::speak,
            speakKorean = vm::speakKorean,
            close = vm::close,
        ),
    )
}

@Composable
private fun SettingsOverlay(vm: MainViewModel) {
    val context = LocalContext.current
    val data by vm.data.collectAsState()
    val packs by vm.packs.collectAsState()
    val languages = remember { runCatching { MlKitTranslator.languages() }.getOrDefault(listOf("en" to "English")) }
    androidx.compose.runtime.LaunchedEffect(Unit) { vm.refreshPacks() }
    var pendingRestore by remember { mutableStateOf<com.andrewjsohn.malpan.data.AppData?>(null) }
    var backupNote by remember { mutableStateOf<String?>(null) }
    val backupLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.CreateDocument("application/json"),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val ok = runCatching {
            context.contentResolver.openOutputStream(uri, "wt")!!.use { it.write(vm.backupText().toByteArray()) }
        }.isSuccess
        backupNote = if (ok) "백업했어요 · Backed up" else "백업하지 못했어요 · Could not save the backup"
    }
    val restoreLauncher = androidx.activity.compose.rememberLauncherForActivityResult(
        androidx.activity.result.contract.ActivityResultContracts.OpenDocument(),
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        val text = runCatching { context.contentResolver.openInputStream(uri)!!.use { it.readBytes().decodeToString() } }.getOrNull()
        val d = text?.let(vm::readBackup)
        if (d == null) backupNote = "말판 백업 파일이 아니에요. 아무것도 바뀌지 않았어요. · Not a Malpan backup; nothing was changed."
        else pendingRestore = d
    }
    SettingsScreen(
        s = data.settings,
        packs = packs,
        koreanVoice = vm.hasVoice(Locale.KOREAN),
        staffVoice = vm.hasVoice(vm.staffVoiceLocale),
        languages = languages,
        actions = SettingsActions(
            update = vm::updateSettings,
            download = vm::downloadPacksNow,
            openVoiceSettings = {
                val tts = Intent("com.android.settings.TTS_SETTINGS").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)
                runCatching { context.startActivity(tts) }.onFailure {
                    runCatching { context.startActivity(Intent(android.provider.Settings.ACTION_SETTINGS).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)) }
                }
            },
            managePhrases = { vm.open(Overlay.PHRASES_MANAGER) },
            startLook = { vm.open(Overlay.LOOK) },
            startLips = { vm.open(Overlay.LIPS) },
            clearHistory = vm::clearHistory,
            close = vm::close,
            addQuick = { path, p -> vm.addQuick(p, path) },
            addQuickGroup = { path, p -> vm.addQuickGroup(p, path) },
            editQuick = { path, i, p -> vm.editQuick(i, p, path) },
            deleteQuick = { path, i -> vm.deleteQuick(i, path) },
            moveQuick = { path, i, by -> vm.moveQuick(i, by, path) },
            moveQuickTo = vm::moveQuickTo,
            addMessageToQuick = vm::addMessageToQuick,
            addExampleQuickGroups = vm::addExampleQuickGroups,
            resetQuick = vm::resetQuick,
            backup = { backupLauncher.launch("malpan-backup-${java.time.LocalDate.now()}.json") },
            restore = { restoreLauncher.launch(arrayOf("application/json", "text/plain", "application/octet-stream", "*/*")) },
        ),
        message = vm.message.collectAsState().value.display,
    )
    pendingRestore?.let { d ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { pendingRestore = null },
            title = { Text("백업으로 바꿀까요? · Restore this backup?") },
            text = {
                Text(
                    "지금 앱의 자주 쓰는 말, 관·줄, 내 문장과 설정이 백업 파일의 내용으로 바뀌어요. · " +
                        "Everything in the app now is replaced by the backup: ${com.andrewjsohn.malpan.data.QuickTree.leaves(d.settings.quickPhrases).size} frequent phrases, " +
                        "${d.settings.painDevices.size} saved lines.",
                )
            },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { vm.restoreBackup(d); pendingRestore = null; backupNote = "복원했어요 · Restored" }) { Text("바꾸기 · Restore", fontSize = 18.sp) } },
            dismissButton = { androidx.compose.material3.TextButton(onClick = { pendingRestore = null }) { Text("취소 · Cancel", fontSize = 18.sp) } },
        )
    }
    backupNote?.let { note ->
        androidx.compose.material3.AlertDialog(
            onDismissRequest = { backupNote = null },
            text = { Text(note, fontSize = 20.sp) },
            confirmButton = { androidx.compose.material3.TextButton(onClick = { backupNote = null }) { Text("확인 · OK", fontSize = 18.sp) } },
        )
    }
}

/**
 * Look mode, wired up: the camera's readings go to the calibration and box-following logic, the helper's ✓ (on
 * screen, a switch, or a volume key) opens the lit box, and what is chosen is typed into the message.
 */
@Composable
private fun LookOverlay(vm: MainViewModel) {
    val config = LocalConfiguration.current
    val view = LocalView.current
    // On a tablet Android (16 and later) decides which way round the screen is, not the app, so look mode works
    // whichever way it is.
    if (config.orientation != Configuration.ORIENTATION_LANDSCAPE && config.smallestScreenWidthDp < TABLET_DP) {
        // Look mode first turns the screen sideways (MainActivity); the camera and calibration start once it has,
        // so both are set up for the way round the phone will stay.
        Box(Modifier.fillMaxSize().background(LocalPalette.current.bg), contentAlignment = Alignment.Center) {
            Text("화면을 옆으로 돌리는 중… · Turning the screen sideways…", color = LocalPalette.current.text, fontSize = 22.sp)
        }
        return
    }
    // Read on each configuration change (the screen is locked while look mode is open, so this is final).
    val rotation = remember(config) { view.display?.rotation ?: 0 }
    key(rotation) { LookSession(vm, rotation) }
}

@Composable
private fun LookSession(vm: MainViewModel, rotation: Int) {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val data by vm.data.collectAsState()
    val s = data.settings
    val message by vm.message.collectAsState()
    val suggestions by vm.suggestions.collectAsState()
    val makeSource = LocalGazeSource.current
    val source = remember { makeSource(context) }
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var permitted by remember { mutableStateOf(!source.needsCameraPermission || granted()) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        permitted = ok
        denied = !ok
    }
    DisposableEffect(source, permitted) {
        if (permitted) source.start(owner, rotation)
        onDispose { source.stop() }
    }
    val error by source.error.collectAsState()

    val boxes = s.lookBoxes.takeIf { it in LookController.CHOICES } ?: 2
    val key = "$boxes/$rotation"
    val controller = remember(key) { LookController(boxes, vm.lookModels[key]) }
    val model = controller.model
    // Kept for next time; dropped when the helper starts calibrating again (closing halfway doesn't bring it back).
    LaunchedEffect(key, model) { if (model != null) vm.lookModels[key] = model else vm.lookModels.remove(key) }
    val nav = remember(boxes) { LookNav(boxes).also { it.show(LookPage.CONSONANTS, vm.suggestions.value) } }
    // New suggested words show up once the board is back at the top.
    LaunchedEffect(nav, suggestions) { if (!nav.deep) nav.show(nav.page, suggestions) }
    LaunchedEffect(source, controller) { source.readings.collect { controller.onReading(it) } }

    // Look mode always flips between consonants and vowels: every extra look is hard work.
    fun choose(item: LookItem) = vm.chooseBoardItem(nav, item, alwaysFlip = true)
    fun open(z: Int) { nav.open(z)?.let(::choose) }
    fun confirm() {
        if (!permitted || error != null) return
        controller.confirm()?.let(::open)
    }
    fun back() {
        if (controller.phase == LookController.Phase.CALIBRATE) controller.redoStep() else nav.back()
    }
    // Always the latest handler (camera state changes), with one collector for the life of the screen.
    val onSignal by rememberUpdatedState<(LookSignal) -> Unit>({ if (it == LookSignal.CONFIRM) confirm() else back() })
    LaunchedEffect(Unit) { vm.lookSignals.collect { onSignal(it) } }
    // The back gesture steps back inside look mode first, like volume down; only at the top does it close.
    val canStepBack = nav.deep || (controller.phase == LookController.Phase.CALIBRATE && (controller.recording || controller.step > 0))
    BackHandler(enabled = canStepBack) { back() }
    // Optionally say the box he is looking at, when it holds a single choice.
    val lit = controller.looked?.let { nav.groups.getOrNull(it) }?.singleOrNull()
    LaunchedEffect(lit?.id, lit?.label, s.lookSpeak) {
        if (!s.lookSpeak || lit == null) return@LaunchedEffect
        delay(250)
        vm.speakPointed(if (lit.label.any { it in '가'..'힣' || it in 'ㄱ'..'ㅣ' } && lit.kind != LookItem.Kind.FLIP) lit.label else lit.sub)
    }

    LookScreen(
        c = controller,
        groups = nav.groups,
        deep = nav.deep,
        message = message.display,
        camera = LookCamera(permitted, denied, error),
        actions = LookActions(
            confirm = ::confirm,
            open = { if (controller.phase == LookController.Phase.READY) open(it) },
            back = ::back,
            undo = vm::undo,
            recalibrate = controller::recalibrate,
            start = controller::start,
            setBoxes = { n -> vm.updateSettings { it.copy(lookBoxes = n) } },
            askCamera = { ask.launch(Manifest.permission.CAMERA) },
            close = vm::close,
        ),
    )
}

/**
 * 입모양 (lips) mode, wired up: the front camera's mouth pictures go to the mouth view and its few-second replay
 * reel (memory only); its mouth numbers go to the teach / read logic. Taught takes are saved with the rest of the
 * data; a chosen guess becomes the message. The camera runs only while this screen is open and the app is in front.
 */
@Composable
private fun LipsOverlay(vm: MainViewModel) {
    val context = LocalContext.current
    val owner = androidx.lifecycle.compose.LocalLifecycleOwner.current
    val view = LocalView.current
    val config = LocalConfiguration.current
    val data by vm.data.collectAsState()
    val s = data.settings
    val message by vm.message.collectAsState()
    val makeSource = LocalLipSource.current
    val source = remember { makeSource(context) }
    fun granted() = ContextCompat.checkSelfPermission(context, Manifest.permission.CAMERA) == PackageManager.PERMISSION_GRANTED
    var permitted by remember { mutableStateOf(!source.needsCameraPermission || granted()) }
    var denied by remember { mutableStateOf(false) }
    val ask = rememberLauncherForActivityResult(ActivityResultContracts.RequestPermission()) { ok ->
        permitted = ok
        denied = !ok
    }
    // Stopped in the background (the camera is let go), started again on return; restarted when the screen turns so
    // the pictures stay upright.
    val life by owner.lifecycle.currentStateAsState()
    val active = life.isAtLeast(androidx.lifecycle.Lifecycle.State.STARTED)
    val rotation = remember(config) { view.display?.rotation ?: 0 }
    DisposableEffect(source, permitted, active, rotation) {
        val on = permitted && active
        if (on) source.start(owner, rotation)
        onDispose { if (on) source.stop() }
    }
    val error by source.error.collectAsState()

    val controller = remember { LipController(onTake = vm::addLipTake) }
    LaunchedEffect(data.lipPhrases) { controller.phrases = data.lipPhrases }
    val reel = remember { MouthReel<ImageBitmap>() }
    val player = remember { MouthPlayer<ImageBitmap>() }
    var live by remember { mutableStateOf<ImageBitmap?>(null) }
    LaunchedEffect(source, controller) {
        source.frames.collect { f ->
            controller.onFrame(f.timeMs, f.features)
            live = f.image
            // Only pictures of his mouth go in the replay reel.
            if (f.face && f.image != null) reel.add(f.timeMs, f.image)
        }
    }
    LaunchedEffect(player.state) {
        if (player.state == MouthPlayer.State.REPLAY) while (true) withFrameMillis { player.tick(it) }
    }
    val scope = rememberCoroutineScope()
    val access = Access.of(s)
    val wide = config.screenWidthDp > config.screenHeightDp
    // The back gesture first returns a replay or held picture to live, then closes.
    BackHandler(enabled = player.state != MouthPlayer.State.LIVE) { player.live() }

    LipsScreen(
        c = controller,
        player = player,
        live = live,
        message = message.display,
        mirror = s.lipMirror,
        candidates = remember(data.settings.quickPhrases, data.categories) { vm.lipCandidates() },
        camera = LookCamera(permitted, denied, error),
        access = access,
        small = access.forCaregiver(s),
        wide = wide,
        actions = LipsActions(
            mode = { m -> controller.switchTo(m); player.live() },
            replay = { player.replay(reel) },
            freeze = { player.freeze(reel) },
            live = player::live,
            step = player::step,
            speed = player::changeSpeed,
            mirror = { v -> vm.updateSettings { it.copy(lipMirror = v) } },
            teach = controller::teach,
            record = controller::record,
            stop = controller::stop,
            deleteTake = { ko, i, t -> vm.deleteLipTake(ko, i, t) },
            deletePhrase = vm::deleteLipPhrase,
            checkAccuracy = { scope.launch { controller.checkAccuracy() } },
            listen = controller::listen,
            choose = { p -> vm.chooseLipPhrase(p); controller.listen() },
            undo = vm::undo,
            askCamera = { ask.launch(Manifest.permission.CAMERA) },
            close = vm::close,
        ),
    )
}
