package com.andrewjsohn.malpan.hangul

/**
 * Hangul tables and the syllable composer.
 *
 * All jamo are Unicode *compatibility* jamo (ㄱ U+3131 … ㅣ U+3163), which is what a keyboard shows and what fonts
 * render on their own. [compose] turns a sequence of them into precomposed syllables (가 U+AC00 … 힣 U+D7A3) the way a
 * standard two-set (두벌식) keyboard does: a consonant after a vowel becomes the final (받침), and moves to the next
 * syllable when a vowel follows it.
 */
object Jamo {
    const val INITIALS = "ㄱㄲㄴㄷㄸㄹㅁㅂㅃㅅㅆㅇㅈㅉㅊㅋㅌㅍㅎ"
    const val MEDIALS = "ㅏㅐㅑㅒㅓㅔㅕㅖㅗㅘㅙㅚㅛㅜㅝㅞㅟㅠㅡㅢㅣ"

    /** Finals in Unicode order; index 0 (no final) is the placeholder ' '. */
    const val FINALS = " ㄱㄲㄳㄴㄵㄶㄷㄹㄺㄻㄼㄽㄾㄿㅀㅁㅂㅄㅅㅆㅇㅈㅊㅋㅌㅍㅎ"

    /** The 14 basic consonants in dictionary order, and the 5 doubled ones. */
    const val BASIC_CONSONANTS = "ㄱㄴㄷㄹㅁㅂㅅㅇㅈㅊㅋㅌㅍㅎ"
    const val DOUBLE_CONSONANTS = "ㄲㄸㅃㅆㅉ"

    /** The 10 basic vowels and the 11 combined ones. */
    const val BASIC_VOWELS = "ㅏㅑㅓㅕㅗㅛㅜㅠㅡㅣ"
    const val COMBINED_VOWELS = "ㅐㅒㅔㅖㅘㅙㅚㅝㅞㅟㅢ"

    private const val SYLLABLE_BASE = 0xAC00
    private const val SYLLABLE_LAST = 0xD7A3

    private val compoundFinals = mapOf(
        "ㄱㅅ" to 'ㄳ', "ㄴㅈ" to 'ㄵ', "ㄴㅎ" to 'ㄶ', "ㄹㄱ" to 'ㄺ', "ㄹㅁ" to 'ㄻ', "ㄹㅂ" to 'ㄼ',
        "ㄹㅅ" to 'ㄽ', "ㄹㅌ" to 'ㄾ', "ㄹㅍ" to 'ㄿ', "ㄹㅎ" to 'ㅀ', "ㅂㅅ" to 'ㅄ',
    )
    private val compoundVowels = mapOf(
        "ㅗㅏ" to 'ㅘ', "ㅗㅐ" to 'ㅙ', "ㅗㅣ" to 'ㅚ', "ㅜㅓ" to 'ㅝ', "ㅜㅔ" to 'ㅞ', "ㅜㅣ" to 'ㅟ', "ㅡㅣ" to 'ㅢ',
    )
    private val splitFinals = compoundFinals.entries.associate { (k, v) -> v to k }
    private val splitVowels = compoundVowels.entries.associate { (k, v) -> v to k }

    fun isConsonant(c: Char) = c in 'ㄱ'..'ㅎ'
    fun isVowel(c: Char) = c in 'ㅏ'..'ㅣ'
    fun isJamo(c: Char) = isConsonant(c) || isVowel(c)
    fun isSyllable(c: Char) = c.code in SYLLABLE_BASE..SYLLABLE_LAST
    fun isHangul(c: Char) = isJamo(c) || isSyllable(c)

    fun combineFinal(a: Char, b: Char): Char? = compoundFinals["$a$b"]
    fun combineVowel(a: Char, b: Char): Char? = compoundVowels["$a$b"]

    fun syllable(initial: Char, medial: Char, final: Char? = null): Char {
        val i = INITIALS.indexOf(initial)
        val m = MEDIALS.indexOf(medial)
        val f = if (final == null) 0 else FINALS.indexOf(final)
        require(i >= 0 && m >= 0 && f >= 0) { "not a syllable: $initial $medial $final" }
        return (SYLLABLE_BASE + (i * 21 + m) * 28 + f).toChar()
    }

    /**
     * Breaks one character into the jamo a person would type for it, splitting combined vowels and finals
     * (과 → ㄱ ㅗ ㅏ, 닭 → ㄷ ㅏ ㄹ ㄱ). Doubled consonants (ㄲ, ㅆ…) are single keys, so they stay whole.
     * Anything that is not Hangul comes back as itself.
     */
    fun typedJamo(c: Char): List<Char> {
        if (isSyllable(c)) {
            val code = c.code - SYLLABLE_BASE
            val i = code / (21 * 28)
            val m = (code % (21 * 28)) / 28
            val f = code % 28
            val out = mutableListOf(INITIALS[i])
            val medial = MEDIALS[m]
            splitVowels[medial]?.let { out += it.toList() } ?: out.add(medial)
            if (f != 0) {
                val final = FINALS[f]
                splitFinals[final]?.let { out += it.toList() } ?: out.add(final)
            }
            return out
        }
        if (isVowel(c)) splitVowels[c]?.let { return it.toList() }
        if (isConsonant(c)) splitFinals[c]?.let { return it.toList() }
        return listOf(c)
    }

    /** [typedJamo] for a whole string. */
    fun typedJamo(s: CharSequence): List<Char> = s.flatMap { typedJamo(it) }

    /** Composes jamo (and any other characters, which pass through) into syllables. */
    fun compose(input: List<Char>): String {
        val out = StringBuilder()
        var initial: Char? = null
        var medial: Char? = null
        var final: Char? = null

        fun flush() {
            when {
                initial != null && medial != null -> out.append(syllable(initial!!, medial!!, final))
                initial != null -> out.append(initial)
                medial != null -> out.append(medial)
            }
            initial = null; medial = null; final = null
        }

        for (c in input) {
            when {
                isConsonant(c) -> when {
                    initial == null && medial == null -> {
                        if (c in INITIALS) initial = c else { out.append(c) }
                    }
                    medial == null -> { // a consonant on its own, then another
                        flush()
                        if (c in INITIALS) initial = c else out.append(c)
                    }
                    initial == null -> { // a vowel on its own, then a consonant
                        flush()
                        if (c in INITIALS) initial = c else out.append(c)
                    }
                    final == null -> {
                        if (FINALS.indexOf(c) > 0) final = c
                        else { flush(); initial = c } // ㄸ ㅃ ㅉ can't be finals
                    }
                    else -> {
                        val combined = combineFinal(final!!, c)
                        if (combined != null) final = combined
                        else { flush(); if (c in INITIALS) initial = c else out.append(c) }
                    }
                }
                isVowel(c) -> when {
                    initial == null && medial == null -> medial = c
                    medial == null -> medial = c
                    final == null -> {
                        val combined = combineVowel(medial!!, c)
                        if (combined != null) medial = combined
                        else { flush(); medial = c }
                    }
                    else -> {
                        // The final moves to the next syllable (각+ㅏ → 가가; 닭+ㅏ → 달가).
                        val split = splitFinals[final!!]
                        val moving: Char
                        if (split != null) {
                            final = split[0]; moving = split[1]
                        } else {
                            moving = final!!; final = null
                        }
                        flush()
                        initial = moving
                        medial = c
                    }
                }
                else -> { flush(); out.append(c) }
            }
        }
        flush()
        return out.toString()
    }
}
