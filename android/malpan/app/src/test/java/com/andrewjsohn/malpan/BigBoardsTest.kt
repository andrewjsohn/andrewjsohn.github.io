package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsEnabled
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithContentDescription
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Pain.Device
import com.andrewjsohn.malpan.data.Pain.DeviceKind
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.gaze.LookNav
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MainViewModel.HomeChoice
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.PainBig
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
import kotlin.math.abs

/**
 * The 처음 (home) board, the frequent phrases and the pain board's big "where", on a Pixel Tablet sideways
 * (1280 × 800 dp) in helper mode with the group keyboard: every box as big as a letter box, driven by real touches.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class BigBoardsTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel
    private val neckLine = Device(DeviceKind.CENTRAL_LINE, Side.RIGHT, addedAt = 1L)

    private fun newVm() = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk())

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = newVm()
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

    /** Points at a key and lifts, as the helper does, then waits out the repeat guard. */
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

    private fun boxTag(nav: LookNav, i: Int) = "key:g$i:" + nav.groups[i].joinToString(",") { it.id }

    /** Box [i] of the letters, measured on the letters screen. */
    private fun letterBox(i: Int = 0): Rect {
        val tab = vm.tab.value
        vm.setTab(Tab.LETTERS)
        settle()
        val r = bounds(boxTag(vm.groupNav, i))
        vm.setTab(tab)
        settle()
        return r
    }

    private fun near(a: Float, b: Float) = abs(a - b) <= 4f

    @Test fun opensOnHomeWithThreeLetterSizedBoxes() {
        assertEquals(Tab.HOME, vm.tab.value)
        start()
        shot("tab-land-40-home")
        val letter = letterBox()
        val home = listOf("phrases", "spell", "pain").map { bounds("key:home:$it") }
        for (b in home) {
            // As wide as a letter box (the columns line up), and twice as tall: never smaller.
            assertTrue("home ${b.width} vs letter ${letter.width}", near(b.width, letter.width))
            assertTrue("home ${b.height} vs letter ${letter.height}", b.height >= letter.height - 4f)
            assertTrue(near(b.top, home[0].top) && near(b.height, home[0].height))
        }
        // In order, left to right, and the side column is where the letters' is.
        assertTrue(home[0].left < home[1].left && home[1].left < home[2].left)
        assertTrue(near(home[0].left, letter.left))
        rule.onNodeWithTag("key:groupBack").assertIsNotEnabled()
        // Clear all is there, for the message.
        rule.onNodeWithTag("key:groupClear").assertIsNotEnabled()
        vm.type("물")
        settle()
        rule.onNodeWithTag("key:groupClear").assertIsEnabled()
        choose("key:groupClear")
        assertEquals("", vm.message.value.display)
    }

    @Test fun eachHomeBoxOpensItsBoardAndBackComesHome() {
        start()
        choose("key:home:phrases")
        assertEquals(Tab.QUICK, vm.tab.value)
        rule.onNodeWithContentDescription("처음으로 · Home").assertIsDisplayed()
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
        choose("key:home:spell")
        assertEquals(Tab.LETTERS, vm.tab.value)
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
        choose("key:home:pain")
        assertEquals(Tab.PAIN, vm.tab.value)
        rule.onNodeWithTag("pain-big").assertIsDisplayed()
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
        // The 처음 tab is there too.
        vm.setTab(Tab.LISTEN)
        settle()
        choose("tab:처음")
        assertEquals(Tab.HOME, vm.tab.value)
    }

    @Test fun startOnHomeCanBeTurnedOff() {
        fun saved(on: Boolean) = kotlinx.coroutines.runBlocking {
            Store(File(dir, "d.json"), Dispatchers.Unconfined).save(com.andrewjsohn.malpan.data.AppData(settings = com.andrewjsohn.malpan.data.Settings(startOnHome = on)))
        }
        saved(false)
        assertEquals(Tab.LETTERS, newVm().tab.value)
        saved(true)
        assertEquals(Tab.HOME, newVm().tab.value)
    }

    @Test fun frequentPhrasesNarrowDownAndBecomeTheMessage() {
        // Without the 손글씨 box (Settings): every box is for phrases.
        vm.updateSettings { it.copy(quickWriteBox = false) }
        vm.type("물")
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        val nav = vm.quickNav
        val phrases = vm.data.value.settings.quickPhrases
        assertEquals(DefaultPhrases.quick, phrases)
        // Split evenly, in order, into the 6 boxes, each as big as a letter box.
        val sizes = nav.groups.map { it.size }
        assertEquals(6, sizes.size)
        assertTrue("$sizes", sizes.max() - sizes.min() <= 1)
        assertEquals(phrases.map { it.ko }, nav.groups.flatten().map { it.label })
        val letter = letterBox()
        for (i in 0 until 6) {
            val b = bounds(boxTag(nav, i))
            assertTrue("box $i $b vs $letter", near(b.width, letter.width) && near(b.height, letter.height))
        }
        shot("tab-land-41-phrases")
        // A box opens into its phrases, one to a box (here three tall boxes).
        val second = nav.groups[1].map { it.label }
        choose(boxTag(nav, 1))
        assertTrue(nav.deep)
        assertEquals(second, nav.groups.map { it.single().label })
        rule.onNodeWithContentDescription("한 단계 뒤로 · Back a step").assertIsDisplayed()
        shot("tab-land-42-phrases-opened")
        val boxesThen = nav.groups.map { g -> g.map { it.id } }
        // Choosing one replaces the message, and the board is back at its top.
        choose(boxTag(nav, 1))
        assertEquals(second[1], vm.message.value.display)
        assertFalse(nav.deep)
        // ◀뒤로 right after takes it back: the old message and the same boxes come back.
        choose("key:groupBack")
        assertEquals("물", vm.message.value.display)
        assertEquals(boxesThen, nav.groups.map { g -> g.map { it.id } })
        choose(boxTag(nav, 0))
        assertEquals(second[0], vm.message.value.display)
        // The message's undo works too.
        vm.undo()
        assertEquals("물", vm.message.value.display)
        // At the top, ◀뒤로 goes home.
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
    }

    /** The feeling's box: [boxTag] of the box holding it. */
    private fun feelBox(f: Pain.Feeling) = boxTag(vm.painNav, vm.painNav.groups.indexOfFirst { g -> g.any { it.id == "feel:${f.name}" } })

    @Test fun painRegionsAreLetterSizedAndHisLineIsOnePress() {
        vm.updateSettings { it.copy(painDevices = listOf(neckLine)) }
        vm.chooseHome(HomeChoice.PAIN)
        start()
        val nav = vm.painNav
        // (Measured first: coming back to the pain tab starts again with the feelings.)
        val letter = letterBox()
        // First what he feels, then where.
        choose(feelBox(Pain.Feeling.PAIN))
        val regions = nav.groups.map { it.single().id }
        assertEquals(listOf("dev:CENTRAL_LINE:RIGHT", "region:head", "region:front", "region:arms", "region:legs", "region:back"), regions)
        for (i in 0 until 6) {
            val b = bounds(boxTag(nav, i))
            // As wide as a letter box; only the thin feeling line above takes a little height.
            assertTrue("region $i $b vs $letter", near(b.width, letter.width) && b.height >= letter.height - 40f && b.height <= letter.height + 4f)
        }
        shot("tab-land-43-pain-regions")
        // His saved line: one press, straight on to how much, with his own sentence.
        choose(boxTag(nav, 0))
        assertEquals(1, vm.pain.value.step)
        assertEquals(Pain.Where.AtDevice(neckLine), vm.pain.value.where)
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 확인해 주세요.", vm.message.value.display)
        // "No, go back": the regions again.
        vm.painBack()
        settle()
        rule.onNodeWithTag("pain-big").assertIsDisplayed()
        // A region, then a place: two presses.
        choose(boxTag(nav, nav.groups.indexOfFirst { it.single().id == "region:front" }))
        assertTrue(nav.deep)
        rule.onNodeWithTag("pain-strip").assertIsDisplayed()
        assertEquals(listOf("오른쪽 어깨", "가슴", "왼쪽 어깨", "배", "온몸"), nav.groups.map { it.single().label })
        choose(boxTag(nav, 0))
        assertEquals("오른쪽 어깨가 아파요.", vm.message.value.display)
        assertEquals(1, vm.pain.value.step)
    }

    @Test fun headRegionStartsWithTheNeck() {
        vm.chooseHome(HomeChoice.PAIN)
        start()
        val nav = vm.painNav
        choose(feelBox(Pain.Feeling.NUMB))
        // No lines of his own: the full list of lines takes their place.
        assertEquals("region:lines", nav.groups[0].single().id)
        choose(boxTag(nav, 1))
        assertEquals(6, nav.groups.size)
        assertEquals(listOf("오른쪽 목", "목 앞·목구멍", "왼쪽 목"), nav.groups[0].map { it.label })
        // Facing him: his right on the screen's left, said in the strip.
        assertTrue(bounds("strip-left").center.x < bounds("strip-right").center.x)
        shot("tab-land-44-pain-region-neck")
        choose(boxTag(nav, 0))
        assertEquals(listOf("오른쪽 목", "목 앞·목구멍", "왼쪽 목"), nav.groups.map { it.single().label })
        val left = bounds(boxTag(nav, 0))
        val right = bounds(boxTag(nav, 2))
        assertTrue(left.center.x < right.center.x)
        choose(boxTag(nav, 2))
        assertEquals("왼쪽 목이 저려요.", vm.message.value.display)
        // Back a step from how much, and the neck is still open; up twice more to the regions, once more to the
        // feelings, and home.
        vm.painBack()
        settle()
        assertEquals(4, nav.depth)
        choose("key:groupBack")
        choose("key:groupBack")
        assertEquals(2, nav.depth)
        assertEquals(Pain.Feeling.NUMB, vm.pain.value.feeling)
        choose("key:groupBack")
        assertFalse(nav.deep)
        assertEquals(null, vm.pain.value.feeling)
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
    }

    @Test fun regionsAreEvenAndKeepTheirSentences() {
        // Every place in the big boxes makes the same sentence as on the usual board.
        val regions = PainBig.regions(listOf(neckLine, Device(DeviceKind.PERIPHERAL_IV, Side.LEFT)), mirror = false, boxes = 6)
        assertEquals("region:own", regions[0].id)
        for (r in regions) {
            val region = PainBig.regionOf(r) ?: continue
            for (c in region.children) {
                val place = c.data as? PainBig.Box.Place ?: continue
                val ko = Pain.report(place.where, null, null).ko
                assertTrue("${c.label}: $ko", ko.endsWith("아프거나 불편해요.") || ko.endsWith("확인해 주세요.") || ko.endsWith("바꿔 주세요."))
            }
        }
        // The full list stays reachable from his own lines.
        assertTrue(PainBig.regionOf(regions[0])!!.children.last() === PainBig.allLines)
        // Mirror: his left first on the front.
        val mirrored = PainBig.regions(emptyList(), mirror = true, boxes = 6)
        assertEquals("spot:SHOULDER:LEFT", PainBig.regionOf(mirrored.first { it.id == "region:front" })!!.children[0].id)
    }

    @Test fun usualPainPagesWithoutHelperMode() {
        vm.updateSettings { it.withoutHelperMode().copy(keyboard = KeyboardKind.BIG_JAMO, painDevices = listOf(neckLine)) }
        vm.setTab(Tab.PAIN)
        start()
        rule.onNodeWithTag("key:spot:NECK_SIDE:RIGHT").assertIsDisplayed()
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUpright() {
        vm.updateSettings { it.withoutHelperMode().copy(keyboard = KeyboardKind.GROUPS) }
        start()
        shot("70-phone-home")
        val home = listOf("phrases", "spell", "pain").map { bounds("key:home:$it") }
        // One under another, full width, as tall as the letter boxes' rows.
        assertTrue(home[0].top < home[1].top && home[1].top < home[2].top)
        val letter = letterBox()
        assertTrue(home[0].width >= letter.width * 2 - 8f && near(home[0].height, letter.height))
        choose("key:home:phrases")
        shot("71-phone-phrases")
    }

    @Config(qualifiers = "w891dp-h411dp-land-xxxhdpi")
    @Test fun phoneSideways() {
        start()
        shot("72-phone-land-home")
        choose("key:home:pain")
        shot("73a-phone-land-pain-feelings")
        choose(feelBox(Pain.Feeling.ITCHY))
        shot("73-phone-land-pain-regions")
    }

    /** Five boxes with one under the message: the last home box goes there, the same size as the letters' one. */
    @Test fun fiveBoxesWithOneUnderTheMessage() {
        vm.updateSettings { it.copy(groupBoxes = 5, groupPanelBox = true, painDevices = listOf(neckLine)) }
        start()
        shot("tab-land-45-home-five-boxes")
        rule.onNodeWithTag("panel-box").assertIsDisplayed()
        val pain = bounds("key:home:pain")
        val phrases = bounds("key:home:phrases")
        assertTrue(pain.left < phrases.left)
        choose("key:home:pain")
        assertEquals(Tab.PAIN, vm.tab.value)
        shot("tab-land-46a-pain-feelings-five-boxes")
        choose(feelBox(Pain.Feeling.PAIN))
        // Five regions in five boxes, one to a box (arms and legs share a region), the last box under the message.
        val nav = vm.painNav
        assertEquals(listOf("dev:CENTRAL_LINE:RIGHT", "region:head", "region:front", "region:limbs", "region:back"), nav.groups.map { it.single().id })
        shot("tab-land-46-pain-five-boxes")
        // His saved line is still one press.
        choose(boxTag(nav, 0))
        assertEquals(Pain.Where.AtDevice(neckLine), vm.pain.value.where)
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 확인해 주세요.", vm.message.value.display)
    }

    @Test fun regionsFitTheBoxes() {
        for (boxes in listOf(4, 5, 6, 8)) for (devices in listOf(emptyList(), listOf(neckLine), listOf(neckLine, Device(DeviceKind.PERIPHERAL_IV, Side.LEFT)))) {
            val regions = PainBig.regions(devices, mirror = false, boxes = boxes)
            assertTrue("$boxes boxes, ${devices.size} lines: ${regions.map { it.id }}", regions.size <= boxes)
            if (devices.size == 1) assertEquals("dev:CENTRAL_LINE:RIGHT", regions[0].id)
            if (devices.isEmpty()) assertEquals("region:lines", regions[0].id)
            // Every place is still reachable (through nested regions too).
            fun places(items: List<com.andrewjsohn.malpan.gaze.LookItem>): List<String> = items.flatMap { i ->
                PainBig.regionOf(i)?.let { places(it.children) } ?: listOf(i.id)
            }
            // (관·줄 전체 joins his own line only when there is a spare box, as before.)
            assertEquals(places(PainBig.regions(devices, false, 6)).toSet() - "region:lines", places(regions).toSet() - "region:lines")
        }
        // Five boxes: arms and legs in one region, both sides of each.
        val limbs = PainBig.regions(emptyList(), false, 5).first { it.id == "region:limbs" }
        assertEquals(listOf("spot:ARM_HAND:RIGHT", "spot:ARM_HAND:LEFT", "spot:LEG_FOOT:RIGHT", "spot:LEG_FOOT:LEFT"), PainBig.regionOf(limbs)!!.children.map { it.id })
        // Four boxes: the chest and the back share one region, which opens into the two.
        val trunk = PainBig.regions(listOf(neckLine), false, 4).first { it.id == "region:trunk" }
        assertEquals(listOf("region:front", "region:back"), PainBig.regionOf(trunk)!!.children.map { it.id })
    }

    @Test fun pickingThePhraseThatIsAlreadyTheMessageTakesNothingBack() {
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        val nav = vm.quickNav
        val first = DefaultPhrases.quick[0].ko
        vm.type("물")
        vm.setText(first) // e.g. from the 문장 tab: "물", then the phrase
        val box = nav.groups.indexOfFirst { g -> g.any { it.label == first } }
        choose(boxTag(nav, box))
        choose(boxTag(nav, nav.groups.indexOfFirst { it.single().label == first }))
        assertEquals(first, vm.message.value.display)
        // ◀뒤로 brings back the boxes, but leaves the message alone (the pick changed nothing).
        choose("key:groupBack")
        assertEquals(first, vm.message.value.display)
        assertTrue(nav.deep)
    }

    @Test fun emptyFrequentPhrasesSaySo() {
        vm.updateSettings { it.copy(quickPhrases = emptyList()) }
        vm.chooseHome(HomeChoice.PHRASES)
        start()
        rule.onNodeWithTag("key:quick:empty").assertIsDisplayed().assertIsNotEnabled()
        val box = bounds("key:quick:empty")
        val back = bounds("key:groupBack")
        // The note fills the grid; the side column keeps its usual narrow width.
        assertTrue("$box vs $back", box.width > back.width * 3)
        shot("tab-land-47-phrases-empty")
        choose("key:groupBack")
        assertEquals(Tab.HOME, vm.tab.value)
    }

    @Test fun curatingTheFrequentPhrases() {
        val first = DefaultPhrases.quick[0]
        vm.addQuick(Phrase("  안경 주세요 ", "My glasses, please."))
        assertEquals(Phrase("안경 주세요", "My glasses, please."), vm.data.value.settings.quickPhrases.last())
        // No duplicates.
        vm.addQuick(Phrase("안경 주세요"))
        assertEquals(DefaultPhrases.quick.size + 1, vm.data.value.settings.quickPhrases.size)
        vm.moveQuick(0, 1)
        assertEquals(first, vm.data.value.settings.quickPhrases[1])
        vm.moveQuick(0, -1) // nothing above the first
        assertEquals(first, vm.data.value.settings.quickPhrases[1])
        vm.editQuick(1, Phrase("물 좀 주세요", "Some water, please."))
        assertEquals("물 좀 주세요", vm.data.value.settings.quickPhrases[1].ko)
        vm.deleteQuick(1)
        assertTrue(vm.data.value.settings.quickPhrases.none { it.ko.startsWith("물") })
        // The message as it is now.
        vm.setText("휠체어 타고 싶어요")
        vm.addMessageToQuick()
        assertEquals("휠체어 타고 싶어요", vm.data.value.settings.quickPhrases.last().ko)
        // ☆ 저장 saves to 내 문장 only; the frequent phrases stay as the family curated them.
        vm.setText("창문 열어 주세요")
        vm.saveMessage()
        assertEquals("휠체어 타고 싶어요", vm.data.value.settings.quickPhrases.last().ko)
        // The board follows the list, from its top.
        assertEquals(vm.data.value.settings.quickPhrases.map { it.ko }, vm.quickNav.items.map { it.label })
        vm.resetQuick()
        assertEquals(DefaultPhrases.quick, vm.data.value.settings.quickPhrases)
    }

    @Test fun olderSavedDataGetsTheNewDefaults() {
        val f = File(dir, "old.json")
        f.writeText("""{"settings":{"keyboard":"GROUPS","groupBoxes":5},"history":[{"ko":"물 주세요","en":"Water, please."}]}""")
        val d = Store(f, Dispatchers.Unconfined).loadBlocking()
        assertEquals(5, d.settings.groupBoxes)
        assertEquals(DefaultPhrases.quick, d.settings.quickPhrases)
        assertTrue(d.settings.startOnHome && d.settings.painBigBoxes)
        // And a list he changed is kept.
        val mine = d.copy(settings = d.settings.copy(quickPhrases = listOf(Phrase("가래 빼 주세요")), startOnHome = false))
        kotlinx.coroutines.runBlocking { Store(f, Dispatchers.Unconfined).save(mine) }
        val back = Store(f, Dispatchers.Unconfined).loadBlocking()
        assertEquals(listOf(Phrase("가래 빼 주세요")), back.settings.quickPhrases)
        assertFalse(back.settings.startOnHome)
    }
}
