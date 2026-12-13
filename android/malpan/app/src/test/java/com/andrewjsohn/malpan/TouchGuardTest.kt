package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.compose.ui.unit.dp
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.SelectOn
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.andrewjsohn.malpan.ui.Tab
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyGrid
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * The shortest press that counts (0.1 s and up), the caregiver's small buttons staying instant, and the guard against
 * two places touching the screen at once (a finger on a key and a knuckle elsewhere). On a Pixel Tablet sideways, set
 * up as on his tablet: helper mode, the group keyboard with 5 boxes, one of them under the message.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class TouchGuardTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk())
            .apply { setTab(Tab.LETTERS) }
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS, groupBoxes = 5, groupPanelBox = true).withHelperMode() }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun start() {
        rule.setContent { MalpanApp(vm) }
        rule.waitForIdle()
    }

    /** Waits out the repeat guard (it reads the system clock, which the test clock doesn't move). */
    private fun rest() {
        rule.mainClock.advanceTimeBy(500)
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
    }

    private fun center(tag: String): Offset = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot.center

    /** Touches anywhere on the screen, in screen coordinates (so fingers can be on different parts of it). */
    private fun screen(block: TouchInjectionScope.() -> Unit) {
        rule.onRoot().performTouchInput(block)
        rule.waitForIdle()
    }

    private fun boxTag(i: Int) = "key:g$i:" + vm.groupNav.groups[i].joinToString(",") { it.id }

    /** A box holding several letters (choosing it opens it, so the boxes change). */
    private fun groupBox() = boxTag(vm.groupNav.groups.indexOfFirst { it.size > 1 })

    private fun boxes() = vm.groupNav.groups.map { g -> g.map { it.id } }

    // --- Settings ---

    @Test fun newSettingsDefaultOnAndOldFilesKeepTheirHoldTime() {
        assertTrue(Settings().smallButtonsInstant)
        assertTrue(Settings().multiTouchGuard)
        assertEquals(0, Settings().holdMs)
        val file = File(dir, "old.json")
        file.writeText("""{"settings":{"keyboard":"GROUPS","holdMs":0,"orientation":"LANDSCAPE","keyPreview":"NEAR_FINGER","groupBoxes":5,"groupPanelBox":true}}""")
        val s = Store(file).loadBlocking().settings
        assertTrue(s.smallButtonsInstant)
        assertTrue(s.multiTouchGuard)
        assertEquals(0, s.holdMs)
        assertTrue(s.helperModeOn)
        // An older file with a hold time keeps it.
        file.writeText("""{"settings":{"holdMs":600}}""")
        assertEquals(600, Store(file).loadBlocking().settings.holdMs)
    }

    @Test fun helperModeKeepsAShortHoldTime() {
        for (hold in listOf(100, 200)) {
            val on = Settings(holdMs = hold).withHelperMode()
            assertEquals(hold, on.holdMs)
            assertTrue(on.helperModeOn)
            assertTrue(on.copy(keyboard = KeyboardKind.GROUPS).painBig)
            assertEquals(Settings(holdMs = hold), on.withoutHelperMode())
            // Chosen while helper mode is on: it stays on.
            assertTrue(Settings().withHelperMode().copy(holdMs = hold).helperModeOn)
        }
        // A long hold is turned off by Try it, and put back by Back to normal.
        val long = Settings(holdMs = 600)
        assertEquals(0, long.withHelperMode().holdMs)
        assertFalse(Settings().withHelperMode().copy(holdMs = 300).helperModeOn)
        assertEquals(long, long.withHelperMode().withoutHelperMode())
        // A short hold chosen while helper mode is on survives Back to normal.
        assertEquals(100, Settings().withHelperMode().copy(holdMs = 100).withoutHelperMode().holdMs)
        assertEquals(200, long.withHelperMode().copy(holdMs = 200).withoutHelperMode().holdMs)
    }

    @Test fun caregiverAccess() {
        val s = Settings(holdMs = 200)
        val a = Access.of(s)
        assertEquals(200, a.holdMs)
        assertTrue(a.multiTouchGuard)
        assertEquals(a.copy(holdMs = 0), a.forCaregiver(s))
        assertTrue(a.forCaregiver(s).multiTouchGuard)
        val off = s.copy(smallButtonsInstant = false)
        assertEquals(Access.of(off), Access.of(off).forCaregiver(off))
    }

    // --- The hold time on a lone key grid ---

    private val chosen = mutableListOf<String>()

    private var gridAccess by mutableStateOf(Access())

    private fun grid(access: Access) {
        gridAccess = access
        rule.setContent {
            KeyGrid(listOf(listOf(Key("a", "ㄱ") { chosen += "a" }, Key("b", "ㄴ") { chosen += "b" })), gridAccess, Modifier.size(600.dp, 300.dp))
        }
        rule.waitForIdle()
    }

    private fun keyCenter(id: String) = center("key:$id")

    @Test fun shortTouchesAreIgnoredWithAHoldTime() {
        grid(Access(holdMs = 100))
        for (hold in listOf(100, 200)) {
            chosen.clear()
            gridAccess = Access(holdMs = hold)
            rule.waitForIdle()
            val a = keyCenter("a")
            screen { down(a); advanceEventTime(hold / 2L); up() }
            rest()
            assertEquals("a brush (${hold / 2} ms) is ignored", emptyList<String>(), chosen)
            screen { down(a); advanceEventTime(hold + 30L); up() }
            rest()
            assertEquals(listOf("a"), chosen)
        }
    }

    @Test fun withAHoldTimeNothingIsChosenBeforeTheFingerLifts() {
        grid(Access(holdMs = 200))
        screen { down(keyCenter("a")) }
        rule.mainClock.advanceTimeBy(1000)
        assertEquals(emptyList<String>(), chosen)
        screen { advanceEventTime(1000); up() }
        assertEquals(listOf("a"), chosen)
    }

    @Test fun slideToFixWithAHoldTime() {
        grid(Access(holdMs = 200))
        val a = keyCenter("a")
        val b = keyCenter("b")
        // Rest on ㄱ, slide to ㄴ, rest there, lift: ㄴ.
        screen { down(a); advanceEventTime(400); moveTo(b); advanceEventTime(250); up() }
        rest()
        assertEquals(listOf("b"), chosen)
        // Slide across to ㄴ and lift at once: the moment on ㄴ is too short, nothing.
        screen { down(a); advanceEventTime(400); moveTo(b); advanceEventTime(40); up() }
        rest()
        assertEquals(listOf("b"), chosen)
    }

    @Test fun noHoldTimeIsUnchanged() {
        grid(Access())
        screen { down(keyCenter("a")); up() }
        assertEquals(listOf("a"), chosen)
    }

    // --- Two touches on a lone grid (no screen-wide counter: the grid counts its own) ---

    @Test fun twoFingersOnOneGridChooseNothing() {
        grid(Access())
        val a = keyCenter("a")
        val b = keyCenter("b")
        screen { down(0, a); down(1, b); up(1); up(0) }
        rest()
        assertEquals(emptyList<String>(), chosen)
        // One finger again: fine.
        screen { down(0, b); up(0) }
        assertEquals(listOf("b"), chosen)
    }

    @Test fun guardOffIsTheOldBehaviour() {
        grid(Access(multiTouchGuard = false))
        screen { down(0, keyCenter("a")); down(1, keyCenter("b")); up(1); up(0) }
        assertEquals(listOf("a"), chosen)
    }

    @Test fun touchesModeWaitsAMomentForASecondTouch() {
        grid(Access(selectOn = SelectOn.PRESS))
        val a = keyCenter("a")
        val b = keyCenter("b")
        rule.mainClock.autoAdvance = false
        screen { down(0, a) }
        rule.mainClock.advanceTimeBy(30)
        assertEquals("not yet: waiting to see whether a second touch follows", emptyList<String>(), chosen)
        rule.mainClock.advanceTimeBy(200)
        assertEquals(listOf("a"), chosen)
        screen { up(0) }
        rest()
        // A knuckle landing 40 ms after the finger: nothing.
        screen { down(0, a) }
        rule.mainClock.advanceTimeBy(40)
        screen { down(1, b) }
        rule.mainClock.advanceTimeBy(500)
        screen { up(1); up(0) }
        rest()
        assertEquals(listOf("a"), chosen)
        // A quick tap, lifted before the wait is over, still counts.
        screen { down(0, b); advanceEventTime(30); up(0) }
        rule.mainClock.advanceTimeBy(200)
        assertEquals(listOf("a", "b"), chosen)
    }

    @Test fun touchesModeWithTheGuardOffChoosesAtOnce() {
        grid(Access(selectOn = SelectOn.PRESS, multiTouchGuard = false))
        rule.mainClock.autoAdvance = false
        screen { down(0, keyCenter("a")) }
        assertEquals(listOf("a"), chosen)
        screen { up(0) }
    }

    // --- Two touches across the screen, in the app ---

    @Test fun aKnuckleOnTheMessageStopsTheKey() {
        start()
        val before = boxes()
        val box = center(groupBox())
        val knuckle = center("message")
        // Finger on a box, knuckle on the message, finger lifts: nothing chosen.
        screen { down(0, box); advanceEventTime(100); down(1, knuckle); advanceEventTime(100); up(0) }
        rule.onNodeWithTag("two-touches").assertIsDisplayed()
        rule.onRoot().captureRoboImage("build/shots/two-touches-notice.png")
        screen { up(1) }
        rest()
        assertEquals(before, boxes())
        // The notice goes after a moment.
        rule.mainClock.advanceTimeBy(2500)
        rule.onNodeWithTag("two-touches").assertDoesNotExist()
        // One finger: the box opens.
        val tag = groupBox()
        screen { down(0, center(tag)); advanceEventTime(100); up(0) }
        rest()
        assertNotEquals(before, boxes())
    }

    @Test fun aPressStartedWhileTheKnuckleRestsIsIgnored() {
        start()
        val before = boxes()
        val knuckle = center("message")
        screen { down(1, knuckle); advanceEventTime(300); down(0, center(groupBox())); advanceEventTime(100); up(0) }
        rest()
        assertEquals(before, boxes())
        // Still ignored after the knuckle lifts, if the finger was down with it: everything has to lift first.
        screen { down(0, center(groupBox())); advanceEventTime(100); up(1); advanceEventTime(100); up(0) }
        rest()
        assertEquals(before, boxes())
        // Then a fresh single touch works.
        screen { down(0, center(groupBox())); advanceEventTime(100); up(0) }
        rest()
        assertNotEquals(before, boxes())
    }

    @Test fun theBoxUnderTheMessageIsGuardedToo() {
        start()
        val before = boxes()
        screen { down(0, center("panel-box")); advanceEventTime(50); down(1, center(groupBox())); advanceEventTime(50); up(1); up(0) }
        rest()
        assertEquals(before, boxes())
    }

    @Test fun withTheGuardOffTwoTouchesAreAsBefore() {
        vm.updateSettings { it.copy(multiTouchGuard = false) }
        start()
        val before = boxes()
        screen { down(0, center(groupBox())); advanceEventTime(100); down(1, center("message")); advanceEventTime(100); up(0) }
        screen { up(1) }
        rest()
        assertNotEquals(before, boxes())
        rule.onNodeWithTag("two-touches").assertDoesNotExist()
    }

    @Test fun holdTimeInTheApp() {
        vm.updateSettings { it.copy(holdMs = 200) }
        start()
        assertTrue(vm.data.value.settings.helperModeOn)
        val before = boxes()
        screen { down(0, center(groupBox())); advanceEventTime(80); up(0) }
        rest()
        assertEquals("a quick brush is ignored", before, boxes())
        screen { down(0, center(groupBox())); advanceEventTime(300); up(0) }
        rest()
        assertNotEquals(before, boxes())
    }

    // --- The caregiver's small buttons ---

    private fun caregiverSetUp(instant: Boolean) {
        vm.updateSettings { it.copy(holdMs = 200, groupPanelBox = false, smallButtonsInstant = instant) }
        "ㅁㅜㄹ".forEach { vm.typeJamo(it) }
        start()
    }

    @Test fun smallButtonsRespondAtOnce() {
        caregiverSetUp(instant = true)
        screen { down(0, center("tab:문장")); up(0) }
        assertEquals(Tab.PHRASES, vm.tab.value)
        rest()
        screen { down(0, center("panel:새로")); up(0) }
        assertEquals("", vm.message.value.display)
        rest()
        // But not while a second place touches the screen.
        rest()
        screen { down(1, center("message")); down(0, center("tab:글자")); up(0); up(1) }
        rest()
        assertEquals(Tab.PHRASES, vm.tab.value)
        // A fresh single tap then works.
        screen { down(0, center("tab:글자")); up(0) }
        assertEquals(Tab.LETTERS, vm.tab.value)
    }

    @Test fun aKnuckleOnACaregiverButtonDoesNothing() {
        // The user's example: finger on a box, pinky knuckle on 새로 beside it. Neither the box nor 새로 counts.
        vm.updateSettings { it.copy(groupPanelBox = false) }
        "ㅁㅜㄹ".forEach { vm.typeJamo(it) }
        start()
        val before = boxes()
        screen { down(0, center(groupBox())); advanceEventTime(100); down(1, center("panel:새로")); advanceEventTime(100); up(0); advanceEventTime(50); up(1) }
        rest()
        assertEquals("물", vm.message.value.display)
        assertEquals(before, boxes())
        // Knuckle first, then the finger: the same.
        screen { down(1, center("panel:새로")); advanceEventTime(100); down(0, center(groupBox())); advanceEventTime(100); up(1); advanceEventTime(50); up(0) }
        rest()
        assertEquals("물", vm.message.value.display)
        assertEquals(before, boxes())
    }

    @Test fun smallButtonsFollowTheHoldTimeWhenAsked() {
        caregiverSetUp(instant = false)
        screen { down(0, center("tab:문장")); up(0) }
        rest()
        assertEquals(Tab.LETTERS, vm.tab.value)
        screen { down(0, center("tab:문장")); advanceEventTime(300); up(0) }
        assertEquals(Tab.PHRASES, vm.tab.value)
        rest()
        screen { down(0, center("panel:새로")); up(0) }
        rest()
        assertEquals("물", vm.message.value.display)
        // And the two-touch guard.
        screen { down(1, center("tab:처음")); down(0, center("panel:새로")); advanceEventTime(300); up(0); up(1) }
        rest()
        assertEquals("물", vm.message.value.display)
    }

    @Test fun theWritingPadDropsAStrokeWhenASecondFingerTouches() {
        vm.setTab(Tab.DRAW)
        start()
        val pad = rule.onNodeWithTag("drawpad").fetchSemanticsNode().boundsInRoot
        val c = pad.center
        val elsewhere = center("draw-message")
        screen {
            down(0, c); moveBy(0, Offset(100f, 0f)); down(1, elsewhere); moveBy(0, Offset(0f, 100f)); up(1); up(0)
        }
        rule.onNodeWithTag("key:undoStroke").assertIsNotEnabled()
        // No stroke while the other touch is still down from before.
        screen { down(1, elsewhere); down(0, c); moveBy(0, Offset(120f, 0f)); moveBy(0, Offset(0f, 120f)); up(0); up(1) }
        rule.onNodeWithTag("key:undoStroke").assertIsNotEnabled()
        // One finger writes as usual.
        screen { down(0, c); moveBy(0, Offset(120f, 0f)); moveBy(0, Offset(0f, 120f)); up(0) }
        rule.onNodeWithTag("key:undoStroke").assertIsEnabled()
    }

    @Test fun touchSettingsShot() {
        vm.updateSettings { it.copy(holdMs = 200) }
        start()
        vm.open(Overlay.SETTINGS)
        rule.waitForIdle()
        rule.onNodeWithText("진동 · Vibrate on each key").performScrollTo()
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/settings-touch.png")
    }
}
