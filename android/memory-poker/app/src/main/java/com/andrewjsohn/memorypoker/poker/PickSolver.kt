package com.andrewjsohn.memorypoker.poker

/** One way of choosing two grid slots, and the hand it produces with the public cards. */
data class PickOutcome(
    val slots: Pair<Int, Int>,
    val value: HandValue,
)

/**
 * Exhaustively scores every pair of grid slots against the public cards.
 * With 16 slots there are C(16,2) = 120 candidate picks.
 */
class PickSolver(
    private val grid: List<Card>,
    private val publicCards: List<Card>,
    /** Slots that may not be chosen (e.g. already claimed). */
    private val excluded: Set<Int> = emptySet(),
) {
    val outcomes: List<PickOutcome> by lazy {
        val open = grid.indices.filter { it !in excluded }
        combinations(open, 2).map { (a, b) ->
            PickOutcome(a to b, HandEvaluator.evaluate(publicCards + grid[a] + grid[b]))
        }.sortedWith { x, y -> y.value.compareTo(x.value) }.toList()
    }

    val best: HandValue get() = outcomes.first().value

    /** Every pick that ties the best possible hand. */
    val bestPicks: List<PickOutcome> get() = outcomes.takeWhile { it.value.ties(best) }

    /** 1-based placement of [value] among all candidate picks (ties share the better placement). */
    fun placementOf(value: HandValue): Int = outcomes.count { it.value > value } + 1

    /** Fraction of candidate picks strictly worse than [value], 0..1. */
    fun percentileOf(value: HandValue): Double =
        if (outcomes.isEmpty()) 0.0 else outcomes.count { it.value < value }.toDouble() / outcomes.size

    fun outcomeFor(a: Int, b: Int): HandValue =
        HandEvaluator.evaluate(publicCards + grid[a] + grid[b])
}
