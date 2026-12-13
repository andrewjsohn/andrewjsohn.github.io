package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.QuickTree
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.gaze.LookNav
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MainViewModel.HomeChoice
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
import org.robolectric.shadows.ShadowSystemClock
import java.io.File
import java.time.Duration

/**
 * The 자주 쓰는 말 board's 손글씨 box: a pencil in the first box (top left) at the top of every level, that opens the
 * 쓰기 handwriting page; the phrases share the other boxes. Pixel Tablet sideways, helper mode with the group keyboard
 * (5 boxes + the one under the message, and 6); one test on a phone held upright. Real touches.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class QuickWriteBoxTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk())
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS, phraseSpeaksNow = false).withHelperMode() }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun start() {
        rule.mainClock.autoAdvance = false
        rule.setContent { MalpanApp(vm) }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun settle() {
        rule.mainClock.advanceTimeBy(400)
        ShadowSystemClock.advanceBy(Duration.ofMillis(500))
    }

    private fun shot(name: String) {
        settle()
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    private fun choose(tag: String) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag(tag).performTouchInput { down(center) }
        rule.waitForIdle()
        rule.onNodeWithTag(tag).performTouchInput { up() }
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        settle()
    }

    private fun screen(block: TouchInjectionScope.() -> Unit) {
        rule.mainClock.autoAdvance = true
        rule.onRoot().performTouchInput(block)
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        settle()
    }

    private val nav: LookNav get() = vm.quickNav
    private fun boxTag(i: Int) = "key:g$i:" + nav.groups[i].joinToString(",") { it.id }
    private fun boxWith(label: String) = boxTag(nav.groups.indexOfFirst { g -> g.any { it.label == label } })
    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot
    private fun center(tag: String): Offset = bounds(tag).center
    private fun exists(tag: String) = rule.onAllNodesWithTagCount(tag) > 0

    private fun androidx.compose.ui.test.junit4.ComposeContentTestRule.onAllNodesWithTagCount(tag: String) =
        onAllNodes(androidx.compose.ui.test.hasTestTag(tag)).fetchSemanticsNodes().size

    private val WRITE = "key:quick:write"

    /** The pencil box is the first box: top left of every box on the board (and not the one under the message). */
    private fun assertWriteFirst() {
        val w = bounds(WRITE)
        for (i in nav.groups.indices) {
            val tag = boxTag(i)
            if (!exists(tag)) continue
            val b = bounds(tag)
            assertTrue("write $w vs box $i $b", w.top <= b.top + 1f && (w.left < b.left || w.top < b.top))
        }
    }

    // --- The setting ---

    @Test fun onByDefaultAndForOldSavedSettings() {
        assertTrue(Settings().quickWriteBox)
        val file = File(dir, "old.json")
        file.writeText("""{"settings":{"keyboard":"GROUPS","groupBoxes":5,"groupPanelBox":true,"orientation":"LANDSCAPE"}}""")
        val s = Store(file).loadBlocking().settings
        assertTrue(s.quickWriteBox)
        assertEquals(5, s.groupBoxes)
        // Turned off, it stays off.
        Store(file).let { st -> kotlinx.coroutines.runBlocking { st.save(st.loadBlocking().let { d -> d.copy(settings = d.settings.copy(quickWriteBox = false)) }) } }
        assertFalse(Store(file).loadBlocking().settings.quickWriteBox)
    }

    // --- On the board ---

    @Test fun fiveBoxesAndTheBoxUnderTheMessage() {
        vm.updateSettings { it.copy(groupBoxes = 5, groupPanelBox = true) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        // The pencil first; the phrases split evenly into the other 4 (3 beside it, 1 under the message).
        rule.onNodeWithTag(WRITE).assertIsDisplayed().assertIsEnabled()
        assertEquals(4, nav.groups.size)
        assertEquals(DefaultPhrases.quick.map { it.ko }, nav.groups.flatten().map { it.label })
        assertWriteFirst()
        rule.onNodeWithTag("panel-box").assertIsDisplayed()
        // The box under the message is the last phrase box, not the pencil.
        val panel = bounds("panel-box")
        val last = bounds(boxTag(nav.groups.lastIndex))
        assertTrue("$last inside $panel", panel.contains(last.center))
        assertFalse(panel.contains(center(WRITE)))
        val writeAt = bounds(WRITE)
        shot("tab-land-70-phrases-write-box-5-panel")
        // The box under the message still opens its phrases.
        val lastLabels = nav.groups.last().map { it.label }
        choose(boxTag(nav.groups.lastIndex))
        assertTrue(nav.deep)
        assertEquals(lastLabels, nav.groups.flatten().map { it.label })
        // Inside a box of phrases, every box is for them: no pencil.
        assertFalse(exists(WRITE))
        assertEquals(minOf(5, lastLabels.size), nav.groups.size)
        choose("key:groupBack")
        // Into a group: the pencil again, in the same place.
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        assertEquals(listOf("대소변"), vm.quickCrumbs.value.map { it.ko })
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        assertEquals(QuickTree.toilet.children.map { it.ko }, nav.groups.flatten().map { it.label })
        assertTrue(nav.groups.size <= 4)
        assertWriteFirst()
        // A little lower: the line saying where he is sits above the boxes.
        assertEquals(writeAt.left, bounds(WRITE).left, 1f)
        rule.onNodeWithTag("panel-box").assertIsDisplayed()
        shot("tab-land-71-phrases-write-box-in-group")
        // From inside the group, the pencil goes to 쓰기.
        choose(WRITE)
        assertEquals(Tab.DRAW, vm.tab.value)
        shot("tab-land-72-write-box-opens-draw")
        // Back on the phrases, from the top.
        vm.chooseHome(HomeChoice.PHRASES)
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertFalse(nav.deep)
    }

    @Test fun sixBoxes() {
        assertEquals(6, vm.settings.groupBoxes)
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        assertEquals(5, nav.groups.size)
        val sizes = nav.groups.map { it.size }
        assertTrue("$sizes", sizes.max() - sizes.min() <= 1)
        assertWriteFirst()
        val writeAt = bounds(WRITE)
        shot("tab-land-73-phrases-write-box-6")
        choose(boxWith("대소변"))
        assertFalse(exists(WRITE))
        assertEquals(6.coerceAtMost(nav.groups.flatten().size), nav.groups.size)
        choose(boxWith("대소변"))
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        assertEquals(writeAt.left, bounds(WRITE).left, 1f)
        assertWriteFirst()
        shot("tab-land-74-phrases-write-box-6-in-group")
        choose(WRITE)
        assertEquals(Tab.DRAW, vm.tab.value)
    }

    @Test fun theSettingOffIsTheOldBoard() {
        vm.updateSettings { it.copy(quickWriteBox = false) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        assertFalse(exists(WRITE))
        assertEquals(6, nav.groups.size)
        assertEquals(DefaultPhrases.quick.map { it.ko }, nav.groups.flatten().map { it.label })
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        assertFalse(exists(WRITE))
        assertEquals(QuickTree.toilet.children.size.coerceAtMost(6), nav.groups.size)
        choose("key:groupBack")
        shot("tab-land-75-phrases-write-box-off")
    }

    @Test fun togglingStartsTheBoardAgain() {
        vm.type("물")
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        choose(boxWith("변기 빼 주세요"))
        assertEquals("변기 빼 주세요", vm.message.value.display)
        choose(boxWith("대소변"))
        assertTrue(nav.deep)
        // Off: the top, every box for phrases, nothing old to take back.
        vm.updateSettings { it.copy(quickWriteBox = false) }
        settle()
        assertFalse(nav.deep)
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertFalse(vm.canTakeBackQuick.value)
        assertEquals(6, nav.groups.size)
        assertFalse(exists(WRITE))
        // In a group, then on again: the top, with the pencil.
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        vm.updateSettings { it.copy(quickWriteBox = true) }
        settle()
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertFalse(nav.deep)
        assertEquals(5, nav.groups.size)
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        // ◀뒤로 at the top goes home (no stale board brought back); the message stays.
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
        assertEquals("변기 빼 주세요", vm.message.value.display)
        // A box count change with the pencil on: the phrases get one box fewer than the count.
        vm.chooseHome(HomeChoice.PHRASES)
        vm.updateSettings { it.copy(groupBoxes = 4) }
        assertEquals(3, nav.groups.size)
        vm.updateSettings { it.copy(groupBoxes = 8) }
        assertEquals(7, nav.groups.size)
    }

    @Test fun emptyListShowsTheNoteAndThePencil() {
        vm.updateSettings { it.copy(quickPhrases = emptyList()) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        rule.onNodeWithTag("key:quick:empty").assertIsDisplayed().assertIsNotEnabled()
        rule.onNodeWithTag(WRITE).assertIsDisplayed().assertIsEnabled()
        val note = bounds("key:quick:empty")
        val w = bounds(WRITE)
        assertTrue("$w left of $note", w.right <= note.left + 1f)
        assertTrue("$note wider than $w", note.width > w.width * 1.5f)
        shot("tab-land-76-phrases-empty-write-box")
        // With the box under the message: the note stays in the grid, the panel box is blank.
        vm.updateSettings { it.copy(groupBoxes = 5, groupPanelBox = true) }
        settle()
        rule.onNodeWithTag("key:quick:empty").assertIsDisplayed()
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        assertFalse(bounds("panel-box").contains(center("key:quick:empty")))
        choose(WRITE)
        assertEquals(Tab.DRAW, vm.tab.value)
    }

    @Test fun theHoldTimeAndTheTwoTouchGuardCountForThePencil() {
        vm.updateSettings { it.copy(holdMs = 200, groupBoxes = 5, groupPanelBox = true) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        val w = center(WRITE)
        // A brush: nothing.
        screen { down(w); advanceEventTime(60); up() }
        assertEquals(Tab.QUICK, vm.tab.value)
        // A knuckle on the message while the finger is on the pencil: nothing.
        screen { down(0, w); advanceEventTime(300); down(1, center("message")); advanceEventTime(100); up(0); up(1) }
        assertEquals(Tab.QUICK, vm.tab.value)
        rule.mainClock.advanceTimeBy(2500)
        // A proper press: 쓰기.
        screen { down(w); advanceEventTime(300); up() }
        assertEquals(Tab.DRAW, vm.tab.value)
    }

    // --- Every phrase can still be reached ---

    /** Picks [leaf] (at [path] in the list) box by box, as he would; false if it can't be reached. */
    private fun reach(path: List<Int>, leaf: Phrase): Boolean {
        vm.chooseHome(HomeChoice.PHRASES)
        var id = "q"
        for ((d, k) in path.withIndex()) {
            id = if (d == 0) "q$k" else "$id.$k"
            val crumbs = vm.quickCrumbs.value.size
            var steps = 0
            while (true) {
                val z = nav.groups.indexOfFirst { g -> g.any { it.id == id } }
                if (z < 0 || ++steps > 10) return false
                // At the top of each level the phrases leave a box for the pencil; inside a box they have them all.
                val most = if (nav.deep) vm.settings.groupBoxes else vm.settings.groupBoxes - MainViewModel.quickWriteSpare(vm.settings)
                if (nav.groups.size > most) return false
                vm.openQuick(z)
                if (d < path.lastIndex) { if (vm.quickCrumbs.value.size > crumbs) break } else if (!nav.deep) break
            }
        }
        return vm.message.value.display == leaf.ko
    }

    private fun leaves(list: List<Phrase>, path: List<Int> = emptyList()): List<Pair<List<Int>, Phrase>> =
        list.flatMapIndexed { i, p -> if (p.group) leaves(p.children, path + i) else listOf((path + i) to p) }

    @Test fun everyPhraseCanStillBePicked() {
        vm.updateSettings { it.copy(quickPhrases = QuickTree.withExamples(it.quickPhrases)) }
        val all = leaves(vm.settings.quickPhrases)
        assertTrue(all.size > 20)
        for ((boxes, panel) in listOf(4 to false, 4 to true, 5 to true, 6 to false, 8 to false)) {
            for (write in listOf(true, false)) {
                vm.updateSettings { it.copy(groupBoxes = boxes, groupPanelBox = panel, quickWriteBox = write) }
                for ((path, leaf) in all) {
                    vm.clear()
                    assertTrue("$boxes boxes, write $write: ${leaf.ko} at $path", reach(path, leaf))
                }
            }
        }
    }

    @Test fun switchScanningLeavesThePencilOut() {
        // The 쓰기 page turns scanning off, so a switch user who chose the pencil could not get back: no pencil then.
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        assertTrue(vm.quickCrumbs.value.isNotEmpty())
        vm.updateSettings { it.copy(scan = ScanMode.STEP) }
        settle()
        assertFalse(MainViewModel.quickWriteShown(vm.settings))
        // The board starts again from the top, every box for phrases.
        assertFalse(nav.deep)
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertEquals(6, nav.groups.size)
        assertEquals(DefaultPhrases.quick.map { it.ko }, nav.groups.flatten().map { it.label })
        assertFalse(exists(WRITE))
        vm.updateSettings { it.copy(scan = ScanMode.AUTO) }
        settle()
        assertFalse(exists(WRITE))
        // Scanning off again: the pencil is back, first.
        vm.updateSettings { it.copy(scan = ScanMode.OFF) }
        settle()
        assertTrue(MainViewModel.quickWriteShown(vm.settings))
        assertEquals(5, nav.groups.size)
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        assertWriteFirst()
    }

    @Test fun twoBoxesLeaveThePencilOut() {
        vm.updateSettings { it.copy(groupBoxes = 2) }
        assertFalse(MainViewModel.quickWriteShown(vm.settings))
        vm.chooseHome(HomeChoice.PHRASES)
        assertEquals(2, nav.groups.size)
        vm.updateSettings { it.copy(groupBoxes = 3) }
        assertTrue(MainViewModel.quickWriteShown(vm.settings))
        assertEquals(2, nav.groups.size)
    }

    // --- A phone, upright ---

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUpright() {
        vm.updateSettings { it.withoutHelperMode().copy(keyboard = KeyboardKind.GROUPS) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        assertWriteFirst()
        shot("phone-port-77-phrases-write-box")
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        rule.onNodeWithTag(WRITE).assertIsDisplayed()
        shot("phone-port-78-phrases-write-box-in-group")
        choose(WRITE)
        assertEquals(Tab.DRAW, vm.tab.value)
    }
}
