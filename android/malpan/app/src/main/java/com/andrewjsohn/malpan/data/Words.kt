package com.andrewjsohn.malpan.data

/** Word-level edits for the edit screen: tap a word, then delete it or move it. */
object Words {
    fun split(text: String): List<String> = text.trim().split(Regex("\\s+")).filter { it.isNotEmpty() }

    /** Where each word starts and ends in [text] (end exclusive). */
    fun ranges(text: String): List<IntRange> = Regex("\\S+").findAll(text).map { it.range.first until it.range.last + 1 }.toList()

    fun delete(text: String, index: Int): String {
        val w = split(text).toMutableList()
        if (index !in w.indices) return text
        w.removeAt(index)
        return w.joinToString(" ")
    }

    /** Moves word [index] by [by] places (−1 = earlier); returns the new text and where the word ended up. */
    fun move(text: String, index: Int, by: Int): Pair<String, Int> {
        val w = split(text).toMutableList()
        val to = index + by
        if (index !in w.indices || to !in w.indices) return text to index
        val word = w.removeAt(index)
        w.add(to, word)
        return w.joinToString(" ") to to
    }

    fun replace(text: String, index: Int, with: String): String {
        val w = split(text).toMutableList()
        if (index !in w.indices) return text
        if (with.isBlank()) w.removeAt(index) else w[index] = with.trim()
        return w.joinToString(" ")
    }
}
