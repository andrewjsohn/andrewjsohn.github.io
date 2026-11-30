package com.andrewjsohn.memorypoker.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameSettings
import com.andrewjsohn.memorypoker.game.MemorizeStyle
import com.andrewjsohn.memorypoker.game.Step
import com.andrewjsohn.memorypoker.ui.theme.MemoryPokerTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.time.Duration

/**
 * Regression tests for double taps. Every flow button sits in the same spot at the bottom of the
 * screen, so the second tap of a double tap used to land on the next screen's button: skipping a
 * privacy curtain, a player's memorize time, the results, or (Together mode) the private reveal.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DoubleTapTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: GameViewModel

    private fun start(style: MemorizeStyle) {
        vm = GameViewModel(ApplicationProvider.getApplicationContext(), SavedStateHandle())
        vm.updateSetup {
            it.copy(playerCount = 2, multiMode = GameMode.SHOWDOWN, settings = GameSettings(memorizeStyle = style, memorizeSeconds = 5))
        }
        // The live countdown asks for a frame every frame until its deadline, so drive the
        // frame clock by hand instead of letting the test wait for "idle".
        rule.mainClock.autoAdvance = false
        rule.setContent { MemoryPokerTheme { MemoryPokerApp(vm) } }
        vm.startGame()
        settle()
    }

    /** Lets [ms] of wall-clock time pass: timers, transitions and input locks all move forward. */
    private fun settle(ms: Long = 1200) {
        var left = ms
        while (left > 0) {
            val step = minOf(left, 100L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            rule.mainClock.advanceTimeBy(step)
            left -= step
        }
        rule.waitForIdle()
    }

    /** Two taps at the same point, 150 ms apart, aimed at the button showing [label]. */
    private fun doubleTap(label: String) {
        val bounds = rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val point = Offset(bounds.center.x, bounds.center.y)
        rule.onRoot().performTouchInput { click(point) }
        settle(150)
        rule.onRoot().performTouchInput { click(point) }
        settle(400)
    }

    private val step get() = vm.game.value!!.round!!.step

    /** Plays the current player's private board: skip memorizing, wait for the pick, pick A + B. */
    private fun pickPrivately() {
        settle(1600)
        vm.finishMemorizing()
        settle(3000)
        assertEquals(BoardStage.PICK, vm.board.value!!.stage)
        vm.toggleSlot(0)
        vm.toggleSlot(1)
        vm.lockIn()
        settle()
    }

    @Test fun doubleTapBeginStopsAtPrivacyCurtain() {
        start(MemorizeStyle.PRIVATE)
        assertEquals(Step.Intro, step)
        doubleTap("BEGIN")
        assertTrue("expected the pass screen, got $step", step is Step.Pass)
    }

    @Test fun doubleTapReadyKeepsMemorizeTime() {
        start(MemorizeStyle.PRIVATE)
        doubleTap("BEGIN")
        settle()
        doubleTap("I'M READY")
        assertTrue(step is Step.Board)
        assertEquals(BoardStage.MEMORIZE, vm.board.value!!.stage)
    }

    @Test fun doubleTapRevealShowsResults() {
        start(MemorizeStyle.PRIVATE)
        vm.advance(vm.game.value!!) // intro -> pass
        settle()
        repeat(2) {
            vm.advance(vm.game.value!!) // pass -> board
            pickPrivately()
        }
        assertEquals(Step.Pass(null), step)
        doubleTap("REVEAL")
        assertEquals(Step.Reveal, step)
    }

    @Test fun togetherDoubleTapStartPickingKeepsSharedCardsPrivate() {
        start(MemorizeStyle.TOGETHER)
        vm.advance(vm.game.value!!) // intro -> together board
        settle(5000 + 1300 + 600)
        assertEquals(BoardStage.READY, vm.board.value!!.stage)
        doubleTap("START PICKING")
        assertTrue("expected the pass screen, got $step", step is Step.Pass)
    }
}
