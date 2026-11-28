package com.andrewjsohn.memorypoker.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.SavedStateHandle
import androidx.lifecycle.viewModelScope
import com.andrewjsohn.memorypoker.data.SavedSetup
import com.andrewjsohn.memorypoker.data.SettingsRepository
import com.andrewjsohn.memorypoker.game.GRID_SIZE
import com.andrewjsohn.memorypoker.game.GameEngine
import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameSettings
import com.andrewjsohn.memorypoker.game.GameState
import com.andrewjsohn.memorypoker.game.MAX_PLAYERS
import com.andrewjsohn.memorypoker.game.PICK_COUNT
import com.andrewjsohn.memorypoker.game.Player
import com.andrewjsohn.memorypoker.game.PlayerPick
import com.andrewjsohn.memorypoker.game.SessionLog
import com.andrewjsohn.memorypoker.game.Step
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Deferred
import kotlinx.coroutines.Job
import kotlinx.coroutines.awaitCancellation
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.withTimeoutOrNull
import kotlin.random.Random

enum class AppScreen { HOME, SETUP, RULES, GAME }

/** Sub-stages of a board step, driven by timers. */
enum class BoardStage {
    /** Grid face-up, memorize timer running. */
    MEMORIZE,

    /** Grid flipping face-down. */
    FLIP,

    /** A pick-only turn is about to reveal the shared cards (board already face-down). */
    GET_READY,

    /** Shared cards being revealed. */
    SHARED,

    /** Memorize-only board finished (face-down, shared cards still hidden); waiting for "start picking". */
    READY,

    /** Choosing two cards. */
    PICK,
}

data class BoardUi(
    val stage: BoardStage,
    /**
     * Timer deadline in SystemClock.elapsedRealtime (keeps counting while the screen is off),
     * or null for no timer.
     */
    val endsAt: Long? = null,
    val totalMillis: Long = 0,
    val selection: List<Int> = emptyList(),
)

data class SetupUi(
    val playerCount: Int = 2,
    val names: List<String> = SavedSetup.DEFAULT_NAMES,
    val multiMode: GameMode = GameMode.SHOWDOWN,
    val settings: GameSettings = GameSettings(),
) {
    val mode: GameMode
        get() = when {
            playerCount == 1 -> GameMode.SOLO
            multiMode == GameMode.LADDER && playerCount < 3 -> GameMode.SHOWDOWN
            else -> multiMode
        }
    val activeNames: List<String> get() = names.take(playerCount)
}

class GameViewModel(app: Application, private val handle: SavedStateHandle) : AndroidViewModel(app) {

    private val repo = SettingsRepository(app)

    private val _screen = MutableStateFlow(AppScreen.HOME)
    val screen: StateFlow<AppScreen> = _screen.asStateFlow()

    private val _setup = MutableStateFlow(SetupUi())
    val setup: StateFlow<SetupUi> = _setup.asStateFlow()

    private val _game = MutableStateFlow<GameState?>(null)
    val game: StateFlow<GameState?> = _game.asStateFlow()

    private val _board = MutableStateFlow<BoardUi?>(null)
    val board: StateFlow<BoardUi?> = _board.asStateFlow()

    private var boardJob: Job? = null
    private var memorizeSkip: CompletableDeferred<Unit>? = null
    private var screenBeforeRules = AppScreen.HOME

    /** Every action of the current game, saved so the game survives process death. */
    private var log: SessionLog? = null

    /**
     * Taps are ignored until this time (uptime ms). Each new screen sits where the last one's
     * button was, so without this a double tap would act on the next screen too: skipping a
     * privacy curtain, someone's memorize time, or the results.
     */
    private var inputOpenAt = 0L

    /** The early "flip now" button stays inert a little longer, so a fast "ready" tap can't hit it. */
    private var memorizeSkipOpenAt = 0L

    /** Set once the user touches the setup, so the saved setup (loaded async) never overwrites edits. */
    private var setupEdited = false

    init {
        viewModelScope.launch {
            val saved = repo.load()
            if (!setupEdited) _setup.value = SetupUi(saved.playerCount, saved.names, saved.multiMode, saved.settings)
        }
        restore()
    }

    // ---- navigation ----

    fun openSetup() = navigate(AppScreen.SETUP)

    fun openRules() {
        if (_screen.value != AppScreen.RULES) screenBeforeRules = _screen.value
        navigate(AppScreen.RULES)
    }

    fun closeRules() = navigate(screenBeforeRules)

    /** Leaves any game (back button, quit dialog). */
    fun goHome() {
        boardJob?.cancel()
        _board.value = null
        _game.value = null
        log = null
        handle.remove<String>(KEY_SESSION)
        navigate(AppScreen.HOME)
    }

    /** "Main menu" on the final screen; ignores a tap left over from the previous screen. */
    fun leaveFinishedGame() {
        if (inputBlocked()) return
        goHome()
    }

    private fun navigate(to: AppScreen) {
        lockInput(INPUT_LOCK_MILLIS)
        _screen.value = to
        handle[KEY_SCREEN] = to.name
    }

    // ---- setup ----

    fun updateSetup(transform: (SetupUi) -> SetupUi) {
        setupEdited = true
        _setup.update { s ->
            val n = transform(s)
            n.copy(
                playerCount = n.playerCount.coerceIn(1, MAX_PLAYERS),
                settings = n.settings.copy(
                    eliminationSpots = n.settings.eliminationSpots.coerceIn(1, maxZone(n.playerCount)),
                ),
            )
        }
    }

    fun shufflePlayers() = updateSetup { s ->
        val active = s.activeNames.shuffled()
        s.copy(names = active + s.names.drop(s.playerCount))
    }

    fun startGame() {
        if (inputBlocked()) return
        val s = _setup.value
        val players = s.activeNames.mapIndexed { i, name -> Player(i, name.trim().ifBlank { "Player ${i + 1}" }) }
        viewModelScope.launch { repo.save(SavedSetup(s.settings, s.playerCount, s.names, s.multiMode)) }
        begin(SessionLog(s.mode, s.settings, players, Random.nextLong()))
        navigate(AppScreen.GAME)
    }

    fun playAgain() {
        if (inputBlocked()) return
        val g = _game.value ?: return
        begin(SessionLog(g.mode, g.settings, g.players, Random.nextLong()))
    }

    // ---- game actions ----

    /**
     * Advance past an intro, pass screen, finished together-board, reveal, or ladder update.
     * [from] is the state the tapped screen was showing: a tap from a screen that is already on
     * its way out is ignored.
     */
    fun advance(from: GameState) {
        val g = _game.value ?: return
        if (g !== from || inputBlocked()) return
        val step = g.round?.step
        if (g.ladderUpdate == null && step is Step.Board) {
            if (step.pick) return
            if (_board.value?.stage != BoardStage.READY) return
        }
        record(SessionLog.Action.Advance, GameEngine.advance(g))
    }

    /** End memorization early (only offered when one person is looking). */
    fun finishMemorizing() {
        if (SystemClock.uptimeMillis() < memorizeSkipOpenAt) return
        memorizeSkip?.complete(Unit)
    }

    fun toggleSlot(slot: Int) {
        val b = _board.value ?: return
        if (b.stage != BoardStage.PICK || slot !in 0 until GRID_SIZE) return
        val sel = b.selection
        val next = when {
            slot in sel -> sel - slot
            sel.size < PICK_COUNT -> sel + slot
            else -> sel.drop(1) + slot // replace the oldest choice
        }
        _board.value = b.copy(selection = next)
    }

    fun lockIn() {
        val b = _board.value ?: return
        if (inputBlocked() || b.stage != BoardStage.PICK || b.selection.size != PICK_COUNT) return
        submit(b.selection, autoFilled = 0)
    }

    // ---- internals ----

    private fun inputBlocked() = SystemClock.uptimeMillis() < inputOpenAt

    private fun lockInput(millis: Long) {
        inputOpenAt = maxOf(inputOpenAt, SystemClock.uptimeMillis() + millis)
    }

    private fun begin(newLog: SessionLog) {
        log = newLog
        persist()
        setGame(newLog.start(), restored = false)
    }

    private fun record(action: SessionLog.Action, next: GameState) {
        log = log?.with(action)
        persist()
        setGame(next, restored = false)
    }

    private fun persist() {
        handle[KEY_SESSION] = log?.encode()
    }

    /** Rebuilds a game in progress after the process was killed in the background. */
    private fun restore() {
        val screen = handle.get<String>(KEY_SCREEN)?.let { runCatching { AppScreen.valueOf(it) }.getOrNull() } ?: return
        val restoredLog = SessionLog.decode(handle.get<String>(KEY_SESSION))
        val state = restoredLog?.let { runCatching { it.replay() }.getOrNull() }
        if (state != null) {
            log = restoredLog
            setGame(state, restored = true)
        }
        _screen.value = when {
            screen == AppScreen.GAME && state == null -> AppScreen.HOME
            screen == AppScreen.RULES -> if (state != null) AppScreen.GAME else AppScreen.HOME
            else -> screen
        }
    }

    private fun submit(selection: List<Int>, autoFilled: Int) {
        val g = _game.value ?: return
        val step = g.round?.step as? Step.Board ?: return
        val id = step.viewerId ?: return
        boardJob?.cancel()
        val pick = PlayerPick(selection, autoFilled)
        record(SessionLog.Action.Pick(id, pick), GameEngine.submitPick(g, id, pick))
    }

    private fun autoSubmit() {
        val b = _board.value ?: return
        val chosen = b.selection.take(PICK_COUNT)
        val missing = PICK_COUNT - chosen.size
        val fill = (0 until GRID_SIZE).filter { it !in chosen }.shuffled().take(missing)
        submit(chosen + fill, autoFilled = missing)
    }

    private fun setGame(state: GameState, restored: Boolean) {
        val previous = _game.value
        _game.value = state
        if (previous == null || stepKey(previous) != stepKey(state)) onStepEntered(state, restored)
    }

    private fun onStepEntered(state: GameState, restored: Boolean) {
        boardJob?.cancel()
        memorizeSkip = null
        lockInput(INPUT_LOCK_MILLIS)
        val step = state.round?.step
        if (state.ladderUpdate != null || step !is Step.Board) {
            _board.value = null
            return
        }
        val settings = state.settings
        // After a restore, never show a board face-up again: that would hand out a second look.
        val memorize = step.memorize && !restored
        boardJob = viewModelScope.launch {
            if (memorize) {
                val total = settings.memorizeSeconds * 1000L
                val skip = CompletableDeferred<Unit>()
                memorizeSkip = skip
                memorizeSkipOpenAt = SystemClock.uptimeMillis() + MEMORIZE_SKIP_LOCK_MILLIS
                val deadline = SystemClock.elapsedRealtime() + total
                _board.value = BoardUi(BoardStage.MEMORIZE, deadline, total)
                awaitDeadline(deadline, skip)
                memorizeSkip = null
                _board.value = BoardUi(BoardStage.FLIP)
                delay(FLIP_MILLIS)
            } else {
                _board.value = BoardUi(BoardStage.GET_READY)
                delay(GET_READY_MILLIS)
            }
            if (!step.pick) {
                // Studied together: shared cards stay hidden until each player's private turn,
                // so later pickers get no extra thinking time with them.
                _board.value = BoardUi(BoardStage.READY)
                lockInput(INPUT_LOCK_MILLIS)
                return@launch
            }
            _board.value = BoardUi(BoardStage.SHARED)
            delay(SHARED_MILLIS)
            val pickTotal = settings.pickSeconds * 1000L
            if (pickTotal > 0) {
                val deadline = SystemClock.elapsedRealtime() + pickTotal
                _board.value = BoardUi(BoardStage.PICK, deadline, pickTotal)
                awaitDeadline(deadline)
                autoSubmit()
            } else {
                _board.value = BoardUi(BoardStage.PICK)
            }
        }
    }

    /**
     * Waits until [deadline] (elapsedRealtime) or until [skip] completes. Polls the wall clock so
     * that time spent with the screen off (deep sleep) still counts against the timer.
     */
    private suspend fun awaitDeadline(deadline: Long, skip: Deferred<Unit>? = null) {
        while (true) {
            val left = deadline - SystemClock.elapsedRealtime()
            if (left <= 0 || skip?.isCompleted == true) return
            withTimeoutOrNull(minOf(left, POLL_MILLIS)) { skip?.await() ?: awaitCancellation() }
        }
    }

    private fun stepKey(s: GameState) = listOf(s.seed, s.dealsMade, s.round?.stepIndex, s.ladderUpdate != null, s.isOver)

    companion object {
        const val FLIP_MILLIS = 1300L
        const val SHARED_MILLIS = 1300L
        const val GET_READY_MILLIS = 450L
        const val INPUT_LOCK_MILLIS = 450L
        const val MEMORIZE_SKIP_LOCK_MILLIS = 1500L
        private const val POLL_MILLIS = 250L
        private const val KEY_SESSION = "session"
        private const val KEY_SCREEN = "screen"

        fun maxZone(players: Int): Int = if (players >= 4) 2 else 1
    }
}
