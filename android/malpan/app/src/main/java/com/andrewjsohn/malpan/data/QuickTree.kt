package com.andrewjsohn.malpan.data

/**
 * The frequent phrases (자주 쓰는 말) as a tree: a list of phrases and groups ([Phrase.group]), each group holding its
 * own list. A place in the tree is a path: the indices of the groups opened from the top ([] is the top level).
 * Everything here returns a new list; nothing is changed in place.
 */
object QuickTree {
    /** The list at [path], or null if the path doesn't lead to a group. */
    fun at(list: List<Phrase>, path: List<Int>): List<Phrase>? {
        var cur = list
        for (i in path) {
            val g = cur.getOrNull(i)?.takeIf { it.group } ?: return null
            cur = g.children
        }
        return cur
    }

    /** The groups opened along [path] (their names, for a breadcrumb); stops where the path stops leading anywhere. */
    fun groupsOn(list: List<Phrase>, path: List<Int>): List<Phrase> {
        val out = ArrayList<Phrase>()
        var cur = list
        for (i in path) {
            val g = cur.getOrNull(i)?.takeIf { it.group } ?: break
            out += g
            cur = g.children
        }
        return out
    }

    /** As much of [path] as still leads to a group (after a delete or a move, the editor may have to step up). */
    fun validPath(list: List<Phrase>, path: List<Int>): List<Int> = path.take(groupsOn(list, path).size)

    /** [list] with the list at [path] replaced by [f] of it; unchanged if [path] leads nowhere. */
    fun update(list: List<Phrase>, path: List<Int>, f: (List<Phrase>) -> List<Phrase>): List<Phrase> {
        if (path.isEmpty()) return f(list)
        val i = path[0]
        val g = list.getOrNull(i)?.takeIf { it.group } ?: return list
        val inner = update(g.children, path.drop(1), f)
        if (inner === g.children) return list
        return list.toMutableList().also { it[i] = g.copy(children = inner) }
    }

    /** Every sentence that can be said (the groups' names are not), in order, at any depth. */
    fun leaves(list: List<Phrase>): List<Phrase> = list.flatMap { if (it.group) leaves(it.children) else listOf(it) }

    /** How many sentences are in [p] (itself, if it is a sentence). */
    fun leafCount(p: Phrase): Int = if (p.group) leaves(p.children).size else 1

    /** How many groups are inside [p] (not counting itself). */
    fun groupCount(p: Phrase): Int = p.children.sumOf { if (it.group) 1 + groupCount(it) else 0 }

    /** True when [p] has at least one sentence in it (an empty group is not shown on the board). */
    fun hasLeaves(p: Phrase): Boolean = !p.group || p.children.any(::hasLeaves)

    /** Every group with its path, in order (depth first), for "move to…". */
    fun allGroups(list: List<Phrase>, prefix: List<Int> = emptyList()): List<Pair<List<Int>, Phrase>> =
        list.flatMapIndexed { i, p -> if (p.group) listOf((prefix + i) to p) + allGroups(p.children, prefix + i) else emptyList() }

    /**
     * Moves item [i] of the list at [from] to the end of the list at [to] (a group's path, or [] for the top level).
     * Unchanged if either place doesn't exist, if [to] is where it already is, or if it is a group being moved into
     * itself or one of its own groups.
     */
    fun move(list: List<Phrase>, from: List<Int>, i: Int, to: List<Int>): List<Phrase> {
        val item = at(list, from)?.getOrNull(i) ?: return list
        if (at(list, to) == null || to == from) return list
        val self = from + i
        if (to.size >= self.size && to.subList(0, self.size) == self) return list
        val removed = update(list, from) { l -> l.filterIndexed { j, _ -> j != i } }
        // Removing the item moves later siblings up one; a destination among them (or inside them) moves with them.
        val dest = to.toMutableList()
        if (dest.size > from.size && dest.subList(0, from.size) == from && dest[from.size] > i) dest[from.size] -= 1
        return update(removed, dest) { it + item }
    }

    /** The example groups the family can add from Settings (and that a new install starts with). */
    val toilet = Phrase(
        "대소변", "toilet", group = true,
        children = listOf(
            Phrase("대변 보고 싶어요", "I need to have a bowel movement."),
            Phrase("소변 보고 싶어요", "I need to pee."),
            Phrase("변기 대 주세요", "Please put the bedpan under me."),
            Phrase("변기 빼 주세요", "Please take the bedpan away."),
            Phrase("다 했어요", "I'm finished."),
            Phrase("기저귀 갈아 주세요", "Please change my diaper."),
        ),
    )

    val coldHot = Phrase(
        "추워요·더워요", "cold / hot", group = true,
        children = listOf(
            Phrase(
                "추워요", "cold", group = true,
                children = listOf(
                    Phrase("추워요", "I'm cold."),
                    Phrase("이불 덮어 주세요", "Please cover me with a blanket."),
                    Phrase("이불 하나 더 주세요", "Please give me another blanket."),
                    Phrase("양말 신겨 주세요", "Please put socks on me."),
                    Phrase("온도 올려 주세요", "Please turn the heat up."),
                ),
            ),
            Phrase(
                "더워요", "hot", group = true,
                children = listOf(
                    Phrase("더워요", "I'm hot."),
                    Phrase("이불 걷어 주세요", "Please take the blanket off."),
                    Phrase("양말 벗겨 주세요", "Please take my socks off."),
                    Phrase("선풍기 틀어 주세요", "Please turn on the fan."),
                    Phrase("온도 내려 주세요", "Please turn the temperature down."),
                ),
            ),
        ),
    )

    val examples: List<Phrase> = listOf(toilet, coldHot)

    /** [list] with each example group added at the end of the top level, unless a group of that name is already there. */
    fun withExamples(list: List<Phrase>): List<Phrase> =
        list + examples.filter { e -> list.none { it.group && it.ko == e.ko } }
}
