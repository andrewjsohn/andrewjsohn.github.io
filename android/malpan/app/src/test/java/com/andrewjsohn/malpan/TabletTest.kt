package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.KeyPreview
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.gaze.LocalGazeSource
import com.andrewjsohn.malpan.ui.JamoPage
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.andrewjsohn.malpan.ui.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.After
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.performSemanticsAction
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.onAllNodesWithText
import com.andrewjsohn.malpan.ui.components.subText
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * Every screen on a Pixel Tablet (2560 × 1600 px at 320 dpi = 1280 × 800 dp), sideways (as it sits in its dock)
 * and upright. Screens go to build/shots/ for a visual check.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class TabletTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel
    private val gaze = FakeGaze()

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk()).apply { setTab(com.andrewjsohn.malpan.ui.Tab.LETTERS) }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun start() {
        "ㅁㅜㄹ ㅈㅜ".forEach { if (it == ' ') vm.space() else vm.typeJamo(it) }
        rule.mainClock.autoAdvance = false
        rule.setContent { CompositionLocalProvider(LocalGazeSource provides { gaze }) { MalpanApp(vm) } }
        rule.mainClock.advanceTimeBy(600)
    }

    private fun shot(name: String) {
        rule.mainClock.advanceTimeBy(400)
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    private fun everything(prefix: String) {
        start()
        shot("$prefix-01-cheonjiin")
        vm.updateSettings { it.copy(keyboard = KeyboardKind.BIG_JAMO) }
        vm.setJamoPage(JamoPage.VOWELS)
        shot("$prefix-02-big-letters")
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS, keyPreview = KeyPreview.NEAR_FINGER) }
        shot("$prefix-03-groups")
        for ((tab, name) in listOf(Tab.DRAW to "04-draw", Tab.PHRASES to "05-phrases", Tab.PAIN to "06-pain", Tab.LISTEN to "07-listen")) {
            vm.setTab(tab)
            shot("$prefix-$name")
        }
        vm.setTab(Tab.PHRASES)
        vm.openCategory(vm.data.value.categories.first().id)
        shot("$prefix-08-phrase-page")
        vm.setTab(Tab.LETTERS)
        for ((o, name) in listOf(Overlay.EDIT to "09-edit", Overlay.SHOW to "10-show", Overlay.SETTINGS to "11-settings", Overlay.PHRASES_MANAGER to "12-phrase-manager", Overlay.LOOK to "13-look")) {
            vm.open(o)
            shot("$prefix-$name")
        }
    }

    @Test fun sideways() = everything("tab-land")

    /** The empty message's two big lines must not overlap, and with English off only Korean is under the keys. */
    @Test fun emptyMessageAndNoEnglish() {
        vm.updateSettings { it.copy(showEnglish = false, keyboard = KeyboardKind.BIG_JAMO) }
        rule.mainClock.autoAdvance = false
        rule.setContent { MalpanApp(vm) }
        shot("tab-land-20-empty-no-english")
        vm.setTab(Tab.PHRASES)
        shot("tab-land-21-phrases-no-english")
        rule.onAllNodesWithText("Answers").assertCountEquals(0)
        rule.onAllNodesWithText("대답").assertCountEquals(1)
        vm.updateSettings { it.copy(showEnglish = true) }
        rule.mainClock.advanceTimeBy(300)
        rule.onAllNodesWithText("Answers").assertCountEquals(1)
    }

    /** Five boxes sideways, the fifth in place of the panel's English and buttons; choosing it works like any box. */
    @Test fun fiveBoxesWithOneUnderTheMessage() {
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS, groupBoxes = 5, groupPanelBox = true, showEnglish = false) }
        rule.mainClock.autoAdvance = false
        rule.setContent { MalpanApp(vm) }
        shot("tab-land-22-five-boxes")
        assertEquals(5, vm.groupNav.groups.size)
        rule.onNodeWithTag("panel-box").assertIsDisplayed()
        rule.onAllNodesWithTag("panel:말하기").assertCountEquals(0)
        // The box under the message is the same size as the boxes beside it.
        fun size(tag: String) = rule.onNodeWithTag(tag).fetchSemanticsNode().size
        val panelBox = size("key:g4:" + vm.groupNav.groups[4].joinToString(",") { it.id })
        val gridBox = size("key:g2:" + vm.groupNav.groups[2].joinToString(",") { it.id })
        assertTrue("panel box $panelBox vs grid box $gridBox", kotlin.math.abs(panelBox.width - gridBox.width) <= 4 && kotlin.math.abs(panelBox.height - gridBox.height) <= 4)
        val last = vm.groupNav.groups[4].map { it.id }
        rule.onNodeWithTag("key:g4:" + last.joinToString(",")).performSemanticsAction(SemanticsActions.OnClick)
        rule.mainClock.autoAdvance = true
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        assertEquals(last, vm.groupNav.groups.flatten().map { it.id })
        shot("tab-land-23-five-boxes-opened")
        // Four boxes in the grid beside the message.
        for (i in 0 until 4) rule.onNodeWithTag("key:g$i:" + vm.groupNav.groups[i].joinToString(",") { it.id }).assertIsDisplayed()
    }

    @Test fun subTextKeepsOnlyKorean() {
        assertEquals("한 단계", subText("한 단계 · back a step", english = false))
        assertEquals(null, subText("Speak", english = false))
        assertEquals("지우기", subText("지우기", english = false))
        assertEquals("1 / 3", subText("1 / 3", english = false))
        assertEquals("Speak", subText("Speak", english = true))
    }

    @Config(qualifiers = "w800dp-h1280dp-port-xhdpi")
    @Test fun upright() = everything("tab-port")
}
