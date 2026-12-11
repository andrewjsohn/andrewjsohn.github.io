package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onAllNodesWithText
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
 * Discomfort on the pain board, in helper mode on a Pixel Tablet sideways (1280 × 800 dp) and on phones: the home box
 * says 아프거나 불편한 곳, step ③ has a 불편해요 page, and the message says 가려워요 instead of 아파요. Real touches.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class DiscomfortBoardTest {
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

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    private fun dp(tag: String): Pair<Float, Float> {
        val b = bounds(tag)
        val d = rule.density.density
        return b.width / d to b.height / d
    }

    private fun boxTag(i: Int) = "key:g$i:" + vm.painNav.groups[i].joinToString(",") { it.id }

    /** The box holding the item [id] (a region or place). */
    private fun boxOf(id: String): String = boxTag(vm.painNav.groups.indexOfFirst { g -> g.any { it.id == id } })

    private val discomfortTags = Pain.discomfortKinds.map { "key:kind:${it.label}" }

    /** Home → 불편해요 → a region → his right shoulder → how much → 간지러워요 on step ③, all by pointing. */
    @Test fun itchyShoulderByPointing() {
        start()
        rule.onNodeWithTag("key:home:pain").assertIsDisplayed()
        rule.onNodeWithTag("tab:아픔·불편").assertIsDisplayed()
        choose("key:home:pain")
        assertEquals(Tab.PAIN, vm.tab.value)
        choose(boxOf("feel:DISCOMFORT"))
        choose(boxOf("region:front"))
        choose(boxOf("spot:SHOULDER:RIGHT"))
        assertEquals("오른쪽 어깨가 불편해요.", vm.message.value.display)
        shot("tab-land-50-pain-howmuch-discomfort")
        choose("key:level:3")
        // Step ③ opens on the discomfort words, 불편해요 chosen.
        assertTrue(vm.pain.value.discomfort)
        rule.onNodeWithTag("key:kind:불편해요").assertIsDisplayed()
        shot("tab-land-52-pain-kind-discomfort")
        // Big keys, like the pain words (itchy said with the family's word here).
        for (t in discomfortTags.map { it.replace("가려워요", "간지러워요") }) {
            val (w, h) = dp(t)
            assertTrue("$t $w x $h", w >= 300f && h >= 100f)
        }
        choose("key:kind:간지러워요")
        assertEquals("오른쪽 어깨가 간지러워요. 불편한 정도는 10점 중 3점이에요.", vm.message.value.display)
        assertEquals("My RIGHT shoulder itches. My discomfort is 3 out of 10.", vm.translation.value.text)
        assertEquals(Pain.Feeling.ITCHY, vm.pain.value.feeling)
        shot("tab-land-53-pain-itchy-chosen")
        // The pain words: one press, and a pain word makes it pain.
        choose("key:painKinds")
        assertFalse(vm.pain.value.discomfort)
        shot("tab-land-51-pain-kind-pain")
        choose("key:kind:찌르듯이")
        assertEquals("오른쪽 어깨가 아파요. 통증은 10점 중 3점이에요. 찌르는 듯이 아파요.", vm.message.value.display)
        assertEquals(Pain.Feeling.PAIN, vm.pain.value.feeling)
        // Taken back: plain 아파요, never nothing.
        choose("key:kind:찌르듯이")
        assertEquals("오른쪽 어깨가 아파요. 통증은 10점 중 3점이에요.", vm.message.value.display)
    }

    /** His line, then 다른 느낌 ▶ (body words) and 불편해요 ▶ from there. */
    @Test fun discomfortAtHisLine() {
        start()
        choose("key:home:pain")
        choose(boxOf("feel:PAIN"))
        choose(boxOf("dev:CENTRAL_LINE:RIGHT"))
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 확인해 주세요.", vm.message.value.display)
        vm.painStep(2)
        settle()
        choose("key:kind:당겨요")
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 불편해요. 줄이 당겨요. 확인해 주세요.", vm.message.value.display)
        shot("tab-land-54-line-discomfort")
        // The line's own words are mostly not pain: the title doesn't say 아파요.
        rule.onNodeWithText("③ 어때요?", substring = true).assertIsDisplayed()
        assertTrue(rule.onAllNodesWithText("어떻게 아파요", substring = true).fetchSemanticsNodes().isEmpty())
        choose("key:kind:당겨요") // taken back
        choose("key:kind:피가 나요")
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리에서 피가 나요. 확인해 주세요.", vm.message.value.display)
        shot("tab-land-58-line-bleeding")
        choose("key:kind:피가 나요")
        choose("key:bodyKinds")
        rule.onNodeWithText("③ 어떻게 아파요?", substring = true).assertIsDisplayed()
        choose("key:discomfortKinds")
        rule.onNodeWithText("③ 어떻게 불편해요?", substring = true).assertIsDisplayed()
        rule.onNodeWithTag("key:kind:뻐근해요").assertIsDisplayed()
        shot("tab-land-55-line-body-discomfort")
    }

    /** Five boxes with one under the message: the home box under the message says 아프거나 불편한 곳. */
    @Test fun fiveBoxes() {
        vm.updateSettings { it.copy(groupBoxes = 5, groupPanelBox = true) }
        start()
        rule.onNodeWithTag("panel-box").assertIsDisplayed()
        shot("tab-land-56-home-five-boxes")
        choose("key:home:pain")
        choose(boxOf("feel:DISCOMFORT"))
        choose(boxOf("region:front"))
        choose(boxOf("spot:CHEST"))
        assertEquals("가슴이 불편해요.", vm.message.value.display)
        vm.painStep(2)
        vm.painDiscomfort(true)
        shot("tab-land-57-five-boxes-discomfort")
        choose("key:kind:답답해요")
        assertEquals("가슴이 답답해요.", vm.message.value.display)
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUpright() {
        vm.updateSettings { it.withoutHelperMode().copy(keyboard = KeyboardKind.GROUPS) }
        start()
        shot("74-phone-home-discomfort")
        vm.setTab(Tab.PAIN)
        vm.painWhere(Pain.Where.Body(Pain.Place(Pain.Spot.ARM_HAND, Side.LEFT)))
        shot("75-phone-howmuch-neutral")
        vm.painStep(2)
        vm.painDiscomfort(true)
        shot("76-phone-kind-discomfort")
        for (t in discomfortTags) assertTrue("$t ${dp(t)}", dp(t).second >= 70f)
        vm.painDiscomfort(false)
        vm.painReset()
        shot("77-phone-pain-where")
    }

    @Config(qualifiers = "w891dp-h411dp-land-xxxhdpi")
    @Test fun phoneSideways() {
        start()
        shot("78-phone-land-home-discomfort")
        vm.setTab(Tab.PAIN)
        vm.painWhere(Pain.Where.Body(Pain.Place(Pain.Spot.MOUTH)))
        vm.painStep(2)
        vm.painDiscomfort(true)
        shot("79-phone-land-kind-discomfort")
        for (t in discomfortTags) assertTrue("$t ${dp(t)}", dp(t).second >= 40f)
    }
}
