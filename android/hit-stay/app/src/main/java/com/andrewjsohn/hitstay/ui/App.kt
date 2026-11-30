package com.andrewjsohn.hitstay.ui

import android.view.WindowManager
import androidx.activity.compose.BackHandler
import androidx.activity.compose.LocalActivity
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
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.platform.LocalView
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.compose.LifecycleEventEffect
import androidx.lifecycle.compose.collectAsStateWithLifecycle
import androidx.lifecycle.viewmodel.compose.viewModel
import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.ui.components.AppBackground
import com.andrewjsohn.hitstay.ui.screens.ChooseScreen
import com.andrewjsohn.hitstay.ui.screens.GameOverScreen
import com.andrewjsohn.hitstay.ui.screens.HomeScreen
import com.andrewjsohn.hitstay.ui.screens.NetApp
import com.andrewjsohn.hitstay.ui.screens.PassScreen
import com.andrewjsohn.hitstay.ui.screens.ResultScreen
import com.andrewjsohn.hitstay.ui.screens.RoundIntroScreen
import com.andrewjsohn.hitstay.ui.screens.RulesScreen
import com.andrewjsohn.hitstay.ui.screens.SetupScreen
import com.andrewjsohn.hitstay.ui.screens.TableActions
import com.andrewjsohn.hitstay.ui.screens.TableMode
import com.andrewjsohn.hitstay.ui.screens.TableScreen
import com.andrewjsohn.hitstay.ui.theme.Palette

@Composable
fun HitStayApp(vm: HitStayViewModel) {
    val screen by vm.screen.collectAsStateWithLifecycle()
    val setup by vm.setup.collectAsStateWithLifecycle()
    val game by vm.game.collectAsStateWithLifecycle()
    val flow by vm.flow.collectAsStateWithLifecycle()
    var confirmQuit by rememberSaveable { mutableStateOf(false) }

    // Leaving the app hides private screens behind their curtain again.
    LifecycleEventEffect(Lifecycle.Event.ON_STOP) { vm.onAppStopped() }

    // A game can sit on one player's turn for a while: keep the display awake.
    val view = LocalView.current
    DisposableEffect(screen) {
        view.keepScreenOn = screen == AppScreen.GAME || screen == AppScreen.NET
        onDispose { view.keepScreenOn = false }
    }

    // The network screens handle back themselves.
    BackHandler(enabled = screen != AppScreen.HOME && screen != AppScreen.NET) {
        when (screen) {
            AppScreen.SETUP -> vm.goHome()
            AppScreen.RULES -> vm.closeRules()
            AppScreen.GAME -> if (flow == Flow.Over) vm.goHome() else confirmQuit = true
            AppScreen.HOME, AppScreen.NET -> Unit
        }
    }

    AppBackground {
        AnimatedContent(targetState = screen, transitionSpec = { fadeIn(tween(320)) togetherWith fadeOut(tween(200)) }, label = "app") { s ->
            when (s) {
                AppScreen.HOME -> HomeScreen(onPlay = vm::openSetup, onRules = vm::openRules, onPlayNetwork = vm::openNet)
                AppScreen.SETUP -> SetupScreen(setup, vm::updateSetup, vm::shufflePlayers, vm::startGame, vm::goHome, vm::openRules)
                AppScreen.RULES -> RulesScreen(onBack = vm::closeRules)
                AppScreen.GAME -> game?.let { g -> GameContent(g, flow, vm) }
                AppScreen.NET -> NetApp(viewModel<NetViewModel>(), onExit = vm::goHome)
            }
        }
    }

    if (confirmQuit) {
        AlertDialog(
            onDismissRequest = { confirmQuit = false },
            containerColor = Palette.SurfaceHigh,
            title = { Text("Leave this game?", style = MaterialTheme.typography.headlineSmall, color = Palette.Text) },
            text = { Text("Chips and progress will be lost.", color = Palette.TextDim) },
            confirmButton = { TextButton(onClick = { confirmQuit = false; vm.goHome() }) { Text("Leave", color = Palette.Ember) } },
            dismissButton = { TextButton(onClick = { confirmQuit = false }) { Text("Keep playing", color = Palette.Gold) } },
        )
    }
}

private data class Shown(val game: GameState, val flow: Flow)

/** Transitions run when the screen changes, not on every bet within the table. */
private fun screenKey(s: Shown): String {
    val n = s.game.round?.number ?: 0
    return when (val f = s.flow) {
        Flow.Table, Flow.Revealing, is Flow.Handoff -> "table:$n"
        is Flow.Pass -> "pass:$n:${f.id}"
        is Flow.Choose -> "choose:$n:${f.id}"
        Flow.Intro -> "intro:${s.game.roundsPlayed}"
        Flow.Rolled -> "rolled:$n"
        Flow.Result -> "result:$n"
        Flow.Over -> "over:${s.game.seed}"
    }
}

@Composable
private fun GameContent(g: GameState, flow: Flow, vm: HitStayViewModel) {
    // Hidden cards are on screen only while choosing or at the actor's peek: block screenshots,
    // screen recording and the recent-apps thumbnail then.
    val activity = LocalActivity.current
    val secure = flow is Flow.Choose || flow == Flow.Table
    DisposableEffect(activity, secure) {
        val w = activity?.window
        if (secure) w?.addFlags(WindowManager.LayoutParams.FLAG_SECURE)
        onDispose { if (secure) w?.clearFlags(WindowManager.LayoutParams.FLAG_SECURE) }
    }
    AnimatedContent(
        targetState = Shown(g, flow),
        contentKey = ::screenKey,
        transitionSpec = {
            (fadeIn(tween(340, delayMillis = 60)) + scaleIn(tween(340, delayMillis = 60), initialScale = 0.985f)) togetherWith fadeOut(tween(180))
        },
        label = "game",
    ) { shown ->
        // Callbacks carry the state they were rendered from; the view model ignores stale taps.
        val state = shown.game
        when (val f = shown.flow) {
            Flow.Intro -> RoundIntroScreen(state, rolled = false, onRoll = { vm.rollDie(state) }, onDeal = {})
            Flow.Rolled -> RoundIntroScreen(state, rolled = true, onRoll = {}, onDeal = { vm.deal(state) })
            is Flow.Pass -> PassScreen(state, f.id, onReady = { vm.readyToChoose(state, f.id) })
            is Flow.Choose -> ChooseScreen(state, f.id, onChoose = { vm.choose(state, f.id, it) })
            Flow.Revealing, Flow.Table, is Flow.Handoff -> TableScreen(
                state,
                mode = when (f) {
                    Flow.Revealing -> TableMode.REVEALING
                    is Flow.Handoff -> TableMode.HANDOFF
                    else -> TableMode.PLAY
                },
                actions = TableActions(
                    onStart = { vm.startBetting(state) },
                    onTakeTurn = { vm.takeTurn(state, it) },
                    onFold = { vm.fold(state, it) },
                    onCall = { vm.call(state, it) },
                    onRaise = { id, to -> vm.raiseTo(state, id, to) },
                    onHit = { vm.hit(state, it) },
                    onStay = { vm.stay(state, it) },
                ),
            )
            Flow.Result -> ResultScreen(state, onContinue = { vm.continueAfterResult(state) })
            Flow.Over -> GameOverScreen(state, onPlayAgain = vm::playAgain, onHome = vm::leaveFinishedGame)
        }
    }
}
