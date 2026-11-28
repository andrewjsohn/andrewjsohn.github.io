package com.andrewjsohn.memorypoker

import android.os.SystemClock
import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.memorypoker.game.GameEngine
import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameSettings
import com.andrewjsohn.memorypoker.game.GameState
import com.andrewjsohn.memorypoker.game.MemorizeStyle
import com.andrewjsohn.memorypoker.game.Player
import com.andrewjsohn.memorypoker.game.PlayerPick
import com.andrewjsohn.memorypoker.game.Step
import com.andrewjsohn.memorypoker.poker.PickSolver
import com.andrewjsohn.memorypoker.ui.BoardStage
import com.andrewjsohn.memorypoker.ui.BoardUi
import com.andrewjsohn.memorypoker.ui.SetupUi
import com.andrewjsohn.memorypoker.ui.components.AppBackground
import com.andrewjsohn.memorypoker.ui.screens.BoardScreen
import com.andrewjsohn.memorypoker.ui.screens.GameOverScreen
import com.andrewjsohn.memorypoker.ui.screens.HomeScreen
import com.andrewjsohn.memorypoker.ui.screens.LadderScreen
import com.andrewjsohn.memorypoker.ui.screens.PassScreen
import com.andrewjsohn.memorypoker.ui.screens.RoundIntroScreen
import com.andrewjsohn.memorypoker.ui.screens.RulesScreen
import com.andrewjsohn.memorypoker.ui.screens.SetupScreen
import com.andrewjsohn.memorypoker.ui.screens.ShowdownScreen
import com.andrewjsohn.memorypoker.ui.theme.MemoryPokerTheme
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders every screen from deterministic game states to build/shots/ for visual review. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val names = listOf("Jae Jae", "Nucksal", "Yi Do", "Stella", "John", "Xitsuh")
    private fun players(n: Int) = (0 until n).map { Player(it, names[it]) }

    private fun shot(name: String, settleMillis: Long = 3000, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { MemoryPokerTheme { AppBackground { content() } } }
        rule.mainClock.advanceTimeBy(settleMillis)
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    /** Advance until the current step matches [until]. Picks: [chooser] returns slots for a player. */
    private fun drive(
        start: GameState,
        chooser: (GameState, Int) -> List<Int> = { s, _ -> best(s) },
        until: (GameState) -> Boolean,
    ): GameState {
        var s = start
        var guard = 0
        while (!until(s)) {
            check(guard++ < 500)
            val step = s.round?.step
            s = if (s.ladderUpdate == null && step is Step.Board && step.pick) {
                GameEngine.submitPick(s, step.viewerId!!, PlayerPick(chooser(s, step.viewerId)))
            } else GameEngine.advance(s)
        }
        return s
    }

    private fun solver(s: GameState) = PickSolver(s.round!!.deal.grid, s.round!!.deal.shared)
    private fun best(s: GameState) = solver(s).bestPicks.first().slots.let { listOf(it.first, it.second) }
    private fun nth(s: GameState, n: Int) = solver(s).outcomes[n].slots.let { listOf(it.first, it.second) }

    private fun boardGame(seed: Long = 1234) = drive(GameEngine.start(GameMode.SHOWDOWN, GameSettings(), players(3), seed)) {
        it.round?.step is Step.Board
    }

    @Test fun home() = shot("01_home") { HomeScreen(onPlay = {}, onRules = {}) }

    @Test fun setupShowdown() = shot("02_setup_showdown") {
        SetupScreen(SetupUi(playerCount = 3, names = names + listOf("P7", "P8")), {}, {}, {}, {}, {})
    }

    @Test fun setupLadder() = shot("03_setup_ladder") {
        SetupScreen(
            SetupUi(playerCount = 6, names = names + listOf("P7", "P8"), multiMode = GameMode.LADDER, settings = GameSettings(eliminationSpots = 2)),
            {}, {}, {}, {}, {},
        )
    }

    @Test fun setupSolo() = shot("04_setup_solo") {
        SetupScreen(SetupUi(playerCount = 1), {}, {}, {}, {}, {})
    }

    @Test fun boardMemorize() {
        val g = boardGame()
        val step = g.round!!.step as Step.Board
        shot("05_board_memorize") {
            BoardScreen(g, g.round!!, step, BoardUi(BoardStage.MEMORIZE, SystemClock.elapsedRealtime() + 13_400, 20_000), {}, {}, {}, {})
        }
    }

    @Test fun boardPick() {
        val g = boardGame()
        val step = g.round!!.step as Step.Board
        shot("06_board_pick") {
            BoardScreen(g, g.round!!, step, BoardUi(BoardStage.PICK, SystemClock.elapsedRealtime() + 41_000, 60_000, listOf(2, 9)), {}, {}, {}, {})
        }
    }

    @Test fun boardPickEmptyWarn() {
        val g = boardGame(77)
        val step = g.round!!.step as Step.Board
        shot("07_board_pick_warn") {
            BoardScreen(g, g.round!!, step, BoardUi(BoardStage.PICK, SystemClock.elapsedRealtime() + 7_000, 60_000, listOf(5)), {}, {}, {}, {})
        }
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun boardPickSmallPhone() {
        val g = boardGame()
        val step = g.round!!.step as Step.Board
        shot("08_board_pick_small") {
            BoardScreen(g, g.round!!, step, BoardUi(BoardStage.PICK, SystemClock.elapsedRealtime() + 41_000, 60_000, listOf(2, 9)), {}, {}, {}, {})
        }
    }

    @Test fun boardTogetherReady() {
        val g = drive(GameEngine.start(GameMode.SHOWDOWN, GameSettings(memorizeStyle = MemorizeStyle.TOGETHER), players(4), 9)) {
            it.round?.step is Step.Board
        }
        shot("09_board_together_ready") {
            BoardScreen(g, g.round!!, g.round!!.step as Step.Board, BoardUi(BoardStage.READY), {}, {}, {}, {})
        }
    }

    @Test fun introShowdown() {
        val g = drive(
            GameEngine.start(GameMode.SHOWDOWN, GameSettings(rounds = 5), players(3), 5),
            chooser = { s, id -> if (id == s.dealsMade % 3) best(s) else nth(s, 10 + id) },
        ) { it.round?.number == 3 && it.round?.step == Step.Intro }
        shot("10_intro_showdown") { RoundIntroScreen(g, g.round!!, {}) }
    }

    @Test fun introDuel() {
        val g = GameEngine.start(GameMode.LADDER, GameSettings(eliminationSpots = 2), players(6), 3)
        shot("11_intro_duel") { RoundIntroScreen(g, g.round!!, {}) }
    }

    @Test fun passPlayer() {
        val g = drive(GameEngine.start(GameMode.SHOWDOWN, GameSettings(), players(3), 5)) { it.round?.step is Step.Pass }
        shot("12_pass_player") { PassScreen(g, (g.round!!.step as Step.Pass).playerId, memorizeNext = true, onReady = {}) }
    }

    @Test fun passReveal() {
        val g = drive(GameEngine.start(GameMode.SHOWDOWN, GameSettings(), players(3), 5)) { it.round?.step == Step.Pass(null) }
        shot("13_pass_reveal") { PassScreen(g, null, memorizeNext = false, onReady = {}) }
    }

    private fun showdownState(seed: Long = 2024): GameState =
        drive(
            GameEngine.start(GameMode.SHOWDOWN, GameSettings(), players(3), seed),
            chooser = { s, id -> if (id == 0) best(s) else nth(s, 6 + id * 9) },
        ) { it.round?.step == Step.Reveal }

    @Test fun showdown() {
        val g = showdownState()
        shot("14_showdown") { ShowdownScreen(g, g.round!!, g.round!!.outcome!!, {}) }
    }

    @Test @Config(qualifiers = "w411dp-h2200dp-xxhdpi")
    fun showdownExpanded() {
        val g = showdownState()
        shot("15_showdown_expanded") {
            ShowdownScreen(g, g.round!!, g.round!!.outcome!!, {}, initiallyShowBest = true, initiallyShowBoard = true)
        }
    }

    @Test fun showdownTie() {
        val g = drive(GameEngine.start(GameMode.SHOWDOWN, GameSettings(), players(2), 31)) { it.round?.step == Step.Reveal }
        shot("16_showdown_tie") { ShowdownScreen(g, g.round!!, g.round!!.outcome!!, {}) }
    }

    @Test fun soloReveal() {
        val g = drive(GameEngine.start(GameMode.SOLO, GameSettings(), players(1), 8), chooser = { s, _ -> nth(s, 3) }) {
            it.round?.step == Step.Reveal
        }
        shot("17_solo_reveal") { ShowdownScreen(g, g.round!!, g.round!!.outcome!!, {}, initiallyShowBest = true) }
    }

    @Test fun ladderUpdate() {
        val g = drive(
            GameEngine.start(GameMode.LADDER, GameSettings(eliminationSpots = 2), players(6), 3),
            chooser = { s, id -> if (id == s.ladder!!.challenger) best(s) else nth(s, 40) },
        ) { it.ladderUpdate != null }
        shot("18_ladder_update", settleMillis = 4000) { LadderScreen(g, g.ladderUpdate!!, {}) }
    }

    @Test fun gameOverShowdown() {
        val g = drive(
            GameEngine.start(GameMode.SHOWDOWN, GameSettings(rounds = 3), players(4), 12),
            chooser = { s, id -> if (id == 1) best(s) else nth(s, 5 + id * 7) },
        ) { it.isOver }
        shot("19_gameover_showdown") { GameOverScreen(g, {}, {}) }
    }

    @Test fun gameOverLadder() {
        val g = drive(
            GameEngine.start(GameMode.LADDER, GameSettings(), players(5), 4),
            chooser = { s, id -> nth(s, (id * 13 + s.dealsMade * 7) % 100) },
        ) { it.isOver }
        shot("20_gameover_ladder") { GameOverScreen(g, {}, {}) }
    }

    @Test fun gameOverSolo() {
        val g = drive(
            GameEngine.start(GameMode.SOLO, GameSettings(rounds = 5), players(1), 4),
            chooser = { s, _ -> if (s.dealsMade % 2 == 0) best(s) else nth(s, 2) },
        ) { it.isOver }
        shot("21_gameover_solo") { GameOverScreen(g, {}, {}) }
    }

    @Test fun rules() = shot("22_rules") { RulesScreen(onBack = {}) }

    @Test @Config(qualifiers = "w411dp-h2400dp-xxhdpi")
    fun rulesFull() = shot("23_rules_full") { RulesScreen(onBack = {}) }
}
