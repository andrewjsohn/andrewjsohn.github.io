package com.andrewjsohn.memorypoker.poker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class PickSolverTest {

    @Test fun findsBestPair() {
        val publicCards = cards("Ah", "Kh", "Qh")
        val grid = cards(
            "2c", "3d", "Jh", "4s",
            "5c", "6d", "7s", "8c",
            "Th", "9d", "2d", "3c",
            "4d", "5s", "6c", "7d",
        )
        val solver = PickSolver(grid, publicCards)
        assertEquals(120, solver.outcomes.size)
        assertEquals(HandCategory.ROYAL_FLUSH, solver.best.category)
        assertEquals(listOf(2 to 8), solver.bestPicks.map { it.slots })
        assertEquals(1, solver.placementOf(solver.best))
    }

    @Test fun exclusionsRespected() {
        val publicCards = cards("Ah", "Kh", "Qh")
        val grid = cards(
            "2c", "3d", "Jh", "4s",
            "5c", "6d", "7s", "8c",
            "Th", "9d", "2d", "3c",
            "4d", "5s", "6c", "7d",
        )
        val solver = PickSolver(grid, publicCards, excluded = setOf(8))
        assertEquals(105, solver.outcomes.size)
        assertTrue(solver.outcomes.none { 8 in listOf(it.slots.first, it.slots.second) })
    }

    @Test fun bestMatchesBruteForceOnRandomDeals() {
        val rnd = Random(42)
        repeat(300) {
            val d = Deck.shuffled(rnd)
            val grid = d.subList(0, 16)
            val pub = d.subList(16, 19)
            val solver = PickSolver(grid, pub)
            var best: HandValue? = null
            for (a in 0 until 16) for (b in a + 1 until 16) {
                val v = HandEvaluator.evaluate(pub + grid[a] + grid[b])
                if (best == null || v > best) best = v
            }
            assertTrue(solver.best.ties(best!!))
            // Placement is consistent with percentile.
            val worst = solver.outcomes.last().value
            assertEquals(0.0, solver.percentileOf(worst), 1e-9)
        }
    }
}

class DecidingKickerTest {
    @Test fun findsTheKickerThatDecidesSameCategoryHands() {
        val a = HandEvaluator.evaluate(cards("As", "7d", "3c", "Ah", "Kc"))
        val b = HandEvaluator.evaluate(cards("As", "7d", "3c", "Ad", "Qs"))
        assertTrue(a > b)
        assertEquals(1, a.decidingIndex(b))
        assertEquals(1, HandCategory.ONE_PAIR.madeRanks)
        assertEquals(13, a.tiebreak[1])
        // Different categories or identical hands: nothing to explain.
        assertEquals(null, a.decidingIndex(HandEvaluator.evaluate(cards("2s", "3d", "4c", "5h", "9c"))))
        assertEquals(null, a.decidingIndex(HandEvaluator.evaluate(cards("Ac", "7h", "3s", "Ad", "Kd"))))
        // Two pair decided by the second pair is not a kicker.
        val tp1 = HandEvaluator.evaluate(cards("Ks", "Kh", "9d", "9c", "2s"))
        val tp2 = HandEvaluator.evaluate(cards("Kd", "Kc", "8s", "8h", "As"))
        assertEquals(1, tp1.decidingIndex(tp2))
        assertEquals(2, HandCategory.TWO_PAIR.madeRanks)
    }
}
