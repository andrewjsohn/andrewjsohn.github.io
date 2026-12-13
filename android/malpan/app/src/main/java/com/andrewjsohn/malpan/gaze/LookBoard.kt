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
    /** What a [Kind.PHRASE] or [Kind.PLACE] item stands for (a phrase, a place on the body…). */
    val data: Any? = null,
) {
    /**
     * Letters and actions of the letter boards; [PHRASE] is a ready-made sentence and [PLACE] a place (or a region of
     * places) on the pain board, for the other big-box boards.
     */
    enum class Kind { CONSONANT, VOWEL, WORD, SPACE, BACKSPACE, FLIP, SPEAK, QUESTION, PHRASE, PLACE }

    override fun toString() = label
}

/** Which letters the look board shows: consonants or vowels (it flips after each letter, like the big keyboard). */
enum class LookPage { CONSONANTS, VOWELS }

/**
 * The look board: everything on a page split into a few big groups (one per box on screen). Looking at a box (or
 * pressing it) opens that group, split again into the boxes, until one thing is left; that is chosen.
 *
 * Letters always stay in the usual order (ㄱㄴㄷ… and ㅏㅑㅓ…), so they are easy to find. The group keyboard cuts them
 * into boxes of (nearly) equal size ([splitEvenly]), which is easiest to read. Look mode ([split]) instead places
 * the cuts to need the fewest looks on average, given how often each thing is used in Korean: a common letter like
 * ㅇ or ㅏ gets a box of its own, while rare ones like ㅃ share a box and take more.
 */
object LookBoard {
    /*
     * How often each thing is picked on each page, in percent of the picks on that page. Measured by simulating
     * typing everyday Korean with this board: conversational question-and-answer sets (songys Chatbot_data,
     * question_pair), and this app's own phrases and vocabulary. The consonant page is used for first consonants
     * and for final ones (받침); it is also where a message is spoken. The vowel page is where the page is turned
     * to the consonants again after a 받침 (먹어 = ㅁ ㅓ ㄱ, turn, ㅇ ㅓ), about one pick in five there.
     * These agree with published counts of Korean letters (ㅇ by far the commonest consonant, then ㄴ ㄱ ㄹ;
     * ㅏ then ㅣ ㅓ the commonest vowels); polite -요 makes ㅛ commoner in short messages than in written text.
     * Nothing is set below 0.1 so that even a very rare letter stays within a few presses.
     */
    private val consonants = listOf(
        'ㄱ' to 8.4f, 'ㄴ' to 10.4f, 'ㄷ' to 3.5f, 'ㄹ' to 7.9f, 'ㅁ' to 5.2f, 'ㅂ' to 3.5f, 'ㅅ' to 6.0f, 'ㅇ' to 18.7f,
        'ㅈ' to 5.3f, 'ㅊ' to 1.1f, 'ㅋ' to 0.3f, 'ㅌ' to 1.0f, 'ㅍ' to 1.7f, 'ㅎ' to 4.5f,
        'ㄲ' to 0.9f, 'ㄸ' to 0.4f, 'ㅃ' to 0.3f, 'ㅆ' to 1.4f, 'ㅉ' to 0.3f,
    )
    private val vowels = listOf(
        'ㅏ' to 17.2f, 'ㅑ' to 0.4f, 'ㅓ' to 6.9f, 'ㅕ' to 3.0f, 'ㅗ' to 5.7f, 'ㅛ' to 5.3f, 'ㅜ' to 4.3f, 'ㅠ' to 0.2f,
        'ㅡ' to 5.8f, 'ㅣ' to 9.7f, 'ㅐ' to 3.0f, 'ㅔ' to 4.6f, 'ㅒ' to 0.1f, 'ㅖ' to 0.3f, 'ㅘ' to 0.8f, 'ㅙ' to 0.3f,
        'ㅚ' to 0.4f, 'ㅝ' to 0.8f, 'ㅞ' to 0.1f, 'ㅟ' to 0.3f, 'ㅢ' to 0.2f,
    )

    /** How often the actions are picked on each page (same units): ?, ⌫, space, speak, turn the page. */
    private class Actions(val ask: Float, val back: Float, val space: Float, val speak: Float, val flip: Float)
    private val consonantActions = Actions(ask = 0.8f, back = 3.8f, space = 7.3f, speak = 7.4f, flip = 0.2f)
    private val vowelActions = Actions(ask = 0.1f, back = 3.8f, space = 6.0f, speak = 1.7f, flip = 19.0f)

    /** A suggested word: when there is one, it is often what is wanted, so it should be quick to reach. */
    private const val WORD_WEIGHT = 10f

    /**
     * Everything on [page]: up to 2 suggested words, the letters, then the actions. [ask] and [speak] leave out the
     * ? and 말하기 items (the group keyboard hides them unless asked for).
     */
    fun items(page: LookPage, suggestions: List<String>, ask: Boolean = true, speak: Boolean = true): List<LookItem> = buildList {
        suggestions.take(2).forEachIndexed { i, w -> add(LookItem("w$i", w, "단어", LookItem.Kind.WORD, WORD_WEIGHT)) }
        val letters = if (page == LookPage.CONSONANTS) consonants else vowels
        val kind = if (page == LookPage.CONSONANTS) LookItem.Kind.CONSONANT else LookItem.Kind.VOWEL
        letters.forEach { (c, w) -> add(LookItem("j$c", c.toString(), "", kind, w)) }
        // The actions come after the letters, always in the same order on both pages, with turning the page last.
        val a = if (page == LookPage.CONSONANTS) consonantActions else vowelActions
        if (ask) add(LookItem("ask", "?", "물음표", LookItem.Kind.QUESTION, a.ask))
        add(LookItem("back", "⌫", "지우기", LookItem.Kind.BACKSPACE, a.back))
        add(LookItem("space", "띄어쓰기", "space", LookItem.Kind.SPACE, a.space, " "))
        if (speak) add(LookItem("speak", "말하기", "Speak", LookItem.Kind.SPEAK, a.speak))
        add(
            if (page == LookPage.CONSONANTS) LookItem("flip", "ㅏ", "모음", LookItem.Kind.FLIP, a.flip)
            else LookItem("flip", "ㄱ", "자음", LookItem.Kind.FLIP, a.flip),
        )
    }

    /** The most presses anything may take with this many boxes, so that no rare letter is buried too deep. */
    fun maxDepth(boxes: Int): Int = when {
        boxes <= 2 -> 7
        boxes == 3 -> 5
        else -> 4
    }

    /**
     * Splits [items] into min([boxes], items) groups, in order, every group non-empty: the top of [tree].
     */
    fun split(items: List<LookItem>, boxes: Int): List<List<LookItem>> {
        if (items.isEmpty()) return emptyList()
        if (items.size == 1 || boxes <= 1) return listOf(items)
        return tree(items, boxes).children.map { items.subList(it.start, it.end) }
    }

    /**
     * What [group] (a group opened from the page [root]) is split into: the same tree as the whole page, so the
     * boxes inside a box are always the same.
     */
    fun splitWithin(root: List<LookItem>, group: List<LookItem>, boxes: Int, even: Boolean = false): List<List<LookItem>> {
        if (even) return splitEvenly(group, boxes)
        if (group === root || group.size == root.size) return split(root, boxes)
        if (group.size <= 1 || boxes <= 1) return if (group.isEmpty()) emptyList() else listOf(group)
        val start = root.indexOfFirst { it === group[0] }
        val node = if (start < 0) null else tree(root, boxes).find(start, start + group.size)
        return node?.children?.map { root.subList(it.start, it.end) } ?: split(group, boxes)
    }

    /**
     * Splits [items] into boxes holding (nearly) the same number of things, in order: box sizes differ by at most
     * one, the bigger ones first. Suggested words, when there are any, get the first box to themselves, so the
     * letters are only ever with letters. Each box opened is split the same way.
     */
    fun splitEvenly(items: List<LookItem>, boxes: Int): List<List<LookItem>> {
        if (items.isEmpty()) return emptyList()
        if (items.size == 1 || boxes <= 1) return listOf(items)
        val words = items.takeWhile { it.kind == LookItem.Kind.WORD }
        if (words.isNotEmpty() && words.size < items.size && boxes >= 3) {
            return listOf(words) + evenRuns(items.subList(words.size, items.size), boxes - 1)
        }
        return evenRuns(items, boxes)
    }

    private fun evenRuns(items: List<LookItem>, boxes: Int): List<List<LookItem>> {
        val n = items.size
        val m = minOf(boxes, n)
        val q = n / m
        val r = n % m
        val out = ArrayList<List<LookItem>>(m)
        var start = 0
        for (b in 0 until m) {
            val size = q + if (b < r) 1 else 0
            out += items.subList(start, start + size)
            start += size
        }
        return out
    }

    /**
     * The tree of boxes for [items]: the cuts between boxes at every level that make the average number of presses
     * (weighted by how often each item is used) the smallest, keeping the items' order, with nothing more than
     * [maxDepth] presses down.
     */
    fun tree(items: List<LookItem>, boxes: Int): Node {
        require(boxes >= 2) { "need at least 2 boxes" }
        if (items.size <= 1) return Node(0, items.size, emptyList())
        val key = SplitKey(items.map { it.id to it.weight }, boxes)
        synchronized(cache) { cache[key] }?.let { return it }
        val t = OptimalSplit(items.map { it.weight.toDouble() }, boxes, maxDepth(boxes)).build()
        synchronized(cache) { cache[key] = t }
        return t
    }

    /** One box: items [start] until [end] of the page; [children] are the boxes it opens into (none for one item). */
    class Node(val start: Int, val end: Int, val children: List<Node>) {
        fun find(s: Int, e: Int): Node? =
            if (s == start && e == end) this else children.firstOrNull { s >= it.start && e <= it.end }?.find(s, e)

        /** Presses to reach item [i]: 1 for each box opened, counting the last (choosing) press. */
        fun depthOf(i: Int): Int {
            val c = children.firstOrNull { i >= it.start && i < it.end } ?: return 0
            return 1 + c.depthOf(i)
        }
    }

    private data class SplitKey(val items: List<Pair<String, Float>>, val boxes: Int)
    private val cache = object : LinkedHashMap<SplitKey, Node>(64, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<SplitKey, Node>?) = size > 64
    }
}

/**
 * The best "alphabetic" tree over weights [w] (kept in their order) where every node has up to [boxes] children
 * (exactly min(boxes, size) of them) and no leaf is deeper than [maxDepth]: minimises Σ weight × depth.
 *
 * cost(i, j, d) is the cost of showing items i until j on screen with at most d levels left (one press for each
 * of them now, plus whatever opening their box costs after). part(i, j, k, d) is the best way to cut items i
 * until j into k boxes. A box with one item is chosen by its press, so costs nothing more.
 */
internal class OptimalSplit(private val w: List<Double>, private val boxes: Int, private val maxDepth: Int) {
    private val n = w.size
    private val prefix = DoubleArray(n + 1).also { p -> for (i in 0 until n) p[i + 1] = p[i] + w[i] }
    private val costMemo = HashMap<Long, Double>()
    private val partMemo = HashMap<Long, Pair<Double, Int>>()

    private fun cap(d: Int): Long = if (d <= 0) 1 else (1..d).fold(1L) { acc, _ -> (acc * boxes).coerceAtMost(1L shl 40) }

    /** Cost of a box holding items i until j that is opened with d levels left; infinite if they can't fit. */
    private fun box(i: Int, j: Int, d: Int): Double = if (j - i == 1) 0.0 else if (d <= 0 || j - i > cap(d)) INF else cost(i, j, d)

    private fun cost(i: Int, j: Int, d: Int): Double = costMemo.getOrPut(key(i, j, 0, d)) {
        val k = minOf(boxes, j - i)
        val p = part(i, j, k, d - 1).first
        if (p == INF) INF else prefix[j] - prefix[i] + p
    }

    /** Best cut of items i until j into k boxes, each opened with d levels left: (cost, end of the first box). */
    private fun part(i: Int, j: Int, k: Int, d: Int): Pair<Double, Int> = partMemo.getOrPut(key(i, j, k, d)) {
        if (k == 1) return@getOrPut box(i, j, d) to j
        var best = INF
        var at = i + 1
        for (l in i + 1..j - k + 1) {
            val first = box(i, l, d)
            if (first == INF) continue
            val rest = part(l, j, k - 1, d).first
            if (rest == INF) continue
            if (first + rest < best - 1e-9) { best = first + rest; at = l }
        }
        best to at
    }

    /** The whole tree. If the items can't fit in [maxDepth] levels at all, more are allowed rather than fail. */
    fun build(): LookBoard.Node {
        var depth = maxDepth
        while (box(0, n, depth) == INF && depth < 64) depth++
        return node(0, n, depth)
    }

    /** Items i until j shown on screen with d levels left. */
    private fun node(i: Int, j: Int, d: Int): LookBoard.Node {
        if (j - i == 1) return LookBoard.Node(i, j, emptyList())
        val k = minOf(boxes, j - i)
        val kids = ArrayList<LookBoard.Node>(k)
        var s = i
        for (b in 0 until k) {
            val e = part(s, j, k - b, d - 1).second
            kids += if (e - s == 1) LookBoard.Node(s, e, emptyList()) else node(s, e, d - 1)
            s = e
        }
        return LookBoard.Node(i, j, kids)
    }

    private fun key(i: Int, j: Int, k: Int, d: Int): Long = ((i.toLong() * 64 + j) * 16 + k) * 128 + d

    private companion object { const val INF = Double.POSITIVE_INFINITY }
}

/**
 * Where he is on the look board: the groups on screen now, and the way back up. Changes are Compose state, so the
 * screen follows.
 */
class LookNav(boxes: Int, private val even: Boolean = false) {
    /** How many boxes the items are split into. */
    var boxes by mutableStateOf(boxes)
        private set
    var page by mutableStateOf(LookPage.CONSONANTS)
        private set
    private var root: List<LookItem> = emptyList()
    private var stack by mutableStateOf<List<List<LookItem>>>(emptyList())

    /**
     * Boxes kept for something else at the top level of the items (not inside a box opened from it): the frequent
     * phrases' 손글씨 box. There the items are split into [boxes] − [spare] boxes; a box opened uses them all.
     */
    var spare by mutableStateOf(0)
        private set

    /** What is in each box now. */
    val groups: List<List<LookItem>> get() = (stack.lastOrNull() ?: root).let { g ->
        LookBoard.splitWithin(root, g, if (stack.size <= 1) (boxes - spare).coerceAtLeast(1) else boxes, even)
    }

    /** Sets [spare] to [n]; if that changes anything, the items are shown again from the top. */
    fun reserveTop(n: Int) {
        if (n == spare) return
        spare = n
        top()
    }

    /** Whether the ? and 말하기 items are on the board. */
    var showAsk = true
        private set
    var showSpeak = true
        private set
    private var lastSuggestions: List<String> = emptyList()

    /** Shows or hides ? and 말하기; if that changes anything, the page is shown again from the top. */
    fun setExtras(ask: Boolean, speak: Boolean) {
        if (ask == showAsk && speak == showSpeak) return
        showAsk = ask
        showSpeak = speak
        show(page, lastSuggestions)
    }

    /** True when a group has been opened (so "back" goes somewhere). */
    val deep: Boolean get() = stack.size > 1

    /** How many levels are open: 1 at the top, 2 after one group (or [enter]) and so on. */
    val depth: Int get() = stack.size

    /** Sets the page's items (for example when the suggested words change) and goes back to the top. */
    fun show(page: LookPage, suggestions: List<String>) {
        this.page = page
        lastSuggestions = suggestions
        root = LookBoard.items(page, suggestions, showAsk, showSpeak)
        stack = listOf(root)
    }

    /** Opens box [z]; returns the item if only one thing was in it (then it is chosen), else null. */
    fun open(z: Int): LookItem? {
        val g = groups.getOrNull(z) ?: return null
        if (g.size == 1) return g[0]
        stack = stack + listOf(g)
        return null
    }

    /** Shows [items] (instead of a page of letters) from the top: for the phrase and pain boards. */
    fun showItems(items: List<LookItem>) {
        root = items
        stack = listOf(root)
    }

    /** Goes into [items] as if they were a box opened (a region of the pain board): back comes out again. */
    fun enter(items: List<LookItem>) {
        if (items.isNotEmpty()) stack = stack + listOf(items)
    }

    /** Everything on the board from the top, for [showItems] boards. */
    val items: List<LookItem> get() = root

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
