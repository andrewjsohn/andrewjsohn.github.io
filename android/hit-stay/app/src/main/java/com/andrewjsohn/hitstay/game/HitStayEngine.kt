package com.andrewjsohn.hitstay.game

import kotlinx.serialization.SerialName
import kotlinx.serialization.Serializable
import kotlin.random.Random

/** One 7, two 6s, three 5s, four 4s, five 3s, six 2s, seven 1s and seven -1s: 35 cards (sum 77). */
val DECK_COMPOSITION: List<Pair<Int, Int>> = listOf(7 to 1, 6 to 2, 5 to 3, 4 to 4, 3 to 5, 2 to 6, 1 to 7, -1 to 7)
val FULL_DECK: List<Int> = DECK_COMPOSITION.flatMap { (v, n) -> List(n) { v } }
const val DECK_SIZE = 35

/** The limit die: an eight-sided die marked 5 to 12. */
val LIMIT_FACES: IntRange = 5..12
const val DEALT = 3
const val MIN_PLAYERS = 2
const val MAX_PLAYERS = 6

@Serializable
data class Player(val id: Int, val name: String)

@Serializable
data class HitStaySettings(
    /** Chips each player starts with (the rules say 30; the broadcast players had 40 + Pieces). */
    val startChips: Int = 30,
    /** The base bet (ante) of the first rounds. */
    val baseBet: Int = 1,
    /** The base bet rises by one after every this many rounds. */
    val raiseBaseEvery: Int = 10,
    val haptics: Boolean = true,
) {
    fun baseBetFor(round: Int): Int = baseBet + (round - 1) / raiseBaseEvery

    companion object {
        val START_CHIP_OPTIONS = listOf(20, 30, 40, 50)
        val RAISE_EVERY_OPTIONS = listOf(5, 10, 15)
    }
}

@Serializable
enum class Phase {
    /** Everyone privately chooses which of their three cards to turn face-up. */
    REVEAL,

    /** First round of betting. */
    BET1,

    /** Hit or stay, one card at a time around the table. */
    HITS,

    /** Second round of betting. */
    BET2,

    /** The round is settled (see [Round.result]). */
    DONE,
}

@Serializable
data class Hand(
    val dealt: List<Int>,
    /** Index into [dealt] of the card turned face-up, once chosen. */
    val revealIndex: Int? = null,
    val hits: List<Int> = emptyList(),
) {
    val cards: List<Int> get() = dealt + hits
    val total: Int get() = cards.sum()
    val size: Int get() = cards.size

    /** Cards everyone can see: the revealed one plus every hit. */
    val visible: List<Int> get() = (revealIndex?.let { listOf(dealt[it]) } ?: emptyList()) + hits

    /** The cards only this player knows. */
    val hidden: List<Int> get() = dealt.filterIndexed { i, _ -> i != revealIndex }
}

/** A player's state within one round. */
@Serializable
data class SeatState(
    val id: Int,
    /** Chips held when the round began (before the base bet). */
    val startChips: Int,
    val hand: Hand,
    val folded: Boolean = false,
    val stayed: Boolean = false,
    /** Everything put in this round: base bet plus both rounds of betting. */
    val paid: Int = 0,
    /** Bet in the current round of betting (excluding the base bet). */
    val street: Int = 0,
) {
    val chipsLeft: Int get() = startChips - paid
    val allIn: Boolean get() = chipsLeft == 0
}

@Serializable
sealed interface RoundEvent {
    val playerId: Int

    @Serializable @SerialName("reveal")
    data class Reveal(override val playerId: Int, val card: Int) : RoundEvent
    @Serializable @SerialName("bet")
    data class Bet(override val playerId: Int, val to: Int) : RoundEvent
    @Serializable @SerialName("raise")
    data class Raise(override val playerId: Int, val to: Int) : RoundEvent
    @Serializable @SerialName("call")
    data class Call(override val playerId: Int, val to: Int) : RoundEvent
    @Serializable @SerialName("fold")
    data class Fold(override val playerId: Int) : RoundEvent
    @Serializable @SerialName("hit")
    data class Hit(override val playerId: Int, val card: Int) : RoundEvent
    @Serializable @SerialName("stay")
    data class Stay(override val playerId: Int) : RoundEvent
}

@Serializable
enum class EndReason {
    /** Everyone else folded; the last player takes the pot without showing. */
    FOLDS,

    /** Hands were shown and someone came closest to the limit. */
    SHOWDOWN,

    /** Every remaining player went over the limit: the pot is split among them. */
    ALL_OVER,
}

@Serializable
data class RoundResult(
    val reason: EndReason,
    val pot: Int,
    val winners: List<Int>,
    /** Chips each winner receives. */
    val payouts: Map<Int, Int>,
    /** Players whose whole hand is shown (empty when the round ended by folds). */
    val shown: List<Int>,
    /** Players eliminated by this round (chips reached 0). */
    val eliminated: List<Int>,
)

@Serializable
data class Round(
    val number: Int,
    val baseBet: Int,
    val limit: Int,
    val first: Int,
    /** Players in the round, clockwise starting from [first]. */
    val order: List<Int>,
    val seats: Map<Int, SeatState>,
    val deck: List<Int>,
    val phase: Phase,
    /** Whose turn it is in BET1 / HITS / BET2. */
    val toAct: Int? = null,
    /** Players who still have to act in the current round of betting. */
    val pending: Set<Int> = emptySet(),
    val events: List<RoundEvent> = emptyList(),
    val result: RoundResult? = null,
) {
    fun seat(id: Int): SeatState = seats.getValue(id)
    val inPlay: List<Int> get() = order.filter { !seat(it).folded }
    val pot: Int get() = seats.values.sumOf { it.paid }

    /** Most anyone may have put in this round: the chips of the poorest player still in it (no side pots). */
    val cap: Int get() = inPlay.minOf { seat(it).startChips }

    /** The highest bet in the current round of betting. */
    val high: Int get() = inPlay.maxOfOrNull { seat(it).street } ?: 0

    fun toCall(id: Int): Int = high - seat(id).street

    /** Largest bet this player may raise to in the current round of betting. */
    fun maxRaiseTo(id: Int): Int = cap - (seat(id).paid - seat(id).street)

    /** Smallest legal bet/raise target, or null if this player cannot bet or raise. */
    fun minRaiseTo(id: Int): Int? = (high + 1).takeIf { it <= maxRaiseTo(id) }

    /** Players who haven't yet chosen their face-up card. */
    val awaitingReveal: List<Int> get() = order.filter { seat(it).hand.revealIndex == null }
}

@Serializable
data class GameState(
    val settings: HitStaySettings,
    /** Seats in clockwise order. */
    val players: List<Player>,
    val chips: Map<Int, Int>,
    val seed: Long,
    /** Who will be first player in the next round. */
    val nextFirst: Int,
    val roundsPlayed: Int = 0,
    val round: Round? = null,
    /** Groups of players eliminated together, in the order they went out. */
    val eliminated: List<List<Int>> = emptyList(),
    val history: List<Round> = emptyList(),
) {
    fun player(id: Int): Player = players.first { it.id == id }
    val alive: List<Int> get() = players.map { it.id }.filter { (chips[it] ?: 0) > 0 }
    val isOver: Boolean get() = alive.size <= 1 && (round == null || round.phase == Phase.DONE)

    /** Final standings as tied groups, best first: the last player standing, then later eliminations first. */
    val standings: List<List<Int>>
        get() {
            val out = eliminated.flatten().toSet()
            val left = players.map { it.id }.filter { it !in out }
            return listOfNotNull(left.takeIf { it.isNotEmpty() }) + eliminated.reversed()
        }
}

class IllegalMoveException(message: String) : IllegalStateException(message)

object HitStayEngine {

    fun start(settings: HitStaySettings, players: List<Player>, seed: Long = Random.nextLong(), first: Int? = null): GameState {
        require(players.size in MIN_PLAYERS..MAX_PLAYERS) { "Hit, Stay needs $MIN_PLAYERS-$MAX_PLAYERS players" }
        require(players.map { it.id }.toSet().size == players.size)
        val f = first ?: players[Random(seed).nextInt(players.size)].id
        require(players.any { it.id == f })
        return GameState(settings, players, players.associate { it.id to settings.startChips }, seed, nextFirst = f)
    }

    /**
     * Starts the next round: base bets go in, the limit die is rolled, the deck is shuffled and three
     * cards are dealt to each player clockwise from the first player. [limit], [deck] and [first]
     * override the random choices (used to replay the broadcast).
     */
    fun beginRound(state: GameState, limit: Int? = null, deck: List<Int>? = null, first: Int? = null): GameState {
        check(state.round == null || state.round.phase == Phase.DONE) { "Round in progress" }
        check(!state.isOver) { "Game over" }
        val number = state.roundsPlayed + 1
        val rnd = Random(state.seed * 31 + number * 1_000_003L)
        val alive = state.alive
        val f = first ?: state.nextFirst
        require(f in alive)
        val order = clockwiseFrom(state.players.map { it.id }.filter { it in alive }, f)
        val lim = limit ?: LIMIT_FACES.random(rnd)
        require(lim in LIMIT_FACES)
        val cards = deck ?: FULL_DECK.shuffled(rnd)
        require(cards.size >= DEALT * order.size)
        // Nobody can be asked for more than the poorest player has (the base bet counts toward the cap).
        val base = minOf(state.settings.baseBetFor(number), alive.minOf { state.chips.getValue(it) })
        var remaining = cards
        val seats = order.associateWith { id ->
            val hand = Hand(remaining.take(DEALT))
            remaining = remaining.drop(DEALT)
            SeatState(id, state.chips.getValue(id), hand, paid = base)
        }
        val round = Round(number, base, lim, f, order, seats, remaining, Phase.REVEAL)
        return state.copy(round = round)
    }

    fun chooseReveal(state: GameState, id: Int, index: Int): GameState {
        val r = requireRound(state, Phase.REVEAL)
        val s = r.seats[id] ?: illegal("$id is not in this round")
        if (s.hand.revealIndex != null) illegal("$id already chose")
        if (index !in 0 until DEALT) illegal("Bad card index")
        var next = r.copy(
            seats = r.seats + (id to s.copy(hand = s.hand.copy(revealIndex = index))),
            events = r.events + RoundEvent.Reveal(id, s.hand.dealt[index]),
        )
        if (next.awaitingReveal.isEmpty()) next = startBetting(next, Phase.BET1)
        return state.copy(round = next).settleIfDone()
    }

    fun fold(state: GameState, id: Int): GameState = bettingAction(state, id) { r, s ->
        r.copy(seats = r.seats + (id to s.copy(folded = true)), events = r.events + RoundEvent.Fold(id)) to false
    }

    fun call(state: GameState, id: Int): GameState = bettingAction(state, id) { r, s ->
        val owe = r.toCall(id)
        if (owe <= 0) illegal("Nothing to call; bet or fold")
        r.copy(
            seats = r.seats + (id to s.copy(street = r.high, paid = s.paid + owe)),
            events = r.events + RoundEvent.Call(id, r.high),
        ) to false
    }

    /** Opens the betting (when nothing has been bet) or raises, to a total of [to] in this round of betting. */
    fun raiseTo(state: GameState, id: Int, to: Int): GameState = bettingAction(state, id) { r, s ->
        val min = r.minRaiseTo(id) ?: illegal("Cannot raise: the cap (${r.cap}) is reached")
        if (to < min || to > r.maxRaiseTo(id)) illegal("Raise must be between $min and ${r.maxRaiseTo(id)}")
        val opening = r.high == 0
        r.copy(
            seats = r.seats + (id to s.copy(street = to, paid = s.paid + (to - s.street))),
            events = r.events + if (opening) RoundEvent.Bet(id, to) else RoundEvent.Raise(id, to),
        ) to true
    }

    fun hit(state: GameState, id: Int): GameState {
        val r = requireRound(state, Phase.HITS)
        if (r.toAct != id) illegal("Not $id's turn")
        val s = r.seat(id)
        val card = r.deck.first()
        val next = r.copy(
            seats = r.seats + (id to s.copy(hand = s.hand.copy(hits = s.hand.hits + card))),
            deck = r.deck.drop(1),
            events = r.events + RoundEvent.Hit(id, card),
        )
        return state.copy(round = advanceHits(next, id)).settleIfDone()
    }

    fun stay(state: GameState, id: Int): GameState {
        val r = requireRound(state, Phase.HITS)
        if (r.toAct != id) illegal("Not $id's turn")
        val next = r.copy(
            seats = r.seats + (id to r.seat(id).copy(stayed = true)),
            events = r.events + RoundEvent.Stay(id),
        )
        return state.copy(round = advanceHits(next, id)).settleIfDone()
    }

    // ---- internals ----

    private fun bettingAction(state: GameState, id: Int, act: (Round, SeatState) -> Pair<Round, Boolean>): GameState {
        val r = state.round ?: illegal("No round")
        if (r.phase != Phase.BET1 && r.phase != Phase.BET2) illegal("Not a betting round")
        if (r.toAct != id) illegal("Not $id's turn")
        val (acted, raised) = act(r, r.seat(id))
        val stillIn = acted.inPlay
        val pending = if (raised) {
            stillIn.filter { it != id && !acted.seat(it).allIn }.toSet()
        } else {
            acted.pending - id
        }
        var next = acted.copy(pending = pending.filter { it in stillIn }.toSet())
        next = when {
            stillIn.size == 1 -> settle(next)
            next.pending.isEmpty() -> if (next.phase == Phase.BET1) startHits(next) else settle(next)
            else -> next.copy(toAct = nextAfter(next.order, id) { it in next.pending })
        }
        return state.copy(round = next).settleIfDone()
    }

    private fun startBetting(r: Round, phase: Phase): Round {
        val inPlay = r.inPlay
        val reset = r.copy(phase = phase, seats = r.seats.mapValues { it.value.copy(street = 0) })
        // Once anyone still in is all-in there is nothing left to bet.
        if (inPlay.any { reset.seat(it).allIn }) {
            return if (phase == Phase.BET1) startHits(reset) else settle(reset)
        }
        val pending = inPlay.toSet()
        return reset.copy(pending = pending, toAct = inPlay.first())
    }

    private fun startHits(r: Round): Round {
        val next = r.copy(phase = Phase.HITS, pending = emptySet(), toAct = null)
        val first = next.inPlay.firstOrNull { !next.seat(it).stayed }
        return if (first == null || next.deck.isEmpty()) startBetting(next, Phase.BET2) else next.copy(toAct = first)
    }

    private fun advanceHits(r: Round, after: Int): Round {
        val open = r.inPlay.filter { !r.seat(it).stayed }
        if (open.isEmpty() || r.deck.isEmpty()) return startBetting(r, Phase.BET2)
        return r.copy(toAct = nextAfter(r.order, after) { it in open })
    }

    /** Ends the round: pays the pot, records eliminations, and sets up the next first player. */
    private fun settle(r: Round): Round {
        val inPlay = r.inPlay
        val pot = r.pot
        val (reason, winners) = when {
            inPlay.size == 1 -> EndReason.FOLDS to inPlay
            else -> {
                val under = inPlay.filter { r.seat(it).hand.total <= r.limit }
                if (under.isEmpty()) {
                    EndReason.ALL_OVER to inPlay
                } else {
                    val bestTotal = under.maxOf { r.seat(it).hand.total }
                    val atBest = under.filter { r.seat(it).hand.total == bestTotal }
                    val mostCards = atBest.maxOf { r.seat(it).hand.size }
                    EndReason.SHOWDOWN to atBest.filter { r.seat(it).hand.size == mostCards }
                }
            }
        }
        // Split evenly; leftover chips go one at a time starting from the first player's side.
        val share = pot / winners.size
        var leftover = pot % winners.size
        val payouts = mutableMapOf<Int, Int>()
        for (id in r.order.filter { it in winners }) {
            payouts[id] = share + if (leftover > 0) 1.also { leftover-- } else 0
        }
        val shown = if (reason == EndReason.FOLDS) emptyList() else inPlay
        return r.copy(
            phase = Phase.DONE,
            toAct = null,
            pending = emptySet(),
            result = RoundResult(reason, pot, winners, payouts, shown, eliminated = emptyList()),
        )
    }

    /** Once a round is DONE, applies its result to the game's chips (exactly once). */
    private fun GameState.settleIfDone(): GameState {
        val r = round ?: return this
        val res = r.result ?: return this
        if (r.phase != Phase.DONE || roundsPlayed == r.number) return this
        val newChips = chips.toMutableMap()
        for ((id, s) in r.seats) newChips[id] = s.startChips - s.paid + (res.payouts[id] ?: 0)
        val out = r.order.filter { newChips.getValue(it) == 0 }
        val finalRound = r.copy(result = res.copy(eliminated = out))
        val aliveAfter = players.map { it.id }.filter { newChips.getValue(it) > 0 }
        val ids = players.map { it.id }
        val nextFirst = if (aliveAfter.isEmpty()) r.first else nextAfter(ids, r.first) { it in aliveAfter }
        return copy(
            chips = newChips,
            round = finalRound,
            roundsPlayed = r.number,
            eliminated = if (out.isEmpty()) eliminated else eliminated + listOf(out),
            nextFirst = nextFirst,
            history = history + finalRound,
        )
    }

    private fun requireRound(state: GameState, phase: Phase): Round {
        val r = state.round ?: illegal("No round")
        if (r.phase != phase) illegal("Expected $phase, round is in ${r.phase}")
        return r
    }

    private fun illegal(msg: String): Nothing = throw IllegalMoveException(msg)

    fun clockwiseFrom(ids: List<Int>, first: Int): List<Int> {
        val i = ids.indexOf(first)
        return ids.drop(i) + ids.take(i)
    }

    /** The next id after [after] going clockwise through [ids] that matches [ok] (may wrap to [after] itself). */
    fun nextAfter(ids: List<Int>, after: Int, ok: (Int) -> Boolean): Int {
        val start = ids.indexOf(after)
        for (k in 1..ids.size) {
            val id = ids[(start + k).mod(ids.size)]
            if (ok(id)) return id
        }
        error("No eligible player")
    }
}
