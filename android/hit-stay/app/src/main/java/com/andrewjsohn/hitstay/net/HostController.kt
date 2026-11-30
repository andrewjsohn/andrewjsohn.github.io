package com.andrewjsohn.hitstay.net

import com.andrewjsohn.hitstay.game.DEALT
import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.HitStayEngine
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.IllegalMoveException
import com.andrewjsohn.hitstay.game.MAX_PLAYERS
import com.andrewjsohn.hitstay.game.MIN_PLAYERS
import com.andrewjsohn.hitstay.game.Phase
import com.andrewjsohn.hitstay.game.Player
import kotlin.random.Random

sealed interface JoinResult {
    data class Seated(val seatId: Int, val returning: Boolean) : JoinResult
    data class Refused(val reason: String) : JoinResult
}

/**
 * The host's table: seats, settings and the authoritative game. Not thread-safe; [HostServer]
 * serialises every call. The host's own player is always seat [HOST_SEAT].
 */
class HostController(hostName: String, private val random: Random = Random.Default) {

    private data class Seat(val id: Int, var name: String, val clientId: String, var connected: Boolean, val isHost: Boolean)

    private val seats = mutableListOf(Seat(HOST_SEAT, hostName.ifBlank { "Host" }, HOST_CLIENT_ID, connected = true, isHost = true))

    var settings = HitStaySettings()
        private set
    var randomFirst = true
        private set
    var game: GameState? = null
        private set

    private var dealtRound = 0
    private var resultSeen = 0

    val stage: Stage
        get() {
            val g = game ?: return Stage.LOBBY
            val r = g.round
            if (r == null || (r.phase == Phase.DONE && resultSeen >= r.number)) return if (g.isOver) Stage.OVER else Stage.INTRO
            return when (r.phase) {
                Phase.DONE -> Stage.RESULT
                Phase.REVEAL -> if (dealtRound < r.number) Stage.ROLLED else Stage.CHOOSING
                else -> Stage.TABLE
            }
        }

    val seatIds: List<Int> get() = seats.map { it.id }
    fun isConnected(id: Int) = seats.firstOrNull { it.id == id }?.connected == true

    // ---- lobby ----

    fun join(clientId: String, name: String): JoinResult {
        if (clientId == HOST_CLIENT_ID || clientId.isBlank()) return JoinResult.Refused("Invalid device id.")
        val cleanName = name.trim().take(16).ifBlank { "Player" }
        seats.firstOrNull { it.clientId == clientId }?.let { seat ->
            seat.connected = true
            if (stage == Stage.LOBBY) seat.name = uniqueName(cleanName, except = seat.id)
            return JoinResult.Seated(seat.id, returning = true)
        }
        if (stage != Stage.LOBBY) return JoinResult.Refused("This game has already started.")
        if (seats.size >= MAX_PLAYERS) return JoinResult.Refused("The table is full ($MAX_PLAYERS players).")
        val id = (seats.maxOf { it.id }) + 1
        seats += Seat(id, uniqueName(cleanName, except = null), clientId, connected = true, isHost = false)
        return JoinResult.Seated(id, returning = false)
    }

    /** The connection dropped. In the lobby the seat is freed; in a game it is kept for a reconnect. */
    fun disconnected(seatId: Int) {
        if (seatId == HOST_SEAT) return
        if (stage == Stage.LOBBY) seats.removeAll { it.id == seatId } else seats.firstOrNull { it.id == seatId }?.connected = false
    }

    fun updateSettings(settings: HitStaySettings, randomFirst: Boolean) {
        if (stage != Stage.LOBBY) return
        this.settings = settings
        this.randomFirst = randomFirst
    }

    fun shuffleSeats() {
        if (stage != Stage.LOBBY) return
        val shuffled = seats.shuffled(random)
        seats.clear()
        seats += shuffled
    }

    fun startGame(): Boolean {
        if (stage != Stage.LOBBY || seats.size < MIN_PLAYERS) return false
        newGame()
        return true
    }

    /**
     * After a game: back to the lobby with everyone still connected, so players who left are not
     * dealt in again and new phones can join before the host starts the rematch.
     */
    fun playAgain(): Boolean {
        if (stage != Stage.OVER) return false
        seats.removeAll { !it.isHost && !it.connected }
        game = null
        dealtRound = 0
        resultSeen = 0
        return true
    }

    private fun newGame() {
        val players = seats.map { Player(it.id, it.name) }
        val first = if (randomFirst) players[random.nextInt(players.size)].id else players.first().id
        game = HitStayEngine.start(settings, players, seed = random.nextLong(), first = first)
        dealtRound = 0
        resultSeen = 0
    }

    // ---- host-driven pacing ----

    fun roll(): Boolean {
        if (stage != Stage.INTRO) return false
        game = HitStayEngine.beginRound(game!!)
        return true
    }

    fun deal(): Boolean {
        if (stage != Stage.ROLLED) return false
        dealtRound = game!!.round!!.number
        return true
    }

    fun nextRound(): Boolean {
        if (stage != Stage.RESULT) return false
        resultSeen = game!!.round!!.number
        return true
    }

    // ---- players' moves ----

    /** Applies [action] for [seatId] if the game is still where that player's screen was. */
    fun act(seatId: Int, action: NetAction, round: Int, seq: Int): Boolean {
        val g = game ?: return false
        val r = g.round ?: return false
        if (r.number != round) return false
        // Everyone chooses at once, so another player's choice may land first; a second choice by
        // the same player is refused by the engine. Betting moves must match the screen they came from.
        if (action !is NetAction.Reveal && r.events.size != seq) return false
        val next = try {
            when (action) {
                is NetAction.Reveal -> if (stage == Stage.CHOOSING) HitStayEngine.chooseReveal(g, seatId, action.index) else null
                NetAction.Fold -> HitStayEngine.fold(g, seatId)
                NetAction.Call -> HitStayEngine.call(g, seatId)
                is NetAction.Raise -> HitStayEngine.raiseTo(g, seatId, action.to)
                NetAction.Hit -> HitStayEngine.hit(g, seatId)
                NetAction.Stay -> HitStayEngine.stay(g, seatId)
            }
        } catch (e: IllegalMoveException) {
            null
        } ?: return false
        game = next
        return true
    }

    /** Who the table is waiting on right now (players still choosing, or whoever's turn it is). */
    val waitingOn: List<Int>
        get() {
            val r = game?.round ?: return emptyList()
            return when (stage) {
                Stage.CHOOSING -> r.awaitingReveal
                Stage.TABLE -> listOfNotNull(r.toAct)
                else -> emptyList()
            }
        }

    /**
     * The host keeps the game moving when someone has dropped out: a random card is shown for them,
     * they fold in a betting round, and they stay in hit/stay.
     */
    fun actForAbsent(seatId: Int, round: Int, seq: Int): Boolean {
        if (isConnected(seatId) || seatId !in waitingOn) return false
        val r = game!!.round!!
        // Like a player's own move, this must come from the screen the host is looking at
        // (choices are exempt: other players keep choosing meanwhile).
        if (r.number != round || (stage != Stage.CHOOSING && r.events.size != seq)) return false
        val action = when (r.phase) {
            Phase.REVEAL -> NetAction.Reveal(random.nextInt(DEALT))
            Phase.BET1, Phase.BET2 -> NetAction.Fold
            Phase.HITS -> NetAction.Stay
            Phase.DONE -> return false
        }
        return act(seatId, action, r.number, r.events.size)
    }

    // ---- views ----

    fun snapshotFor(viewer: Int): Snapshot {
        val st = stage
        val g = game?.redactedFor(viewer)?.let { if (st == Stage.OVER) it else it.copy(history = emptyList()) }
        val chosen = if (st == Stage.CHOOSING) game!!.round!!.order.filter { game!!.round!!.seat(it).hand.revealIndex != null } else emptyList()
        return Snapshot(viewer, st, tableInfo(), g, chosen, seq = game?.round?.events?.size ?: 0)
    }

    private fun tableInfo() = TableInfo(
        hostName = seats.first { it.isHost }.name,
        players = seats.map { NetPlayer(it.id, it.name, it.connected, it.isHost) },
        settings = settings,
        randomFirst = randomFirst,
    )

    private fun uniqueName(name: String, except: Int?): String {
        val taken = seats.filter { it.id != except }.map { it.name.lowercase() }.toSet()
        if (name.lowercase() !in taken) return name
        var n = 2
        while ("$name $n".lowercase() in taken) n++
        return "$name $n"
    }

    companion object {
        const val HOST_CLIENT_ID = "host"
    }
}
