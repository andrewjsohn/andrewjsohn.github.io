package com.andrewjsohn.malpan.hangul

/**
 * One key press that is still being composed. [strokes] is set for a 천지인 vowel being built from ㅣ ㆍ ㅡ strokes;
 * [key] is the key that typed it, so repeated presses of a 천지인 consonant key can cycle (ㄱ → ㅋ → ㄲ).
 */
data class Token(val char: Char, val key: Int = -1, val strokes: String? = null)

/**
 * The message being written: committed [text] plus the [tokens] still being composed after it, then [tail] — the
 * part after the cursor, when the patient chose to write in the middle of the message. Everything typed goes in
 * before [tail]. Immutable, so every state can sit on the undo stack.
 */
data class Message(
    val text: String = "",
    val tokens: List<Token> = emptyList(),
    /** True while another press of the same 천지인 consonant key would change the last letter instead of adding one. */
    val cycleOpen: Boolean = false,
    val tail: String = "",
) {
    val composing: String get() = Jamo.compose(tokens.map { it.char })
    /** Everything before the cursor. */
    val head: String get() = text + composing
    val display: String get() = head + tail
    val isEmpty: Boolean get() = text.isEmpty() && tokens.isEmpty() && tail.isEmpty()

    /** The word just before the cursor (what word suggestions complete), or "" right after a space. */
    val lastWord: String get() = head.takeLastWhile { !it.isWhitespace() }

    private fun before(s: String) = Message(s, tail = tail)

    /** Folds the composing tokens into [text]. */
    fun commit(): Message = if (tokens.isEmpty() && !cycleOpen) this else before(head)

    /** Moves the cursor to the end of the message. */
    fun cursorToEnd(): Message = if (tail.isEmpty()) commit() else Message(display)

    /** Types one jamo (a consonant or a vowel) the two-set way. */
    fun typeJamo(c: Char): Message = copy(tokens = tokens + Token(c), cycleOpen = false)

    /** Types text that is not composed (a space, punctuation, a digit, a recognized word). */
    fun insert(s: String): Message = before(head + s)

    /**
     * Types text whose last letter may still combine with what comes next (a handwritten ㄱ followed by a typed ㅏ
     * makes 가): everything but the last character is committed and the last is reopened as jamo.
     */
    fun insertOpen(s: String): Message {
        val last = s.lastOrNull() ?: return this
        if (!Jamo.isHangul(last)) return insert(s)
        return Message(head + s.dropLast(1), Jamo.typedJamo(last).map { Token(it) }, tail = tail)
    }

    /**
     * Deletes one step: the last stroke or jamo while composing, so 각 → 가 → ㄱ. When nothing is composing it
     * reopens the last committed syllable so the next delete is a single jamo again. Other characters go whole.
     */
    fun backspace(): Message {
        if (tokens.isNotEmpty()) {
            val last = tokens.last()
            val strokes = last.strokes
            if (strokes != null && strokes.length > 1) {
                val shorter = strokes.dropLast(1)
                return copy(tokens = tokens.dropLast(1) + Token(Cheonjiin.vowelFor(shorter), last.key, shorter), cycleOpen = false)
            }
            return copy(tokens = tokens.dropLast(1), cycleOpen = false)
        }
        if (text.isEmpty()) return this
        val lastChar = text.last()
        if (Jamo.isSyllable(lastChar) || Jamo.isJamo(lastChar)) {
            val reopened = Jamo.typedJamo(lastChar).dropLast(1).map { Token(it) }
            return Message(text.dropLast(1), reopened, tail = tail)
        }
        // Keep surrogate pairs (emoji) whole.
        val cut = if (text.length >= 2 && Character.isSurrogatePair(text[text.length - 2], lastChar)) 2 else 1
        return before(text.dropLast(cut))
    }

    /** Removes the word before the cursor (and the spaces after it). */
    fun deleteWord(): Message {
        val s = head.trimEnd()
        val start = s.indexOfLast { it.isWhitespace() } + 1
        return before(s.substring(0, start))
    }

    /** Replaces the word being typed with [word] and a space (choosing a suggestion). */
    fun replaceLastWord(word: String): Message {
        val s = head
        val start = s.indexOfLast { it.isWhitespace() } + 1
        val space = if (tail.startsWith(" ")) "" else " "
        return before(s.substring(0, start) + word + space)
    }

    companion object {
        /** The message with the cursor at [at] (0..text.length) — for writing in the middle. */
        fun withCursor(text: String, at: Int): Message {
            val i = at.coerceIn(0, text.length)
            return Message(text.substring(0, i), tail = text.substring(i))
        }
    }
}

/**
 * The 천지인 (Cheonjiin) keypad found on most Korean phones: three vowel strokes (ㅣ ㆍ ㅡ) and consonant keys that cycle
 * when pressed again. Twelve keys in all, so each one can be very large.
 */
object Cheonjiin {
    const val HEAVEN = 'ㆍ'
    const val EARTH = 'ㅡ'
    const val PERSON = 'ㅣ'

    /** Consonant keys, in keypad order. Pressing a key again moves to the next letter in its group. */
    val consonantKeys: List<String> = listOf("ㄱㅋㄲ", "ㄴㄹ", "ㄷㅌㄸ", "ㅂㅍㅃ", "ㅅㅎㅆ", "ㅈㅊㅉ", "ㅇㅁ")

    /** Every valid stroke sequence and the vowel it spells. */
    private val vowels: Map<String, Char> = mapOf(
        "ㅣ" to 'ㅣ', "ㅡ" to 'ㅡ', "ㆍ" to 'ㆍ', "ㆍㆍ" to '‥',
        "ㅣㆍ" to 'ㅏ', "ㅣㆍㆍ" to 'ㅑ', "ㆍㅣ" to 'ㅓ', "ㆍㆍㅣ" to 'ㅕ',
        "ㆍㅡ" to 'ㅗ', "ㆍㆍㅡ" to 'ㅛ', "ㅡㆍ" to 'ㅜ', "ㅡㆍㆍ" to 'ㅠ',
        "ㅡㅣ" to 'ㅢ', "ㅣㆍㅣ" to 'ㅐ', "ㆍㅣㅣ" to 'ㅔ', "ㅣㆍㆍㅣ" to 'ㅒ', "ㆍㆍㅣㅣ" to 'ㅖ',
        "ㆍㅡㅣ" to 'ㅚ', "ㆍㅡㅣㆍ" to 'ㅘ', "ㆍㅡㅣㆍㅣ" to 'ㅙ',
        "ㅡㆍㅣ" to 'ㅟ', "ㅡㆍㆍㅣ" to 'ㅝ', "ㅡㆍㆍㅣㅣ" to 'ㅞ',
    )

    fun vowelFor(strokes: String): Char = vowels.getValue(strokes)

    /** Adds a vowel stroke: it extends the vowel being built if that still spells one, otherwise starts a new one. */
    fun stroke(m: Message, stroke: Char): Message {
        val last = m.tokens.lastOrNull()
        val extended = last?.strokes?.let { it + stroke }
        if (last != null && extended != null && extended in vowels) {
            return m.copy(tokens = m.tokens.dropLast(1) + Token(vowels.getValue(extended), -1, extended), cycleOpen = false)
        }
        return m.copy(tokens = m.tokens + Token(vowels.getValue(stroke.toString()), -1, stroke.toString()), cycleOpen = false)
    }

    /** Presses consonant key [key] (an index into [consonantKeys]). */
    fun consonant(m: Message, key: Int): Message {
        val group = consonantKeys[key]
        val last = m.tokens.lastOrNull()
        if (m.cycleOpen && last != null && last.key == key) {
            val next = group[(group.indexOf(last.char) + 1) % group.length]
            return m.copy(tokens = m.tokens.dropLast(1) + Token(next, key), cycleOpen = true)
        }
        return m.copy(tokens = m.tokens + Token(group[0], key), cycleOpen = true)
    }

    /** Ends a consonant cycle, so the same key types a new letter (각기: ㄱ ㅏ ㄱ, next, ㄱ ㅣ). */
    fun next(m: Message): Message = m.copy(cycleOpen = false)
}
