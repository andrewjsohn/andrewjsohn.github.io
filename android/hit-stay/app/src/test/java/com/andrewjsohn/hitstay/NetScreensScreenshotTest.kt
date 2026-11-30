package com.andrewjsohn.hitstay

import androidx.compose.runtime.Composable
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.hitstay.game.FULL_DECK
import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.HitStayEngine
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.Player
import com.andrewjsohn.hitstay.net.FoundTable
import com.andrewjsohn.hitstay.net.NetPlayer
import com.andrewjsohn.hitstay.net.Snapshot
import com.andrewjsohn.hitstay.net.Stage
import com.andrewjsohn.hitstay.net.TableInfo
import com.andrewjsohn.hitstay.net.redactedFor
import com.andrewjsohn.hitstay.ui.components.AppBackground
import com.andrewjsohn.hitstay.ui.screens.ChoosingWaitScreen
import com.andrewjsohn.hitstay.ui.screens.JoinScreen
import com.andrewjsohn.hitstay.ui.screens.LobbyScreen
import com.andrewjsohn.hitstay.ui.screens.NetHomeScreen
import com.andrewjsohn.hitstay.ui.screens.NetMessageScreen
import com.andrewjsohn.hitstay.ui.screens.NetTable
import com.andrewjsohn.hitstay.ui.screens.ResultScreen
import com.andrewjsohn.hitstay.ui.screens.RoundIntroScreen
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

/** The multi-device screens, each drawn from what one phone receives (already redacted). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class NetScreensScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val names = listOf("Mina", "Jae", "Olivia", "Theo")

    private fun shot(name: String, settle: Long = 3000, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { HitStayTheme { AppBackground { content() } } }
        rule.mainClock.advanceTimeBy(settle)
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    private fun table(count: Int = 4, offline: Set<Int> = emptySet()) = TableInfo(
        hostName = "Mina",
        players = (1..count).map { NetPlayer(it, names[it - 1], connected = it !in offline, isHost = it == 1) },
        settings = HitStaySettings(),
        randomFirst = true,
    )

    private fun deck(vararg hands: List<Int>, rest: List<Int> = emptyList()): List<Int> {
        val used = hands.flatMap { it } + rest
        val left = FULL_DECK.toMutableList()
        used.forEach { check(left.remove(it)) }
        return used + left
    }

    private fun dealt(): GameState {
        val g = HitStayEngine.start(HitStaySettings(), names.mapIndexed { i, n -> Player(i + 1, n) }, seed = 7, first = 1)
        return HitStayEngine.beginRound(
            g.copy(chips = mapOf(1 to 30, 2 to 24, 3 to 41, 4 to 33)),
            limit = 9,
            deck = deck(listOf(5, -1, 2), listOf(3, 4, 1), listOf(7, 1, -1), listOf(2, 2, 3), rest = listOf(3, -1, 4, 1, 6)),
        )
    }

    private fun midBetting(): GameState {
        var s = dealt()
        s = HitStayEngine.chooseReveal(s, 1, 0)
        s = HitStayEngine.chooseReveal(s, 2, 1)
        s = HitStayEngine.chooseReveal(s, 3, 1)
        s = HitStayEngine.chooseReveal(s, 4, 2)
        s = HitStayEngine.raiseTo(s, 1, 3)
        s = HitStayEngine.call(s, 2)
        return s // Olivia (3) to act
    }

    private fun snap(g: GameState, you: Int, stage: Stage, offline: Set<Int> = emptySet(), chosen: List<Int> = emptyList()) =
        Snapshot(you, stage, table(offline = offline), g.redactedFor(you), chosen, g.round?.events?.size ?: 0)

    @Test fun home() = shot("net_01_home") { NetHomeScreen("Jae", {}, {}, {}, {}, null, {}) }

    @Test fun join() = shot("net_02_join") {
        JoinScreen(
            found = listOf(FoundTable("Mina's table", "192.168.1.23", 47447), FoundTable("Theo's table", "192.168.1.40", 47447)),
            onStart = {}, onStop = {}, onJoin = {}, onCode = { true }, onBack = {},
        )
    }

    @Test fun hostLobby() = shot("net_03_lobby_host") {
        LobbyScreen(Snapshot(1, Stage.LOBBY, table(3)), isHost = true, joinCode = "192.168.1.23", onSettings = { _, _ -> }, onShuffle = {}, onStart = {}, onBack = {})
    }

    @Test fun playerLobby() = shot("net_04_lobby_player") {
        LobbyScreen(Snapshot(2, Stage.LOBBY, table(3)), isHost = false, joinCode = null, onSettings = { _, _ -> }, onShuffle = {}, onStart = {}, onBack = {})
    }

    @Test fun introWaiting() = shot("net_05_intro_player") {
        val g = HitStayEngine.start(HitStaySettings(), names.mapIndexed { i, n -> Player(i + 1, n) }, seed = 7, first = 1)
        RoundIntroScreen(g, rolled = false, onRoll = {}, onDeal = {}, waitingText = "Waiting for Mina to roll the die")
    }

    @Test fun choosingWait() = shot("net_06_choosing_wait") {
        var g = dealt()
        g = HitStayEngine.chooseReveal(g, 2, 1)
        g = HitStayEngine.chooseReveal(g, 1, 0)
        ChoosingWaitScreen(snap(g, you = 2, stage = Stage.CHOOSING, offline = setOf(4), chosen = listOf(1, 2)), isHost = false, absent = setOf(4), onActForAbsent = {})
    }

    @Test fun tableWaiting() = shot("net_07_table_waiting") {
        val s = snap(midBetting(), you = 2, stage = Stage.TABLE)
        TableScreen(s.game!!, TableMode.PLAY, TableActions(), net = NetTable(viewer = 2))
    }

    @Test fun tableYourTurn() = shot("net_08_table_your_turn") {
        val s = snap(midBetting(), you = 3, stage = Stage.TABLE)
        TableScreen(s.game!!, TableMode.PLAY, TableActions(), net = NetTable(viewer = 3))
    }

    @Test fun tableHostCoversOffline() = shot("net_09_table_offline") {
        val s = snap(midBetting(), you = 1, stage = Stage.TABLE, offline = setOf(3))
        TableScreen(s.game!!, TableMode.PLAY, TableActions(), net = NetTable(viewer = 1, absent = setOf(3), isHost = true))
    }

    @Test @Config(qualifiers = "w360dp-h640dp-xhdpi")
    fun tableWaitingSmall() = shot("net_10_table_waiting_small") {
        val s = snap(midBetting(), you = 2, stage = Stage.TABLE)
        TableScreen(s.game!!, TableMode.PLAY, TableActions(), net = NetTable(viewer = 2))
    }

    @Test fun resultWaiting() = shot("net_11_result_player") {
        var g = midBetting()
        g = HitStayEngine.raiseTo(g, 3, 6)
        g = HitStayEngine.fold(g, 4)
        g = HitStayEngine.fold(g, 1)
        g = HitStayEngine.fold(g, 2)
        ResultScreen(g.redactedFor(2), onContinue = {}, waitingText = "Waiting for Mina")
    }

    @Test fun tableClosed() = shot("net_12_closed") {
        NetMessageScreen("Table closed", "Mina closed the table.", onBack = {})
    }
}
