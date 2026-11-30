package com.andrewjsohn.memorypoker.ui

import androidx.activity.compose.BackHandler
import androidx.compose.animation.AnimatedContent
import androidx.compose.animation.core.tween
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.animation.scaleIn
import androidx.compose.animation.togetherWith
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import com.andrewjsohn.memorypoker.game.GameState
import com.andrewjsohn.memorypoker.game.Step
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
import com.andrewjsohn.memorypoker.ui.theme.Palette

@Composable
fun MemoryPokerApp(vm: GameViewModel) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val setup by vm.setup.collectAsStateWithLifecycle()
    val game by vm.game.collectAsStateWithLifecycle()
    val board by vm.board.collectAsStateWithLifecycle()
    var confirmQuit by remember { mutableStateOf(false) }

    // Timers run for up to a couple of minutes per turn: keep the display awake during a game.
    val view = LocalView.current
    DisposableEffect(screen) {
        view.keepScreenOn = screen == AppScreen.GAME
        onDispose { view.keepScreenOn = false }
    }

    BackHandler(enabled = screen != AppScreen.HOME) {
        when (screen) {
            AppScreen.SETUP -> vm.goHome()
            AppScreen.RULES -> vm.closeRules()
            AppScreen.GAME -> if (game?.isOver == true) vm.goHome() else confirmQuit = true
            AppScreen.HOME -> Unit
        }
    }

    AppBackground {
        AnimatedContent(
            targetState = screen,
            transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(200)) },
            label = "app",
        ) { s ->
            when (s) {
                AppScreen.HOME -> HomeScreen(onPlay = vm::openSetup, onRules = vm::openRules)
                AppScreen.SETUP -> SetupScreen(
                    setup = setup,
                    onChange = vm::updateSetup,
                    onShuffle = vm::shufflePlayers,
                    onStart = vm::startGame,
                    onBack = vm::goHome,
                    onRules = vm::openRules,
                )
                AppScreen.RULES -> RulesScreen(onBack = vm::closeRules)
                AppScreen.GAME -> game?.let { g -> GameContent(g, board, vm) }
            }
        }
    }

    if (confirmQuit) {
        AlertDialog(
            onDismissRequest = { confirmQuit = false },
            containerColor = Palette.SurfaceHigh,
            title = { Text("Leave this game?", style = MaterialTheme.typography.headlineSmall, color = Palette.Text) },
            text = { Text("Scores and progress will be lost.", color = Palette.TextDim) },
            confirmButton = {
                TextButton(onClick = { confirmQuit = false; vm.goHome() }) { Text("Leave", color = Palette.Ember) }
            },
            dismissButton = {
                TextButton(onClick = { confirmQuit = false }) { Text("Keep playing", color = Palette.Gold) }
            },
        )
    }
}

/** Identifies the visible game screen so transitions run only when it changes. */
private fun screenKey(g: GameState): String = when {
    g.isOver -> "over:${g.seed}"
    g.ladderUpdate != null -> "ladder:${g.seed}:${g.dealsMade}"
    else -> {
        val r = g.round!!
        val step = r.step
        // Consecutive memorize->pick on the same board must not re-animate.
        "${g.seed}:${g.dealsMade}:${r.stepIndex}:${step::class.simpleName}"
    }
}

@Composable
private fun GameContent(g: GameState, board: BoardUi?, vm: GameViewModel) {
    AnimatedContent(
        targetState = g,
        contentKey = ::screenKey,
        transitionSpec = {
            (fadeIn(tween(360, delayMillis = 60)) + scaleIn(tween(360, delayMillis = 60), initialScale = 0.985f)) togetherWith fadeOut(tween(180))
        },
        label = "game",
    ) { state ->
        // Every callback names the state it was rendered from, so a tap on a screen that is
        // already fading out (or a second tap of a double tap) can't act on the next screen.
        val next = { vm.advance(from = state) }
        when {
            state.isOver -> GameOverScreen(state, onPlayAgain = vm::playAgain, onHome = vm::leaveFinishedGame)
            state.ladderUpdate != null -> LadderScreen(state, state.ladderUpdate, onContinue = next)
            else -> {
                val round = state.round!!
                when (val step = round.step) {
                    Step.Intro -> RoundIntroScreen(state, round, onBegin = next)
                    is Step.Pass -> {
                        val nextBoard = round.steps.getOrNull(round.stepIndex + 1) as? Step.Board
                        PassScreen(state, step.playerId, memorizeNext = nextBoard?.memorize == true, onReady = next)
                    }
                    is Step.Board -> {
                        // Only the live game state drives the board; an outgoing copy keeps its last frame.
                        var last by remember { mutableStateOf<BoardUi?>(null) }
                        val live = if (state === g) board else null
                        if (live != null) last = live
                        val ui = live ?: last
                        if (ui != null) {
                            BoardScreen(
                                game = state,
                                round = round,
                                step = step,
                                board = ui,
                                onToggle = { if (live != null) vm.toggleSlot(it) },
                                onLockIn = { if (live != null) vm.lockIn() },
                                onFinishMemorizing = { if (live != null) vm.finishMemorizing() },
                                onStartPicking = next,
                            )
                        }
                    }
                    Step.Reveal -> ShowdownScreen(state, round, round.outcome!!, onContinue = next)
                }
            }
        }
    }
}
