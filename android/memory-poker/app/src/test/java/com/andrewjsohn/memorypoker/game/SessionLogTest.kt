package com.andrewjsohn.memorypoker.game

import com.andrewjsohn.memorypoker.poker.PickSolver
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test
import kotlin.random.Random

class SessionLogTest {

    @Test fun encodeDecodeAndReplayRebuildTheSameGame() {
        val rnd = Random(5)
        val players = listOf(Player(0, "Jae Jae"), Player(1, "Nuck|sal;:,"), Player(2, "이도"))
        var log = SessionLog(GameMode.LADDER, GameSettings(memorizeSeconds = 15, pickSeconds = 45, memorizeStyle = MemorizeStyle.TOGETHER, eliminationSpots = 1), players, seed = -42)
        var state = log.start()
        repeat(60) {
            if (state.isOver) return@repeat
            val step = state.round?.step
            if (state.ladderUpdate == null && step is Step.Board && step.pick) {
                val slots = (0 until GRID_SIZE).shuffled(rnd).take(2)
                val a = SessionLog.Action.Pick(step.viewerId!!, PlayerPick(slots, autoFilled = rnd.nextInt(3)))
                log = log.with(a)
                state = GameEngine.submitPick(state, a.playerId, a.pick)
            } else {
                log = log.with(SessionLog.Action.Advance)
                state = GameEngine.advance(state)
            }
        }
        val decoded = SessionLog.decode(log.encode())!!
        assertEquals(log, decoded)
        assertEquals(state, decoded.replay())
    }

    @Test fun malformedInputIsRejected() {
        assertNull(SessionLog.decode(null))
        assertNull(SessionLog.decode(""))
        assertNull(SessionLog.decode("v0\u001EGARBAGE"))
    }

    @Test fun regularRoundsRotateEvenWithTiebreaks() {
        // Everyone always finds the best hand, so every regular round is followed by tiebreaks.
        val n = 4
        val players = (0 until n).map { Player(it, "P$it") }
        var s = GameEngine.start(GameMode.SHOWDOWN, GameSettings(rounds = 8, replayTies = true), players, seed = 3)
        val firsts = mutableListOf<Int>()
        var tiebreaksPlayed = 0
        var guard = 0
        while (!s.isOver && guard++ < 2000) {
            val r = s.round!!
            if (r.stepIndex == 0 && r.kind == RoundKind.REGULAR) firsts += r.participants.first()
            if (r.stepIndex == 0 && r.kind == RoundKind.TIEBREAK) tiebreaksPlayed++
            val step = r.step
            s = if (step is Step.Board && step.pick) {
                val solver = PickSolver(r.deal.grid, r.deal.shared)
                // Settle each tiebreak by having only the first picker find the best hand.
                val best = solver.bestPicks.first().slots
                val worst = solver.outcomes.last().slots
                val chosen = if (r.kind == RoundKind.TIEBREAK && step.viewerId != r.participants.first()) worst else best
                GameEngine.submitPick(s, step.viewerId!!, PlayerPick(listOf(chosen.first, chosen.second)))
            } else GameEngine.advance(s)
        }
        assertEquals(listOf(0, 1, 2, 3, 0, 1, 2, 3), firsts)
        assertEquals(8, tiebreaksPlayed)
    }
}
