package com.andrewjsohn.hitstay.net

import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.HitStaySettings
import com.andrewjsohn.hitstay.game.Phase
import kotlinx.coroutines.delay
import kotlinx.coroutines.runBlocking
import kotlinx.coroutines.withTimeout
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/**
 * A host and three phones play complete games over real TCP sockets on localhost. Checks that every
 * game finishes, chips are conserved, and no device ever receives another player's hidden cards,
 * the deck or the seed; and that a phone that drops out mid-game gets its seat back.
 */
class NetworkPlayTest {

    private class Phone(val name: String, port: Int) {
        val id = "phone-$name-${Random.nextInt()}"
        var conn = ClientConnection("127.0.0.1", port, id, name)
        val seen = mutableListOf<Snapshot>()
        fun reconnect(port: Int) {
            conn = ClientConnection("127.0.0.1", port, id, name)
            conn.start()
        }
    }

    private suspend fun until(timeoutMs: Long = 15_000, what: String, check: () -> Boolean) {
        try {
            withTimeout(timeoutMs) {
                while (!check()) delay(10)
            }
        } catch (e: kotlinx.coroutines.TimeoutCancellationException) {
            throw AssertionError("timed out waiting for: $what")
        }
    }

    /** Fails if [view] (sent to [me]) carries anything [me] may not know. */
    private fun assertNoLeak(view: Snapshot, truth: GameState?) {
        val g = view.game ?: return
        val r = g.round ?: return
        assertEquals(0L, g.seed)
        assertTrue(r.deck.all { it == UNKNOWN_CARD })
        val shown = if (r.phase == Phase.DONE) r.result?.shown.orEmpty() else emptyList()
        for ((id, s) in r.seats) {
            if (id == view.you || id in shown) continue
            s.hand.dealt.forEachIndexed { i, v ->
                if (i != s.hand.revealIndex) assertEquals("seat $id hidden card leaked to ${view.you}", UNKNOWN_CARD, v)
            }
            if (r.phase == Phase.REVEAL) assertEquals(null, s.hand.revealIndex)
        }
        // Face-up information must match the truth (when the view is of the same moment).
        val tr = truth?.round ?: return
        if (tr.number == r.number && tr.events.size == view.seq) for ((id, s) in r.seats) assertEquals(tr.seat(id).hand.hits, s.hand.hits)
    }

    @Test fun fourPhonesPlayCompleteGames() = runBlocking {
        val controller = HostController("Host", Random(1))
        val server = HostServer(controller, port = 0, bindAddress = "127.0.0.1")
        server.start()
        val phones = listOf("Ana", "Bo", "Cy").map { Phone(it, server.port) }
        phones.forEach { it.conn.start() }
        until(what = "everyone joined") { server.hostView.value.table.players.size == 4 && phones.all { it.conn.snapshot.value != null } }
        // Seats are assigned in arrival order: map them from each phone's own view.
        val bySeat = phones.associateBy { it.conn.snapshot.value!!.you }
        server.mutate { updateSettings(HitStaySettings(startChips = 8), randomFirst = true) }
        assertTrue(server.mutate { startGame() })

        val rnd = Random(5)
        var games = 0
        var dropped = false
        while (games < 2) {
            val host = server.hostView.value
            when (host.stage) {
                Stage.INTRO -> server.mutate { roll() }
                Stage.ROLLED -> server.mutate { deal() }
                Stage.RESULT -> server.mutate { nextRound() }
                Stage.OVER -> {
                    val truth = server.mutate { game!! }
                    assertEquals(8 * 4, truth.chips.values.sum())
                    games++
                    if (games < 2) {
                        // A rematch goes back to the lobby with everyone still connected.
                        assertTrue(server.mutate { playAgain() })
                        assertEquals(Stage.LOBBY, server.hostView.value.stage)
                        assertEquals(4, server.hostView.value.table.players.size)
                        assertTrue(server.mutate { startGame() })
                    }
                }
                Stage.CHOOSING, Stage.TABLE -> {
                    // Whoever is awaited acts from the view on their own device.
                    val waiting = server.mutate { waitingOn }
                    for (seat in waiting) {
                        val phone = bySeat[seat]
                        // One phone drops out mid-game once and comes back.
                        if (!dropped && phone != null && host.stage == Stage.TABLE) {
                            dropped = true
                            phone.conn.leave()
                            until(what = "seat marked gone") { !server.hostView.value.player(seat)!!.connected }
                            phone.reconnect(server.port)
                            until(what = "seat back") { server.hostView.value.player(seat)!!.connected }
                        }
                        val view = if (phone == null) server.hostView.value else {
                            until(what = "phone in sync") {
                                val v = phone.conn.snapshot.value
                                v != null && v.seq == host.seq && v.stage == host.stage
                            }
                            phone.conn.snapshot.value!!
                        }
                        val action = choose(view, seat, rnd) ?: continue
                        val r = view.game!!.round!!
                        if (phone == null) server.mutate { act(seat, action, r.number, view.seq) }
                        else phone.conn.act(action, r.number, view.seq)
                        val hv = server.hostView.value
                        val truthEvents = server.mutate { game!!.round!!.events }
                        until(what = "move applied: truthEvents=$truthEvents waitingTruth=$waiting seat=$seat action=$action stage=${host.stage} phase=${r.phase} viewSeq=${view.seq} hostSeq=${hv.seq} round=${r.number}/${hv.game?.round?.number} toAct=${hv.game?.round?.toAct} awaiting=${hv.game?.round?.awaitingReveal} connected=${hv.player(seat)?.connected}") { server.hostView.value.seq > view.seq || server.hostView.value.stage != host.stage }
                        break
                    }
                }
                Stage.LOBBY -> error("unexpected lobby")
            }
            // Every phone's latest view must be clean.
            val truth = server.mutate { game }
            phones.forEach { p -> p.conn.snapshot.value?.let { assertNoLeak(it, truth) } }
        }
        server.close()
        until(what = "phones notified") { phones.all { it.conn.link.value is LinkState.Ended } }
        assertTrue(dropped)
    }

    @Test fun staleOrDuplicateMovesAreIgnored() = runBlocking {
        val controller = HostController("Host", Random(2))
        val server = HostServer(controller, port = 0, bindAddress = "127.0.0.1")
        server.start()
        val phone = Phone("Ana", server.port).also { it.conn.start() }
        until(what = "joined") { server.hostView.value.table.players.size == 2 }
        server.mutate { startGame(); roll(); deal() }
        val r = server.hostView.value.game!!.round!!
        // The host chooses; then the same stamped move twice from the phone: only one applies.
        server.mutate { act(HOST_SEAT, NetAction.Reveal(0), r.number, r.events.size) }
        // The phone's own view is shorter (the host's choice is hidden) but stamps the host's count.
        until(what = "phone synced") { phone.conn.snapshot.value?.seq == 1 }
        val view = phone.conn.snapshot.value!!
        assertEquals(0, view.game!!.round!!.events.size)
        phone.conn.act(NetAction.Reveal(1), view.game!!.round!!.number, view.seq)
        phone.conn.act(NetAction.Reveal(2), view.game!!.round!!.number, view.seq)
        until(what = "phone choice applied") { server.hostView.value.stage == Stage.TABLE }
        delay(300)
        val final = server.mutate { game!!.round!! }
        assertEquals(1, final.seat(2).hand.revealIndex)
        assertEquals(2, final.events.size)
        server.close()
    }

    @Test fun simultaneousChoicesAllCountButStaleBetsDoNot() = runBlocking {
        val controller = HostController("Host", Random(4))
        val server = HostServer(controller, port = 0, bindAddress = "127.0.0.1")
        server.start()
        val ana = Phone("Ana", server.port).also { it.conn.start() }
        val ben = Phone("Ben", server.port).also { it.conn.start() }
        until(what = "joined") { server.hostView.value.table.players.size == 3 }
        server.mutate { startGame(); roll(); deal() }
        until(what = "phones dealt") { listOf(ana, ben).all { it.conn.snapshot.value?.stage == Stage.CHOOSING } }
        // Both phones choose from the same screen (seq 0) while the host chooses too.
        val a = ana.conn.snapshot.value!!
        val b = ben.conn.snapshot.value!!
        server.mutate { act(HOST_SEAT, NetAction.Reveal(0), a.game!!.round!!.number, 0) }
        ana.conn.act(NetAction.Reveal(1), a.game!!.round!!.number, a.seq)
        ben.conn.act(NetAction.Reveal(2), b.game!!.round!!.number, b.seq)
        until(what = "everyone chose") { server.hostView.value.stage == Stage.TABLE }
        // A betting move stamped with an old count is ignored.
        val r = server.mutate { game!!.round!! }
        val actor = r.toAct!!
        val applied = server.mutate { act(actor, NetAction.Fold, r.number, r.events.size - 1) }
        assertEquals(false, applied)
        assertEquals(r.events.size, server.mutate { game!!.round!!.events.size })
        server.close()
    }

    @Test fun lateJoinersAreRefusedButReturningPlayersGetTheirSeat() = runBlocking {
        val controller = HostController("Host", Random(3))
        val server = HostServer(controller, port = 0, bindAddress = "127.0.0.1")
        server.start()
        val ana = Phone("Ana", server.port).also { it.conn.start() }
        until(what = "joined") { server.hostView.value.table.players.size == 2 }
        server.mutate { startGame() }
        val late = Phone("Late", server.port).also { it.conn.start() }
        until(what = "refused") { late.conn.link.value is LinkState.Refused }
        ana.conn.leave()
        until(what = "gone") { !server.hostView.value.player(2)!!.connected }
        ana.reconnect(server.port)
        until(what = "back") { server.hostView.value.player(2)!!.connected && ana.conn.snapshot.value?.you == 2 }
        server.close()
    }

    @Test fun aSecondPhoneWithTheSameIdTakesTheSeatAndTheFirstStops() = runBlocking {
        val server = HostServer(HostController("Host", Random(5)), port = 0, bindAddress = "127.0.0.1")
        server.start()
        val first = Phone("Ana", server.port).also { it.conn.start() }
        until(what = "first seated") { first.conn.snapshot.value?.you == 2 }
        val second = ClientConnection("127.0.0.1", server.port, first.id, "Ana")
        second.start()
        until(what = "second seated") { second.snapshot.value?.you == 2 }
        until(what = "first told") { (first.conn.link.value as? LinkState.Ended)?.title == "Joined elsewhere" }
        delay(1500) // the first phone must not reconnect and steal the seat back
        assertEquals(LinkState.Online, second.link.value)
        assertEquals(2, server.hostView.value.table.players.size)
        server.close()
    }

    @Test fun anOverlongLineClosesThatConnectionOnly() = runBlocking {
        val server = HostServer(HostController("Host", Random(6)), port = 0, bindAddress = "127.0.0.1")
        server.start()
        val ana = Phone("Ana", server.port).also { it.conn.start() }
        until(what = "joined") { server.hostView.value.table.players.size == 2 }
        val closedByHost = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            java.net.Socket("127.0.0.1", server.port).use { s ->
                s.soTimeout = 10_000
                runCatching { s.getOutputStream().apply { write(ByteArray(64 * 1024) { 'a'.code.toByte() }); flush() } }
                runCatching { s.getInputStream().read() }.getOrDefault(-1) == -1
            }
        }
        assertTrue(closedByHost)
        assertEquals(LinkState.Online, ana.conn.link.value)
        server.close()
    }

    @Test fun aDeviceThatNeverSaysHelloIsDisconnected() = runBlocking {
        val server = HostServer(HostController("Host", Random(7)), port = 0, bindAddress = "127.0.0.1")
        server.start()
        val dropped = kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) {
            java.net.Socket("127.0.0.1", server.port).use { s ->
                // Keeps the connection busy with empty lines, which used to reset the timeout forever.
                val start = System.nanoTime()
                while (System.nanoTime() - start < 12_000_000_000L) {
                    if (runCatching { s.getOutputStream().apply { write('\n'.code); flush() } }.isFailure) return@use true
                    s.soTimeout = 1_000
                    val r = runCatching { s.getInputStream().read() }
                    if (r.getOrNull() == -1 || (r.isFailure && r.exceptionOrNull() !is java.net.SocketTimeoutException)) return@use true
                }
                false
            }
        }
        assertTrue("host kept a silent connection open", dropped)
        server.close()
    }

    /** A legal move for [seat] using only what its own device can see. */
    private fun choose(view: Snapshot, seat: Int, rnd: Random): NetAction? {
        val r = view.game?.round ?: return null
        return when (r.phase) {
            Phase.REVEAL -> NetAction.Reveal(rnd.nextInt(3))
            Phase.HITS -> if (r.seat(seat).hand.total < r.limit - 2 && rnd.nextInt(3) != 0) NetAction.Hit else NetAction.Stay
            Phase.BET1, Phase.BET2 -> {
                val min = r.minRaiseTo(seat)
                when {
                    rnd.nextInt(7) == 0 -> NetAction.Fold
                    min != null && rnd.nextInt(3) == 0 -> NetAction.Raise(rnd.nextInt(min, r.maxRaiseTo(seat) + 1))
                    r.toCall(seat) > 0 -> NetAction.Call
                    min != null -> NetAction.Raise(min)
                    else -> NetAction.Fold
                }
            }
            Phase.DONE -> null
        }
    }
}
