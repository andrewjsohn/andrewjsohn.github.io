package com.andrewjsohn.hitstay

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.runtime.Composable
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.hitstay.game.FULL_DECK
import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.HitStayEngine
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.Player
import com.andrewjsohn.hitstay.ui.SetupUi
import com.andrewjsohn.hitstay.ui.components.AppBackground
import com.andrewjsohn.hitstay.ui.screens.ChooseScreen
import com.andrewjsohn.hitstay.ui.screens.GameOverScreen
import com.andrewjsohn.hitstay.ui.screens.HomeScreen
import com.andrewjsohn.hitstay.ui.screens.PassScreen
import com.andrewjsohn.hitstay.ui.screens.ResultScreen
import com.andrewjsohn.hitstay.ui.screens.RoundIntroScreen
import com.andrewjsohn.hitstay.ui.screens.RulesScreen
import com.andrewjsohn.hitstay.ui.screens.SetupScreen
import com.andrewjsohn.hitstay.ui.screens.TableActions
import com.andrewjsohn.hitstay.ui.screens.TableMode
import com.andrewjsohn.hitstay.ui.screens.TableScreen
import com.andrewjsohn.hitstay.ui.theme.HitStayTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val names = listOf("Mina", "Jae", "Olivia", "Theo", "Sam")
    private fun players(n: Int) = (1..n).map { Player(it, names[it - 1]) }

    private fun shot(name: String, settle: Long = 3000, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { HitStayTheme { AppBackground { content() } } }
        rule.mainClock.advanceTimeBy(settle)
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    private fun deck(vararg hands: List<Int>, rest: List<Int> = emptyList()): List<Int> {
        val used = hands.flatMap { it } + rest
        val left = FULL_DECK.toMutableList()
        used.forEach { check(left.remove(it)) }
        return used + left
    }

    private fun base(n: Int = 4, chips: List<Int>? = null): GameState {
        val g = HitStayEngine.start(HitStaySettings(), players(n), seed = 7, first = 1)
        return if (chips == null) g else g.copy(chips = g.players.associate { it.id to chips[it.id - 1] })
    }

    /** Round 1 of a 4-player game, limit 9, dealt but not yet revealed. */
    private fun dealt(): GameState = HitStayEngine.beginRound(
        base(chips = listOf(30, 24, 41, 33)),
        limit = 9,
        deck = deck(listOf(5, -1, 2), listOf(3, 4, 1), listOf(7, 1, -1), listOf(2, 2, 3), rest = listOf(3, -1, 4, 1, 6)),
    )

    private fun revealed(): GameState {
        var s = dealt()
        s = HitStayEngine.chooseReveal(s, 1, 0) // shows 5
        s = HitStayEngine.chooseReveal(s, 2, 1) // shows 4
        s = HitStayEngine.chooseReveal(s, 3, 1) // shows 1
        s = HitStayEngine.chooseReveal(s, 4, 2) // shows 3
        return s
    }

    private fun midBetting(): GameState {
        var s = revealed()
        s = HitStayEngine.raiseTo(s, 1, 3)
        s = HitStayEngine.call(s, 2)
        return s // player 3 to act
    }

    private fun hitting(): GameState {
        var s = midBetting()
        s = HitStayEngine.raiseTo(s, 3, 6)
        s = HitStayEngine.fold(s, 4)
        s = HitStayEngine.call(s, 1)
        s = HitStayEngine.call(s, 2)
        s = HitStayEngine.hit(s, 1) // 3
        s = HitStayEngine.stay(s, 2)
        s = HitStayEngine.hit(s, 3) // -1
        s = HitStayEngine.hit(s, 1) // 4
        return s // player 3 to act again
    }

    private fun showdown(): GameState {
        var s = hitting()
        s = HitStayEngine.stay(s, 3)
        s = HitStayEngine.stay(s, 1)
        s = HitStayEngine.raiseTo(s, 1, 2)
        s = HitStayEngine.call(s, 2)
        s = HitStayEngine.call(s, 3)
        return s
    }

    @Test fun home() = shot("01_home") { HomeScreen({}, {}) }

    @Test fun setup() = shot("02_setup") { SetupScreen(SetupUi(playerCount = 5, names = names + "P6"), {}, {}, {}, {}, {}) }

    @Test fun intro() {
        val g = base()
        shot("03_intro") { RoundIntroScreen(g, rolled = false, onRoll = {}, onDeal = {}) }
    }

    @Test fun rolled() {
        val g = dealt()
        shot("04_rolled") { RoundIntroScreen(g, rolled = true, onRoll = {}, onDeal = {}, animateRoll = false) }
    }

    @Test fun pass() {
        val g = dealt()
        shot("05_pass") { PassScreen(g, 2, {}) }
    }

    @Test fun choose() {
        val g = dealt()
        shot("06_choose") { ChooseScreen(g, 1, {}, initialSelection = 0) }
    }

    @Test fun revealing() {
        val g = revealed()
        shot("07_revealing", settle = 4000) { TableScreen(g, TableMode.REVEALING, TableActions()) }
    }

    @Test fun betting() {
        val g = midBetting()
        shot("08_betting") { TableScreen(g, TableMode.PLAY, TableActions()) }
    }

    @Test fun hitsWithPeek() {
        val g = hitting()
        shot("09_hits_peek") { TableScreen(g, TableMode.PLAY, TableActions(), peekPreview = true) }
    }

    @Test fun secondBetting() {
        var g = hitting()
        g = HitStayEngine.stay(g, 3)
        g = HitStayEngine.stay(g, 1)
        g = HitStayEngine.raiseTo(g, 1, 5)
        shot("10_bet2") { TableScreen(g, TableMode.PLAY, TableActions()) }
    }

    @Test fun result() {
        val g = showdown()
        shot("11_result", settle = 4000) { ResultScreen(g, {}) }
    }

    @Test fun resultFolds() {
        var g = revealed()
        g = HitStayEngine.raiseTo(g, 1, 4)
        g = HitStayEngine.fold(g, 2)
        g = HitStayEngine.fold(g, 3)
        g = HitStayEngine.fold(g, 4)
        shot("12_result_folds", settle = 4000) { ResultScreen(g, {}) }
    }

    @Test fun gameOver() {
        // Play a quick game to the end with simple scripted choices.
        var g = HitStayEngine.start(HitStaySettings(startChips = 6), players(4), seed = 11, first = 2)
        var guard = 0
        while (!g.isOver && guard++ < 5000) {
            val r = g.round
            g = when {
                r == null || r.phase == com.andrewjsohn.hitstay.game.Phase.DONE -> HitStayEngine.beginRound(g)
                r.phase == com.andrewjsohn.hitstay.game.Phase.REVEAL -> HitStayEngine.chooseReveal(g, r.awaitingReveal.first(), 0)
                r.phase == com.andrewjsohn.hitstay.game.Phase.HITS -> {
                    val id = r.toAct!!
                    if (r.seat(id).hand.total < r.limit - 2) HitStayEngine.hit(g, id) else HitStayEngine.stay(g, id)
                }
                else -> {
                    val id = r.toAct!!
                    when {
                        r.toCall(id) > 0 -> HitStayEngine.call(g, id)
                        r.minRaiseTo(id) != null -> HitStayEngine.raiseTo(g, id, r.maxRaiseTo(id).coerceAtMost(2).coerceAtLeast(r.minRaiseTo(id)!!))
                        else -> HitStayEngine.fold(g, id)
                    }
                }
            }
        }
        shot("13_gameover") { GameOverScreen(g, {}, {}) }
    }

    @Test @Config(qualifiers = "w411dp-h2300dp-xxhdpi")
    fun rules() = shot("14_rules") { RulesScreen {} }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun bettingSmallPhone() {
        val g = midBetting()
        shot("15_betting_small") { TableScreen(g, TableMode.PLAY, TableActions()) }
    }

    @Test fun handoff() {
        var g = midBetting()
        g = HitStayEngine.call(g, 3)
        shot("16_handoff") { TableScreen(g, TableMode.HANDOFF, TableActions()) }
    }

    /** Six players on a small phone, one of them with many hits: seats switch to the compact layout. */
    private fun sixPlayersManyHits(): GameState {
        val six = (1..6).map { Player(it, listOf("Mina", "Jae", "Olivia", "Theo", "Samantha Kowalski", "Rae")[it - 1]) }
        var g = HitStayEngine.start(HitStaySettings(), six, seed = 3, first = 1)
        g = g.copy(chips = six.associate { it.id to listOf(30, 112, 7, 45, 30, 64)[it.id - 1] })
        g = HitStayEngine.beginRound(
            g, limit = 12,
            deck = deck(listOf(1, -1, 2), listOf(4, 4, 3), listOf(5, 2, 1), listOf(3, 3, 2), listOf(6, 1, -1), listOf(2, 2, 1), rest = listOf(-1, 1, -1, 2, 1, -1, 1, 4, 3)),
        )
        for (id in 1..6) g = HitStayEngine.chooseReveal(g, id, 0)
        g = HitStayEngine.raiseTo(g, 1, 2)
        for (id in 2..6) g = HitStayEngine.call(g, id)
        // Player 1 keeps hitting while the others stay.
        g = HitStayEngine.hit(g, 1)
        for (id in 2..6) g = HitStayEngine.stay(g, id)
        repeat(7) { g = HitStayEngine.hit(g, 1) }
        return g
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun sixPlayersSmallPhone() {
        val g = sixPlayersManyHits()
        shot("17_six_small") { TableScreen(g, TableMode.PLAY, TableActions(), peekPreview = true) }
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun cappedBettingSmallPhone() {
        // The poorest player (7 chips) caps the round.
        val six = players(4)
        var g = HitStayEngine.start(HitStaySettings(), six, seed = 3, first = 1)
        g = g.copy(chips = six.associate { it.id to listOf(40, 7, 45, 31)[it.id - 1] })
        g = HitStayEngine.beginRound(g, limit = 10)
        for (id in 1..4) g = HitStayEngine.chooseReveal(g, id, 0)
        g = HitStayEngine.raiseTo(g, 1, 6) // the cap: 7 minus the base bet
        shot("18_capped_small") { TableScreen(g, TableMode.PLAY, TableActions()) }
    }

    @Test fun resultWithElimination() {
        val p = players(3)
        var g = HitStayEngine.start(HitStaySettings(), p, seed = 3, first = 1)
        g = g.copy(chips = p.associate { it.id to listOf(30, 4, 30)[it.id - 1] })
        g = HitStayEngine.beginRound(g, limit = 8, deck = deck(listOf(4, 3, 1), listOf(6, 5, 2), listOf(3, 3, -1)))
        for (id in 1..3) g = HitStayEngine.chooseReveal(g, id, 1)
        g = HitStayEngine.raiseTo(g, 1, 3)
        g = HitStayEngine.call(g, 2)
        g = HitStayEngine.call(g, 3)
        for (id in 1..3) g = HitStayEngine.stay(g, id)
        shot("19_result_elimination", settle = 4000) { ResultScreen(g, {}) }
    }

    @Test @Config(qualifiers = "w411dp-h300dp-xxhdpi")
    fun icon() {
        rule.setContent {
            Row(Modifier.background(Color(0xFF2A2A30)).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                listOf(CircleShape, RoundedCornerShape(36.dp)).forEach { shape ->
                    Box(Modifier.size(144.dp).clip(shape)) {
                        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.size(144.dp))
                        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(144.dp))
                    }
                }
            }
        }
        rule.onRoot().captureRoboImage("build/shots/00_icon.png")
    }
}
