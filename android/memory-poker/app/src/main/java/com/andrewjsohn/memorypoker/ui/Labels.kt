package com.andrewjsohn.memorypoker.ui

import com.andrewjsohn.memorypoker.game.GameMode
import com.andrewjsohn.memorypoker.game.GameState
import com.andrewjsohn.memorypoker.game.RoundKind
import com.andrewjsohn.memorypoker.game.RoundState
import com.andrewjsohn.memorypoker.poker.HandCategory
import com.andrewjsohn.memorypoker.poker.HandValue

fun roundLabel(game: GameState, round: RoundState): String = when (round.kind) {
    RoundKind.REGULAR -> "Round ${round.number} of ${game.settings.rounds}"
    RoundKind.TIEBREAK -> "Round ${round.number} · Tiebreak"
    RoundKind.DUEL -> "Duel ${round.number}"
    RoundKind.REMATCH -> "Duel ${round.number} · Rematch"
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

/** "Full House" + "Kings over Sevens" style split for two-line display. */
fun HandValue.titleAndDetail(): Pair<String, String?> {
    val d = description
    return when (category) {
        HandCategory.ROYAL_FLUSH -> "Royal Flush" to "The best hand in poker"
        HandCategory.ONE_PAIR -> "One Pair" to d.removePrefix("Pair of ")
        HandCategory.HIGH_CARD -> "High Card" to d
        else -> {
            val parts = d.split(", ", limit = 2)
            parts[0] to parts.getOrNull(1)
        }
    }
}

fun modeName(mode: GameMode): String = when (mode) {
    GameMode.SOLO -> "Solo Practice"
    GameMode.SHOWDOWN -> "Showdown"
    GameMode.LADDER -> "Ladder"
}

fun secondsLabel(s: Int): String = if (s == 0) "Off" else "${s}s"
