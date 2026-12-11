package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.requiredSize
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.assert
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.hasText
import androidx.compose.ui.test.performTextInput
import androidx.compose.ui.unit.dp
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.KeyPreview
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.ScreenOrientation
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.hangul.Message
import com.andrewjsohn.malpan.ui.JamoPage
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.andrewjsohn.malpan.ui.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import androidx.compose.ui.semantics.SemanticsProperties
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import java.util.Locale

/**
 * Helper pointing mode, on the whole app: the sideways layout on a Pixel 6 Pro (891 × 411 dp), the big preview of
 * the key under the finger, and saying that key aloud. Screens go to build/shots/ for a visual check.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xxxhdpi")
class HelperModeTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var voice: FakeVoice
    private lateinit var vm: MainViewModel

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        voice = FakeVoice()
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), voice, FakeMachine(), FakeInk()).apply { setTab(com.andrewjsohn.malpan.ui.Tab.LETTERS) }
        vm.updateSettings {
            it.copy(orientation = ScreenOrientation.LANDSCAPE, keyboard = KeyboardKind.BIG_JAMO, keyPreview = KeyPreview.NEAR_FINGER)
        }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun start(typed: String = "ㅁㅜㄹ ㅈㅜ") {
        typed.forEach { if (it == ' ') vm.space() else vm.typeJamo(it) }
        rule.mainClock.autoAdvance = false
        rule.setContent { MalpanApp(vm) }
        rule.mainClock.advanceTimeBy(600)
    }

    /**
     * Sends touch input and lets it be handled. (With the test clock paused, an injected touch is only delivered on
     * a later frame, so the clock runs on its own just while the touch goes in.)
     */
    private fun touch(tag: String, block: androidx.compose.ui.test.TouchInjectionScope.() -> Unit) {
        rule.mainClock.autoAdvance = true
        rule.onNodeWithTag(tag).performTouchInput(block)
        rule.waitForIdle()
        rule.mainClock.autoAdvance = false
        rule.mainClock.advanceTimeBy(50)
    }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/shots/$name.png")

    @Test fun pointingShowsTheKeyBigAndLiftingTypesIt() {
        start()
        vm.setJamoPage(JamoPage.CONSONANTS)
        rule.mainClock.advanceTimeBy(100)
        touch("key:jㅅ") { down(center) }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("key-preview").assertIsDisplayed()
        shot("20-land-pointing")

        // Sliding to another key moves the preview with it; nothing is typed yet.
        touch("key:jㄹ") { moveTo(center) }
        rule.mainClock.advanceTimeBy(100)
        shot("21-land-pointing-top-row")
        assertEquals("물 주", vm.message.value.display)

        // Lifting chooses the key, and the preview goes away.
        touch("key:jㄹ") { up() }
        rule.mainClock.advanceTimeBy(400)
        assertEquals("물 줄", vm.message.value.display)
        rule.onNodeWithTag("key-preview").assertDoesNotExist()
    }

    @Test fun previewOverTheMessage() {
        vm.updateSettings { it.copy(keyPreview = KeyPreview.MESSAGE_AREA) }
        start("ㅁㅜㄹ ㅈ")
        vm.setJamoPage(JamoPage.VOWELS)
        rule.mainClock.advanceTimeBy(100)
        touch("key:jㅜ") { down(center) }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("key-preview").assertIsDisplayed()
        shot("22-land-preview-message-area")
        touch("key:jㅜ") { up() }
    }

    @Test fun thePointedKeyIsSaid() {
        vm.updateSettings { it.copy(speakPointed = true) }
        start("")
        vm.setJamoPage(JamoPage.CONSONANTS)
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("key:jㄴ").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(60)
        rule.onNodeWithTag("key:jㄷ").performTouchInput { moveTo(center) } // slid past ㄴ quickly: not said
        rule.mainClock.advanceTimeBy(400)
        assertEquals(listOf("ㄷ" to Locale.KOREAN), voice.spoken)
        rule.onNodeWithTag("key:jㄷ").performTouchInput { up() }
        rule.mainClock.advanceTimeBy(400)
        assertEquals("ㄷ", vm.message.value.display)
    }

    @Test fun aChosenKeyIsNotReadOverWhatItStarted() {
        // "Touches" mode with reading the pointed key on: pressing 말하기 speaks the message, and the label
        // "말하기" must not then be read over it while the finger stays down.
        vm.updateSettings { it.copy(speakPointed = true, selectOn = com.andrewjsohn.malpan.data.SelectOn.PRESS) }
        start()
        rule.onNodeWithTag("key:speak").performTouchInput { down(center) }
        rule.mainClock.advanceTimeBy(600)
        assertTrue(voice.spoken.toString(), voice.spoken.none { it.first == "말하기" })
        rule.onNodeWithTag("key-preview").assertDoesNotExist()
        rule.onNodeWithTag("key:speak").performTouchInput { up() }
    }

    @Test fun turningThePhoneKeepsWhatWasTypedAndGivesBiggerKeys() {
        var upright by mutableStateOf(true)
        vm.setTab(Tab.LISTEN)
        rule.setContent {
            Box(Modifier.requiredSize(if (upright) 411.dp else 891.dp, if (upright) 891.dp else 411.dp)) { MalpanApp(vm) }
        }
        rule.onNodeWithTag("listen-type").performTextInput("Where")
        rule.waitForIdle()
        upright = false
        rule.waitForIdle()
        assertEquals("Where", rule.onNodeWithTag("listen-type").fetchSemanticsNode().config[SemanticsProperties.EditableText].text)

        // The letters: each key is bigger sideways than upright.
        fun keyArea(): Float = rule.onNodeWithTag("key:jㄱ").fetchSemanticsNode().size.let { it.width.toFloat() * it.height }
        vm.setTab(Tab.LETTERS)
        vm.setJamoPage(JamoPage.CONSONANTS)
        rule.waitForIdle()
        val sideways = keyArea()
        upright = true
        rule.waitForIdle()
        val uprightArea = keyArea()
        assertTrue("sideways $sideways vs upright $uprightArea", sideways > uprightArea)
    }

    @Test fun cheonjiinSideways() {
        vm.updateSettings { it.copy(keyboard = KeyboardKind.CHEONJIIN) }
        start("")
        vm.cjConsonant(0); vm.cjStroke('ㅣ')
        rule.mainClock.advanceTimeBy(100)
        touch("key:sㆍ") { down(center) }
        shot("23-land-cheonjiin")
        touch("key:sㆍ") { up() }
        rule.mainClock.advanceTimeBy(400)
        assertEquals("가", vm.message.value.display)
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun uprightPointing() {
        vm.updateSettings { it.copy(orientation = ScreenOrientation.PORTRAIT) }
        start()
        vm.setJamoPage(JamoPage.CONSONANTS)
        rule.mainClock.advanceTimeBy(100)
        touch("key:jㅈ") { down(center) }
        rule.mainClock.advanceTimeBy(100)
        rule.onNodeWithTag("key-preview").assertIsDisplayed()
        shot("31-upright-pointing")
        touch("key:jㄱ") { moveTo(center) }
        rule.mainClock.advanceTimeBy(100)
        shot("32-upright-pointing-top-row")
        touch("key:jㄱ") { up() }
    }

    @Test fun everyScreenSideways() {
        start()
        val tabs = listOf(Tab.DRAW to "24-land-draw", Tab.PHRASES to "25-land-phrases", Tab.PAIN to "26-land-pain", Tab.LISTEN to "27-land-listen")
        for ((tab, name) in tabs) {
            vm.setTab(tab)
            rule.mainClock.advanceTimeBy(300)
            shot(name)
        }
        vm.setTab(Tab.LETTERS)
        vm.open(Overlay.EDIT)
        rule.mainClock.advanceTimeBy(300)
        shot("28-land-edit")
        vm.open(Overlay.SHOW)
        rule.mainClock.advanceTimeBy(300)
        shot("29-land-show")
        vm.open(Overlay.SETTINGS)
        rule.mainClock.advanceTimeBy(300)
        shot("30-land-settings")
        assertTrue(true)
    }
}
