package com.andrewjsohn.hitstay.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.andrewjsohn.hitstay.data.SavedSetup
import com.andrewjsohn.hitstay.data.SetupRepository
import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.IllegalMoveException
import com.andrewjsohn.hitstay.game.MAX_PLAYERS
import com.andrewjsohn.hitstay.game.MIN_PLAYERS
import com.andrewjsohn.hitstay.game.Phase
import com.andrewjsohn.hitstay.game.Player
import com.andrewjsohn.hitstay.game.SessionLog
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlin.random.Random

enum class AppScreen { HOME, SETUP, RULES, GAME, NET }

/** Which game screen is showing; derived from the engine state plus a few "seen" markers. */
sealed interface Flow {
    /** Before a round: base bets go in and the limit die is rolled. */
    data object Intro : Flow

    /** The die has been rolled; next, deal the cards. */
    data object Rolled : Flow

    /** Privacy curtain: hand the phone to [id] to choose their face-up card. */
    data class Pass(val id: Int) : Flow

    /** [id] privately picks which of their three cards to show. */
    data class Choose(val id: Int) : Flow

    /** Everyone has chosen: the chosen cards flip face-up together. */
    data object Revealing : Flow

    /** At the table, the turn has passed: hand the phone to [id] before their peek and buttons appear. */
    data class Handoff(val id: Int) : Flow

    /** Betting and hit/stay at the shared table; the acting player holds the phone. */
    data object Table : Flow

    /** The round's outcome. */
    data object Result : Flow

    /** Final standings. */
    data object Over : Flow
}

data class SetupUi(
    val playerCount: Int = 3,
    val names: List<String> = SavedSetup.DEFAULT_NAMES,
    val settings: HitStaySettings = HitStaySettings(),
    val randomFirst: Boolean = true,
) {
    val activeNames: List<String> get() = names.take(playerCount)
}

/** UI progress markers, persisted alongside the action log. */
private data class Marks(
    val dealtRound: Int = 0,
    val choosing: Int? = null,
    val bettingRound: Int = 0,
    val resultSeen: Int = 0,
    /** Who confirmed holding the phone at the table, and in which round. */
    val takenBy: Int? = null,
    val takenRound: Int = 0,
) {
    fun encode() = "$dealtRound,${choosing ?: -1},$bettingRound,$resultSeen,${takenBy ?: -1},$takenRound"

    companion object {
        fun decode(s: String?): Marks = runCatching {
            val p = s!!.split(",").map { it.toInt() }
            Marks(p[0], p[1].takeIf { it >= 0 }, p[2], p[3], p.getOrNull(4)?.takeIf { it >= 0 }, p.getOrNull(5) ?: 0)
        }.getOrDefault(Marks())
    }
}

fun flowOf(g: GameState, dealtRound: Int, choosing: Int?, bettingRound: Int, resultSeen: Int, takenBy: Int? = null): Flow {
    val r = g.round
    if (r == null || (r.phase == Phase.DONE && resultSeen >= r.number)) return if (g.isOver) Flow.Over else Flow.Intro
    return when (r.phase) {
        Phase.DONE -> Flow.Result
        Phase.REVEAL -> when {
            dealtRound < r.number -> Flow.Rolled
            else -> r.awaitingReveal.first().let { if (choosing == it) Flow.Choose(it) else Flow.Pass(it) }
        }
        else -> when {
            bettingRound < r.number -> Flow.Revealing
            // Whenever the turn moves to someone else, gate it until they have the phone.
            r.toAct != null && r.toAct != takenBy -> Flow.Handoff(r.toAct)
            else -> Flow.Table
        }
    }
}

class HitStayViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {

    private val repo = SetupRepository(app)

    private val _screen = MutableStateFlow(AppScreen.HOME)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _setup = MutableStateFlow(SetupUi())
    val setup: StateFlow<SetupUi> = _setup.asStateFlow()

    private val _game = MutableStateFlow<GameState?>(null)
    val game: StateFlow<GameState?> = _game.asStateFlow()

    private val _flow = MutableStateFlow<Flow>(Flow.Intro)
    val flow: StateFlow<Flow> = _flow.asStateFlow()

    private var log: SessionLog? = null
    private var marks = Marks()
    private var setupEdited = false
    private var screenBeforeRules = AppScreen.HOME

    /**
     * Taps are ignored until this time (uptime ms). Every screen and every player's action panel
     * puts its main button in the same place, so a double tap would otherwise act twice: for
     * example calling for the next player too, or skipping a privacy curtain.
     */
    private var inputOpenAt = 0L

    init {
        viewModelScope.launch {
            val saved = repo.load()
            if (!setupEdited) _setup.value = SetupUi(saved.playerCount, saved.names, saved.settings, saved.randomFirst)
        }
        restore()
    }

    // ---- navigation ----

    fun openSetup() = navigate(AppScreen.SETUP)

    /** Multi-device play; [NetViewModel] runs it. */
    fun openNet() = navigate(AppScreen.NET)

    fun openRules() {
        if (_screen.value != AppScreen.RULES) screenBeforeRules = _screen.value
        navigate(AppScreen.RULES)
    }

    fun closeRules() = navigate(screenBeforeRules)

    fun goHome() {
        _game.value = null
        log = null
        marks = Marks()
        handle.remove<String>(KEY_LOG)
        handle.remove<String>(KEY_MARKS)
        navigate(AppScreen.HOME)
    }

    fun leaveFinishedGame() {
        if (!blocked()) goHome()
    }

    private fun navigate(to: AppScreen) {
        lock()
        _screen.value = to
        handle[KEY_SCREEN] = to.name
    }

    // ---- setup ----

    fun updateSetup(transform: (SetupUi) -> SetupUi) {
        setupEdited = true
        _setup.update { s -> transform(s).let { it.copy(playerCount = it.playerCount.coerceIn(MIN_PLAYERS, MAX_PLAYERS)) } }
    }

    fun shufflePlayers() = updateSetup { s -> s.copy(names = s.activeNames.shuffled() + s.names.drop(s.playerCount)) }

    fun startGame() {
        if (blocked()) return
        val s = _setup.value
        val players = s.activeNames.mapIndexed { i, n -> Player(i + 1, n.trim().ifBlank { "Player ${i + 1}" }) }
        viewModelScope.launch { repo.save(SavedSetup(s.settings, s.playerCount, s.names, s.randomFirst)) }
        val seed = Random.nextLong()
        val first = if (s.randomFirst) players[Random(seed xor 0x5EED).nextInt(players.size)].id else players.first().id
        begin(SessionLog(s.settings, players, seed, first))
        navigate(AppScreen.GAME)
    }

    fun playAgain() {
        if (blocked()) return
        val g = _game.value ?: return
        val seed = Random.nextLong()
        val first = if (_setup.value.randomFirst) g.players[Random(seed xor 0x5EED).nextInt(g.players.size)].id else g.players.first().id
        begin(SessionLog(g.settings, g.players, seed, first))
    }

    // ---- game flow ----
    // Every action names the game state the tapped screen showed; a tap from a stale screen is ignored.

    fun rollDie(from: GameState) = guarded(from, Flow.Intro) { record(SessionLog.Action.Begin) }

    fun deal(from: GameState) = guarded(from, Flow.Rolled) {
        marks = marks.copy(dealtRound = from.round!!.number)
    }

    fun readyToChoose(from: GameState, id: Int) = guarded(from, Flow.Pass(id)) {
        marks = marks.copy(choosing = id)
    }

    fun choose(from: GameState, id: Int, index: Int) = guarded(from, Flow.Choose(id)) {
        marks = marks.copy(choosing = null)
        record(SessionLog.Action.Reveal(id, index))
    }

    fun startBetting(from: GameState) = guarded(from, Flow.Revealing) {
        marks = marks.copy(bettingRound = from.round!!.number)
    }

    /** The next player confirms they hold the phone. */
    fun takeTurn(from: GameState, id: Int) = guarded(from, Flow.Handoff(id)) {
        marks = marks.copy(takenBy = id, takenRound = from.round!!.number)
    }

    /**
     * The app went to the background: never come back to someone's private screen (and never leave
     * it in the recent-apps thumbnail). Private choices return to their curtain; the table returns
     * to the hand-off gate.
     */
    fun onAppStopped() {
        if (_game.value == null) return
        if (marks.choosing != null || marks.takenBy != null) {
            marks = marks.copy(choosing = null, takenBy = null)
            publish()
        }
    }

    fun fold(from: GameState, id: Int) = tableAction(from, id, SessionLog.Action.Fold(id))
    fun call(from: GameState, id: Int) = tableAction(from, id, SessionLog.Action.Call(id))
    fun raiseTo(from: GameState, id: Int, to: Int) = tableAction(from, id, SessionLog.Action.Raise(id, to))
    fun hit(from: GameState, id: Int) = tableAction(from, id, SessionLog.Action.Hit(id))
    fun stay(from: GameState, id: Int) = tableAction(from, id, SessionLog.Action.Stay(id))

    fun continueAfterResult(from: GameState) = guarded(from, Flow.Result) {
        marks = marks.copy(resultSeen = from.round!!.number)
    }

    // ---- internals ----

    private fun tableAction(from: GameState, id: Int, action: SessionLog.Action) = guarded(from, Flow.Table) {
        if (from.round?.toAct != id) return@guarded
        record(action)
    }

    private inline fun guarded(from: GameState, expected: Flow, block: () -> Unit) {
        if (_game.value !== from || _flow.value != expected || blocked()) return
        block()
        publish()
    }

    private fun record(action: SessionLog.Action) {
        val l = log ?: return
        val next = try {
            SessionLog.apply(_game.value!!, action)
        } catch (e: IllegalMoveException) {
            return
        }
        log = l.with(action)
        _game.value = next
    }

    private fun begin(newLog: SessionLog) {
        log = newLog
        marks = Marks()
        _game.value = newLog.start()
        publish()
    }

    /** Recomputes the visible flow, persists everything, and locks input briefly if the screen changed. */
    private fun publish() {
        val g = _game.value ?: return
        val r = g.round
        if (marks.takenBy != null && (r == null || r.number != marks.takenRound || r.toAct != marks.takenBy)) {
            marks = marks.copy(takenBy = null)
        }
        val f = flowOf(g, marks.dealtRound, marks.choosing, marks.bettingRound, marks.resultSeen, marks.takenBy)
        if (f != _flow.value || f == Flow.Table) lock()
        _flow.value = f
        handle[KEY_LOG] = log?.encode()
        handle[KEY_MARKS] = marks.encode()
    }

    private fun restore() {
        val screen = handle.get<String>(KEY_SCREEN)?.let { runCatching { AppScreen.valueOf(it) }.getOrNull() } ?: return
        val l = SessionLog.decode(handle.get<String>(KEY_LOG))
        val g = l?.let { runCatching { it.replay() }.getOrNull() }
        if (g != null) {
            log = l
            // Resume at a curtain rather than on someone's private screen.
            marks = Marks.decode(handle.get<String>(KEY_MARKS)).copy(choosing = null, takenBy = null)
            _game.value = g
            publish()
        }
        _screen.value = when {
            screen == AppScreen.GAME && g == null -> AppScreen.HOME
            screen == AppScreen.RULES -> if (g != null) AppScreen.GAME else AppScreen.HOME
            else -> screen
        }
    }

    private fun blocked() = SystemClock.uptimeMillis() < inputOpenAt

    private fun lock() {
        inputOpenAt = maxOf(inputOpenAt, SystemClock.uptimeMillis() + INPUT_LOCK_MILLIS)
    }

    companion object {
        const val INPUT_LOCK_MILLIS = 450L
        private const val KEY_LOG = "log"
        private const val KEY_MARKS = "marks"
        private const val KEY_SCREEN = "screen"
    }
}
