package com.andrewjsohn.memorypoker.game

/**
 * The show's "winning streak" ladder (계단 방식).
 *
 * Players stand in a ranked [order] (index 0 = top). The bottom [zone] places are the elimination
 * zone. Players in the zone challenge in the order they entered it: at the start the higher-placed
 * candidate goes first (on the show 15th, then 16th), and anyone later pushed down into the zone
 * joins the back of the [queue]. A challenger duels the player directly above: a win swaps the two
 * and the challenger keeps climbing; a loss ends the run. A tie is replayed with new cards. Each
 * player gets at most one run. When nobody in the zone is left to challenge, the bottom [zone]
 * players are eliminated.
 */
data class LadderState(
    val order: List<Int>,
    val zone: Int,
    val challenged: Set<Int> = emptySet(),
    /** Current challenger, or null when the ladder is settled. */
    val challenger: Int? = null,
    /** Zone players waiting for their run, in the order they entered the zone. */
    val queue: List<Int> = emptyList(),
    val duelsPlayed: Int = 0,
) {
    init {
        require(order.size >= 2) { "Ladder needs at least two players" }
        require(zone in 1 until order.size) { "Zone must leave at least one safe place" }
    }

    val isSettled: Boolean get() = challenger == null

    fun positionOf(id: Int): Int = order.indexOf(id)

    fun inZone(position: Int): Boolean = position >= order.size - zone

    /** The defender for the current challenger (the player one place above). */
    val defender: Int?
        get() {
            val c = challenger ?: return null
            val pos = positionOf(c)
            return if (pos > 0) order[pos - 1] else null
        }

    val eliminated: List<Int> get() = if (isSettled) order.takeLast(zone) else emptyList()

    /** Adds zone players who have not had a run (and are not waiting or active) to the queue. */
    fun withNewcomersQueued(): LadderState {
        val newcomers = order.indices
            .filter { inZone(it) }
            .map { order[it] }
            .filter { it !in challenged && it !in queue && it != challenger }
        return if (newcomers.isEmpty()) this else copy(queue = queue + newcomers)
    }

    /** Ends the current run (if any) and starts the next queued player's. */
    fun withNextChallenger(): LadderState {
        val s = withNewcomersQueued()
        val next = s.queue.firstOrNull()
        return s.copy(challenger = next, queue = s.queue.drop(1))
    }

    companion object {
        fun start(order: List<Int>, zone: Int): LadderState =
            LadderState(order = order, zone = zone).withNextChallenger()
    }
}

sealed interface LadderEvent {
    val challenger: Int

    /** Challenger beat the defender and moved up to [newPosition] (0-based). */
    data class Climbed(override val challenger: Int, val defender: Int, val newPosition: Int, val reachedTop: Boolean) : LadderEvent

    /** Challenger lost; the run ends at [position]. */
    data class Stopped(override val challenger: Int, val defender: Int, val position: Int) : LadderEvent

    /** Exact tie; the same two play again with new cards. */
    data class Tied(override val challenger: Int, val defender: Int) : LadderEvent
}

object LadderRules {

    /**
     * Applies a duel result. [winner] is the winning player id, or null for an exact tie.
     * Returns the new ladder and what happened.
     */
    fun applyDuel(ladder: LadderState, winner: Int?): Pair<LadderState, LadderEvent> {
        val c = requireNotNull(ladder.challenger) { "No active challenger" }
        val d = requireNotNull(ladder.defender) { "Challenger has no one above" }
        val played = ladder.copy(duelsPlayed = ladder.duelsPlayed + 1)
        if (winner == null) return played to LadderEvent.Tied(c, d)
        require(winner == c || winner == d) { "Winner must be one of the duelists" }

        return if (winner == c) {
            val pos = ladder.positionOf(c)
            val newOrder = ladder.order.toMutableList().apply {
                this[pos] = d
                this[pos - 1] = c
            }
            val reachedTop = pos - 1 == 0
            val moved = played.copy(order = newOrder)
            val next = if (reachedTop) {
                moved.copy(challenged = moved.challenged + c).withNextChallenger()
            } else {
                // The defender may have dropped into the zone: they join the queue now.
                moved.withNewcomersQueued()
            }
            next to LadderEvent.Climbed(c, d, pos - 1, reachedTop)
        } else {
            val next = played.copy(challenged = played.challenged + c).withNextChallenger()
            next to LadderEvent.Stopped(c, d, ladder.positionOf(c))
        }
    }
}
