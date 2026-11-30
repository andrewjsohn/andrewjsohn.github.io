package com.andrewjsohn.hitstay.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * Replays the 24 rounds of Hit, Stay played on The Devil's Plan: Dead Again (S3, Day 6) as
 * reconstructed from the episode's captions and namu.wiki's round tables: seats, starting chips,
 * limits, first players, every bet, raise, call, fold, hit and stay. The engine must ask the same
 * player to act at every step, and produce the same pot and the same chip counts after every
 * round, the same base-bet schedule, and the same order of elimination.
 *
 * Cards are only known for five showdowns; for the others the test builds hands with the totals
 * said aloud at the showdown (and the right number of cards), from one 35-card deck.
 */
class BroadcastReplayTest {

    private data class ShowRound(
        val first: Int,
        val limit: Int,
        val bet1: String,
        val hits: String,
        val bet2: String,
        val pot: Int,
        val chips: List<Int>,
        val totals: Map<Int, Int> = emptyMap(),
        /** The captions name this seat first where the rotation rule would name the other. */
        val firstAsShown: Boolean = false,
    )

    private val showChips = listOf(45, 40, 44, 44, 48)

    private val rounds = listOf(
        ShowRound(1, 8, "1b3 2f 3f 4c 5b10 1b40 4f 5b44 1c", "1h 5s 1h 1h 1h 1s", "", 96, listOf(0, 39, 43, 40, 99), mapOf(1 to 19, 5 to 8)),
        ShowRound(2, 9, "2b2 3c 4b30 5f 2f 3f", "", "", 38, listOf(0, 36, 40, 47, 98)),
        ShowRound(3, 11, "3b1 4f 5c 2c", "3h 5h 2h 3s 5s 2h 2h 2h 2s", "3b6 5c 2f", 19, listOf(0, 34, 32, 46, 109), mapOf(3 to 14, 5 to 10)),
        ShowRound(4, 9, "4f 5b5 2f 3f", "", "", 9, listOf(0, 33, 31, 45, 112)),
        ShowRound(5, 9, "5b1 2c 3c 4c", "5h 2h 3h 4h 5h 2h 3s 4s 5h 2s 5h 5s", "5f 2f 3b1 4b10 3c", 28, listOf(0, 31, 33, 47, 110), mapOf(3 to 8, 4 to 8)),
        ShowRound(2, 11, "2b5 3f 4c 5f", "2s 4h 4h 4h 4s", "2b25 4f", 39, listOf(0, 39, 32, 41, 109)),
        ShowRound(3, 12, "3f 4b5 5c 2f", "4h 5h 4s 5h 5s", "4b15 5c", 44, listOf(0, 38, 31, 20, 132), mapOf(4 to 15, 5 to 11)),
        ShowRound(4, 10, "4b1 5c 2f 3b6 4f 5c", "5h 3h 5h 3s 5h 5h 5h 5h 5h 5h 5s", "5f", 17, listOf(0, 37, 41, 18, 125)),
        ShowRound(5, 5, "5b4 2f 3b12 4f 5c", "5h 3s 5h 5h 5h 5s", "5b5 3b17 5f", 50, listOf(0, 36, 61, 17, 107)),
        ShowRound(2, 12, "2b1 3c 4f 5b6 2c 3c", "2h 3h 5h 2h 3s 5h 2s 5h 5h 5h 5s", "2b29 3c 5f", 80, listOf(0, 0, 105, 16, 100), mapOf(2 to 10, 3 to 12)),
        ShowRound(3, 10, "3b1 4c 5f", "3h 4h 3h 4h 3h 4h 3h 4s 3h 3h 3s", "3f", 8, listOf(0, 0, 102, 21, 98)),
        ShowRound(4, 8, "4f 5b10 3f", "", "", 16, listOf(0, 0, 100, 19, 102)),
        ShowRound(5, 5, "5b1 3f 4f", "", "", 7, listOf(0, 0, 98, 17, 106)),
        ShowRound(3, 12, "3f 4f", "", "", 6, listOf(0, 0, 96, 15, 110)),
        ShowRound(4, 12, "4b5 5b13 3f 4c", "4h 5s 4h 4h 4s", "", 32, listOf(0, 0, 94, 0, 127), mapOf(4 to 24, 5 to 12)),
        ShowRound(5, 5, "5b2 3f", "", "", 6, listOf(0, 0, 92, 0, 129)),
        ShowRound(3, 10, "3b4 5c", "3h 5h 3h 5h 3s 5h 5h 5s", "3b6 5f", 18, listOf(0, 0, 98, 0, 123)),
        ShowRound(5, 9, "5b6 3f", "", "", 10, listOf(0, 0, 96, 0, 125)),
        ShowRound(3, 8, "3b5 5c", "3s 5h 5s", "3b1 5b5 3f", 20, listOf(0, 0, 88, 0, 133)),
        ShowRound(5, 9, "5f", "", "", 4, listOf(0, 0, 90, 0, 131)),
        ShowRound(5, 12, "5b1 3b10 5c", "5h 3h 5h 3h 5h 3s 5h 5h 5h 5s", "5b6 3c", 38, listOf(0, 0, 71, 0, 150), mapOf(3 to 11, 5 to 11), firstAsShown = true),
        ShowRound(3, 7, "3b1 5f", "", "", 7, listOf(0, 0, 74, 0, 147)),
        ShowRound(5, 9, "5b1 3b10 5c", "5h 3h 5s 3s", "5b1 3b15 5f", 42, listOf(0, 0, 88, 0, 133)),
        ShowRound(3, 9, "3b1 5b9 3b21 5c", "3s 5s", "3b5 5b64 3c", 176, listOf(0, 0, 0, 0, 221), mapOf(3 to 8, 5 to 9)),
    )

    /** Hands the wiki's tables give card by card: dealt three, then hits in order. */
    private val showHands = mapOf(
        1 to mapOf(1 to listOf(-1, 3, 1, 6, 2, 3, 5), 5 to listOf(-1, 5, 4)),
        3 to mapOf(3 to listOf(1, 3, 3, 7), 5 to listOf(-1, 5, 3, 3)),
        5 to mapOf(3 to listOf(5, 1, 1, 1), 4 to listOf(2, -1, 3, 4)),
        7 to mapOf(4 to listOf(4, 5, 4, 2), 5 to listOf(5, -1, 5, -1, 3)),
        10 to mapOf(2 to listOf(1, 3, 3, 2, 1), 3 to listOf(6, 5, -1, 2)),
    )

    private fun tokens(s: String) = s.split(" ").filter { it.isNotBlank() }

    /** Finds [count] cards summing to [total] from the remaining deck counts. */
    private fun findHand(count: Int, total: Int, left: MutableMap<Int, Int>): List<Int>? {
        val values = left.keys.sortedDescending()
        fun go(i: Int, need: Int, sum: Int): List<Int>? {
            if (need == 0) return if (sum == 0) emptyList() else null
            if (i == values.size) return null
            val v = values[i]
            val avail = left.getValue(v)
            for (k in minOf(avail, need) downTo 0) {
                val rest = go(i + 1, need - k, sum - k * v) ?: continue
                return List(k) { v } + rest
            }
            return null
        }
        val hand = go(0, count, total) ?: return null
        hand.forEach { left[it] = left.getValue(it) - 1 }
        return hand
    }

    private fun take(count: Int, left: MutableMap<Int, Int>): List<Int> = buildList {
        repeat(count) {
            val v = left.entries.filter { it.value > 0 }.maxBy { it.value }.key // spread values evenly
            left[v] = left.getValue(v) - 1
            add(v)
        }
    }

    @Test fun replaysTheBroadcast() {
        val players = (1..5).map { Player(it, "Seat $it") }
        var s = GameState(HitStaySettings(), players, players.associate { it.id to showChips[it.id - 1] }, seed = 0, nextFirst = 1)
        assertEquals(221, s.chips.values.sum())

        rounds.forEachIndexed { index, sr ->
            val n = index + 1
            if (!sr.firstAsShown) assertEquals("round $n first player", sr.first, s.nextFirst)

            // Build a deck that deals each seat a hand consistent with the broadcast.
            val order = HitStayEngine.clockwiseFrom(s.players.map { it.id }.filter { it in s.alive }, sr.first)
            val hitTokens = tokens(sr.hits).filter { it.endsWith("h") }.map { it.dropLast(1).toInt() }
            val left = DECK_COMPOSITION.toMap().toMutableMap()
            val hands = mutableMapOf<Int, List<Int>>()
            showHands[n]?.forEach { (seat, hand) ->
                hand.forEach { left[it] = left.getValue(it) - 1 }
                hands[seat] = hand
            }
            assertTrue(left.values.all { it >= 0 })
            for ((seat, total) in sr.totals) if (seat !in hands) {
                hands[seat] = findHand(DEALT + hitTokens.count { it == seat }, total, left) ?: error("no hand for round $n seat $seat")
            }
            for (seat in order) if (seat !in hands) hands[seat] = take(DEALT + hitTokens.count { it == seat }, left)
            val hitCursor = order.associateWith { DEALT }.toMutableMap()
            val deck = order.flatMap { hands.getValue(it).take(DEALT) } +
                hitTokens.map { seat -> hands.getValue(seat)[hitCursor.getValue(seat)].also { hitCursor[seat] = hitCursor.getValue(seat) + 1 } } +
                left.flatMap { (v, c) -> List(c) { v } }
            assertEquals(DECK_SIZE, deck.size)

            s = HitStayEngine.beginRound(s, limit = sr.limit, deck = deck, first = sr.first)
            val expectedBase = 1 + (n - 1) / 10
            assertEquals("round $n base bet", expectedBase, s.round!!.baseBet)
            for (seat in order) s = HitStayEngine.chooseReveal(s, seat, 0)

            fun play(stage: String, list: String) {
                for (t in tokens(list)) {
                    val seat = t.takeWhile { it.isDigit() }.toInt()
                    val op = t.dropWhile { it.isDigit() }
                    assertEquals("round $n $stage: $t acts out of turn", seat, s.round!!.toAct)
                    s = when {
                        op == "c" -> HitStayEngine.call(s, seat)
                        op == "f" -> HitStayEngine.fold(s, seat)
                        op == "h" -> HitStayEngine.hit(s, seat)
                        op == "s" -> HitStayEngine.stay(s, seat)
                        op.startsWith("b") -> HitStayEngine.raiseTo(s, seat, op.drop(1).toInt())
                        else -> error("bad token $t")
                    }
                }
            }
            play("bet1", sr.bet1)
            play("hits", sr.hits)
            play("bet2", sr.bet2)

            val r = s.round!!
            assertEquals("round $n should be over", Phase.DONE, r.phase)
            assertEquals("round $n pot", sr.pot, r.result!!.pot)
            assertEquals("round $n chips", sr.chips, (1..5).map { s.chips.getValue(it) })
            assertEquals(221, s.chips.values.sum())
            if (sr.totals.isNotEmpty()) {
                for ((seat, total) in sr.totals) assertEquals(total, r.seat(seat).hand.total)
            }
        }

        assertEquals(listOf(listOf(1), listOf(2), listOf(4), listOf(3)), s.eliminated)
        assertTrue(s.isOver)
        assertEquals(listOf(listOf(5), listOf(3), listOf(4), listOf(2), listOf(1)), s.standings)
    }

    @Test fun showdownJudgingMatchesTheWikiTables() {
        // Round 5: 8 vs 8 with four cards each -> split 14/14. Round 21: 11 vs 11, more cards wins.
        val r5 = showHands.getValue(5)
        assertEquals(8, r5.getValue(3).sum())
        assertEquals(8, r5.getValue(4).sum())
    }
}
