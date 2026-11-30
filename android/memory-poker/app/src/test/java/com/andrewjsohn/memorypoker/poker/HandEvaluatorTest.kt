package com.andrewjsohn.memorypoker.poker

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

class HandEvaluatorTest {

    private fun eval(vararg c: String) = HandEvaluator.evaluate(cards(*c))

    @Test fun categories() {
        assertEquals(HandCategory.ROYAL_FLUSH, eval("As", "Ks", "Qs", "Js", "Ts").category)
        assertEquals(HandCategory.STRAIGHT_FLUSH, eval("9h", "8h", "7h", "6h", "5h").category)
        assertEquals(HandCategory.STRAIGHT_FLUSH, eval("Ad", "2d", "3d", "4d", "5d").category)
        assertEquals(HandCategory.FOUR_OF_A_KIND, eval("Qs", "Qh", "Qd", "Qc", "2s").category)
        assertEquals(HandCategory.FULL_HOUSE, eval("Ks", "Kh", "Kd", "7c", "7s").category)
        assertEquals(HandCategory.FLUSH, eval("Ac", "Jc", "8c", "4c", "2c").category)
        assertEquals(HandCategory.STRAIGHT, eval("Ts", "9h", "8d", "7c", "6s").category)
        assertEquals(HandCategory.STRAIGHT, eval("As", "2h", "3d", "4c", "5s").category)
        assertEquals(HandCategory.STRAIGHT, eval("As", "Kh", "Qd", "Jc", "Ts").category)
        assertEquals(HandCategory.THREE_OF_A_KIND, eval("5s", "5h", "5d", "Kc", "2s").category)
        assertEquals(HandCategory.TWO_PAIR, eval("Js", "Jh", "4d", "4c", "As").category)
        assertEquals(HandCategory.ONE_PAIR, eval("9s", "9h", "Ad", "Kc", "2s").category)
        assertEquals(HandCategory.HIGH_CARD, eval("As", "Jh", "8d", "4c", "2s").category)
    }

    @Test fun notStraights() {
        // Wrap-around is not a straight.
        assertEquals(HandCategory.HIGH_CARD, eval("Qs", "Kh", "Ad", "2c", "3s").category)
        assertEquals(HandCategory.HIGH_CARD, eval("As", "2h", "3d", "4c", "6s").category)
    }

    @Test fun wheelIsLowestStraight() {
        val wheel = eval("As", "2h", "3d", "4c", "5s")
        val six = eval("2s", "3h", "4d", "5c", "6s")
        assertTrue(six > wheel)
        assertEquals("Straight, Five-high", wheel.description)
        assertEquals(listOf("5♠", "4♣", "3♦", "2♥", "A♠"), wheel.cards.map { it.code })
    }

    @Test fun ordering() {
        val ordered = listOf(
            eval("As", "Jh", "8d", "4c", "2s"),
            eval("2s", "2h", "Ad", "Kc", "Qs"),
            eval("Js", "Jh", "4d", "4c", "As"),
            eval("5s", "5h", "5d", "Kc", "2s"),
            eval("As", "2h", "3d", "4c", "5s"),
            eval("Ts", "9h", "8d", "7c", "6s"),
            eval("7c", "5c", "4c", "3c", "2c"),
            eval("2s", "2h", "2d", "3c", "3s"),
            eval("2s", "2h", "2d", "2c", "3s"),
            eval("Ad", "2d", "3d", "4d", "5d"),
            eval("As", "Ks", "Qs", "Js", "Ts"),
        )
        for (i in 0 until ordered.size - 1) {
            assertTrue("${ordered[i].description} < ${ordered[i + 1].description}", ordered[i] < ordered[i + 1])
        }
    }

    @Test fun kickersAndTies() {
        assertTrue(eval("9s", "9h", "Ad", "Kc", "3s") > eval("9d", "9c", "As", "Kh", "2s"))
        assertTrue(eval("Ks", "Kh", "2d", "2c", "3s") > eval("Qs", "Qh", "Jd", "Jc", "As"))
        assertTrue(eval("Ks", "Kh", "5d", "5c", "3s") > eval("Kd", "Kc", "4s", "4h", "As"))
        assertTrue(eval("Ks", "Kh", "5d", "5c", "Ts") > eval("Kd", "Kc", "5s", "5h", "9s"))
        assertTrue(eval("3s", "3h", "3d", "2c", "2s") > eval("2d", "2c", "2h", "Kc", "Kd"))
        assertTrue(eval("Ac", "Kc", "8c", "4c", "2c") > eval("Ad", "Qd", "Jd", "9d", "8d"))
        assertTrue(eval("Ac", "Kc", "8c", "4c", "3c") > eval("Ad", "Kd", "8d", "4d", "2d"))
        // Suits never break ties.
        assertTrue(eval("As", "Kh", "Qd", "Jc", "Ts").ties(eval("Ah", "Kd", "Qc", "Js", "Th")))
        assertTrue(eval("9s", "9h", "Ad", "Kc", "3s").ties(eval("9d", "9c", "Ah", "Ks", "3d")))
        // Full house: trips decide before the pair.
        assertTrue(eval("3s", "3h", "3d", "2c", "2s") > eval("2h", "2d", "2c", "Ac", "Ad"))
    }

    @Test fun descriptions() {
        assertEquals("Full House, Kings over Sevens", eval("Ks", "Kh", "Kd", "7c", "7s").description)
        assertEquals("Two Pair, Jacks and Fours", eval("Js", "Jh", "4d", "4c", "As").description)
        assertEquals("Pair of Nines", eval("9s", "9h", "Ad", "Kc", "2s").description)
        assertEquals("Ace-high", eval("As", "Jh", "8d", "4c", "2s").description)
        assertEquals("Flush, Ace-high", eval("Ac", "Jc", "8c", "4c", "2c").description)
        assertEquals("Four of a Kind, Queens", eval("Qs", "Qh", "Qd", "Qc", "2s").description)
        assertEquals("Royal Flush", eval("As", "Ks", "Qs", "Js", "Ts").description)
        assertEquals("Straight Flush, Nine-high", eval("9h", "8h", "7h", "6h", "5h").description)
    }

    @Test fun keyCardsPutMadeHandFirst() {
        val v = eval("2s", "Kh", "9d", "Kc", "4s")
        assertEquals(setOf(Card.parse("Kh"), Card.parse("Kc")), v.keyCards)
        assertEquals(Rank.KING, v.cards[0].rank)
        assertEquals(Rank.KING, v.cards[1].rank)
        assertEquals(Rank.NINE, v.cards[2].rank)
    }

    /** Over all C(52,5) = 2,598,960 hands, the category counts must match the textbook numbers. */
    @Test fun exhaustiveCategoryFrequencies() {
        val deck = Deck.full
        val counts = IntArray(HandCategory.entries.size)
        val n = deck.size
        for (a in 0 until n) for (b in a + 1 until n) for (c in b + 1 until n) for (d in c + 1 until n) for (e in d + 1 until n) {
            counts[HandEvaluator.evaluate(listOf(deck[a], deck[b], deck[c], deck[d], deck[e])).category.ordinal]++
        }
        assertEquals(1_302_540, counts[HandCategory.HIGH_CARD.ordinal])
        assertEquals(1_098_240, counts[HandCategory.ONE_PAIR.ordinal])
        assertEquals(123_552, counts[HandCategory.TWO_PAIR.ordinal])
        assertEquals(54_912, counts[HandCategory.THREE_OF_A_KIND.ordinal])
        assertEquals(10_200, counts[HandCategory.STRAIGHT.ordinal])
        assertEquals(5_108, counts[HandCategory.FLUSH.ordinal])
        assertEquals(3_744, counts[HandCategory.FULL_HOUSE.ordinal])
        assertEquals(624, counts[HandCategory.FOUR_OF_A_KIND.ordinal])
        assertEquals(36, counts[HandCategory.STRAIGHT_FLUSH.ordinal])
        assertEquals(4, counts[HandCategory.ROYAL_FLUSH.ordinal])
    }

    /** Cross-check ordering against a brute-force reference on random pairs of hands. */
    @Test fun randomOrderingMatchesReference() {
        val rnd = Random(7)
        repeat(20_000) {
            val d = Deck.shuffled(rnd)
            val h1 = d.subList(0, 5)
            val h2 = d.subList(5, 10)
            val v1 = HandEvaluator.evaluate(h1)
            val v2 = HandEvaluator.evaluate(h2)
            assertEquals(Integer.signum(reference(h1).compareTo(reference(h2))), Integer.signum(v1.compareTo(v2)))
            assertEquals(Integer.signum(v1.score.compareTo(v2.score)), Integer.signum(v1.compareTo(v2)))
        }
    }

    /** Independent reference: encode hand as a comparable string. */
    private fun reference(h: List<Card>): String {
        val v = h.map { it.rank.value }.sortedDescending()
        val counts = v.groupingBy { it }.eachCount()
        val flush = h.map { it.suit }.toSet().size == 1
        val uniq = v.toSet().sorted()
        val straightHigh = when {
            uniq.size == 5 && uniq.last() - uniq.first() == 4 -> uniq.last()
            uniq == listOf(2, 3, 4, 5, 14) -> 5
            else -> 0
        }
        val byCount = counts.entries.sortedWith(compareBy({ -it.value }, { -it.key })).map { it.key }
        val shape = counts.values.sortedDescending()
        val cat = when {
            straightHigh > 0 && flush -> 8
            shape[0] == 4 -> 7
            shape == listOf(3, 2) -> 6
            flush -> 5
            straightHigh > 0 -> 4
            shape[0] == 3 -> 3
            shape == listOf(2, 2, 1) -> 2
            shape[0] == 2 -> 1
            else -> 0
        }
        val tb = if (straightHigh > 0) listOf(straightHigh) else byCount
        return cat.toString() + tb.joinToString("") { (it + 10).toString() }
    }
}
