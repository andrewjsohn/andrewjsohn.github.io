package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.HandwritingReader
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.data.Stroke
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/** Five guesses, as ML Kit gives for a written word (one of them two words long). */
class FakeInk5 : HandwritingReader {
    override suspend fun isDownloaded() = true
    override suspend fun download(wifiOnly: Boolean) = true
    override suspend fun read(strokes: List<Stroke>, width: Float, height: Float, before: String) =
        listOf("물", "몰", "뭘", "물 주세요", "을", "울")
}

/**
 * The roomy 쓰기 (handwriting) page, the default: no tabs or message panel, a slim strip with the message and ◀ 처음
 * along the top, a much bigger pad and the guesses stacked as big keys. On a Pixel Tablet sideways unless noted.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class DrawPageTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk5())
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS).withHelperMode() }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun start(message: String = "ㅁㅜㄹ ㅈㅜ") {
        message.forEach { if (it == ' ') vm.space() else vm.typeJamo(it) }
        vm.setTab(Tab.DRAW)
        rule.mainClock.autoAdvance = false
        rule.setContent { MalpanApp(vm) }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun shot(name: String) {
        rule.mainClock.advanceTimeBy(400)
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    private fun guesses() {
        vm.readInk(listOf(Stroke(listOf(Triple(0f, 0f, 0L), Triple(50f, 50f, 10L)))), 100f, 100f)
        rule.mainClock.advanceTimeBy(300)
    }

    private fun click(tag: String) {
        rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.advanceTimeBy(300)
    }

    @Test fun defaults() {
        assertTrue(Settings().drawFullScreen)
        assertFalse(Settings().drawSpeak)
        // A file saved before these settings existed: they take their defaults, and everything else is kept.
        val file = File(dir, "old.json")
        file.writeText("""{"settings":{"keyboard":"GROUPS","dark":true,"inkPauseMs":1300,"groupBoxes":5},"history":[]}""")
        val s = Store(file, Dispatchers.Unconfined).loadBlocking().settings
        assertTrue(s.drawFullScreen)
        assertFalse(s.drawSpeak)
        assertEquals(KeyboardKind.GROUPS, s.keyboard)
        assertTrue(s.dark)
        assertEquals(1300, s.inkPauseMs)
        assertEquals(5, s.groupBoxes)
    }

    @Test fun sidewaysTheWholeScreenIsForWriting() {
        start()
        // No tabs, no message panel, no 말하기: only the strip, the pad, the guesses and the editing keys.
        rule.onAllNodesWithTag("tab:쓰기").assertCountEquals(0)
        rule.onAllNodesWithTag("tab:처음").assertCountEquals(0)
        rule.onAllNodesWithTag("panel:되돌리기").assertCountEquals(0)
        rule.onAllNodesWithTag("panel:말하기").assertCountEquals(0)
        rule.onAllNodesWithTag("key:speak").assertCountEquals(0)
        rule.onNodeWithTag("draw-strip").assertIsDisplayed()
        rule.onNodeWithTag("draw-message-text").assertTextContains("물 주", substring = true)
        rule.onNodeWithTag("key:hint").assertIsDisplayed()
        for (k in listOf("undoStroke", "clearpad", "back", "space")) rule.onNodeWithTag("key:$k").assertIsDisplayed()
        shot("draw-01-tab-land-empty")

        // The pad is most of the width (about 63%) and nearly the full height.
        val root = rule.onRoot().fetchSemanticsNode().size
        val pad = rule.onNodeWithTag("drawpad").fetchSemanticsNode().size
        assertTrue("pad $pad of $root", pad.width > root.width * 0.58f && pad.height > root.height * 0.8f)

        guesses()
        for (i in 0 until MainViewModel.INK_GUESSES) rule.onNodeWithTag("key:cand$i").assertIsDisplayed()
        rule.onAllNodesWithTag("key:cand${MainViewModel.INK_GUESSES}").assertCountEquals(0)
        // The guesses get most of the right-hand column.
        val guesses = rule.onNodeWithTag("draw-guesses").fetchSemanticsNode().size
        val edit = rule.onNodeWithTag("draw-edit-keys").fetchSemanticsNode().size
        assertTrue("guesses $guesses vs edit keys $edit", guesses.height > edit.height * 2)
        shot("draw-02-tab-land-guesses")

        click("key:cand3")
        assertEquals("물 주물 주세요", vm.message.value.display.replace("⁠", ""))
        rule.onAllNodesWithTag("key:cand0").assertCountEquals(0)
        shot("draw-03-tab-land-chosen")

        // ◀ 처음 leaves the page: the tabs and the message panel come back.
        click("draw-home")
        assertEquals(Tab.HOME, vm.tab.value)
        rule.onNodeWithTag("tab:처음").assertIsDisplayed()
        rule.onNodeWithTag("panel:되돌리기").assertIsDisplayed()
        rule.onAllNodesWithTag("draw-strip").assertCountEquals(0)
    }

    @Test fun speakKeyWhenChosen() {
        vm.updateSettings { it.copy(drawSpeak = true) }
        start()
        guesses()
        rule.onNodeWithTag("key:speak").assertIsDisplayed()
        shot("draw-04-tab-land-speak")
    }

    @Test fun theOldLayoutWhenTurnedOff() {
        vm.updateSettings { it.copy(drawFullScreen = false) }
        start()
        rule.onNodeWithTag("tab:쓰기").assertIsDisplayed()
        rule.onNodeWithTag("panel:되돌리기").assertIsDisplayed()
        rule.onAllNodesWithTag("draw-strip").assertCountEquals(0)
        rule.onAllNodesWithTag("key:speak").assertCountEquals(0)
        guesses()
        // The four guesses it always had, not five.
        for (i in 0 until 4) rule.onNodeWithTag("key:cand$i").assertIsDisplayed()
        rule.onAllNodesWithTag("key:cand4").assertCountEquals(0)
        shot("draw-05-tab-land-off")
    }

    @Test fun scanningKeepsTheUsualLayout() {
        vm.updateSettings { it.copy(scan = ScanMode.STEP) }
        start()
        rule.onAllNodesWithTag("draw-strip").assertCountEquals(0)
        rule.onNodeWithTag("panel:되돌리기").assertIsDisplayed()
    }

    /** Sideways the pad keeps off the left edge, where a stroke would be taken as the system Back gesture. */
    @Test fun padKeepsOffTheBackGestureEdge() {
        start()
        val left = rule.onNodeWithTag("drawpad").fetchSemanticsNode().boundsInRoot.left
        val density = rule.density.density
        assertTrue("pad starts ${left / density}dp from the edge", left / density >= 24f)
    }

    /** The strip's buttons sit above the guesses, not above the pad, and a plain tap on the message does nothing. */
    @Test fun stripTargetsKeepClearOfThePad() {
        start()
        val pad = rule.onNodeWithTag("drawpad").fetchSemanticsNode().boundsInRoot
        for (t in listOf("draw-home", "draw-settings")) {
            val b = rule.onNodeWithTag(t).fetchSemanticsNode().boundsInRoot
            assertTrue("$t at $b, pad $pad", b.left > pad.right)
            assertTrue("$t at $b, pad $pad", pad.top - b.bottom >= 14f * rule.density.density)
        }
        // By default touching the message does nothing at all: no tap, no long press.
        val msg = rule.onNodeWithTag("draw-message").fetchSemanticsNode().config
        assertFalse(msg.contains(SemanticsActions.OnClick))
        assertFalse(msg.contains(SemanticsActions.OnLongClick))
        // With the setting on, a long press opens the editor (a plain tap still does not).
        vm.updateSettings { it.copy(tapMessageToEdit = true) }
        rule.mainClock.advanceTimeBy(300)
        assertFalse(rule.onNodeWithTag("draw-message").fetchSemanticsNode().config.contains(SemanticsActions.OnClick))
        rule.onNodeWithTag("draw-message").performSemanticsAction(SemanticsActions.OnLongClick)
        rule.mainClock.advanceTimeBy(300)
        assertEquals(com.andrewjsohn.malpan.ui.Overlay.EDIT, vm.overlay.value)
    }

    /** The message panel (every other page): touching the message opens the editor only with the setting on. */
    @Test fun tappingTheMessageEditsOnlyWhenTurnedOn() {
        assertFalse(Settings().tapMessageToEdit)
        vm.updateSettings { it.copy(drawFullScreen = false) }
        start()
        vm.setTab(Tab.LETTERS)
        rule.mainClock.advanceTimeBy(300)
        assertFalse(rule.onNodeWithTag("message").fetchSemanticsNode().config.contains(SemanticsActions.OnClick))
        rule.onNodeWithTag("message").performTouchInput { down(center); up() }
        rule.mainClock.advanceTimeBy(600)
        assertEquals(com.andrewjsohn.malpan.ui.Overlay.NONE, vm.overlay.value)
        vm.updateSettings { it.copy(tapMessageToEdit = true) }
        rule.mainClock.advanceTimeBy(300)
        click("message")
        assertEquals(com.andrewjsohn.malpan.ui.Overlay.EDIT, vm.overlay.value)
    }

    @Test fun lookButtonOnTheStrip() {
        start()
        rule.onAllNodesWithTag("draw-look").assertCountEquals(0)
        vm.updateSettings { it.copy(lookButton = true) }
        rule.mainClock.advanceTimeBy(300)
        rule.onNodeWithTag("draw-look").assertIsDisplayed()
        shot("draw-12-tab-land-look")
        click("draw-look")
        assertEquals(com.andrewjsohn.malpan.ui.Overlay.LOOK, vm.overlay.value)
    }

    @Test fun settingsButtonOpensSettings() {
        start()
        click("draw-settings")
        assertEquals(com.andrewjsohn.malpan.ui.Overlay.SETTINGS, vm.overlay.value)
    }

    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    @Test fun tabletUpright() {
        start()
        rule.onAllNodesWithTag("tab:쓰기").assertCountEquals(0)
        rule.onAllNodesWithTag("panel:되돌리기").assertCountEquals(0)
        shot("draw-06-tab-port-empty")
        guesses()
        shot("draw-07-tab-port-guesses")
        val root = rule.onRoot().fetchSemanticsNode().size
        val pad = rule.onNodeWithTag("drawpad").fetchSemanticsNode().size
        assertTrue("pad $pad of $root", pad.height > root.height * 0.55f)
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUpright() {
        start()
        shot("draw-08-phone-port-empty")
        guesses()
        shot("draw-09-phone-port-guesses")
        vm.updateSettings { it.copy(drawSpeak = true) }
        shot("draw-10-phone-port-speak")
    }

    @Config(qualifiers = "w891dp-h411dp-land-xxxhdpi")
    @Test fun phoneSideways() {
        start()
        guesses()
        // Short: only the best three, so each row is tall enough for big letters.
        for (i in 0 until 3) rule.onNodeWithTag("key:cand$i").assertIsDisplayed()
        rule.onAllNodesWithTag("key:cand3").assertCountEquals(0)
        shot("draw-11-phone-land-guesses")
    }

    /** Half-written strokes survive turning the screen, in the roomy layout too. */
    @Test fun turningKeepsTheStrokes() {
        var upright by mutableStateOf(false)
        vm.setTab(Tab.DRAW)
        rule.setContent {
            Box(Modifier.requiredSize(if (upright) 800.dp else 1280.dp, if (upright) 1280.dp else 800.dp)) { MalpanApp(vm) }
        }
        rule.onNodeWithTag("drawpad").performTouchInput { down(center); moveBy(androidx.compose.ui.geometry.Offset(200f, 0f)); moveBy(androidx.compose.ui.geometry.Offset(0f, 200f)); up() }
        rule.waitForIdle()
        rule.onNodeWithTag("key:undoStroke").assertIsEnabled()
        upright = true
        rule.waitForIdle()
        rule.onNodeWithTag("draw-strip").assertExists()
        rule.onNodeWithTag("key:undoStroke").assertIsEnabled()
        upright = false
        rule.waitForIdle()
        rule.onNodeWithTag("key:undoStroke").assertIsEnabled()
    }
}
