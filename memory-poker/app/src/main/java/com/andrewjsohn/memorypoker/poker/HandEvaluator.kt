package com.andrewjsohn.memorypoker.poker

/** Standard poker hand categories, weakest to strongest. */
enum class HandCategory(val title: String) {
    HIGH_CARD("High Card"),
    ONE_PAIR("One Pair"),
    TWO_PAIR("Two Pair"),
    THREE_OF_A_KIND("Three of a Kind"),
    STRAIGHT("Straight"),
    FLUSH("Flush"),
    FULL_HOUSE("Full House"),
    FOUR_OF_A_KIND("Four of a Kind"),
    STRAIGHT_FLUSH("Straight Flush"),
    ROYAL_FLUSH("Royal Flush");
}

/**
 * The value of a 5-card poker hand. Hands compare by category first, then by [tiebreak]
 * (rank values in significance order). Suits never break ties.
 */
data class HandValue(
    val category: HandCategory,
    val tiebreak: List<Int>,
    /** The 5 cards ordered for display: the cards that make the hand first, kickers after. */
    val cards: List<Card>,
) : Comparable<HandValue> {

    override fun compareTo(other: HandValue): Int {
        val c = category.ordinal.compareTo(other.category.ordinal)
        if (c != 0) return c
        for (i in 0 until minOf(tiebreak.size, other.tiebreak.size)) {
            val d = tiebreak[i].compareTo(other.tiebreak[i])
            if (d != 0) return d
        }
        return 0
    }

    /** True if the two hands are exactly equal in strength (a split pot). */
    fun ties(other: HandValue): Boolean = compareTo(other) == 0

    /** A single 0-based score that preserves ordering; handy for statistics. */
    val score: Long
        get() {
            var s = category.ordinal.toLong()
            for (i in 0 until 5) s = s * 15 + (tiebreak.getOrNull(i) ?: 0)
            return s
        }

    /** Human description, e.g. "Full House, Kings over Sevens". */
    val description: String
        get() {
            fun r(v: Int) = Rank.ofValue(v)
            return when (category) {
                HandCategory.ROYAL_FLUSH -> "Royal Flush"
                HandCategory.STRAIGHT_FLUSH -> "Straight Flush, ${r(tiebreak[0]).singular}-high"
                HandCategory.FOUR_OF_A_KIND -> "Four of a Kind, ${r(tiebreak[0]).plural}"
                HandCategory.FULL_HOUSE -> "Full House, ${r(tiebreak[0]).plural} over ${r(tiebreak[1]).plural}"
                HandCategory.FLUSH -> "Flush, ${r(tiebreak[0]).singular}-high"
                HandCategory.STRAIGHT -> "Straight, ${r(tiebreak[0]).singular}-high"
                HandCategory.THREE_OF_A_KIND -> "Three of a Kind, ${r(tiebreak[0]).plural}"
                HandCategory.TWO_PAIR -> "Two Pair, ${r(tiebreak[0]).plural} and ${r(tiebreak[1]).plural}"
                HandCategory.ONE_PAIR -> "Pair of ${r(tiebreak[0]).plural}"
                HandCategory.HIGH_CARD -> "${r(tiebreak[0]).singular}-high"
            }
        }

    /** Cards that actually form the made hand (excludes pure kickers), for highlighting. */
    val keyCards: Set<Card>
        get() = when (category) {
            HandCategory.ONE_PAIR -> cards.take(2).toSet()
            HandCategory.TWO_PAIR -> cards.take(4).toSet()
            HandCategory.THREE_OF_A_KIND -> cards.take(3).toSet()
            HandCategory.FOUR_OF_A_KIND -> cards.take(4).toSet()
            HandCategory.HIGH_CARD -> cards.take(1).toSet()
            else -> cards.toSet()
        }
}

object HandEvaluator {

    /** Evaluates exactly five distinct cards. */
    fun evaluate(hand: List<Card>): HandValue {
        require(hand.size == 5) { "A poker hand needs exactly 5 cards, got ${hand.size}" }
        require(hand.toSet().size == 5) { "Duplicate cards in hand: $hand" }

        val isFlush = hand.all { it.suit == hand[0].suit }
        val values = hand.map { it.rank.value }.sortedDescending()
        val distinct = values.distinct()
        val straightHigh: Int? = when {
            distinct.size != 5 -> null
            values[0] - values[4] == 4 -> values[0]
            distinct == listOf(14, 5, 4, 3, 2) -> 5 // the wheel: A-2-3-4-5
            else -> null
        }

        // Group by rank: larger groups first, then higher rank first.
        val groups = hand.groupBy { it.rank.value }
            .entries
            .sortedWith(compareByDescending<Map.Entry<Int, List<Card>>> { it.value.size }.thenByDescending { it.key })
        val ordered = groups.flatMap { g -> g.value.sortedBy { it.suit.ordinal } }
        val groupRanks = groups.map { it.key }
        val sizes = groups.map { it.value.size }

        if (straightHigh != null) {
            val straightOrdered = orderStraight(hand, straightHigh)
            return if (isFlush) {
                val cat = if (straightHigh == 14) HandCategory.ROYAL_FLUSH else HandCategory.STRAIGHT_FLUSH
                HandValue(cat, listOf(straightHigh), straightOrdered)
            } else {
                HandValue(HandCategory.STRAIGHT, listOf(straightHigh), straightOrdered)
            }
        }
        return when {
            sizes[0] == 4 -> HandValue(HandCategory.FOUR_OF_A_KIND, groupRanks, ordered)
            sizes[0] == 3 && sizes[1] == 2 -> HandValue(HandCategory.FULL_HOUSE, groupRanks, ordered)
            isFlush -> HandValue(HandCategory.FLUSH, values, hand.sortedByDescending { it.rank.value })
            sizes[0] == 3 -> HandValue(HandCategory.THREE_OF_A_KIND, groupRanks, ordered)
            sizes[0] == 2 && sizes[1] == 2 -> HandValue(HandCategory.TWO_PAIR, groupRanks, ordered)
            sizes[0] == 2 -> HandValue(HandCategory.ONE_PAIR, groupRanks, ordered)
            else -> HandValue(HandCategory.HIGH_CARD, values, hand.sortedByDescending { it.rank.value })
        }
    }

    private fun orderStraight(hand: List<Card>, high: Int): List<Card> {
        // Wheel shows as 5-4-3-2-A.
        fun key(c: Card): Int = if (high == 5 && c.rank == Rank.ACE) 1 else c.rank.value
        return hand.sortedByDescending(::key)
    }

    /** Best 5-card hand among any number (>= 5) of cards. */
    fun best(cards: List<Card>): HandValue {
        require(cards.size >= 5)
        if (cards.size == 5) return evaluate(cards)
        var best: HandValue? = null
        combinations(cards, 5).forEach { combo ->
            val v = evaluate(combo)
            if (best == null || v > best!!) best = v
        }
        return best!!
    }
}

/** All k-element combinations of [items], in lexicographic index order. */
fun <T> combinations(items: List<T>, k: Int): Sequence<List<T>> = sequence {
    val n = items.size
    if (k > n || k < 0) return@sequence
    val idx = IntArray(k) { it }
    while (true) {
        yield(idx.map { items[it] })
        var i = k - 1
        while (i >= 0 && idx[i] == n - k + i) i--
        if (i < 0) break
        idx[i]++
        for (j in i + 1 until k) idx[j] = idx[j - 1] + 1
    }
}

/** How many leading [HandValue.tiebreak] values name the made hand; the rest are kickers. */
val HandCategory.madeRanks: Int
    get() = when (this) {
        HandCategory.TWO_PAIR, HandCategory.FULL_HOUSE -> 2
        else -> 1
    }

/**
 * When two hands share a category, the index of the first tiebreak value that separates them
 * (e.g. the kicker that decided a pair-vs-pair), or null if they differ by category or tie.
 */
fun HandValue.decidingIndex(other: HandValue): Int? {
    if (category != other.category) return null
    for (i in tiebreak.indices) if (tiebreak[i] != other.tiebreak.getOrNull(i)) return i
    return null
}
