package com.andrewjsohn.hitstay.net

import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.Hand
import com.andrewjsohn.hitstay.game.Phase
import com.andrewjsohn.hitstay.game.Round
import com.andrewjsohn.hitstay.game.RoundEvent

/** Stands in for a card the viewer is not allowed to know. */
const val UNKNOWN_CARD = 0

/**
 * The game as [viewer] is allowed to see it: their own cards, everyone's face-up cards, and the
 * hands shown at a showdown. Everything else is blanked: other players' hidden cards, anyone's
 * chosen card until all have chosen, the remaining deck (its order would reveal future hits), and
 * the shuffle seed (which would let a device recompute every deck).
 */
fun GameState.redactedFor(viewer: Int): GameState = copy(
    seed = 0L,
    round = round?.redactedFor(viewer),
    history = history.map { it.redactedFor(viewer) },
)

fun Round.redactedFor(viewer: Int): Round {
    val shownAtShowdown = if (phase == Phase.DONE) result?.shown.orEmpty().toSet() else emptySet()
    return copy(
        deck = List(deck.size) { UNKNOWN_CARD },
        seats = seats.mapValues { (id, s) ->
            if (id == viewer || id in shownAtShowdown) {
                s
            } else {
                // While players are still choosing, nobody's choice is public yet.
                val publicReveal = if (phase == Phase.REVEAL) null else s.hand.revealIndex
                s.copy(
                    hand = Hand(
                        dealt = s.hand.dealt.mapIndexed { i, v -> if (i == publicReveal) v else UNKNOWN_CARD },
                        revealIndex = publicReveal,
                        hits = s.hand.hits,
                    ),
                )
            }
        },
        events = if (phase == Phase.REVEAL) events.filter { it !is RoundEvent.Reveal || it.playerId == viewer } else events,
    )
}
