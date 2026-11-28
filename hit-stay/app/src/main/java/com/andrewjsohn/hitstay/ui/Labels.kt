package com.andrewjsohn.hitstay.ui

import com.andrewjsohn.hitstay.game.GameState
import com.andrewjsohn.hitstay.game.Phase
import com.andrewjsohn.hitstay.game.RoundEvent
import com.andrewjsohn.hitstay.ui.components.cardLabel

fun phaseTitle(phase: Phase): String = when (phase) {
    Phase.REVEAL -> "Choosing cards"
    Phase.BET1 -> "First betting round"
    Phase.HITS -> "Hit or stay"
    Phase.BET2 -> "Second betting round"
    Phase.DONE -> "Showdown"
}

fun eventText(game: GameState, e: RoundEvent): String {
    val n = game.player(e.playerId).name
    return when (e) {
        is RoundEvent.Reveal -> "$n showed ${cardLabel(e.card)}"
        is RoundEvent.Bet -> "$n bet ${e.to}"
        is RoundEvent.Raise -> "$n raised to ${e.to}"
        is RoundEvent.Call -> "$n called ${e.to}"
        is RoundEvent.Fold -> "$n folded"
        is RoundEvent.Hit -> "$n hit and drew ${cardLabel(e.card)}"
        is RoundEvent.Stay -> "$n stayed"
    }
}

fun ordinal(n: Int): String {
    val suffix = if (n % 100 in 11..13) "th" else when (n % 10) {
        1 -> "st"
        2 -> "nd"
        3 -> "rd"
        else -> "th"
    }
    return "$n$suffix"
}

fun chips(n: Int) = if (n == 1) "1 chip" else "$n chips"
