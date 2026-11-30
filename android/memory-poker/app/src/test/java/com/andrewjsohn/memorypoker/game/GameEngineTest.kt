package com.andrewjsohn.memorypoker.game

import com.andrewjsohn.memorypoker.poker.PickSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class GameEngineTest {

    private fun players(n: Int) = (0 until n).map { Player(it, "P$it") }

    /** Drives the game to completion; [chooser] picks slots for a player given the round. */
    private fun playOut(
        start: GameState,
        maxSteps: Int = 10_000,
        chooser: (GameState, Int) -> PlayerPick = { s, _ -> bestPick(s) },
    ): GameState {
        var s = start
        var n = 0
        while (!s.isOver) {
            check(n++ < maxSteps) { "Game did not finish" }
            val step = s.round?.step
            s = if (s.ladderUpdate == null && step is Step.Board && step.pick) {
                GameEngine.submitPick(s, step.viewerId!!, chooser(s, step.viewerId))
            } else GameEngine.advance(s)
        }
        return s
    }

    private fun bestPick(s: GameState): PlayerPick {
        val r = s.round!!
        val b = PickSolver(r.deal.grid, r.deal.shared).bestPicks.first().slots
        return PlayerPick(listOf(b.first, b.second))
    }

    private fun randomPick(rnd: Random) = (0 until GRID_SIZE).shuffled(rnd).take(2).let { PlayerPick(it) }

    @Test fun privateStepsForTwoPlayers() {
        val steps = GameEngine.stepsFor(listOf(3, 7), MemorizeStyle.PRIVATE, solo = false)
        assertEquals(
            listOf(
                Step.Intro,
                Step.Pass(3), Step.Board(3, memorize = true, pick = true),
                Step.Pass(7), Step.Board(7, memorize = true, pick = true),
                Step.Pass(null), Step.Reveal,
            ),
            steps,
        )
    }

    @Test fun togetherSteps() {
        val steps = GameEngine.stepsFor(listOf(1, 2), MemorizeStyle.TOGETHER, solo = false)
        assertEquals(
            listOf(
                Step.Intro,
                Step.Board(null, memorize = true, pick = false),
                Step.Pass(1), Step.Board(1, memorize = false, pick = true),
                Step.Pass(2), Step.Board(2, memorize = false, pick = true),
                Step.Pass(null), Step.Reveal,
            ),
            steps,
        )
    }

    @Test fun soloSteps() {
        assertEquals(
            listOf(Step.Intro, Step.Board(0, memorize = true, pick = true), Step.Reveal),
            GameEngine.stepsFor(listOf(0), MemorizeStyle.PRIVATE, solo = true),
        )
    }

    @Test fun soloPlaysConfiguredRounds() {
        val s = playOut(GameEngine.start(GameMode.SOLO, GameSettings(rounds = 7), players(1), seed = 1))
        assertEquals(7, s.history.size)
        assertEquals(7, s.roundsCompleted)
        assertNull(s.round)
    }

    @Test fun dealsAreDistinctAndDeterministic() {
        val a = GameEngine.start(GameMode.SOLO, GameSettings(), players(1), seed = 99)
        val b = GameEngine.start(GameMode.SOLO, GameSettings(), players(1), seed = 99)
        assertEquals(a.round!!.deal, b.round!!.deal)
        val done = playOut(a)
        assertEquals(done.history.size, done.history.map { it.deal }.toSet().size)
    }

    @Test fun showdownSplitWhenNotReplaying() {
        // Everyone finds the best hand, so every round is a tie at the top.
        val s = playOut(GameEngine.start(GameMode.SHOWDOWN, GameSettings(rounds = 3, replayTies = false), players(3), seed = 5))
        assertEquals(3, s.history.size)
        assertEquals(mapOf(0 to 3, 1 to 3, 2 to 3), s.scores)
        assertEquals(listOf(listOf(0, 1, 2)), s.scoreStandings.map { it.sorted() })
    }

    @Test fun showdownReplaysTopTieAmongTiedPlayersOnly() {
        var s = GameEngine.start(GameMode.SHOWDOWN, GameSettings(rounds = 1, replayTies = true), players(3), seed = 11)
        val rnd = Random(3)
        // Round 1: players 0 and 1 find the best hand; player 2 picks something worse.
        while (s.round!!.step != Step.Reveal) {
            val step = s.round!!.step
            s = if (step is Step.Board && step.pick) {
                val id = step.viewerId!!
                val solver = PickSolver(s.round!!.deal.grid, s.round!!.deal.shared)
                val pick = if (id == 2) solver.outcomes.last().slots else solver.bestPicks.first().slots
                GameEngine.submitPick(s, id, PlayerPick(listOf(pick.first, pick.second)))
            } else GameEngine.advance(s)
        }
        val outcome = s.round!!.outcome!!
        assertTrue(outcome.isTopTie)
        assertEquals(setOf(0, 1), outcome.topGroup.toSet())
        s = GameEngine.advance(s)
        val tb = s.round!!
        assertEquals(RoundKind.TIEBREAK, tb.kind)
        assertEquals(1, tb.number)
        assertEquals(setOf(0, 1), tb.participants.toSet())
        assertEquals(0, s.roundsCompleted)
        assertTrue(s.scores.values.all { it == 0 })
        // Settle the tiebreak with player 0 picking best and 1 picking randomly-worse.
        s = playOut(s) { st, id ->
            val solver = PickSolver(st.round!!.deal.grid, st.round!!.deal.shared)
            val p = if (id == 0) solver.bestPicks.first().slots else solver.outcomes.last().slots
            PlayerPick(listOf(p.first, p.second))
        }
        assertEquals(1, s.scores[0])
        assertEquals(0, s.scores[1])
        assertEquals(0, s.scores[2])
        assertEquals(1, s.roundsCompleted)
        assertTrue(rnd.nextInt() != 0 || true)
    }

    @Test fun showdownWinnerTakesPoint() {
        var s = GameEngine.start(GameMode.SHOWDOWN, GameSettings(rounds = 2), players(2), seed = 21)
        s = playOut(s) { st, id ->
            val solver = PickSolver(st.round!!.deal.grid, st.round!!.deal.shared)
            val p = if (id == 1) solver.bestPicks.first().slots else solver.outcomes.last().slots
            PlayerPick(listOf(p.first, p.second))
        }
        assertEquals(mapOf(0 to 0, 1 to 2), s.scores)
        assertEquals(listOf(listOf(1), listOf(0)), s.scoreStandings)
    }

    @Test fun pickOrderRotates() {
        var s = GameEngine.start(GameMode.SHOWDOWN, GameSettings(rounds = 3, replayTies = false), players(3), seed = 2)
        val firsts = mutableListOf<Int>()
        while (!s.isOver) {
            val r = s.round!!
            if (r.stepIndex == 0) firsts += r.participants.first()
            val step = r.step
            s = if (step is Step.Board && step.pick) GameEngine.submitPick(s, step.viewerId!!, bestPick(s)) else GameEngine.advance(s)
        }
        assertEquals(listOf(0, 1, 2), firsts)
    }

    @Test(expected = IllegalStateException::class)
    fun cannotPickOutOfTurn() {
        var s = GameEngine.start(GameMode.SHOWDOWN, GameSettings(), players(2), seed = 2)
        s = GameEngine.advance(s) // intro -> pass
        GameEngine.submitPick(s, s.round!!.participants.first(), PlayerPick(listOf(0, 1)))
    }

    @Test fun ladderFinishesWithEliminations() {
        repeat(40) { seed ->
            val rnd = Random(seed)
            val n = 2 + seed % 7
            val zone = if (n >= 4 && seed % 2 == 0) 2 else 1
            val s = playOut(
                GameEngine.start(GameMode.LADDER, GameSettings(eliminationSpots = zone), players(n), seed = seed.toLong()),
            ) { _, _ -> randomPick(rnd) }
            val ladder = s.ladder!!
            assertTrue(ladder.isSettled)
            assertEquals(zone, ladder.eliminated.size)
            assertEquals(n, ladder.order.toSet().size)
            // Every player who finished inside the zone has had a challenge.
            ladder.eliminated.forEach { assertTrue(it in ladder.challenged) }
        }
    }

    @Test fun ladderTieTriggersRematch() {
        var s = GameEngine.start(GameMode.LADDER, GameSettings(), players(3), seed = 8)
        // Both players find the best hand -> tie.
        while (s.ladderUpdate == null) {
            val step = s.round!!.step
            s = if (step is Step.Board && step.pick) GameEngine.submitPick(s, step.viewerId!!, bestPick(s)) else GameEngine.advance(s)
        }
        assertTrue(s.ladderUpdate!!.event is LadderEvent.Tied)
        s = GameEngine.advance(s)
        assertEquals(RoundKind.REMATCH, s.round!!.kind)
        assertEquals(setOf(2, 1), s.round!!.participants.toSet())
    }

    @Test fun startsLadderWithBottomChallenger() {
        val s = GameEngine.start(GameMode.LADDER, GameSettings(), players(4), seed = 1)
        assertEquals(3, s.ladder!!.challenger)
        assertEquals(2, s.ladder!!.defender)
        assertEquals(RoundKind.DUEL, s.round!!.kind)
        assertNotNull(s.round)
        assertFalse(s.isOver)
    }
}
