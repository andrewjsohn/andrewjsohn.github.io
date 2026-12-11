package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.test.assertIsDisplayed
import androidx.compose.ui.test.assertIsNotEnabled
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithTag
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performClick
import androidx.compose.ui.test.performSemanticsAction
import androidx.compose.ui.semantics.SemanticsActions
import androidx.lifecycle.LifecycleOwner
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.gaze.FaceStatus
import com.andrewjsohn.malpan.gaze.GazeFeatures
import com.andrewjsohn.malpan.gaze.GazeReading
import com.andrewjsohn.malpan.gaze.GazeSource
import com.andrewjsohn.malpan.gaze.LocalGazeSource
import com.andrewjsohn.malpan.gaze.LookController
import com.andrewjsohn.malpan.ui.LookSignal
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.github.takahirom.roborazzi.captureRoboImage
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

/** A stand-in camera: the test says where he is looking. */
class FakeGaze : GazeSource {
    private val flow = MutableSharedFlow<GazeReading>(extraBufferCapacity = 256)
    override val readings: SharedFlow<GazeReading> = flow
    override val error: StateFlow<String?> = MutableStateFlow(null)
    override val needsCameraPermission = false
    var started = 0
    var stopped = 0
    private var t = 0L

    override fun start(owner: LifecycleOwner, rotation: Int) { started++ }
    override fun stop() { stopped++ }

    /** Gaze numbers for looking at box [z] (null: face not seen), for [frames] frames 50 ms apart. */
    fun look(z: Int?, frames: Int = 1) = repeat(frames) {
        flow.tryEmit(if (z == null) GazeReading.none(FaceStatus.NO_FACE, t) else GazeReading(FloatArray(GazeFeatures.SIZE) { j -> z * 2f + (j % 3) * 0.1f + (t % 7) * 0.01f }, FaceStatus.OK, t))
        t += 50
    }
}

/** Look mode in the whole app, sideways on a Pixel 6 Pro, with a fake camera. Screens go to build/shots/. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xxxhdpi")
class LookModeTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel
    private val gaze = FakeGaze()

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk()).apply { setTab(com.andrewjsohn.malpan.ui.Tab.LETTERS) }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun shot(name: String) = rule.onRoot().captureRoboImage("build/shots/$name.png")

    private fun open(boxes: Int) {
        vm.updateSettings { it.copy(lookBoxes = boxes, lookButton = true) }
        rule.setContent { CompositionLocalProvider(LocalGazeSource provides { gaze }) { MalpanApp(vm) } }
        rule.onNodeWithTag("tab:눈").performSemanticsAction(SemanticsActions.OnClick)
        rule.waitForIdle()
        assertEquals(Overlay.LOOK, vm.overlay.value)
    }

    private fun idle() = rule.waitForIdle()

    /** Goes through calibration, he looking at each lit box when asked. */
    private fun calibrate(boxes: Int, shots: Boolean = false) {
        repeat(boxes * LookController.ROUNDS) { step ->
            val target = if (step / boxes % 2 == 0) step % boxes else boxes - 1 - step % boxes
            gaze.look(target, 3); idle()
            if (shots && step == 0) shot("40-look-calibrate")
            vm.lookSignal(LookSignal.CONFIRM); idle()
            gaze.look(target, 10); idle()
            if (shots && step == 0) shot("41-look-calibrate-recording")
            gaze.look(target, LookController.SAMPLES); idle()
        }
        rule.onNodeWithTag("look-score").assertIsDisplayed()
    }

    @Test fun calibrateLookAndType() {
        open(2)
        assertEquals(1, gaze.started)
        calibrate(2, shots = true)
        shot("42-look-result")
        rule.onNodeWithTag("look-confirm").performClick(); idle()

        // He looks at the left box; it lights up. Each ✓ opens the lit box, until one letter is chosen.
        gaze.look(0, 12); idle()
        shot("43-look-in-use")
        var steps = 0
        while (vm.message.value.display.isEmpty() && steps < 10) {
            vm.lookSignal(LookSignal.CONFIRM); idle()
            gaze.look(0, 12); idle()
            if (steps == 0) shot("44-look-opened")
            steps++
        }
        assertTrue("typed after $steps looks", vm.message.value.display.isNotEmpty())
        val first = vm.message.value.display
        // A consonant came first, so the board turned to vowels.
        assertTrue(first, first.all { it in 'ㄱ'..'ㅎ' })
        shot("45-look-vowels")

        // The helper can also tap a box. Looking at the right box and going back steps out of a group.
        gaze.look(1, 12); idle()
        vm.lookSignal(LookSignal.CONFIRM); idle()
        rule.onNodeWithTag("look-box:0").assertIsDisplayed()
        vm.lookSignal(LookSignal.BACK); idle()

        rule.onNodeWithTag("look-confirm").assertIsDisplayed()
        vm.close(); idle()
        assertEquals(1, gaze.stopped)
    }

    @Test fun calibrationIsKeptForTheNextTime() {
        open(3)
        calibrate(3)
        rule.onNodeWithTag("look-confirm").performClick(); idle()
        vm.close(); idle()
        rule.onNodeWithTag("tab:눈").performSemanticsAction(SemanticsActions.OnClick); idle()
        // Straight back to use, no calibration.
        gaze.look(2, 12); idle()
        rule.onNodeWithTag("look-box:2").assertIsDisplayed()
        shot("46-look-three-boxes")
    }

    /** Opened while upright: nothing starts until the screen has turned sideways (the camera is set up for that). */
    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun waitsForTheScreenToTurn() {
        open(2)
        rule.onNodeWithText("화면을 옆으로 돌리는 중… · Turning the screen sideways…").assertIsDisplayed()
        assertEquals(0, gaze.started)
    }

    @Test fun sixBoxesAndNoFace() {
        open(6)
        gaze.look(null, 3); idle()
        // Nothing to record while no face is seen.
        vm.lookSignal(LookSignal.CONFIRM); idle()
        gaze.look(null, 30); idle()
        rule.onNodeWithTag("look-confirm").assertIsNotEnabled()
        shot("47-look-six-no-face")
    }
}
