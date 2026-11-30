package com.andrewjsohn.memorypoker.game

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class LadderTest {

    @Test fun climbingThenLosing() {
        // A B C D, D challenges.
        var l = LadderState.start(listOf(1, 2, 3, 4), zone = 1)
        assertEquals(4, l.challenger)
        assertEquals(3, l.defender)

        var (n, e) = LadderRules.applyDuel(l, winner = 4)
        assertEquals(listOf(1, 2, 4, 3), n.order)
        assertEquals(LadderEvent.Climbed(4, 3, 2, reachedTop = false), e)
        assertEquals(4, n.challenger)
        assertEquals(2, n.defender)
        l = n

        LadderRules.applyDuel(l, winner = 2).let { (n2, e2) -> n = n2; e = e2 }
        assertEquals(LadderEvent.Stopped(4, 2, 2), e)
        // D challenged; C (pushed into the zone, not yet challenged) is next.
        assertEquals(3, n.challenger)
        assertEquals(4, n.defender)
        l = n

        LadderRules.applyDuel(l, winner = 4).let { (n2, e2) -> n = n2; e = e2 }
        // C lost; zone holds C who has challenged -> settled.
        assertNull(n.challenger)
        assertTrue(n.isSettled)
        assertEquals(listOf(3), n.eliminated)
    }

    @Test fun reachingTheTopEndsChallenge() {
        var l = LadderState.start(listOf(1, 2), zone = 1)
        val (n, e) = LadderRules.applyDuel(l, winner = 2)
        assertEquals(LadderEvent.Climbed(2, 1, 0, reachedTop = true), e)
        assertEquals(listOf(2, 1), n.order)
        // 1 is now in the zone and has not challenged.
        assertEquals(1, n.challenger)
        l = n
        val (n2, _) = LadderRules.applyDuel(l, winner = 2)
        assertTrue(n2.isSettled)
        assertEquals(listOf(1), n2.eliminated)
    }

    @Test fun tieKeepsEverythingButCountsDuel() {
        val l = LadderState.start(listOf(1, 2, 3), zone = 1)
        val (n, e) = LadderRules.applyDuel(l, winner = null)
        assertEquals(LadderEvent.Tied(3, 2), e)
        assertEquals(l.order, n.order)
        assertEquals(l.challenger, n.challenger)
        assertEquals(1, n.duelsPlayed)
    }

    @Test fun zonePlayersChallengeInOrderOfEntry() {
        // 4th and 5th start in the zone: 4th goes first, then 5th, then anyone who fell in later.
        var l = LadderState.start(listOf(1, 2, 3, 4, 5), zone = 2)
        assertEquals(4, l.challenger)
        assertEquals(3, l.defender)
        assertEquals(listOf(5), l.queue)
        l = LadderRules.applyDuel(l, winner = 4).first // 4 climbs; 3 drops into the zone
        assertEquals(listOf(1, 2, 4, 3, 5), l.order)
        assertEquals(4, l.challenger)
        assertEquals(listOf(5, 3), l.queue)
        l = LadderRules.applyDuel(l, winner = 2).first // 4's run ends in 3rd
        assertEquals(5, l.challenger) // 5 was waiting longer than 3
        assertEquals(3, l.defender)
        l = LadderRules.applyDuel(l, winner = 3).first // 5 loses
        assertEquals(3, l.challenger)
        assertEquals(4, l.defender)
        l = LadderRules.applyDuel(l, winner = 4).first // 3 loses
        assertTrue(l.isSettled)
        assertEquals(listOf(3, 5), l.eliminated)
    }

    /**
     * Reconstructs the broadcast (S3 Ep. 2): from the top, Top, Xitsuh, Stella, John, Jae Jae,
     * Nucksal (15th), Yi Do (16th); bottom two in the zone. Nucksal ties then beats Jae Jae and
     * loses to John. Yi Do loses to Jae Jae. Jae Jae beats Nucksal, John, Stella and Xitsuh, then
     * loses. Nucksal and Yi Do are eliminated, as on the show.
     */
    @Test fun reproducesBroadcastLadder() {
        val top = 10; val xit = 11; val stella = 12; val john = 13; val jae = 14; val nuck = 15; val yi = 16
        var l = LadderState.start(listOf(top, xit, stella, john, jae, nuck, yi), zone = 2)
        fun duel(c: Int, d: Int, winner: Int?) {
            assertEquals("challenger", c, l.challenger)
            assertEquals("defender", d, l.defender)
            l = LadderRules.applyDuel(l, winner).first
        }
        duel(nuck, jae, null) // set 1: three queens each, replayed
        duel(nuck, jae, nuck)
        duel(nuck, john, john) // Nucksal's run ends in 14th
        duel(yi, jae, jae) // Yi Do (16th) loses to Jae Jae (15th)
        duel(jae, nuck, jae)
        duel(jae, john, jae)
        duel(jae, stella, jae)
        duel(jae, xit, jae)
        duel(jae, top, top) // Jae Jae's run ends
        assertTrue(l.isSettled)
        assertEquals(listOf(nuck, yi), l.eliminated)
        assertEquals(9, l.duelsPlayed)
    }
}
