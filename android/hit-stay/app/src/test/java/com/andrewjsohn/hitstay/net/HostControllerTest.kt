package com.andrewjsohn.hitstay.net

import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.Phase
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HostControllerTest {

    /** Plays the current game to the end: connected players call and stay, the host covers absent ones. */
    private fun HostController.playToEnd() {
        var steps = 0
        while (stage != Stage.OVER) {
            check(steps++ < 100_000) { "game did not end" }
            when (stage) {
                Stage.INTRO -> roll()
                Stage.ROLLED -> deal()
                Stage.RESULT -> nextRound()
                Stage.CHOOSING, Stage.TABLE -> {
                    val seat = waitingOn.first()
                    val r = game!!.round!!
                    if (!isConnected(seat)) {
                        assertTrue(actForAbsent(seat, r.number, r.events.size))
                    } else {
                        val move = when (r.phase) {
                            Phase.REVEAL -> NetAction.Reveal(0)
                            Phase.HITS -> NetAction.Stay
                            else -> if (r.toCall(seat) > 0) NetAction.Call else r.minRaiseTo(seat)?.let { NetAction.Raise(it) } ?: NetAction.Fold
                        }
                        assertTrue(act(seat, move, r.number, r.events.size))
                    }
                }
                else -> error("stuck at $stage")
            }
        }
    }

    @Test fun rematchReturnsToTheLobbyWithoutPlayersWhoLeft() {
        val c = HostController("Host", Random(9))
        val ana = (c.join("ana-id", "Ana") as JoinResult.Seated).seatId
        val ben = (c.join("ben-id", "Ben") as JoinResult.Seated).seatId
        c.updateSettings(HitStaySettings(startChips = 20, raiseBaseEvery = 5), randomFirst = false)
        assertTrue(c.startGame())
        c.disconnected(ana)
        c.disconnected(ben)
        c.playToEnd()
        // Ana comes back before the rematch; Ben doesn't.
        assertEquals(JoinResult.Seated(ana, returning = true), c.join("ana-id", "Ana"))
        assertTrue(c.playAgain())
        assertEquals(Stage.LOBBY, c.stage)
        assertEquals(listOf(HOST_SEAT, ana), c.seatIds)
        // New phones may join the rematch.
        assertTrue(c.join("cy-id", "Cy") is JoinResult.Seated)
        assertTrue(c.startGame())
        assertEquals(3, c.game!!.players.size)
    }

    @Test fun actingForAnAbsentPlayerNeedsTheCurrentScreen() {
        val c = HostController("Host", Random(10))
        val ana = (c.join("ana-id", "Ana") as JoinResult.Seated).seatId
        c.updateSettings(HitStaySettings(), randomFirst = false)
        assertTrue(c.startGame())
        c.roll()
        c.deal()
        c.disconnected(ana)
        val r = c.game!!.round!!
        // Choosing: other players' picks may land first, so the move count doesn't matter.
        assertTrue(c.act(HOST_SEAT, NetAction.Reveal(0), r.number, 0))
        assertTrue(c.actForAbsent(ana, r.number, 0))
        assertEquals(Stage.TABLE, c.stage)
        val t = c.game!!.round!!
        val absentTurn = generateSequence { c.game!!.round!! }.first { round ->
            if (round.toAct == ana) true else {
                val seat = round.toAct!!
                val move = if (round.toCall(seat) > 0) NetAction.Call else NetAction.Raise(round.minRaiseTo(seat)!!)
                assertTrue(c.act(seat, move, round.number, round.events.size))
                false
            }
        }
        assertTrue(t.number == absentTurn.number)
        // A double tap: the second, stale "Fold for Ana" is ignored.
        assertTrue(c.actForAbsent(ana, absentTurn.number, absentTurn.events.size))
        assertFalse(c.actForAbsent(ana, absentTurn.number, absentTurn.events.size))
    }
}
