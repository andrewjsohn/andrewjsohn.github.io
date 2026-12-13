package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithContentDescription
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
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk()).apply { setTab(com.andrewjsohn.malpan.ui.Tab.LETTERS) }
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

    /** The first box holding more than one thing (common letters have a box to themselves, chosen at once). */
    private fun groupBox() = boxTag(vm.groupNav.groups.indexOfFirst { it.size > 1 })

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
        // One step into the consonants, for the picture.
        choose(groupBox())
        shot("51-groups-opened")
    }

    /** ◀뒤로 takes back pick after pick, letter by letter, as far as he likes (it once stopped after one). */
    @Test fun backAStepGoesBackAsFarAsNeeded() {
        vm.updateSettings { it.copy(groupPanelBox = true, groupBoxes = 5) }
        start()
        val word = listOf("jㅁ", "jㅜ", "jㅁ", "jㅏ")
        val shown = mutableListOf(vm.message.value.display)
        var picks = 0
        for (id in word) { picks += pick(id); shown += vm.message.value.display }
        assertEquals("무마", vm.message.value.display)
        // Pressed again and again, ◀뒤로 steps back through every letter (and the boxes on the way), never stopping.
        val seen = mutableListOf(vm.message.value.display)
        var presses = 0
        while (vm.message.value.display.isNotEmpty() || vm.canTakeBackPick.value) {
            choose("key:groupBack")
            if (seen.last() != vm.message.value.display) seen += vm.message.value.display
            assertTrue(++presses <= picks * 2 + 2)
        }
        assertEquals(shown.reversed().distinct(), seen)
        assertEquals(com.andrewjsohn.malpan.ui.Tab.LETTERS, vm.tab.value)
        // Nothing left to take back: up out of any open box, then home.
        repeat(3) { if (vm.tab.value == com.andrewjsohn.malpan.ui.Tab.LETTERS) choose("key:groupBack") }
        assertEquals(com.andrewjsohn.malpan.ui.Tab.HOME, vm.tab.value)
    }

    /** Long words: the view model keeps hundreds of picks, and 전체 지우기 can be taken back too. */
    @Test fun manyPicksAndClearAllTakeBack() {
        start()
        var picks = 0
        repeat(40) { picks += pick("jㅁ"); picks += pick("jㅏ") }
        val long = vm.message.value.display
        assertEquals(40, long.length)
        choose("key:groupClear")
        assertEquals("", vm.message.value.display)
        vm.groupBack(); rule.mainClock.advanceTimeBy(300)
        assertEquals(long, vm.message.value.display)
        repeat(picks) { vm.groupBack() }
        rule.mainClock.advanceTimeBy(300)
        assertEquals("", vm.message.value.display)
    }

    @Test fun backAStepUndoesAWrongBox() {
        start()
        // At the top, ◀뒤로 goes to the 처음 (home) board instead.
        rule.onNodeWithTag("key:groupBack").assertIsEnabled()
        rule.onNodeWithContentDescription("처음으로 · Home").assertIsDisplayed()
        val top = vm.groupNav.groups.map { g -> g.map { it.id } }
        choose(groupBox())
        assertTrue(vm.groupNav.deep)
        rule.onNodeWithTag("key:groupBack").assertIsEnabled()
        choose("key:groupBack")
        assertFalse(vm.groupNav.deep)
        assertEquals(top, vm.groupNav.groups.map { g -> g.map { it.id } })
        assertEquals("", vm.message.value.display)
    }

    @Test fun backAStepTakesBackAWrongLastPick() {
        "ㅁㅜㄹ".forEach(vm::typeJamo)
        start()
        // Down to the last level, where each box holds one letter.
        while (vm.groupNav.groups.any { it.size > 1 } || !vm.groupNav.deep) {
            choose(boxTag(vm.groupNav.groups.indexOfFirst { g -> g.any { it.id == "jㅅ" } }))
        }
        val boxesThen = vm.groupNav.groups.map { g -> g.map { it.id } }
        val wrong = vm.groupNav.groups.indexOfFirst { g -> g.single().id != "jㅅ" }
        choose(boxTag(wrong))
        assertTrue(vm.message.value.display != "물")
        // The wrong letter is taken back, and the same boxes come back so the right one can be chosen.
        rule.onNodeWithTag("key:groupBack").assertIsEnabled()
        choose("key:groupBack")
        assertEquals("물", vm.message.value.display)
        assertEquals(boxesThen, vm.groupNav.groups.map { g -> g.map { it.id } })
        pick("jㅅ")
        assertEquals("뭀", vm.message.value.display)
        // A right pick can be taken back too; then back keeps going up through the groups, typing nothing more.
        choose("key:groupBack")
        assertEquals("물", vm.message.value.display)
        assertEquals(boxesThen, vm.groupNav.groups.map { g -> g.map { it.id } })
        while (vm.groupNav.deep) choose("key:groupBack")
        assertEquals("물", vm.message.value.display)
        // At the top with nothing to take back, ◀뒤로 goes home, typing nothing.
        assertEquals(com.andrewjsohn.malpan.ui.Tab.LETTERS, vm.tab.value)
        choose("key:groupBack")
        assertEquals(com.andrewjsohn.malpan.ui.Tab.HOME, vm.tab.value)
        assertEquals("물", vm.message.value.display)
    }

    @Test fun anOpenedGroupSurvivesSwitchingScreens() {
        start()
        choose(groupBox())
        val opened = vm.groupNav.groups.map { g -> g.map { it.id } }
        vm.setTab(com.andrewjsohn.malpan.ui.Tab.PHRASES)
        rule.mainClock.advanceTimeBy(300)
        vm.setTab(com.andrewjsohn.malpan.ui.Tab.LETTERS)
        rule.mainClock.advanceTimeBy(300)
        assertTrue(vm.groupNav.deep)
        assertEquals(opened, vm.groupNav.groups.map { g -> g.map { it.id } })
    }

    @Test fun clearAllEmptiesTheMessageAndStartsOver() {
        "ㅁㅜㄹ".forEach(vm::typeJamo)
        start()
        // Partway into a group when it is cleared.
        choose(groupBox())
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
        assertTrue(LookItem.Kind.BACKSPACE in kinds && LookItem.Kind.SPACE in kinds && LookItem.Kind.WORD in kinds)
        // ? and 말하기 are hidden unless asked for.
        assertFalse(LookItem.Kind.SPEAK in kinds || LookItem.Kind.QUESTION in kinds)
        // The suggested words have the first box to themselves.
        assertTrue(vm.groupNav.groups[0].all { it.kind == LookItem.Kind.WORD })
        pick("back")
        assertEquals("ㅁ", vm.message.value.display)
        vm.updateSettings { it.copy(groupAskSpeak = true) }
        val withExtras = vm.groupNav.groups.flatten().map { it.kind }.toSet()
        assertTrue(LookItem.Kind.SPEAK in withExtras && LookItem.Kind.QUESTION in withExtras)
        // The box under the message doesn't bring 말하기 back.
        vm.updateSettings { it.copy(groupAskSpeak = false, groupPanelBox = true) }
        assertFalse(LookItem.Kind.SPEAK in vm.groupNav.groups.flatten().map { it.kind })
    }

    @Test fun boxesHoldTheSameNumberOfLetters() {
        start()
        for (boxes in listOf(4, 5, 6, 8)) {
            vm.updateSettings { it.copy(groupBoxes = boxes) }
            for (page in LookPage.entries) {
                vm.groupNav.show(page, emptyList())
                val sizes = vm.groupNav.groups.map { it.size }
                assertEquals(boxes, sizes.size)
                assertTrue("$boxes boxes, $page: $sizes", sizes.max() - sizes.min() <= 1)
                // Letters stay in their usual order.
                assertEquals(com.andrewjsohn.malpan.gaze.LookBoard.items(page, emptyList(), ask = false, speak = false).map { it.id }, vm.groupNav.groups.flatten().map { it.id })
                // With 6 or more boxes, no box has more than 5 things in it.
                if (boxes >= 6) assertTrue("$boxes boxes, $page: $sizes", sizes.max() <= 5)
            }
        }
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
