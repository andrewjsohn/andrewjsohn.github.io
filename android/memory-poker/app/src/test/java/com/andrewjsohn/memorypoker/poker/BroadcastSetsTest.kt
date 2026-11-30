package com.andrewjsohn.memorypoker.poker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * The nine Memory Poker sets played in The Devil's Plan: Dead Again, episode 2, as tabulated on
 * namu.wiki (board rows A-D / E-H / I-L / M-P, three shared cards, both players' picks, the hand
 * each made, and the best possible hand for the set). Cards are written as Unicode playing-card
 * signs, exactly as the source tables give them.
 *
 * Checks that the evaluator names the same hand for every player and for every set's best hand,
 * and that the winners match the broadcast: [tie, 2nd, 1st, 1st, 2nd, 2nd, 2nd, 2nd, 1st].
 */
class BroadcastSetsTest {

    private data class Played(val picks: String, val category: HandCategory, val rank: Int)
    private data class SetRecord(
        val board: List<String>,
        val shared: String,
        val first: Played,
        val second: Played,
        val nut: Played,
        /** 1 = first player won, 2 = second, 0 = tie. */
        val winner: Int,
    )

    private val sets = listOf(
        SetRecord(
            listOf("🂪🂺🃊🃗", "🃛🂽🃂🃑", "🂤🂵🃆🃒", "🂭🂹🃁🃓"), "🃚🂫🂭",
            Played("FM", HandCategory.THREE_OF_A_KIND, 12), Played("FM", HandCategory.THREE_OF_A_KIND, 12),
            Played("FM", HandCategory.THREE_OF_A_KIND, 12), 0,
        ),
        SetRecord(
            listOf("🂱🃓🃋🃞", "🃛🃍🃑🂴", "🃉🂧🂳🂨", "🂥🂲🃒🃊"), "🂡🃁🂾",
            Played("DG", HandCategory.FULL_HOUSE, 14), Played("AG", HandCategory.FOUR_OF_A_KIND, 14),
            Played("AG", HandCategory.FOUR_OF_A_KIND, 14), 2,
        ),
        SetRecord(
            listOf("🃒🃉🂥🂻", "🂣🂱🃞🃄", "🂶🂧🃍🃚", "🂢🃋🂵🃘"), "🃕🃃🂦",
            Played("CE", HandCategory.TWO_PAIR, 5), Played("FK", HandCategory.HIGH_CARD, 14),
            Played("HJ", HandCategory.STRAIGHT, 7), 1,
        ),
        SetRecord(
            listOf("🂧🃝🃂🂸", "🂺🂡🃔🃋", "🃇🂮🂳🃗", "🃘🂵🂪🃍"), "🂷🂨🂫",
            Played("IL", HandCategory.THREE_OF_A_KIND, 7), Played("HI", HandCategory.TWO_PAIR, 11),
            Played("DM", HandCategory.THREE_OF_A_KIND, 8), 1,
        ),
        SetRecord(
            listOf("🂩🂶🃘🃅", "🃇🂢🂺🃑", "🃝🃎🂣🂷", "🂴🃙🂧🃂"), "🂦🂥🂨",
            Played("BK", HandCategory.ONE_PAIR, 6), Played("CD", HandCategory.TWO_PAIR, 8),
            Played("AO", HandCategory.STRAIGHT_FLUSH, 9), 2,
        ),
        SetRecord(
            listOf("🂹🂥🃞🃈", "🃋🂺🂭🃓", "🃒🃇🂴🂫", "🂾🃚🃃🂩"), "🂪🃁🂡",
            Played("FO", HandCategory.TWO_PAIR, 14), Played("FN", HandCategory.FULL_HOUSE, 10),
            Played("FN", HandCategory.FULL_HOUSE, 10), 2,
        ),
        SetRecord(
            listOf("🃘🂾🃇🂮", "🂨🃑🂵🂳", "🂴🂭🃛🃈", "🃗🃊🂩🂱"), "🃅🃓🂤",
            Played("LO", HandCategory.HIGH_CARD, 9), Played("BD", HandCategory.ONE_PAIR, 13),
            Played("GI", HandCategory.TWO_PAIR, 5), 2,
        ),
        SetRecord(
            listOf("🃍🂣🃚🂸", "🂾🃁🂭🃒", "🃞🂷🃄🂮", "🃗🃝🂲🂩"), "🂧🃑🃃",
            Played("DF", HandCategory.ONE_PAIR, 14), Played("BF", HandCategory.TWO_PAIR, 14),
            Played("JM", HandCategory.THREE_OF_A_KIND, 7), 2,
        ),
        SetRecord(
            listOf("🂤🃒🂷🃋", "🂵🂭🃂🃚", "🃓🂱🂢🃅", "🃉🃖🂨🂲"), "🃃🃄🃁",
            Played("EG", HandCategory.STRAIGHT, 5), Played("AD", HandCategory.ONE_PAIR, 4),
            Played("GL", HandCategory.STRAIGHT_FLUSH, 5), 1,
        ),
    )

    /** Decodes Unicode playing-card signs (U+1F0A1 = A♠ ... U+1F0DE = K♣; 12 is the unused knight). */
    private fun decode(signs: String): List<Card> {
        val out = mutableListOf<Card>()
        var i = 0
        while (i < signs.length) {
            val cp = signs.codePointAt(i)
            i += Character.charCount(cp)
            val off = cp - 0x1F0A0
            require(off in 0 until 64) { "Not a card sign: U+${cp.toString(16)}" }
            val suit = when (off / 16) {
                0 -> Suit.SPADES
                1 -> Suit.HEARTS
                2 -> Suit.DIAMONDS
                else -> Suit.CLUBS
            }
            val rank = when (val r = off % 16) {
                1 -> Rank.ACE
                in 2..11 -> Rank.ofValue(r)
                13 -> Rank.QUEEN
                14 -> Rank.KING
                else -> error("Bad rank sign $r")
            }
            out += Card(rank, suit)
        }
        return out
    }

    private fun slot(letter: Char) = letter - 'A'

    private fun prepare(set: SetRecord, index: Int): Pair<List<Card>, List<Card>> {
        val grid = set.board.flatMap(::decode)
        var shared = decode(set.shared)
        assertEquals(16, grid.size)
        assertEquals(3, shared.size)
        if (index == 0) {
            // The source lists Q♠ both at cell M and among the shared cards, which one deck cannot
            // produce (a transcription slip). Swap the shared copy for Q♦, which is not on the board,
            // so every documented hand is unchanged.
            shared = shared.map { if (it == Card(Rank.QUEEN, Suit.SPADES)) Card(Rank.QUEEN, Suit.DIAMONDS) else it }
        }
        assertEquals("set ${index + 1} must use 19 distinct cards", 19, (grid + shared).toSet().size)
        return grid to shared
    }

    private fun hand(grid: List<Card>, shared: List<Card>, picks: String) =
        HandEvaluator.evaluate(shared + picks.map { grid[slot(it)] })

    @Test fun documentedHandsAndWinners() {
        sets.forEachIndexed { i, set ->
            val (grid, shared) = prepare(set, i)
            val h1 = hand(grid, shared, set.first.picks)
            val h2 = hand(grid, shared, set.second.picks)
            assertEquals("set ${i + 1} first", set.first.category, h1.category)
            assertEquals("set ${i + 1} first rank", set.first.rank, h1.tiebreak[0])
            assertEquals("set ${i + 1} second", set.second.category, h2.category)
            assertEquals("set ${i + 1} second rank", set.second.rank, h2.tiebreak[0])
            val actual = when {
                h1 > h2 -> 1
                h2 > h1 -> 2
                else -> 0
            }
            assertEquals("set ${i + 1} winner", set.winner, actual)
        }
    }

    @Test fun bestPossibleHandMatchesBroadcastNut() {
        sets.forEachIndexed { i, set ->
            val (grid, shared) = prepare(set, i)
            val solver = PickSolver(grid, shared)
            val documented = hand(grid, shared, set.nut.picks)
            assertEquals("set ${i + 1} nut category", set.nut.category, solver.best.category)
            assertEquals("set ${i + 1} nut rank", set.nut.rank, solver.best.tiebreak[0])
            assertTrue("set ${i + 1}: documented nut pick must be a best pick", documented.ties(solver.best))
            assertTrue(
                "set ${i + 1}: documented cells among best picks",
                solver.bestPicks.any { setOf(it.slots.first, it.slots.second) == set.nut.picks.map(::slot).toSet() },
            )
        }
    }
}
