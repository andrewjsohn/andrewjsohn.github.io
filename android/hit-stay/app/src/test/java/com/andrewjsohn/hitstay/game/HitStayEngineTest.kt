package com.andrewjsohn.hitstay.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HitStayEngineTest {

    private fun players(n: Int) = (1..n).map { Player(it, "P$it") }

    private fun game(n: Int, chips: List<Int>? = null, settings: HitStaySettings = HitStaySettings()): GameState {
        val p = players(n)
        val g = HitStayEngine.start(settings, p, seed = 1, first = 1)
        return if (chips == null) g else g.copy(chips = p.associate { it.id to chips[it.id - 1] })
    }

    /** A deck that deals [hands] (three each, in order from the first player) then [rest]. */
    private fun deck(vararg hands: List<Int>, rest: List<Int> = emptyList()): List<Int> {
        val used = hands.flatMap { it } + rest
        val left = FULL_DECK.toMutableList()
        used.forEach { check(left.remove(it)) { "Card $it not available" } }
        return used + left
    }

    private fun revealAll(g: GameState): GameState {
        var s = g
        for (id in s.round!!.order) s = HitStayEngine.chooseReveal(s, id, 0)
        return s
    }

    @Test fun deckIsTheShowDeck() {
        assertEquals(DECK_SIZE, FULL_DECK.size)
        assertEquals(77, FULL_DECK.sum())
        assertEquals(7, FULL_DECK.count { it == -1 })
        assertFalse(0 in FULL_DECK)
    }

    @Test fun closestWithoutGoingOverWins() {
        var s = HitStayEngine.beginRound(game(3), limit = 9, deck = deck(listOf(3, 3, 2), listOf(4, 4, 2), listOf(5, 5, 1)))
        s = revealAll(s)
        s = HitStayEngine.raiseTo(s, 1, 1)
        s = HitStayEngine.call(s, 2)
        s = HitStayEngine.call(s, 3)
        assertEquals(Phase.HITS, s.round!!.phase)
        for (id in 1..3) s = HitStayEngine.stay(s, id)
        assertEquals(Phase.BET2, s.round!!.phase)
        s = HitStayEngine.raiseTo(s, 1, 1)
        s = HitStayEngine.call(s, 2)
        s = HitStayEngine.call(s, 3)
        // Totals 8, 10 (over), 11 (over): player 1 wins.
        val r = s.round!!
        assertEquals(Phase.DONE, r.phase)
        assertEquals(listOf(1), r.result!!.winners)
        assertEquals(EndReason.SHOWDOWN, r.result!!.reason)
        assertEquals(90, s.chips.values.sum())
    }

    @Test fun moreCardsBreaksATieOnTotal() {
        var s = HitStayEngine.beginRound(game(2), limit = 8, deck = deck(listOf(3, 3, 1), listOf(5, 2, -1), rest = listOf(1)))
        s = revealAll(s)
        s = HitStayEngine.raiseTo(s, 1, 1)
        s = HitStayEngine.call(s, 2)
        s = HitStayEngine.stay(s, 1) // 7 with three cards
        s = HitStayEngine.hit(s, 2) // 5 + 2 - 1 + 1 = 7 with four cards
        s = HitStayEngine.stay(s, 2)
        s = HitStayEngine.raiseTo(s, 1, 1)
        s = HitStayEngine.call(s, 2)
        assertEquals(listOf(2), s.round!!.result!!.winners)

        // Same total and same number of cards: split.
        var t = HitStayEngine.beginRound(game(2), limit = 9, deck = deck(listOf(4, 3, 1), listOf(5, 2, 1)))
        t = revealAll(t)
        t = HitStayEngine.raiseTo(t, 1, 2)
        t = HitStayEngine.call(t, 2)
        t = HitStayEngine.stay(t, 1)
        t = HitStayEngine.stay(t, 2)
        t = HitStayEngine.raiseTo(t, 1, 1)
        t = HitStayEngine.call(t, 2)
        val res = t.round!!.result!!
        assertEquals(listOf(1, 2), res.winners)
        assertEquals(mapOf(1 to 4, 2 to 4), res.payouts)
        assertEquals(mapOf(1 to 30, 2 to 30), t.chips)
    }

    @Test fun everyoneOverSplitsWithLeftoverFromTheFirstPlayer() {
        // Limit 5, everyone over; pot 3 x 1 base + bets.
        var s = HitStayEngine.beginRound(game(3), limit = 5, deck = deck(listOf(4, 3, 2), listOf(5, 4, 1), listOf(6, 2, 1)), first = 2)
        s = revealAll(s)
        assertEquals(listOf(2, 3, 1), s.round!!.order)
        s = HitStayEngine.raiseTo(s, 2, 1)
        s = HitStayEngine.call(s, 3)
        s = HitStayEngine.call(s, 1)
        for (id in listOf(2, 3, 1)) s = HitStayEngine.stay(s, id)
        s = HitStayEngine.raiseTo(s, 2, 1)
        s = HitStayEngine.fold(s, 3)
        s = HitStayEngine.call(s, 1)
        val r = s.round!!.result!!
        // Pot: base 3 + 3 + 2 = 8; players 2 and 1 remain, both over: 4 each.
        assertEquals(EndReason.ALL_OVER, r.reason)
        assertEquals(8, r.pot)
        assertEquals(mapOf(2 to 4, 1 to 4), r.payouts)

        // Odd pot: leftover chip goes to the remaining player nearest the first player.
        var t = HitStayEngine.beginRound(game(3), limit = 5, deck = deck(listOf(4, 3, 2), listOf(5, 4, 1), listOf(6, 2, 1)), first = 2)
        t = revealAll(t)
        t = HitStayEngine.raiseTo(t, 2, 1)
        t = HitStayEngine.fold(t, 3)
        t = HitStayEngine.call(t, 1)
        for (id in listOf(2, 1)) t = HitStayEngine.stay(t, id)
        t = HitStayEngine.raiseTo(t, 2, 1)
        t = HitStayEngine.call(t, 1)
        // Pot 3 + 2 + 2 = 7 -> 4 to player 2 (first), 3 to player 1.
        assertEquals(mapOf(2 to 4, 1 to 3), t.round!!.result!!.payouts)
    }

    @Test fun capIsThePoorestPlayerStillInAndRisesWhenTheyFold() {
        var s = HitStayEngine.beginRound(game(3, chips = listOf(50, 10, 40)), limit = 12)
        s = revealAll(s)
        val r = s.round!!
        assertEquals(10, r.cap)
        assertEquals(9, r.maxRaiseTo(1)) // 10 minus the base bet already in
        s = HitStayEngine.raiseTo(s, 1, 5)
        s = HitStayEngine.fold(s, 2)
        assertEquals(40, s.round!!.cap)
        s = HitStayEngine.raiseTo(s, 3, 39)
        assertEquals(40, s.round!!.seat(3).paid)
        assertNull(s.round!!.minRaiseTo(1)) // capped: only call or fold
        s = HitStayEngine.call(s, 1)
        // Player 3 is all in: hits follow, and there is no second round of betting.
        assertEquals(Phase.HITS, s.round!!.phase)
        s = HitStayEngine.stay(s, 1)
        s = HitStayEngine.stay(s, 3)
        assertEquals(Phase.DONE, s.round!!.phase)
    }

    @Test fun noCheckingAndTurnOrderIsEnforced() {
        var s = HitStayEngine.beginRound(game(3), limit = 9)
        s = revealAll(s)
        assertThrows { HitStayEngine.call(s, 1) } // nothing to call
        assertThrows { HitStayEngine.raiseTo(s, 2, 3) } // not player 2's turn
        assertThrows { HitStayEngine.raiseTo(s, 1, 0) }
        assertThrows { HitStayEngine.raiseTo(s, 1, 30) } // over the cap (30 - base 1 = 29)
        s = HitStayEngine.raiseTo(s, 1, 29)
        assertThrows { HitStayEngine.raiseTo(s, 2, 30) }
    }

    @Test fun aLonePlayerKeepsHittingAndMayHitWhenOver() {
        var s = HitStayEngine.beginRound(game(2), limit = 5, deck = deck(listOf(4, 3, 1), listOf(2, 2, 1), rest = listOf(-1, -1)))
        s = revealAll(s)
        s = HitStayEngine.raiseTo(s, 1, 1)
        s = HitStayEngine.call(s, 2)
        s = HitStayEngine.stay(s, 1) // 8: over
        assertEquals(2, s.round!!.toAct)
        s = HitStayEngine.hit(s, 2) // 4
        assertEquals(2, s.round!!.toAct) // asked again
        s = HitStayEngine.hit(s, 2) // 3
        s = HitStayEngine.stay(s, 2)
        assertEquals(Phase.BET2, s.round!!.phase)
    }

    @Test fun foldingToOneEndsTheRoundUnshown() {
        var s = HitStayEngine.beginRound(game(3), limit = 9)
        s = revealAll(s)
        s = HitStayEngine.raiseTo(s, 1, 4)
        s = HitStayEngine.fold(s, 2)
        s = HitStayEngine.fold(s, 3)
        val res = s.round!!.result!!
        assertEquals(EndReason.FOLDS, res.reason)
        assertEquals(listOf(1), res.winners)
        assertTrue(res.shown.isEmpty())
        assertEquals(7, res.pot)
        assertEquals(mapOf(1 to 32, 2 to 29, 3 to 29), s.chips)
        assertEquals(2, s.nextFirst)
    }

    @Test fun baseBetIsCappedByThePoorestAndPlayersGoOutTogether() {
        val settings = HitStaySettings(baseBet = 3)
        var s = HitStayEngine.beginRound(game(3, chips = listOf(2, 2, 40), settings = settings), limit = 5, deck = deck(listOf(6, 6, 5), listOf(5, 5, 4), listOf(1, 1, 1)))
        assertEquals(2, s.round!!.baseBet) // lowered to the poorest player's chips
        s = revealAll(s)
        // Players 1 and 2 are all in from the base bet: no betting, straight to hits.
        assertEquals(Phase.HITS, s.round!!.phase)
        for (id in 1..3) s = HitStayEngine.stay(s, id)
        assertEquals(Phase.DONE, s.round!!.phase)
        assertEquals(listOf(3), s.round!!.result!!.winners)
        assertEquals(listOf(listOf(1, 2)), s.eliminated)
        assertTrue(s.isOver)
        assertEquals(listOf(listOf(3), listOf(1, 2)), s.standings)
    }

    @Test fun deckRunningOutEndsTheHits() {
        val deal = listOf(listOf(-1, -1, -1), listOf(-1, -1, -1))
        var s = HitStayEngine.beginRound(game(2), limit = 12, deck = deck(*deal.toTypedArray()))
        s = revealAll(s)
        s = HitStayEngine.raiseTo(s, 1, 1)
        s = HitStayEngine.call(s, 2)
        s = HitStayEngine.stay(s, 1)
        var guard = 0
        while (s.round!!.phase == Phase.HITS) {
            s = HitStayEngine.hit(s, 2)
            check(guard++ < 40)
        }
        assertEquals(29, s.round!!.seat(2).hand.hits.size) // 35 - 6 dealt
        assertTrue(s.round!!.deck.isEmpty())
    }

    @Test fun firstPlayerRotatesAndSkipsEliminatedSeats() {
        var s = game(4, chips = listOf(30, 1, 30, 30))
        s = HitStayEngine.beginRound(s, limit = 5, deck = deck(listOf(1, 1, 1), listOf(7, 6, 6), listOf(1, 1, 2), listOf(2, 2, 2)))
        s = revealAll(s) // player 2 is all in from the base bet: straight to hits
        for (id in s.round!!.order) s = HitStayEngine.stay(s, id)
        assertEquals(listOf(listOf(2)), s.eliminated)
        assertEquals(3, s.nextFirst) // seat 2 is out, so after 1 comes 3
    }

    @Test fun randomLegalPlayAlwaysFinishesAndConservesChips() {
        repeat(300) { seed ->
            val rnd = Random(seed)
            val n = 2 + seed % 5
            val settings = HitStaySettings(startChips = 10 + seed % 30, raiseBaseEvery = 1 + seed % 10)
            var s = HitStayEngine.start(settings, players(n), seed = seed.toLong())
            val total = s.chips.values.sum()
            var steps = 0
            while (!s.isOver) {
                check(steps++ < 20_000) { "seed $seed did not finish" }
                val r = s.round
                if (r == null || r.phase == Phase.DONE) {
                    s = HitStayEngine.beginRound(s)
                    continue
                }
                s = when (r.phase) {
                    Phase.REVEAL -> HitStayEngine.chooseReveal(s, r.awaitingReveal.first(), rnd.nextInt(3))
                    Phase.HITS -> {
                        val id = r.toAct!!
                        if (r.seat(id).hand.total < r.limit - 2 && rnd.nextInt(4) != 0) HitStayEngine.hit(s, id) else HitStayEngine.stay(s, id)
                    }
                    else -> {
                        val id = r.toAct!!
                        val min = r.minRaiseTo(id)
                        when {
                            rnd.nextInt(6) == 0 -> HitStayEngine.fold(s, id)
                            min != null && rnd.nextInt(3) == 0 -> HitStayEngine.raiseTo(s, id, rnd.nextInt(min, r.maxRaiseTo(id) + 1))
                            r.toCall(id) > 0 -> HitStayEngine.call(s, id)
                            min != null -> HitStayEngine.raiseTo(s, id, min)
                            else -> HitStayEngine.fold(s, id)
                        }
                    }
                }
                assertEquals("seed $seed", total, s.chips.values.sum())
                assertTrue(s.chips.values.all { it >= 0 })
            }
            assertEquals(1, s.standings.first().size)
            assertEquals(n, s.standings.flatten().size)
        }
    }

    private fun assertThrows(block: () -> Unit) {
        try {
            block()
        } catch (e: IllegalMoveException) {
            return
        }
        throw AssertionError("expected an illegal move")
    }
}
