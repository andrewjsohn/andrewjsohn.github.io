package com.andrewjsohn.hitstay.net

import com.andrewjsohn.hitstay.game.FULL_DECK
import com.andrewjsohn.hitstay.game.HitStayEngine
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.Phase
import com.andrewjsohn.hitstay.game.Player
import com.andrewjsohn.hitstay.game.RoundEvent
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class RedactionTest {

    private val players = (1..3).map { Player(it, "P$it") }

    private fun deck(vararg hands: List<Int>, rest: List<Int> = emptyList()): List<Int> {
        val used = hands.flatMap { it } + rest
        val left = FULL_DECK.toMutableList()
        used.forEach { check(left.remove(it)) }
        return used + left
    }

    private fun dealt() = HitStayEngine.beginRound(
        HitStayEngine.start(HitStaySettings(), players, seed = 99, first = 1),
        limit = 9,
        deck = deck(listOf(7, 6, 5), listOf(4, 4, 3), listOf(2, 2, 1), rest = listOf(-1, 3)),
    )

    @Test fun ownCardsOnlyAndNoDeckOrSeed() {
        val g = dealt().redactedFor(2)
        val r = g.round!!
        assertEquals(0L, g.seed)
        assertTrue(r.deck.all { it == UNKNOWN_CARD })
        assertEquals(FULL_DECK.size - 9, r.deck.size)
        assertEquals(listOf(4, 4, 3), r.seat(2).hand.dealt)
        assertEquals(listOf(0, 0, 0), r.seat(1).hand.dealt)
        assertEquals(listOf(0, 0, 0), r.seat(3).hand.dealt)
    }

    @Test fun choicesStaySecretUntilEveryoneHasChosen() {
        var g = dealt()
        g = HitStayEngine.chooseReveal(g, 1, 0)
        val forP2 = g.redactedFor(2).round!!
        assertNull(forP2.seat(1).hand.revealIndex)
        assertTrue(forP2.events.none { it is RoundEvent.Reveal })
        // Player 1 sees their own choice.
        assertEquals(0, g.redactedFor(1).round!!.seat(1).hand.revealIndex)
        g = HitStayEngine.chooseReveal(g, 2, 1)
        g = HitStayEngine.chooseReveal(g, 3, 2)
        val after = g.redactedFor(2).round!!
        assertEquals(Phase.BET1, after.phase)
        assertEquals(listOf(7, 0, 0), after.seat(1).hand.dealt) // only the face-up card
        assertEquals(listOf(0, 0, 1), after.seat(3).hand.dealt)
    }

    @Test fun showdownShowsOnlyThoseStillIn() {
        var g = dealt()
        for (id in 1..3) g = HitStayEngine.chooseReveal(g, id, 0)
        g = HitStayEngine.raiseTo(g, 1, 1)
        g = HitStayEngine.fold(g, 2)
        g = HitStayEngine.call(g, 3)
        g = HitStayEngine.stay(g, 1)
        g = HitStayEngine.hit(g, 3) // -1
        g = HitStayEngine.stay(g, 3)
        g = HitStayEngine.raiseTo(g, 1, 1)
        g = HitStayEngine.call(g, 3)
        assertEquals(Phase.DONE, g.round!!.phase)
        val forP3 = g.redactedFor(3)
        // Player 1 was shown at the showdown; player 2 folded and stays hidden, in history too.
        assertEquals(listOf(7, 6, 5), forP3.round!!.seat(1).hand.dealt)
        assertEquals(listOf(4, 0, 0), forP3.round!!.seat(2).hand.dealt)
        assertEquals(listOf(4, 0, 0), forP3.history.last().seat(2).hand.dealt)
    }

    @Test fun joinCodes() {
        assertEquals("192.168.1.23" to DEFAULT_PORT, parseJoinCode(" 192.168.1.23 "))
        assertEquals("10.0.0.5" to 51000, parseJoinCode("10.0.0.5:51000"))
        assertNull(parseJoinCode("hello"))
        assertNull(parseJoinCode("300.1.1.1"))
        assertNull(parseJoinCode("1.2.3.4:99999"))
        assertEquals("192.168.1.23", joinCode("192.168.1.23", DEFAULT_PORT))
        assertEquals("192.168.1.23:5000", joinCode("192.168.1.23", 5000))
    }

    @Test fun protocolRoundTrips() {
        val msg = ClientMsg.Act(NetAction.Raise(7), round = 3, seq = 12)
        assertEquals(msg, decodeClient(msg.encode()))
        val snap = HostController("Host").snapshotFor(HOST_SEAT)
        assertEquals(ServerMsg.State(snap), decodeServer(ServerMsg.State(snap).encode()))
        val g = dealt().redactedFor(1)
        val back = decodeServer(ServerMsg.State(snap.copy(game = g)).encode()) as ServerMsg.State
        assertEquals(g, back.snapshot.game)
    }
}
