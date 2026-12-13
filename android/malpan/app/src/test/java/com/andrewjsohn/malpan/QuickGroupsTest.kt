package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.test.performTextReplacement
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.QuickTree
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.gaze.LookNav
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MainViewModel.HomeChoice
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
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
 * Groups of frequent phrases (묶음): on the board (in and out of groups, at 6 boxes and at 5 with one under the
 * message), and the tree editor in Settings. Pixel Tablet sideways, helper mode with the group keyboard; real touches.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class QuickGroupsTest {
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

    private val nav: LookNav get() = vm.quickNav
    private fun boxTag(i: Int) = "key:g$i:" + nav.groups[i].joinToString(",") { it.id }
    private fun boxWith(label: String) = boxTag(nav.groups.indexOfFirst { g -> g.any { it.label == label } })
    private fun labels() = nav.groups.map { g -> g.map { it.label } }
    private val quick get() = vm.data.value.settings.quickPhrases

    @Test fun intoAGroupAndOutAgainAtSixBoxes() {
        // Without the 손글씨 box (Settings): every box is for phrases.
        vm.updateSettings { it.copy(quickWriteBox = false) }
        assertEquals(DefaultPhrases.quick, quick)
        vm.type("물")
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        // The groups are in the top level among the phrases (three to a box with 6 boxes).
        assertEquals(listOf("숨쉬기가 힘들어요", "자세 바꿔 주세요", "대소변"), labels()[1])
        shot("tab-land-60-phrases-with-groups")
        choose(boxWith("대소변"))
        assertEquals(listOf("숨쉬기가 힘들어요", "자세 바꿔 주세요", "대소변"), labels().map { it.single() })
        shot("tab-land-61-phrases-box-with-group")
        val narrowed = labels()
        choose(boxWith("대소변"))
        // Inside the group: its own phrases, one to a box, and where he is said above.
        assertEquals(listOf(listOf("대소변")), listOf(vm.quickCrumbs.value.map { it.ko }))
        assertEquals(QuickTree.toilet.children.map { it.ko }, labels().map { it.single() })
        rule.onNodeWithTag("quick-crumb").assertIsDisplayed().assertTextContains("자주 쓰는 말 › 대소변 ›", substring = true)
        rule.onNodeWithTag("key:groupBack").assertIsEnabled()
        shot("tab-land-62-inside-toilet-group")
        // A pick inside the group: the message, and the board back at its very top.
        choose(boxWith("변기 빼 주세요"))
        assertEquals("변기 빼 주세요", vm.message.value.display)
        assertEquals("Please take the bedpan away.", vm.translation.value.text)
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertFalse(nav.deep)
        // ◀뒤로 right after takes it back: the old message, inside the group as it was.
        choose("key:groupBack")
        assertEquals("물", vm.message.value.display)
        assertEquals(listOf("대소변"), vm.quickCrumbs.value.map { it.ko })
        assertEquals(QuickTree.toilet.children.map { it.ko }, labels().map { it.single() })
        // Then out of the group (to the box it was in), up to the top, and home.
        choose("key:groupBack")
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertEquals(narrowed, labels())
        choose("key:groupBack")
        assertFalse(nav.deep)
        assertEquals(DefaultPhrases.quick.map { it.ko }, nav.items.map { it.label })
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
    }

    @Test fun aGroupInsideAGroup() {
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        choose(boxWith("추워요·더워요"))
        choose(boxWith("추워요·더워요"))
        assertEquals(listOf("추워요", "더워요"), labels().map { it.single() })
        shot("tab-land-63-inside-cold-hot")
        choose(boxWith("추워요"))
        assertEquals(listOf("추워요·더워요", "추워요"), vm.quickCrumbs.value.map { it.ko })
        rule.onNodeWithTag("quick-crumb").assertTextContains("자주 쓰는 말 › 추워요·더워요 › 추워요", substring = true)
        shot("tab-land-64-inside-cold")
        choose(boxWith("양말 신겨 주세요"))
        assertEquals("양말 신겨 주세요", vm.message.value.display)
        assertEquals("Please put socks on me.", vm.translation.value.text)
        // 전체 지우기 inside a group: empty message, top of the board.
        choose(boxWith("추워요·더워요"))
        choose(boxWith("추워요·더워요"))
        choose(boxWith("더워요"))
        choose("key:groupClear")
        assertEquals("", vm.message.value.display)
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertFalse(nav.deep)
    }

    /**
     * The box count changed in Settings while inside a group, or right after a pick: the board starts again from the
     * top at the new count, and ◀뒤로 never brings back a box split for the old count.
     */
    @Test fun changingTheBoxCountStartsTheBoardAgain() {
        // Without the 손글씨 box (Settings): every box is for phrases.
        vm.updateSettings { it.copy(quickWriteBox = false) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        assertEquals(listOf("대소변"), vm.quickCrumbs.value.map { it.ko })
        vm.updateSettings { it.copy(groupBoxes = 5) }
        settle()
        assertTrue(vm.quickCrumbs.value.isEmpty())
        assertFalse(nav.deep)
        assertEquals(5, nav.groups.size)
        assertTrue(labels().none { it.size == 3 && it.last() == "대소변" })
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
        // After a pick, too: the undo of a pick split for 5 boxes is let go at 6.
        vm.chooseHome(HomeChoice.PHRASES)
        settle()
        while (vm.quickCrumbs.value.isEmpty()) choose(boxWith("대소변"))
        while (vm.message.value.display != "다 했어요") choose(boxWith("다 했어요"))
        vm.updateSettings { it.copy(groupBoxes = 6) }
        settle()
        assertEquals(6, nav.groups.size)
        assertFalse(nav.deep)
        assertTrue(vm.quickCrumbs.value.isEmpty())
    }

    /** Five boxes, the last under the message: a group's phrases fill them, the last one under the message too. */
    @Test fun fiveBoxesWithThePanelBox() {
        // Without the 손글씨 box (Settings): every box is for phrases.
        vm.updateSettings { it.copy(quickWriteBox = false) }
        vm.updateSettings { it.copy(groupBoxes = 5, groupPanelBox = true) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        rule.onNodeWithTag("panel-box").assertIsDisplayed()
        // A box holding phrases and groups: the groups are marked (▸) in it.
        assertEquals(listOf("자세 바꿔 주세요", "대소변", "추워요·더워요", "간호사 불러 주세요"), labels()[1])
        shot("tab-land-65-five-boxes-mixed")
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        assertEquals(5, nav.groups.size)
        shot("tab-land-66-five-boxes-inside-group")
        // The last box (under the message) holds the last phrase.
        assertEquals(listOf("기저귀 갈아 주세요"), nav.groups[4].map { it.label })
        choose(boxTag(4))
        assertEquals("기저귀 갈아 주세요", vm.message.value.display)
        // The first box holds two: narrowed, then chosen.
        choose(boxWith("추워요·더워요"))
        choose(boxWith("추워요·더워요"))
        assertEquals(listOf("추워요", "더워요"), labels().map { it.single() })
        choose(boxWith("더워요"))
        choose(boxWith("이불 걷어 주세요"))
        assertEquals("이불 걷어 주세요", vm.message.value.display)
    }

    @Test fun emptyGroupsAreLeftOffTheBoard() {
        vm.updateSettings { it.copy(quickPhrases = listOf(Phrase("물 주세요"), Phrase("빈 묶음", group = true), Phrase("하나만", group = true, children = listOf(Phrase("다 했어요"))))) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        assertEquals(listOf("물 주세요", "하나만"), nav.items.map { it.label })
        // A group with one phrase: one box, and that phrase is one more press.
        choose(boxWith("하나만"))
        assertEquals(listOf(listOf("다 했어요")), labels())
        choose(boxTag(0))
        assertEquals("다 했어요", vm.message.value.display)
        // Only empty groups: the note that the list is empty.
        vm.updateSettings { it.copy(quickPhrases = listOf(Phrase("빈 묶음", group = true))) }
        settle()
        rule.onNodeWithTag("key:quick:empty").assertIsDisplayed()
    }

    @Test fun sentencesInsideGroupsHaveTheirEnglish() {
        // Hand-written English for every sentence at any depth; a group's name is not a sentence.
        vm.setText("이불 걷어 주세요")
        assertEquals("Please take the blanket off.", vm.translation.value.text)
        vm.setText("다 했어요")
        assertEquals("I'm finished.", vm.translation.value.text)
        vm.updateSettings { it.copy(quickPhrases = listOf(Phrase("묶음", "group", group = true, children = listOf(Phrase("새 말 이에요", "A new one."))))) }
        vm.setText("새 말 이에요")
        assertEquals("A new one.", vm.translation.value.text)
    }

    // ---------------------------------------------------------------- the tree editor in Settings

    /** Scrolls to a Settings button and taps it (scrolling animates, so the clock runs meanwhile). */
    private fun tap(tag: String) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag(tag).performScrollTo().performClick()
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(300)
    }

    private fun type(ko: String, en: String) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("quick-ko").performScrollTo().performTextReplacement(ko)
        rule.mainClock.autoAdvance = false
        rule.onNodeWithTag("quick-en").performTextReplacement(en)
        tap("quick-done")
    }

    @Test fun buildingGroupsInSettings() {
        vm.updateSettings { it.copy(quickPhrases = listOf(Phrase("물 주세요", "Water, please."), Phrase("가래 빼 주세요", "Please suction my phlegm."))) }
        vm.open(Overlay.SETTINGS)
        start()
        // A new group at the top level.
        tap("quick-add-group")
        type("대소변", "toilet")
        assertEquals(Phrase("대소변", "toilet", group = true), quick[2])
        // Open it (empty), add a phrase into it.
        tap("quick-open-2")
        rule.onNodeWithTag("quick-up").assertIsDisplayed()
        tap("quick-add")
        type("다 했어요", "I'm finished.")
        assertEquals(listOf(Phrase("다 했어요", "I'm finished.")), quick[2].children)
        // The message as it is now, into this group.
        vm.setText("소변 보고 싶어요")
        rule.mainClock.advanceTimeBy(300)
        tap("quick-add-message")
        assertEquals(listOf("다 했어요", "소변 보고 싶어요"), quick[2].children.map { it.ko })
        tap("quick-up-1")
        assertEquals(listOf("소변 보고 싶어요", "다 했어요"), quick[2].children.map { it.ko })
        tap("quick-up")
        // Move a top-level phrase into the group: it goes at the group's end.
        tap("quick-move-1")
        tap("quick-move-to-2")
        assertEquals(listOf("물 주세요", "대소변"), quick.map { it.ko })
        assertEquals(listOf("소변 보고 싶어요", "다 했어요", "가래 빼 주세요"), quick[1].children.map { it.ko })
        // And back up to the top level from inside.
        tap("quick-open-1")
        tap("quick-move-2")
        tap("quick-move-to-top")
        assertEquals(listOf("물 주세요", "대소변", "가래 빼 주세요"), quick.map { it.ko })
        tap("quick-crumb-0") // the breadcrumb's first part: the top level
        rule.onNodeWithTag("quick-up").assertDoesNotExist()
        rule.onNodeWithText("가래 빼 주세요").assertExists()
        // A group inside the group, and a phrase moved into it.
        tap("quick-open-1")
        tap("quick-add-group")
        type("밤에", "at night")
        tap("quick-move-0")
        tap("quick-move-to-1.2")
        assertEquals(listOf("다 했어요", "밤에"), quick[1].children.map { it.ko })
        assertEquals(listOf("소변 보고 싶어요"), quick[1].children[1].children.map { it.ko })
        shot("tab-land-67-settings-inside-group")
        tap("quick-up")
        // Rename the group: what is inside stays.
        tap("quick-edit-1")
        type("대소변·화장실", "toilet")
        assertEquals("대소변·화장실", quick[1].ko)
        assertEquals(2, quick[1].children.size)
        shot("tab-land-68-settings-groups")
        // Delete it: asks first, saying how many phrases go with it.
        tap("quick-delete-1")
        rule.onNodeWithTag("quick-delete-text").assertTextContains("말 2개", substring = true)
        rule.onNodeWithTag("quick-delete-ok").performClick()
        rule.mainClock.advanceTimeBy(300)
        assertEquals(listOf(Phrase("물 주세요", "Water, please."), Phrase("가래 빼 주세요", "Please suction my phlegm.")), quick)
        // The example groups: added at the end, never twice, nothing else changed.
        tap("quick-examples")
        assertEquals(listOf("물 주세요", "가래 빼 주세요", "대소변", "추워요·더워요"), quick.map { it.ko })
        assertEquals(QuickTree.examples, quick.drop(2))
        rule.onNodeWithTag("quick-examples").assertIsNotEnabled()
        vm.addExampleQuickGroups()
        assertEquals(4, quick.size)
        tap("quick-open-3")
        shot("tab-land-69-settings-example-group")
        // Reset applies to the whole tree (asked first).
        tap("quick-reset")
        rule.onNodeWithTag("quick-reset-ok").performClick()
        rule.mainClock.advanceTimeBy(300)
        assertEquals(DefaultPhrases.quick, quick)
    }

    @Test fun moveRules() {
        val a = Phrase("가", group = true, children = listOf(Phrase("하나"), Phrase("나", group = true, children = listOf(Phrase("둘")))))
        val list = listOf(Phrase("물"), a, Phrase("셋"))
        // Not into itself or its own groups; not to where it is.
        assertEquals(list, QuickTree.move(list, emptyList(), 1, listOf(1)))
        assertEquals(list, QuickTree.move(list, emptyList(), 1, listOf(1, 1)))
        assertEquals(list, QuickTree.move(list, emptyList(), 0, emptyList()))
        // A top-level phrase before the group moves into it (the group's place shifts up one).
        val moved = QuickTree.move(list, emptyList(), 0, listOf(1, 1))
        assertEquals(listOf("가", "셋"), moved.map { it.ko })
        assertEquals(listOf("둘", "물"), moved[0].children[1].children.map { it.ko })
        // Up from deep inside to the top.
        val up = QuickTree.move(list, listOf(1, 1), 0, emptyList())
        assertEquals(listOf("물", "가", "셋", "둘"), up.map { it.ko })
        assertTrue(up[1].children[1].children.isEmpty())
        assertEquals(listOf(listOf(1) to a, listOf(1, 1) to a.children[1]), QuickTree.allGroups(list))
        assertEquals(listOf("물", "하나", "둘", "셋"), QuickTree.leaves(list).map { it.ko })
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUpright() {
        vm.updateSettings { it.withoutHelperMode().copy(keyboard = KeyboardKind.GROUPS) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        choose(boxWith("대소변"))
        choose(boxWith("대소변"))
        shot("80-phone-inside-group")
        vm.open(Overlay.SETTINGS)
        settle()
        tap("quick-open-5")
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag("quick-crumbs").performScrollTo()
        rule.mainClock.autoAdvance = false
        shot("81-phone-settings-group")
        rule.onNodeWithTag("quick-row-0").assertIsDisplayed()
    }
}
