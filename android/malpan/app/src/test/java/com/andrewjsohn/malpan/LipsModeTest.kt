package com.andrewjsohn.malpan

import android.app.Application
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Paint
import android.graphics.RectF
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.assertCountEquals
import androidx.compose.ui.test.assertTextContains
import androidx.compose.ui.test.onAllNodesWithTag
import androidx.compose.ui.test.onAllNodesWithText
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performSemanticsAction
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleOwner
import androidx.lifecycle.LifecycleRegistry
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.lips.LipCodec
import com.andrewjsohn.malpan.lips.LipFrame
import com.andrewjsohn.malpan.lips.LipSource
import com.andrewjsohn.malpan.lips.LocalLipSource
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.andrewjsohn.malpan.ui.Tab
import com.github.takahirom.roborazzi.captureRoboImage
import com.github.takahirom.roborazzi.captureScreenRoboImage
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File
import kotlin.random.Random

/** A stand-in front camera: the test sends mouth numbers and drawn mouth pictures. */
class FakeLips : LipSource {
    private val flow = MutableSharedFlow<LipFrame>(extraBufferCapacity = 1024)
    override val frames: SharedFlow<LipFrame> = flow
    override val error: StateFlow<String?> = MutableStateFlow(null)
    override val needsCameraPermission = false
    var started = 0
    var stopped = 0
    var t = 0L

    override fun start(owner: LifecycleOwner, rotation: Int) { started++ }
    override fun stop() { stopped++ }

    fun send(features: FloatArray?, open: Float = 0.2f) {
        flow.tryEmit(LipFrame(t, features, if (features == null) face() else mouth(open)))
        t += 33
    }

    companion object {
        /** A drawn mouth, [open] 0 (shut) to 1 (wide open). */
        fun mouth(open: Float): ImageBitmap {
            val b = Bitmap.createBitmap(250, 150, Bitmap.Config.RGB_565)
            val c = Canvas(b)
            c.drawColor(0xFFE0B49A.toInt())
            val p = Paint(Paint.ANTI_ALIAS_FLAG)
            p.color = 0xFFB5525A.toInt()
            c.drawOval(RectF(55f, 75f - 18 - open * 25, 195f, 75f + 18 + open * 25), p)
            p.color = 0xFF3A1014.toInt()
            c.drawOval(RectF(75f, 75f - 3 - open * 20, 175f, 75f + 3 + open * 20), p)
            p.color = 0xFFF5F0E6.toInt()
            if (open > 0.15f) c.drawRect(RectF(95f, 75f - 3 - open * 20, 155f, 75f - open * 12), p)
            p.color = 0x55000000
            c.drawCircle(125f, 22f, 12f, p) // nose tip shadow
            return b.asImageBitmap()
        }

        /** The whole view with no face in it (a pillow and the bed rail). */
        fun face(): ImageBitmap {
            val b = Bitmap.createBitmap(250, 150, Bitmap.Config.RGB_565)
            val c = Canvas(b)
            c.drawColor(0xFFD8DCE0.toInt())
            val p = Paint()
            p.color = 0xFFF4F4F4.toInt()
            c.drawRect(RectF(20f, 30f, 170f, 120f), p)
            p.color = 0xFF8A9099.toInt()
            c.drawRect(RectF(0f, 130f, 250f, 140f), p)
            return b.asImageBitmap()
        }
    }
}

/** 입모양 mode in the whole app, on a Pixel Tablet held sideways (and a phone), with a fake camera. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
class LipsModeTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel
    private val lips = FakeLips()
    private val rnd = Random(30)

    /** A lifecycle the test can send to the background. */
    private class Owner : LifecycleOwner {
        val registry = LifecycleRegistry.createUnsafe(this).also { it.currentState = Lifecycle.State.RESUMED }
        override val lifecycle: Lifecycle get() = registry
    }

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk())
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/shots/$name.png")
    private fun idle() = rule.waitForIdle()
    private fun tap(tag: String) { rule.onNodeWithTag(tag).performSemanticsAction(SemanticsActions.OnClick); idle() }

    private fun open(owner: Owner? = null) {
        rule.setContent {
            CompositionLocalProvider(LocalLipSource provides { lips }) {
                if (owner != null) CompositionLocalProvider(androidx.lifecycle.compose.LocalLifecycleOwner provides owner) { MalpanApp(vm) }
                else MalpanApp(vm)
            }
        }
        idle()
        tap("tab:입모양")
        assertEquals(Overlay.LIPS, vm.overlay.value)
    }

    private fun still(frames: Int) = repeat(frames) { lips.send(LipSynth.still(rnd), 0.05f) }
    private fun mouth(p: Int, ms: Long) {
        for ((i, f) in LipSynth.phrase(p, ms, rnd).withIndex()) lips.send(f, (i % 6) / 6f)
    }

    private fun teach(vararg phrases: Pair<String, String>) {
        phrases.forEachIndexed { p, (ko, en) ->
            repeat(2) { vm.addLipTake(ko, en, LipCodec.encode(LipSynth.take(p, 1000L + it * 300, rnd))) }
        }
    }

    @Test fun mouthViewReplayAndNoFace() {
        vm.setTab(Tab.HOME)
        rule.setContent { CompositionLocalProvider(LocalLipSource provides { lips }) { MalpanApp(vm) } }
        idle()
        // The 입모양 button sits on the rail with the tabs (on by default).
        rule.onNodeWithTag("tab:입모양").assertIsDisplayed()
        shot("lips-01-rail")
        tap("tab:입모양")
        assertEquals(1, lips.started)
        still(10); mouth(1, 1500); idle()
        rule.onNodeWithTag("lips-view").assertIsDisplayed()
        shot("lips-02-watch-live")

        // The replay runs on every frame: the clock is moved by hand meanwhile.
        rule.mainClock.autoAdvance = false
        tap("lips-replay")
        rule.mainClock.advanceTimeBy(700); idle()
        rule.onNodeWithTag("lips-badge").assertIsDisplayed()
        shot("lips-03-watch-replay")
        tap("lips-speed:0.25")
        // Paused where the replay is.
        tap("lips-freeze")
        // Paused on one picture: step back and forward.
        tap("lips-prev"); tap("lips-prev"); tap("lips-next")
        shot("lips-04-watch-paused")
        tap("lips-live")
        rule.mainClock.autoAdvance = true

        // His face leaves the picture: the hint shows over the whole view.
        repeat(5) { lips.send(null) }; idle()
        rule.onNodeWithTag("lips-no-face").assertIsDisplayed()
        shot("lips-05-no-face")

        tap("lips-mirror")
        assertTrue(!vm.settings.lipMirror)
        tap("lips-close")
        assertEquals(1, lips.stopped)
    }

    @Test fun teachPhrases() {
        open()
        tap("lips-mode:TEACH")
        tap("lips-pick")
        shot("lips-06-teach-pick")
        rule.onNodeWithTag("lips-candidate:물 주세요").performSemanticsAction(SemanticsActions.OnClick); idle()
        rule.onNodeWithTag("lips-teaching").assertIsDisplayed()
        // He mouths it twice; each take is captured on its own and saved.
        repeat(2) {
            tap("lips-record")
            still(15); mouth(0, 1200); still(40); idle()
        }
        assertEquals(2, vm.data.value.lipPhrases.single().takes.size)
        // A second phrase, and a third with one take.
        rule.onNodeWithTag("lips-pick").performSemanticsAction(SemanticsActions.OnClick); idle()
        rule.onNodeWithTag("lips-candidate:추워요").performSemanticsAction(SemanticsActions.OnClick); idle()
        repeat(2) { tap("lips-record"); still(15); mouth(1, 1300); still(40); idle() }
        rule.onNodeWithTag("lips-pick").performSemanticsAction(SemanticsActions.OnClick); idle()
        rule.onNodeWithTag("lips-candidate:가래 빼 주세요").performSemanticsAction(SemanticsActions.OnClick); idle()
        tap("lips-record"); still(15); mouth(2, 1100); still(40); idle()
        assertEquals(listOf(2, 2, 1), vm.data.value.lipPhrases.map { it.takes.size })
        // A recording that is only a twitch is refused.
        tap("lips-record")
        still(15); repeat(3) { lips.send(FloatArray(LipSynth.SIZE) { 0.8f }) }; still(40); idle()
        assertEquals(listOf(2, 2, 1), vm.data.value.lipPhrases.map { it.takes.size })
        tap("lips-check")
        rule.waitUntil(5000) { rule.onAllNodesWithTag("lips-accuracy").fetchSemanticsNodes().isNotEmpty() }
        idle()
        shot("lips-07-teach")
        // Deleting a take and a phrase asks first; no camera frames arrive meanwhile, and the list still follows.
        tap("lips-take:추워요:0")
        captureScreenRoboImage("build/shots/lips-16-delete-take-ask.png")
        rule.onNodeWithText("취소 · Cancel").performClick(); idle()
        assertEquals(2, vm.data.value.lipPhrases[1].takes.size)
        tap("lips-take:추워요:0")
        rule.onNodeWithTag("lips-delete-ok").performClick(); idle()
        assertEquals(1, vm.data.value.lipPhrases[1].takes.size)
        rule.onAllNodesWithTag("lips-take:추워요:1").assertCountEquals(0)
        tap("lips-delete:가래 빼 주세요")
        assertEquals(3, vm.data.value.lipPhrases.size)
        rule.onNodeWithTag("lips-delete-ok").performClick(); idle()
        assertEquals(listOf("물 주세요", "추워요"), vm.data.value.lipPhrases.map { it.ko })
        rule.onAllNodesWithTag("lips-phrase:가래 빼 주세요").assertCountEquals(0)
        rule.onNodeWithTag("lips-taught").assertTextContains("가르친 문장 2개", substring = true)
    }

    /** Taught once each: reading works, says recording more helps, and never claims 확실 for a forced choice. */
    @Test fun readWithOneTakeEach() {
        listOf("물 주세요", "추워요", "가래 빼 주세요").forEachIndexed { p, ko -> vm.addLipTake(ko, "", LipCodec.encode(LipSynth.take(p, 1200, rnd))) }
        open()
        tap("lips-mode:READ")
        rule.onNodeWithTag("lips-few-takes").assertIsDisplayed()
        still(15); mouth(1, 1200); still(40); idle()
        rule.onNodeWithTag("lips-results").assertIsDisplayed()
        rule.onAllNodesWithText("확실", substring = true).assertCountEquals(0)
    }

    @Test fun readNeedsTwoPhrases() {
        teach("물 주세요" to "Water, please.")
        open()
        tap("lips-mode:READ")
        rule.onNodeWithTag("lips-go-teach").assertIsDisplayed()
        shot("lips-08-read-not-enough")
    }

    @Test fun readAndChoose() {
        vm.setText("안녕")
        teach("물 주세요" to "Water, please.", "추워요" to "I'm cold.", "가래 빼 주세요" to "Please suction me.", "자세 바꿔 주세요" to "Please change my position.")
        open()
        tap("lips-mode:READ")
        rule.onNodeWithTag("lips-listening").assertIsDisplayed()
        still(15); mouth(2, 1200); idle()
        shot("lips-09-read-watching")
        still(40); idle()
        rule.onNodeWithTag("lips-results").assertIsDisplayed()
        shot("lips-10-read-results")
        // Choosing the first guess puts it in the message; undo brings the old message back.
        tap("key:lips-result:0")
        assertEquals("가래 빼 주세요", vm.message.value.display)
        rule.onNodeWithTag("lips-listening").assertIsDisplayed()
        vm.undo()
        assertEquals("안녕", vm.message.value.display)
    }

    /** The camera is let go in the background and taken again on return. */
    @Test fun cameraStopsInTheBackground() {
        val owner = Owner()
        open(owner)
        assertEquals(1, lips.started)
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.CREATED }
        idle()
        assertEquals("started ${lips.started}, stopped ${lips.stopped}", 1, lips.stopped)
        rule.runOnIdle { owner.registry.currentState = Lifecycle.State.RESUMED }
        idle()
        assertEquals("started ${lips.started}, stopped ${lips.stopped}", 2, lips.started)
        vm.close(); idle()
        assertEquals("started ${lips.started}, stopped ${lips.stopped}", 2, lips.stopped)
    }

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUpright() {
        vm.setTab(Tab.HOME)
        teach("물 주세요" to "Water, please.", "추워요" to "I'm cold.", "가래 빼 주세요" to "Please suction me.")
        rule.setContent { CompositionLocalProvider(LocalLipSource provides { lips }) { MalpanApp(vm) } }
        idle()
        // Upright, 입모양 is in the tab bar along the bottom too.
        rule.onNodeWithTag("tab:입모양").assertIsDisplayed()
        shot("lips-11-phone-tabbar")
        tap("tab:입모양")
        still(10); mouth(1, 900); idle()
        shot("lips-12-phone-watch")
        tap("lips-mode:TEACH")
        tap("lips-teach:추워요")
        shot("lips-13-phone-teach")
        tap("lips-mode:READ")
        still(15); mouth(0, 1200); still(40); idle()
        rule.onNodeWithTag("lips-results").assertIsDisplayed()
        shot("lips-14-phone-read-results")
    }

    /** Upright with both camera buttons (눈 and 입모양): nine tabs along the bottom, every label still whole. */
    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun phoneUprightWithLook() {
        vm.updateSettings { it.copy(lookButton = true) }
        vm.setTab(Tab.HOME)
        rule.setContent { CompositionLocalProvider(LocalLipSource provides { lips }) { MalpanApp(vm) } }
        idle()
        for (t in listOf("처음", "글자", "쓰기", "문장", "아픔·불편", "듣기", "눈", "입모양", "설정")) rule.onNodeWithTag("tab:$t").assertIsDisplayed()
        shot("lips-17-phone-tabbar-with-look")
    }

    @Config(qualifiers = "w891dp-h411dp-land-xxxhdpi")
    @Test fun phoneSidewaysRail() {
        vm.updateSettings { it.copy(lookButton = true) }
        vm.setTab(Tab.HOME)
        rule.setContent { CompositionLocalProvider(LocalLipSource provides { lips }) { MalpanApp(vm) } }
        idle()
        rule.onNodeWithTag("tab:입모양").assertIsDisplayed()
        rule.onNodeWithTag("tab:설정").assertIsDisplayed()
        shot("lips-15-phone-rail-with-look")
    }
}
