package com.andrewjsohn.memorypoker.poker

import kotlin.random.Random

enum class Suit(val symbol: String, val isRed: Boolean, val displayName: String) {
    SPADES("♠", false, "Spades"),
    HEARTS("♥", true, "Hearts"),
    DIAMONDS("♦", true, "Diamonds"),
    CLUBS("♣", false, "Clubs"),
}

enum class Rank(val value: Int, val label: String, val singular: String, val plural: String) {
    TWO(2, "2", "Two", "Twos"),
    THREE(3, "3", "Three", "Threes"),
    FOUR(4, "4", "Four", "Fours"),
    FIVE(5, "5", "Five", "Fives"),
    SIX(6, "6", "Six", "Sixes"),
    SEVEN(7, "7", "Seven", "Sevens"),
    EIGHT(8, "8", "Eight", "Eights"),
    NINE(9, "9", "Nine", "Nines"),
    TEN(10, "10", "Ten", "Tens"),
    JACK(11, "J", "Jack", "Jacks"),
    QUEEN(12, "Q", "Queen", "Queens"),
    KING(13, "K", "King", "Kings"),
    ACE(14, "A", "Ace", "Aces");

    val isFace: Boolean get() = this == JACK || this == QUEEN || this == KING

    companion object {
        fun ofValue(v: Int): Rank = entries.first { it.value == (if (v == 1) 14 else v) }
    }
}

data class Card(val rank: Rank, val suit: Suit) {
    val code: String get() = rank.label + suit.symbol
    override fun toString(): String = code

    companion object {
        /** Parses short codes such as "As", "Td", "10h", "7c". */
        fun parse(s: String): Card {
            val t = s.trim()
            val suitChar = t.last().lowercaseChar()
            val suit = when (suitChar) {
                's', '♠' -> Suit.SPADES
                'h', '♥' -> Suit.HEARTS
                'd', '♦' -> Suit.DIAMONDS
                'c', '♣' -> Suit.CLUBS
                else -> error("Bad suit in $s")
            }
            val r = t.dropLast(1).uppercase()
            val rank = when (r) {
                "A" -> Rank.ACE
                "K" -> Rank.KING
                "Q" -> Rank.QUEEN
                "J" -> Rank.JACK
                "T", "10" -> Rank.TEN
                else -> Rank.ofValue(r.toInt())
            }
            return Card(rank, suit)
        }
    }
}

fun cards(vararg codes: String): List<Card> = codes.map(Card::parse)

object Deck {
    val full: List<Card> = Suit.entries.flatMap { s -> Rank.entries.map { r -> Card(r, s) } }

    fun shuffled(random: Random): List<Card> = full.shuffled(random)
}
