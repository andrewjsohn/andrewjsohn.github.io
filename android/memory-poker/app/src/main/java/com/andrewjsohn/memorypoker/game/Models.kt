package com.andrewjsohn.memorypoker.game

import com.andrewjsohn.memorypoker.poker.Card
import com.andrewjsohn.memorypoker.poker.Deck
import com.andrewjsohn.memorypoker.poker.HandEvaluator
import com.andrewjsohn.memorypoker.poker.HandValue
import kotlin.random.Random

const val GRID_SIZE = 16
const val GRID_COLUMNS = 4
const val SHARED_COUNT = 3
const val PICK_COUNT = 2
const val MAX_PLAYERS = 8

/** Slot letter for a grid index: 0 -> A ... 15 -> P. */
fun slotLetter(index: Int): String = ('A' + index).toString()

enum class GameMode {
    /** One player practising against the board. */
    SOLO,

    /** Everyone plays every round; the best hand takes the round. */
    SHOWDOWN,

    /** The show's format: the bottom of the ladder challenges upward in 1-on-1 duels. */
    LADDER,
}

enum class MemorizeStyle {
    /** Each player memorizes and picks privately, passing the phone between turns (as on the show). */
    PRIVATE,

    /** Everyone studies the board at once, then players pick privately in turn. */
    TOGETHER,
}

data class Player(val id: Int, val name: String)

data class GameSettings(
    val memorizeSeconds: Int = 20,
    /** Time to choose two cards; 0 disables the timer. */
    val pickSeconds: Int = 60,
    /** Rounds for Solo and Showdown. */
    val rounds: Int = 5,
    val memorizeStyle: MemorizeStyle = MemorizeStyle.PRIVATE,
    /** Showdown: replay a tied top hand with new cards (the show's rule) instead of splitting it. */
    val replayTies: Boolean = true,
    /** Ladder: how many bottom places are elimination candidates. */
    val eliminationSpots: Int = 1,
    val haptics: Boolean = true,
) {
    companion object {
        val MEMORIZE_RANGE = 5..60
        val PICK_OPTIONS = listOf(0, 30, 45, 60, 90, 120)
        val ROUND_OPTIONS = listOf(3, 5, 7, 9, 12)
    }
}

/** 16 grid cards and 3 shared cards, all distinct, from one 52-card deck. */
data class Deal(val grid: List<Card>, val shared: List<Card>) {
    init {
        require(grid.size == GRID_SIZE && shared.size == SHARED_COUNT)
        require((grid + shared).toSet().size == GRID_SIZE + SHARED_COUNT) { "Deal has duplicate cards" }
    }

    fun handFor(slots: List<Int>): HandValue = HandEvaluator.evaluate(shared + slots.map { grid[it] })

    companion object {
        fun random(random: Random): Deal {
            val d = Deck.shuffled(random)
            return Deal(d.subList(0, GRID_SIZE), d.subList(GRID_SIZE, GRID_SIZE + SHARED_COUNT))
        }
    }
}

data class PlayerPick(
    /** Two distinct grid slots, in the order chosen. */
    val slots: List<Int>,
    /** How many of the slots were filled at random because time ran out. */
    val autoFilled: Int = 0,
) {
    init {
        require(slots.size == PICK_COUNT && slots.toSet().size == PICK_COUNT) { "Pick needs two distinct slots" }
        require(slots.all { it in 0 until GRID_SIZE })
    }
}

enum class RoundKind {
    REGULAR,

    /** Showdown: replay among players tied for the best hand. */
    TIEBREAK,

    /** Ladder: challenger vs the player directly above. */
    DUEL,

    /** Ladder: the previous duel tied, so the same two play again with new cards. */
    REMATCH,
}

/** One screen-sized step of a round. */
sealed interface Step {
    /** Round title card. */
    data object Intro : Step

    /** Privacy curtain: hand the phone to [playerId], or to everyone when null. */
    data class Pass(val playerId: Int?) : Step

    /**
     * The board. [viewerId] is null when everyone studies it together.
     * [memorize]: start face-up with the memorize timer. [pick]: end with this viewer choosing two cards.
     */
    data class Board(val viewerId: Int?, val memorize: Boolean, val pick: Boolean) : Step

    /** Everyone's picks are revealed and scored. */
    data object Reveal : Step
}

data class RoundOutcome(
    val hands: Map<Int, HandValue>,
    /** Groups of tied players, best first. */
    val standings: List<List<Int>>,
) {
    val topGroup: List<Int> get() = standings.first()
    val isTopTie: Boolean get() = topGroup.size > 1

    companion object {
        fun of(deal: Deal, picks: Map<Int, PlayerPick>): RoundOutcome {
            val hands = picks.mapValues { (_, p) -> deal.handFor(p.slots) }
            val groups = mutableListOf<MutableList<Int>>()
            hands.entries.sortedWith { a, b -> b.value.compareTo(a.value) }.forEach { (id, v) ->
                val last = groups.lastOrNull()
                if (last != null && hands.getValue(last.first()).ties(v)) last.add(id) else groups.add(mutableListOf(id))
            }
            return RoundOutcome(hands, groups)
        }
    }
}

data class RoundState(
    val kind: RoundKind,
    /** Regular round number (1-based); tiebreaks keep the number of the round they settle. */
    val number: Int,
    /** Players taking part, in pick order. */
    val participants: List<Int>,
    val deal: Deal,
    val steps: List<Step>,
    val stepIndex: Int = 0,
    val picks: Map<Int, PlayerPick> = emptyMap(),
    val outcome: RoundOutcome? = null,
) {
    val step: Step get() = steps[stepIndex]
}

/** A finished round, kept for the summary. */
data class RoundRecord(
    val kind: RoundKind,
    val number: Int,
    val deal: Deal,
    val picks: Map<Int, PlayerPick>,
    val outcome: RoundOutcome,
    /** Players credited with the round (empty when it was replayed). */
    val credited: Set<Int>,
)
