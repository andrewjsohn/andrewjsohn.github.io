package com.andrewjsohn.hitstay.ui

import android.os.Looper
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.test.click
import androidx.compose.ui.test.hasTestTag
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.test.performTouchInput
import androidx.lifecycle.SavedStateHandle
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.hitstay.game.Phase
import com.andrewjsohn.hitstay.ui.theme.HitStayTheme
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
 * A double tap must never act twice: the next screen (or the next player's action panel) puts its
 * main button in the same place, so the second tap would skip a private choice or act for the
 * next player.
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class DoubleTapTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var vm: HitStayViewModel

    private fun start() {
        vm = HitStayViewModel(ApplicationProvider.getApplicationContext(), SavedStateHandle())
        vm.updateSetup { it.copy(playerCount = 3, randomFirst = false) }
        rule.mainClock.autoAdvance = false
        rule.setContent { HitStayTheme { HitStayApp(vm) } }
        vm.startGame()
        settle()
    }

    private fun settle(ms: Long = 1500) {
        var left = ms
        while (left > 0) {
            val step = minOf(left, 100L)
            shadowOf(Looper.getMainLooper()).idleFor(Duration.ofMillis(step))
            rule.mainClock.advanceTimeBy(step)
            left -= step
        }
        rule.waitForIdle()
    }

    private fun doubleTap(label: String) {
        val b = rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val point = Offset(b.center.x, b.center.y)
        rule.onRoot().performTouchInput { click(point) }
        settle(150)
        rule.onRoot().performTouchInput { click(point) }
        settle(600)
    }

    private fun tap(label: String) {
        rule.onNodeWithText(label, useUnmergedTree = true).fetchSemanticsNode().boundsInRoot.let { b ->
            rule.onRoot().performTouchInput { click(Offset(b.center.x, b.center.y)) }
        }
        settle()
    }

    /** Through the private choices to the start of betting. */
    private fun toTable() {
        tap("ROLL THE DIE")
        settle(2500)
        tap("DEAL THE CARDS")
        repeat(3) {
            tap("I'M READY")
            rule.onNodeWithText("Choose a card to show", substring = true, ignoreCase = true, useUnmergedTree = true).fetchSemanticsNode()
            vm.game.value!!.let { g -> vm.choose(g, (vm.flow.value as Flow.Choose).id, 0) }
            settle()
        }
        assertEquals(Flow.Revealing, vm.flow.value)
        tap("START BETTING")
        takeTurn()
    }

    /** At a hand-off gate: the named player confirms they have the phone. */
    private fun takeTurn() {
        val f = vm.flow.value
        assertTrue("expected a hand-off, got $f", f is Flow.Handoff)
        val name = vm.game.value!!.player((f as Flow.Handoff).id).name
        tap("I'M ${name.uppercase()}")
        assertEquals(Flow.Table, vm.flow.value)
    }

    @Test fun doubleTapDealStopsAtThePrivacyCurtain() {
        start()
        tap("ROLL THE DIE")
        settle(2500)
        doubleTap("DEAL THE CARDS")
        assertTrue("expected a pass screen, got ${vm.flow.value}", vm.flow.value is Flow.Pass)
    }

    @Test fun doubleTapReadyDoesNotChooseForThePlayer() {
        start()
        tap("ROLL THE DIE")
        settle(2500)
        tap("DEAL THE CARDS")
        doubleTap("I'M READY")
        assertTrue("expected the choose screen, got ${vm.flow.value}", vm.flow.value is Flow.Choose)
        assertEquals(3, vm.game.value!!.round!!.awaitingReveal.size)
    }

    @Test fun doubleTapFoldOnlyFoldsOnce() {
        start()
        toTable()
        val r = vm.game.value!!.round!!
        val first = r.toAct!!
        doubleTap("FOLD")
        val after = vm.game.value!!.round!!
        assertTrue(after.seat(first).folded)
        // Only the first player's fold happened: the next player is still to act, behind the gate.
        assertEquals(1, after.order.count { after.seat(it).folded })
        assertEquals(Phase.BET1, after.phase)
        assertEquals(Flow.Handoff(after.toAct!!), vm.flow.value)
    }

    @Test fun slowRetapAtTheTableNeverActsForTheNextPlayer() {
        start()
        toTable()
        // Everyone calls a 1-chip bet to reach hit/stay.
        val r0 = vm.game.value!!.round!!
        vm.raiseTo(vm.game.value!!, r0.toAct!!, 1)
        settle(700)
        repeat(2) {
            vm.takeTurn(vm.game.value!!, vm.game.value!!.round!!.toAct!!)
            settle(700)
            vm.call(vm.game.value!!, vm.game.value!!.round!!.toAct!!)
            settle(700)
        }
        assertEquals(Phase.HITS, vm.game.value!!.round!!.phase)
        takeTurn()
        val actor = vm.game.value!!.round!!.toAct!!
        val b = rule.onNodeWithText("STAY", useUnmergedTree = true).fetchSemanticsNode().boundsInRoot
        val point = Offset(b.center.x, b.center.y)
        rule.onRoot().performTouchInput { click(point) }
        settle(700) // well past the input lock
        rule.onRoot().performTouchInput { click(point) }
        settle(700)
        val r = vm.game.value!!.round!!
        assertTrue(r.seat(actor).stayed)
        assertEquals(1, r.order.count { r.seat(it).stayed })
        assertEquals(Flow.Handoff(r.toAct!!), vm.flow.value)
    }

    @Test fun noPeekUntilTheNextPlayerTakesThePhone() {
        start()
        toTable()
        vm.fold(vm.game.value!!, vm.game.value!!.round!!.toAct!!)
        settle()
        assertTrue(vm.flow.value is Flow.Handoff)
        assertEquals(0, rule.onAllNodes(hasTestTag("peek"), useUnmergedTree = true).fetchSemanticsNodes().size)
        takeTurn()
        assertEquals(1, rule.onAllNodes(hasTestTag("peek"), useUnmergedTree = true).fetchSemanticsNodes().size)
    }

    @Test fun backgroundingHidesPrivateScreens() {
        start()
        tap("ROLL THE DIE")
        settle(2500)
        tap("DEAL THE CARDS")
        tap("I'M READY")
        assertTrue(vm.flow.value is Flow.Choose)
        vm.onAppStopped()
        settle()
        assertTrue("expected the curtain again, got ${vm.flow.value}", vm.flow.value is Flow.Pass)
    }
}
