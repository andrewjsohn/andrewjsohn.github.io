package com.andrewjsohn.malpan.gaze

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/** One thing that can be chosen by looking: a letter, a suggested word, or an action. */
class LookItem(
    val id: String,
    val label: String,
    val sub: String,
    val kind: Kind,
    /** How often it is used; often-used things end up in smaller groups, so they take fewer looks. */
    val weight: Float,
    /** The letter or word to type. */
    val value: String = label,
) {
    enum class Kind { CONSONANT, VOWEL, WORD, SPACE, BACKSPACE, FLIP, SPEAK, QUESTION }

    override fun toString() = label
}

/** Which letters the look board shows: consonants or vowels (it flips after each letter, like the big keyboard). */
enum class LookPage { CONSONANTS, VOWELS }

/**
 * The look board: everything on a page split into a few big groups (one per box on screen). Looking at a box and
 * confirming opens that group, split again into the boxes, until one thing is left; that is chosen.
 *
 * Groups keep the usual ㄱㄴㄷ order (so they are easy to scan), and are cut where the total use is about equal, so
 * common letters like ㅇ and ㅏ need fewer looks than rare ones like ㅃ.
 */
object LookBoard {
    // Rough share of each letter in everyday Korean (first and final consonants together).
    private val consonants = listOf(
        'ㄱ' to 13f, 'ㄴ' to 13f, 'ㄷ' to 7f, 'ㄹ' to 10f, 'ㅁ' to 6f, 'ㅂ' to 4f, 'ㅅ' to 7f, 'ㅇ' to 20f, 'ㅈ' to 6f,
        'ㅊ' to 2f, 'ㅋ' to 1f, 'ㅌ' to 2f, 'ㅍ' to 1.5f, 'ㅎ' to 6f, 'ㄲ' to 1f, 'ㄸ' to 0.6f, 'ㅃ' to 0.3f, 'ㅆ' to 2f, 'ㅉ' to 0.3f,
    )
    private val vowels = listOf(
        'ㅏ' to 23f, 'ㅑ' to 1f, 'ㅓ' to 10f, 'ㅕ' to 4f, 'ㅗ' to 9f, 'ㅛ' to 1.5f, 'ㅜ' to 7f, 'ㅠ' to 1f, 'ㅡ' to 12f,
        'ㅣ' to 15f, 'ㅐ' to 4f, 'ㅔ' to 4f, 'ㅒ' to 0.2f, 'ㅖ' to 0.5f, 'ㅘ' to 2f, 'ㅙ' to 0.2f, 'ㅚ' to 1f, 'ㅝ' to 1f,
        'ㅞ' to 0.2f, 'ㅟ' to 0.6f, 'ㅢ' to 1f,
    )

    fun items(page: LookPage, suggestions: List<String>): List<LookItem> = buildList {
        suggestions.take(2).forEachIndexed { i, w -> add(LookItem("w$i", w, "단어", LookItem.Kind.WORD, 14f)) }
        val letters = if (page == LookPage.CONSONANTS) consonants else vowels
        val kind = if (page == LookPage.CONSONANTS) LookItem.Kind.CONSONANT else LookItem.Kind.VOWEL
        letters.forEach { (c, w) -> add(LookItem("j$c", c.toString(), "", kind, w)) }
        add(LookItem("space", "띄어쓰기", "space", LookItem.Kind.SPACE, 9f, " "))
        add(LookItem("back", "⌫", "지우기", LookItem.Kind.BACKSPACE, 6f))
        add(
            if (page == LookPage.CONSONANTS) LookItem("flip", "ㅏ", "모음", LookItem.Kind.FLIP, 4f)
            else LookItem("flip", "ㄱ", "자음", LookItem.Kind.FLIP, 4f),
        )
        add(LookItem("ask", "?", "물음표", LookItem.Kind.QUESTION, 1.5f))
        add(LookItem("speak", "말하기", "Speak", LookItem.Kind.SPEAK, 4f))
    }

    /**
     * Splits [items] into at most [boxes] groups, in order, each holding about the same total weight. Every group
     * gets at least one item; with fewer items than boxes, each item gets its own box.
     */
    fun split(items: List<LookItem>, boxes: Int): List<List<LookItem>> {
        val n = items.size
        val m = minOf(boxes, n)
        if (m <= 1) return if (n == 0) emptyList() else listOf(items)
        // Every item also gets an average item's weight, so rare letters don't sink too many looks deep.
        val even = items.sumOf { it.weight.toDouble() } / n
        val w = DoubleArray(n) { items[it].weight + even }
        val total = w.sum()
        val out = ArrayList<List<LookItem>>(m)
        var i = 0
        var sum = 0.0
        for (g in 0 until m) {
            val left = m - g
            if (left == 1) { out += items.subList(i, n); break }
            val target = total * (g + 1) / m
            val start = i
            sum += w[i]; i++
            // Take the next item while it sits mostly before this group's share ends, leaving one item for every later group.
            while (i < n - (left - 1) && sum + w[i] / 2 <= target) { sum += w[i]; i++ }
            out += items.subList(start, i)
        }
        return out
    }
}

/**
 * Where he is on the look board: the groups on screen now, and the way back up. Changes are Compose state, so the
 * screen follows.
 */
class LookNav(boxes: Int) {
    /** How many boxes the items are split into. */
    var boxes by mutableStateOf(boxes)
        private set
    var page by mutableStateOf(LookPage.CONSONANTS)
        private set
    private var root: List<LookItem> = emptyList()
    private var stack by mutableStateOf<List<List<LookItem>>>(emptyList())

    /** What is in each box now. */
    val groups: List<List<LookItem>> get() = LookBoard.split(stack.lastOrNull() ?: root, boxes)

    /** True when a group has been opened (so "back" goes somewhere). */
    val deep: Boolean get() = stack.size > 1

    /** Sets the page's items (for example when the suggested words change) and goes back to the top. */
    fun show(page: LookPage, suggestions: List<String>) {
        this.page = page
        root = LookBoard.items(page, suggestions)
        stack = listOf(root)
    }

    /** Opens box [z]; returns the item if only one thing was in it (then it is chosen), else null. */
    fun open(z: Int): LookItem? {
        val g = groups.getOrNull(z) ?: return null
        if (g.size == 1) return g[0]
        stack = stack + listOf(g)
        return null
    }

    fun back(): Boolean {
        if (stack.size <= 1) return false
        stack = stack.dropLast(1)
        return true
    }

    fun top() { stack = listOf(root) }

    /** Everything about where the board is, to come back to it later with [restore]. */
    class Snapshot internal constructor(internal val page: LookPage, internal val root: List<LookItem>, internal val stack: List<List<LookItem>>)

    fun snapshot() = Snapshot(page, root, stack)

    fun restore(s: Snapshot) {
        page = s.page
        root = s.root
        stack = s.stack
    }

    /** Changes the number of boxes; goes back to the top, since every group changes. */
    fun resize(n: Int) {
        if (n == boxes) return
        boxes = n
        top()
    }
}
