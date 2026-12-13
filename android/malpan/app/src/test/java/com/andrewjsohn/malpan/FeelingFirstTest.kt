package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Pain.Device
import com.andrewjsohn.malpan.data.Pain.DeviceKind
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MainViewModel.HomeChoice
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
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
 * The big-box pain flow, feeling first: 아파요 / 불편해요 / 저려요 / 간지러워요, then the regions and places, the sentence
 * saying the feeling from the start. Pixel Tablet sideways in helper mode; real touches.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class FeelingFirstTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel
    private val neckLine = Device(DeviceKind.CENTRAL_LINE, Side.RIGHT, addedAt = 1L)

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk())
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS, phraseSpeaksNow = false, painDevices = listOf(neckLine)).withHelperMode() }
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

    private val nav get() = vm.painNav
    private fun boxTag(i: Int) = "key:g$i:" + nav.groups[i].joinToString(",") { it.id }
    private fun boxOf(id: String) = boxTag(nav.groups.indexOfFirst { g -> g.any { it.id == id } })

    @Test fun feelingsComeFirst() {
        start()
        choose("key:home:pain")
        assertEquals(listOf("feel:PAIN", "feel:DISCOMFORT", "feel:NUMB", "feel:ITCHY"), nav.groups.map { it.single().id })
        assertNull(vm.pain.value.feeling)
        shot("tab-land-90-pain-feelings")
        choose(boxOf("feel:NUMB"))
        assertEquals(Pain.Feeling.NUMB, vm.pain.value.feeling)
        assertEquals("dev:CENTRAL_LINE:RIGHT", nav.groups[0].single().id)
        rule.onNodeWithTag("pain-feeling").assertIsDisplayed().assertTextContains("어디가 저려요?", substring = true)
        shot("tab-land-91-pain-regions-after-feeling")
        choose(boxOf("region:front"))
        rule.onNodeWithText("저려요 · 마주 볼 때", substring = true).assertIsDisplayed()
        shot("tab-land-92-pain-places-after-feeling")
        choose(boxOf("spot:SHOULDER:RIGHT"))
        assertEquals("오른쪽 어깨가 저려요.", vm.message.value.display)
        assertEquals("My RIGHT shoulder feels numb and tingly.", vm.translation.value.text)
        shot("tab-land-93-pain-numb-sentence")
        // The score, then step ③ on the discomfort words with 저려요 chosen.
        choose("key:level:4")
        assertEquals("오른쪽 어깨가 저려요. 불편한 정도는 10점 중 4점이에요.", vm.message.value.display)
        assertTrue(vm.pain.value.discomfort)
        rule.onNodeWithTag("key:kind:저려요").assertIsDisplayed()
        shot("tab-land-94-pain-numb-kinds")
        choose("key:kind:간지러워요")
        assertEquals("오른쪽 어깨가 간지러워요. 불편한 정도는 10점 중 4점이에요.", vm.message.value.display)
        assertEquals(Pain.Feeling.ITCHY, vm.pain.value.feeling)
    }

    @Test fun eachFeelingSaysItself() {
        start()
        val expected = mapOf(
            Pain.Feeling.PAIN to ("왼쪽 팔이나 손이 아파요." to "My LEFT arm or hand hurts."),
            Pain.Feeling.DISCOMFORT to ("왼쪽 팔이나 손이 불편해요." to "My LEFT arm or hand feels uncomfortable."),
            Pain.Feeling.NUMB to ("왼쪽 팔이나 손이 저려요." to "My LEFT arm or hand feels numb and tingly."),
            Pain.Feeling.ITCHY to ("왼쪽 팔이나 손이 간지러워요." to "My LEFT arm or hand itches."),
        )
        for ((f, sentence) in expected) {
            vm.chooseHome(HomeChoice.PAIN)
            settle()
            choose(boxOf("feel:${f.name}"))
            choose(boxOf("region:arms"))
            choose(boxOf("spot:ARM_HAND:LEFT"))
            assertEquals(f.name, sentence.first, vm.message.value.display)
            assertEquals(f.name, sentence.second, vm.translation.value.text)
            vm.painClearAll()
            settle()
        }
        // His line, itchy: said straight away.
        vm.chooseHome(HomeChoice.PAIN)
        settle()
        choose(boxOf("feel:ITCHY"))
        choose(boxOf("dev:CENTRAL_LINE:RIGHT"))
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 간지러워요. 확인해 주세요.", vm.message.value.display)
        assertEquals("It itches where the central line goes in, on the RIGHT side of my neck. Please check it.", vm.translation.value.text)
        // Step ③ for a line: its own words still work.
        vm.painStep(2)
        settle()
        choose("key:kind:피가 나요")
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리에서 피가 나요. 확인해 주세요.", vm.message.value.display)
    }

    @Test fun backStepsOutOneLevelAtATimeAndUndoTakesItBack() {
        vm.type("물")
        start()
        choose("key:home:pain")
        choose(boxOf("feel:PAIN"))
        choose(boxOf("region:head"))
        choose(boxOf("spot:NECK_SIDE:RIGHT")) // narrows to the neck box
        choose(boxOf("spot:NECK_SIDE:RIGHT"))
        assertEquals("물 오른쪽 목이 아파요.", vm.message.value.display)
        // "No, go back": the places again, then up level by level.
        vm.painBack()
        settle()
        assertEquals(4, nav.depth)
        choose("key:groupBack")
        assertEquals(3, nav.depth)
        choose("key:groupBack")
        assertEquals(2, nav.depth)
        rule.onNodeWithTag("pain-feeling").assertIsDisplayed()
        choose("key:groupBack")
        assertEquals(1, nav.depth)
        assertNull(vm.pain.value.feeling)
        assertEquals("feel:PAIN", nav.groups[0].single().id)
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
        // 되돌리기 (undo) takes the sentence back, as anywhere; the pain board starts again with the feelings.
        choose("key:home:pain")
        choose(boxOf("feel:ITCHY"))
        choose(boxOf("region:front"))
        choose(boxOf("spot:CHEST"))
        assertEquals("물 가슴이 간지러워요.", vm.message.value.display)
        vm.undo()
        assertEquals("물 오른쪽 목이 아파요.", vm.message.value.display)
        vm.painBack()
        settle()
        assertEquals("feel:PAIN", nav.groups[0].single().id)
    }

    @Test fun theTabAlsoStartsWithTheFeelings() {
        start()
        choose("key:home:pain")
        choose(boxOf("feel:DISCOMFORT"))
        choose(boxOf("region:back"))
        vm.setTab(Tab.LISTEN)
        settle()
        // What the tab rail's 아픔·불편 does (tapping the rail itself is covered by the tab tests).
        rule.runOnIdle { vm.setTab(Tab.PAIN) }
        settle()
        assertEquals(Tab.PAIN, vm.tab.value)
        assertFalse(nav.deep)
        assertNull(vm.pain.value.feeling)
        rule.onNodeWithTag("key:g0:feel:PAIN").assertIsDisplayed()
    }

    @Test fun fiveBoxesWithOneUnderTheMessage() {
        vm.updateSettings { it.copy(groupBoxes = 5, groupPanelBox = true) }
        start()
        choose("key:home:pain")
        rule.onNodeWithTag("panel-box").assertIsDisplayed()
        shot("tab-land-95-feelings-five-boxes")
        // The last feeling is the box under the message.
        choose(boxOf("feel:ITCHY"))
        assertEquals(Pain.Feeling.ITCHY, vm.pain.value.feeling)
        shot("tab-land-96-regions-five-boxes")
        choose(boxOf("region:limbs"))
        choose(boxOf("spot:LEG_FOOT:RIGHT"))
        assertEquals("오른쪽 다리나 발이 간지러워요.", vm.message.value.display)
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUpright() {
        vm.updateSettings { it.withoutHelperMode().copy(keyboard = KeyboardKind.GROUPS) }
        start()
        choose("key:home:pain")
        shot("82-phone-pain-feelings")
        choose(boxOf("feel:ITCHY"))
        shot("83-phone-pain-regions-after-feeling")
        choose(boxOf("region:head"))
        shot("84-phone-pain-places-after-feeling")
    }
}
