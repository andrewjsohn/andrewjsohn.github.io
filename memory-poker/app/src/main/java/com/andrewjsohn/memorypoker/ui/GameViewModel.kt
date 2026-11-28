package com.andrewjsohn.memorypoker.ui

import android.app.Application
import android.os.SystemClock
import androidx.lifecycle.AndroidViewModel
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
import com.andrewjsohn.memorypoker.game.Step
import kotlinx.coroutines.CompletableDeferred
import kotlinx.coroutines.Job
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
    /** Timer deadline in SystemClock.uptimeMillis, or null for no timer. */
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

class GameViewModel(app: Application) : AndroidViewModel(app) {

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

    init {
        viewModelScope.launch {
            val saved = repo.load()
            _setup.value = SetupUi(saved.playerCount, saved.names, saved.multiMode, saved.settings)
        }
    }

    // ---- navigation ----

    fun openSetup() { _screen.value = AppScreen.SETUP }

    fun openRules() {
        if (_screen.value != AppScreen.RULES) screenBeforeRules = _screen.value
        _screen.value = AppScreen.RULES
    }

    fun closeRules() { _screen.value = screenBeforeRules }

    fun goHome() {
        boardJob?.cancel()
        _board.value = null
        _game.value = null
        _screen.value = AppScreen.HOME
    }

    // ---- setup ----

    fun updateSetup(transform: (SetupUi) -> SetupUi) {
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
        val s = _setup.value
        val players = s.activeNames.mapIndexed { i, name -> Player(i, name.trim().ifBlank { "Player ${i + 1}" }) }
        viewModelScope.launch { repo.save(SavedSetup(s.settings, s.playerCount, s.names, s.multiMode)) }
        setGame(GameEngine.start(s.mode, s.settings, players, Random.nextLong()))
        _screen.value = AppScreen.GAME
    }

    fun playAgain() {
        val g = _game.value ?: return
        setGame(GameEngine.start(g.mode, g.settings, g.players, Random.nextLong()))
    }

    // ---- game actions ----

    /** Advance past an intro, pass screen, finished together-board, reveal, or ladder update. */
    fun advance() {
        val g = _game.value ?: return
        val step = g.round?.step
        if (g.ladderUpdate == null && step is Step.Board) {
            if (step.pick) return
            if (_board.value?.stage != BoardStage.READY) return
        }
        setGame(GameEngine.advance(g))
    }

    /** End memorization early (only offered when one person is looking). */
    fun finishMemorizing() {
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
        if (b.stage != BoardStage.PICK || b.selection.size != PICK_COUNT) return
        submit(b.selection, autoFilled = 0)
    }

    // ---- internals ----

    private fun submit(selection: List<Int>, autoFilled: Int) {
        val g = _game.value ?: return
        val step = g.round?.step as? Step.Board ?: return
        val id = step.viewerId ?: return
        boardJob?.cancel()
        setGame(GameEngine.submitPick(g, id, PlayerPick(selection, autoFilled)))
    }

    private fun autoSubmit() {
        val b = _board.value ?: return
        val chosen = b.selection.take(PICK_COUNT)
        val missing = PICK_COUNT - chosen.size
        val fill = (0 until GRID_SIZE).filter { it !in chosen }.shuffled().take(missing)
        submit(chosen + fill, autoFilled = missing)
    }

    private fun setGame(state: GameState) {
        val previous = _game.value
        _game.value = state
        if (previous == null || stepKey(previous) != stepKey(state)) onStepEntered(state)
    }

    private fun onStepEntered(state: GameState) {
        boardJob?.cancel()
        memorizeSkip = null
        val step = state.round?.step
        if (state.ladderUpdate != null || step !is Step.Board) {
            _board.value = null
            return
        }
        val settings = state.settings
        boardJob = viewModelScope.launch {
            if (step.memorize) {
                val total = settings.memorizeSeconds * 1000L
                val skip = CompletableDeferred<Unit>()
                memorizeSkip = skip
                _board.value = BoardUi(BoardStage.MEMORIZE, SystemClock.uptimeMillis() + total, total)
                withTimeoutOrNull(total) { skip.await() }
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
                return@launch
            }
            _board.value = BoardUi(BoardStage.SHARED)
            delay(SHARED_MILLIS)
            val pickTotal = settings.pickSeconds * 1000L
            if (pickTotal > 0) {
                _board.value = BoardUi(BoardStage.PICK, SystemClock.uptimeMillis() + pickTotal, pickTotal)
                delay(pickTotal)
                autoSubmit()
            } else {
                _board.value = BoardUi(BoardStage.PICK)
            }
        }
    }

    private fun stepKey(s: GameState) = listOf(s.seed, s.dealsMade, s.round?.stepIndex, s.ladderUpdate != null, s.isOver)

    companion object {
        const val FLIP_MILLIS = 1300L
        const val SHARED_MILLIS = 1300L
        const val GET_READY_MILLIS = 450L

        fun maxZone(players: Int): Int = if (players >= 4) 2 else 1
    }
}
