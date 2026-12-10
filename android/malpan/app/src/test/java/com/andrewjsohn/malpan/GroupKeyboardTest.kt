package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.gaze.LookItem
import com.andrewjsohn.malpan.gaze.LookPage
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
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
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * The group keyboard, for a helper pointing for him: the letters split into a few big boxes, narrowed down box by
 * box, with "back a step" and "clear all". Driven by real touches (slide, lift) on a sideways Pixel 6 Pro.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xxxhdpi")
class GroupKeyboardTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk())
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS).withHelperMode() }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun start() {
        rule.mainClock.autoAdvance = false
        rule.setContent { MalpanApp(vm) }
        rule.mainClock.advanceTimeBy(600)
    }

    /** The test tag of box [i] as it is now (its id names what is in it). */
    private fun boxTag(i: Int) = "key:g$i:" + vm.groupNav.groups[i].joinToString(",") { it.id }

    private fun boxWith(id: String) = vm.groupNav.groups.indexOfFirst { g -> g.any { it.id == id } }

    /** Points at a key and lifts, as the helper does, then waits out the repeat guard. */
    private fun choose(tag: String) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag(tag).performTouchInput { down(center) }
        rule.waitForIdle()
        rule.onNodeWithTag(tag).performTouchInput { up() }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(500)
        // The keys' repeat guard reads the system clock, which the test clock doesn't move.
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
    }

    /** Narrows down to the item [id]; returns how many boxes it took. */
    private fun pick(id: String): Int {
        var steps = 0
        while (true) {
            val i = boxWith(id)
            assertTrue("$id is on the board", i >= 0)
            val last = vm.groupNav.groups[i].size == 1
            choose(boxTag(i))
            steps++
            if (last) return steps
            assertTrue(steps < 8)
        }
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/shots/$name.png")

    @Test fun narrowDownAndType() {
        start()
        shot("50-groups-top")
        assertTrue(vm.data.value.settings.helperModeOn)
        val steps = pick("jㅁ")
        assertTrue("ㅁ took $steps boxes", steps <= 4)
        // After a consonant, the vowels come up.
        assertEquals(LookPage.VOWELS, vm.groupNav.page)
        pick("jㅜ"); pick("jㄹ")
        assertEquals("물", vm.message.value.display)
        // One step into the vowels, for the picture.
        choose(boxTag(0))
        shot("51-groups-opened")
    }

    @Test fun backAStepUndoesAWrongBox() {
        start()
        rule.onNodeWithTag("key:groupBack").assertIsNotEnabled()
        val top = vm.groupNav.groups.map { g -> g.map { it.id } }
        choose(boxTag(0))
        assertTrue(vm.groupNav.deep)
        rule.onNodeWithTag("key:groupBack").assertIsEnabled()
        choose("key:groupBack")
        assertFalse(vm.groupNav.deep)
        assertEquals(top, vm.groupNav.groups.map { g -> g.map { it.id } })
        assertEquals("", vm.message.value.display)
    }

    @Test fun clearAllEmptiesTheMessageAndStartsOver() {
        "ㅁㅜㄹ".forEach(vm::typeJamo)
        start()
        // Partway into a group when it is cleared.
        choose(boxTag(0))
        choose("key:groupClear")
        assertEquals("", vm.message.value.display)
        assertFalse(vm.groupNav.deep)
        assertEquals(LookPage.CONSONANTS, vm.groupNav.page)
        // Clearing can be undone.
        vm.undo()
        assertEquals("물", vm.message.value.display)
    }

    @Test fun suggestedWordsAndActionsAreOnTheBoard() {
        "ㅁㅜ".forEach(vm::typeJamo)
        start()
        val kinds = vm.groupNav.groups.flatten().map { it.kind }.toSet()
        assertTrue(LookItem.Kind.SPEAK in kinds && LookItem.Kind.BACKSPACE in kinds && LookItem.Kind.SPACE in kinds)
        pick("back")
        assertEquals("ㅁ", vm.message.value.display)
    }

    @Test fun moreBoxesAndScanning() {
        vm.updateSettings { it.copy(groupBoxes = 8) }
        start()
        assertEquals(8, vm.groupNav.groups.size)
        rule.onNodeWithTag(boxTag(7)).assertIsDisplayed()
        shot("52-groups-eight")
        // Scanning (one switch) works on the groups too: the first box is picked by a single signal.
        vm.updateSettings { it.copy(scan = ScanMode.STEP) }
        rule.mainClock.advanceTimeBy(200)
        val first = vm.groupNav.groups[0]
        vm.signal()
        rule.mainClock.advanceTimeBy(200)
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
        vm.signal()
        rule.mainClock.advanceTimeBy(500)
        assertTrue(vm.groupNav.deep || vm.message.value.display.isNotEmpty())
        if (vm.groupNav.deep) assertEquals(first.map { it.id }, vm.groupNav.groups.flatten().map { it.id })
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun upright() {
        vm.updateSettings { it.withoutHelperMode().copy(keyboard = KeyboardKind.GROUPS) }
        start()
        rule.onNodeWithTag("key:groupClear").assertIsDisplayed()
        shot("53-groups-upright")
        pick("jㅇ")
        assertEquals("ㅇ", vm.message.value.display)
    }
}
