package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.test.TouchInjectionScope
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performScrollTo
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Pain.Device
import com.andrewjsohn.malpan.data.Pain.DeviceKind
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Pain.Where
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.ScreenOrientation
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.andrewjsohn.malpan.ui.PainPage
import com.andrewjsohn.malpan.ui.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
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
 * The pain board in the whole app, on a Pixel Tablet sideways (1280 × 800 dp) and on phones: key sizes, which of
 * his sides is on which side of the screen, pointing for him, scanning. Screens go to build/shots/.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class PainBoardTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel
    private val neckLine = Device(DeviceKind.CENTRAL_LINE, Side.RIGHT, addedAt = 1L)

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk())
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun start(devices: List<Device> = listOf(neckLine)) {
        vm.updateSettings { it.copy(painDevices = devices) }
        vm.setTab(Tab.PAIN)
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

    private fun bounds(tag: String): Rect = rule.onNodeWithTag(tag).fetchSemanticsNode().boundsInRoot

    /** Size of a key in dp. */
    private fun dp(tag: String): Pair<Float, Float> {
        val b = bounds(tag)
        val d = rule.density.density
        return b.width / d to b.height / d
    }

    private fun touch(tag: String, block: TouchInjectionScope.() -> Unit) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag(tag).performTouchInput(block)
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(50)
    }

    /** Puts a finger on [from], slides it to [to] and lifts it there. */
    private fun slide(from: String, to: String) {
        val a = bounds(from)
        val b = bounds(to)
        touch(from) { down(center) }
        rule.mainClock.advanceTimeBy(100)
        touch(from) { moveTo(Offset(b.center.x - a.left, b.center.y - a.top)) }
        rule.mainClock.advanceTimeBy(100)
        touch(from) { up() }
        settle()
    }

    private val bodyKeys = listOf(
        "spot:NECK_SIDE:RIGHT", "spot:THROAT", "spot:NECK_SIDE:LEFT", "spot:SHOULDER:RIGHT", "spot:CHEST", "spot:SHOULDER:LEFT",
        "spot:ARM_HAND:RIGHT", "spot:BELLY", "spot:ARM_HAND:LEFT", "spot:LEG_FOOT:RIGHT", "spot:WHOLE", "spot:LEG_FOOT:LEFT",
    )

    @Test fun tabletKeysAreBig() {
        start()
        for (k in bodyKeys) {
            val (w, h) = dp("key:$k")
            assertTrue("$k is $w × $h dp", h >= 90f && w >= 200f)
        }
        val (_, h) = dp("key:dev:CENTRAL_LINE:RIGHT")
        assertTrue("shortcut $h dp tall", h >= 120f)
    }

    @Test fun hisSidesOnTheScreen() {
        start()
        fun x(tag: String) = bounds("key:$tag").center.x
        // Facing him: his right is on the screen's left.
        assertTrue(x("spot:NECK_SIDE:RIGHT") < x("spot:NECK_SIDE:LEFT"))
        assertTrue(bounds("strip-left").center.x < bounds("strip-right").center.x)
        // From behind: his right is on the screen's right.
        vm.painPage(PainPage.BACK)
        settle()
        assertTrue(x("spot:UPPER_BACK:RIGHT") > x("spot:UPPER_BACK:LEFT"))
        assertTrue(x("spot:HEEL:RIGHT") > x("spot:HEEL:LEFT"))
        // Mirror: front and head are swapped too.
        vm.updateSettings { it.copy(bodyMirror = true) }
        vm.painPage(PainPage.FRONT)
        settle()
        assertTrue(x("spot:NECK_SIDE:RIGHT") > x("spot:NECK_SIDE:LEFT"))
        vm.painPage(PainPage.HEAD)
        settle()
        assertTrue(x("spot:EYE:RIGHT") > x("spot:EYE:LEFT"))
    }

    @Test fun everyPageOnTheTablet() {
        start()
        shot("tab-land-30-pain-front")
        vm.painPage(PainPage.BACK)
        shot("tab-land-31-pain-back")
        vm.painPage(PainPage.HEAD)
        shot("tab-land-32-pain-head")
        vm.painPage(PainPage.DEVICES)
        shot("tab-land-33-pain-lines")
        vm.painPickDevice(DeviceKind.ARTERIAL)
        shot("tab-land-34-pain-side")
        assertEquals(PainPage.DEVICE_SIDE, vm.pain.value.page)
        vm.painReset()
        vm.updateSettings { it.withHelperMode() }
        vm.setTab(Tab.PAIN)
        vm.painWhere(Where.AtDevice(neckLine))
        shot("tab-land-35-pain-howmuch")
        rule.onNodeWithTag("pain-readback").assertIsDisplayed()
        vm.painLevel(6)
        shot("tab-land-36-pain-kind")
        // No English: Korean only, in the strip and under the keys.
        vm.updateSettings { it.copy(showEnglish = false) }
        vm.painPage(PainPage.FRONT)
        shot("tab-land-37-pain-front-no-english")
    }

    @Test fun darkWithAPressedKeyAndAScannedRow() {
        vm.updateSettings { it.copy(dark = true) }
        start()
        touch("key:spot:SHOULDER:LEFT") { down(center) }
        shot("tab-land-38-pain-dark-pressed")
        touch("key:spot:SHOULDER:LEFT") { up() }
        settle()
        vm.painReset()
        vm.updateSettings { it.copy(scan = ScanMode.STEP, dark = false) }
        settle()
        shot("tab-land-39-pain-scan")
    }

    @Test fun emptyListOpensAllLines() {
        start(devices = emptyList())
        touch("key:lines") { down(center) }
        touch("key:lines") { up() }
        settle()
        assertEquals(PainPage.DEVICES, vm.pain.value.page)
    }

    @Test fun settingsSectionForHisLines() {
        start(devices = emptyList())
        vm.open(Overlay.SETTINGS)
        settle()
        rule.onNodeWithTag("add-neck-line").performScrollTo().performClick()
        settle()
        assertEquals(listOf(DeviceKind.CENTRAL_LINE to Side.RIGHT), vm.settings.painDevices.map { it.kind to it.side })
    }

    /** Helper mode on a phone sideways: slide from 오른쪽 목 up to his line and lift; then across the neck row. */
    @Config(qualifiers = "w891dp-h411dp-land-xxxhdpi")
    @Test fun pointingForHimOnAPhone() {
        vm.updateSettings { it.withHelperMode() }
        start()
        slide("key:spot:NECK_SIDE:RIGHT", "key:dev:CENTRAL_LINE:RIGHT")
        assertEquals(1, vm.pain.value.step)
        assertEquals(Where.AtDevice(neckLine), vm.pain.value.where)
        rule.onNodeWithTag("pain-readback").assertIsDisplayed()
        shot("60-land-pain-howmuch")
        vm.painBack()
        settle()
        slide("key:spot:NECK_SIDE:RIGHT", "key:spot:NECK_SIDE:LEFT")
        assertEquals(Where.Body(Pain.Place(Pain.Spot.NECK_SIDE, Side.LEFT)), vm.pain.value.where)
    }

    @Config(qualifiers = "w915dp-h412dp-land-xxhdpi")
    @Test fun phoneSidewaysSplitsTheFront() {
        vm.updateSettings { it.copy(orientation = ScreenOrientation.LANDSCAPE) }
        start()
        rule.onNodeWithTag("key:down").assertIsDisplayed()
        for (k in bodyKeys.take(6)) assertTrue(k, dp("key:$k").second >= 56f)
        shot("61-land-pain-front")
        vm.painPage(PainPage.LOWER)
        settle()
        for (k in bodyKeys.drop(6)) assertTrue(k, dp("key:$k").second >= 56f)
        shot("62-land-pain-lower")
    }

    @Config(qualifiers = "w412dp-h915dp-port-xxhdpi")
    @Test fun phoneUpright() {
        start()
        for (k in bodyKeys) assertTrue("$k ${dp("key:$k")}", dp("key:$k").second >= 60f)
        shot("63-pain-phone-front")
        vm.painWhere(Where.AtDevice(neckLine))
        shot("64-pain-phone-howmuch")
    }

    /** Scanning with one line of his own: the first pick is his line (its row has one key). */
    @Test fun scanningPicksHisLineFirst() {
        vm.updateSettings { it.copy(scan = ScanMode.STEP) }
        start()
        settle()
        vm.signal()
        settle()
        assertEquals(Where.AtDevice(neckLine), vm.pain.value.where)
    }
}
