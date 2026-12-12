package com.andrewjsohn.malpan

import com.andrewjsohn.malpan.hangul.Cheonjiin
import com.andrewjsohn.malpan.hangul.Jamo
import com.andrewjsohn.malpan.hangul.Message
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class HangulTest {
    private fun compose(s: String) = Jamo.compose(s.toList())
    private fun type(s: String) = s.fold(Message()) { m, c -> m.typeJamo(c) }

    @Test fun composesSimpleSyllables() {
        assertEquals("가", compose("ㄱㅏ"))
        assertEquals("각", compose("ㄱㅏㄱ"))
        assertEquals("한글", compose("ㅎㅏㄴㄱㅡㄹ"))
        assertEquals("물 주세요", compose("ㅁㅜㄹ ㅈㅜㅅㅔㅇㅛ"))
        assertEquals("아파요", compose("ㅇㅏㅍㅏㅇㅛ"))
    }

    @Test fun finalMovesToNextSyllableBeforeAVowel() {
        assertEquals("가가", compose("ㄱㅏㄱㅏ"))
        assertEquals("사랑해요", compose("ㅅㅏㄹㅏㅇㅎㅐㅇㅛ"))
    }

    @Test fun compoundFinalsCombineAndSplit() {
        assertEquals("닭", compose("ㄷㅏㄹㄱ"))
        assertEquals("달가", compose("ㄷㅏㄹㄱㅏ"))
        assertEquals("없어요", compose("ㅇㅓㅂㅅㅇㅓㅇㅛ"))
        assertEquals("앉아", compose("ㅇㅏㄴㅈㅇㅏ"))
        assertEquals("많이", compose("ㅁㅏㄴㅎㅇㅣ"))
    }

    @Test fun compoundVowelsCombine() {
        assertEquals("과", compose("ㄱㅗㅏ"))
        assertEquals("왜", compose("ㅇㅗㅐ"))
        assertEquals("뭐", compose("ㅁㅜㅓ"))
        assertEquals("의사", compose("ㅇㅡㅣㅅㅏ"))
        assertEquals("쉬어요", compose("ㅅㅜㅣㅇㅓㅇㅛ"))
    }

    @Test fun doubledConsonants() {
        assertEquals("까", compose("ㄲㅏ"))
        assertEquals("있어요", compose("ㅇㅣㅆㅇㅓㅇㅛ"))
        // ㄸ ㅃ ㅉ can't be finals, so they start the next syllable.
        assertEquals("아ㄸ", compose("ㅇㅏㄸ"))
        assertEquals("아빠", compose("ㅇㅏㅃㅏ"))
    }

    @Test fun loneJamoStayVisible() {
        assertEquals("ㄱ", compose("ㄱ"))
        assertEquals("ㄱㄴ", compose("ㄱㄴ"))
        assertEquals("ㅏ", compose("ㅏ"))
        assertEquals("ㅏㅓ", compose("ㅏㅓ"))
        assertEquals("ㅘ", compose("ㅗㅏ"))
    }

    @Test fun typedJamoSplitsEverythingTypable() {
        assertEquals("ㄱㅗㅏ".toList(), Jamo.typedJamo('과'))
        assertEquals("ㄷㅏㄹㄱ".toList(), Jamo.typedJamo('닭'))
        assertEquals("ㄲㅏ".toList(), Jamo.typedJamo('까'))
        assertEquals(listOf('A'), Jamo.typedJamo('A'))
        // Every syllable round-trips.
        for (code in 0xAC00..0xD7A3) {
            val c = code.toChar()
            assertEquals("syllable $c", c.toString(), Jamo.compose(Jamo.typedJamo(c)))
        }
    }

    @Test fun backspaceRemovesOneJamoAtATime() {
        var m = type("ㄱㅏㄱ")
        assertEquals("각", m.display)
        m = m.backspace(); assertEquals("가", m.display)
        m = m.backspace(); assertEquals("ㄱ", m.display)
        m = m.backspace(); assertEquals("", m.display)
        m = m.backspace(); assertEquals("", m.display)
    }

    @Test fun backspaceReopensCommittedSyllables() {
        var m = type("ㄷㅏㄹㄱ").insert(" ")
        assertEquals("닭 ", m.display)
        m = m.backspace(); assertEquals("닭", m.display)
        m = m.backspace(); assertEquals("달", m.display)
        // and typing continues the reopened syllable
        m = m.typeJamo('ㅁ'); assertEquals("닮", m.display)
        assertEquals("물 주세요", Message("물 주세요.").backspace().display)
    }

    @Test fun backspaceKeepsEmojiWhole() {
        assertEquals("네", Message("네😀").backspace().display)
    }

    @Test fun deleteWordAndReplaceWord() {
        assertEquals("물 ", type("ㅁㅜㄹ ㅈㅜ").let { Message(it.display) }.deleteWord().display)
        assertEquals("", Message("물").deleteWord().display)
        assertEquals("물 ", Message("물 주세요 ").deleteWord().display)
        assertEquals("물 주세요 ", Message("물 주").replaceLastWord("주세요").display)
    }

    @Test fun lastWord() {
        assertEquals("주", Message("물 주").lastWord)
        assertEquals("", Message("물 ").lastWord)
        assertEquals("가", type("ㄱㅏ").lastWord)
    }

    // ------------------------------------------------------------------ 천지인

    private fun cj(vararg keys: Any): Message = keys.fold(Message()) { m, k ->
        when (k) {
            is Char -> Cheonjiin.stroke(m, k)
            is Int -> Cheonjiin.consonant(m, k)
            "next" -> Cheonjiin.next(m)
            else -> error("bad key $k")
        }
    }

    private val I = Cheonjiin.PERSON
    private val D = Cheonjiin.HEAVEN
    private val E = Cheonjiin.EARTH
    private val G = 0 // ㄱㅋㄲ
    private val N = 1 // ㄴㄹ
    private val T = 2 // ㄷㅌㄸ
    private val B = 3 // ㅂㅍㅃ
    private val S = 4 // ㅅㅎㅆ
    private val J = 5 // ㅈㅊㅉ
    private val O = 6 // ㅇㅁ

    @Test fun cheonjiinVowels() {
        val expect = mapOf(
            "ㅏ" to listOf(I, D), "ㅑ" to listOf(I, D, D), "ㅓ" to listOf(D, I), "ㅕ" to listOf(D, D, I),
            "ㅗ" to listOf(D, E), "ㅛ" to listOf(D, D, E), "ㅜ" to listOf(E, D), "ㅠ" to listOf(E, D, D),
            "ㅡ" to listOf(E), "ㅣ" to listOf(I), "ㅐ" to listOf(I, D, I), "ㅔ" to listOf(D, I, I),
            "ㅒ" to listOf(I, D, D, I), "ㅖ" to listOf(D, D, I, I), "ㅘ" to listOf(D, E, I, D), "ㅙ" to listOf(D, E, I, D, I),
            "ㅚ" to listOf(D, E, I), "ㅝ" to listOf(E, D, D, I), "ㅞ" to listOf(E, D, D, I, I), "ㅟ" to listOf(E, D, I),
            "ㅢ" to listOf(E, I),
        )
        for ((vowel, strokes) in expect) {
            assertEquals(vowel, cj(*strokes.toTypedArray()).display)
        }
        // All 21 vowels are reachable.
        assertEquals(21, expect.size)
    }

    @Test fun cheonjiinWords() {
        // 안녕하세요: ㅇ ㅏ ㄴ / ㄴ ㅕ ㅇ / ㅎ ㅏ / ㅅ ㅔ / ㅇ ㅛ
        val m = cj(O, I, D, N, "next", N, D, D, I, O, S, S, I, D, S, D, I, I, O, D, D, E)
        assertEquals("안녕하세요", m.display)
        assertEquals("물", cj(O, O, E, D, N, N).display)
        assertEquals("아파요", cj(O, I, D, B, B, I, D, O, D, D, E).display)
        assertEquals("까", cj(G, G, G, I, D).display)
        assertEquals("가", cj(G, G, G, G, I, D).display) // cycles back round
    }

    @Test fun cheonjiinNextStartsANewLetterOnTheSameKey() {
        assertEquals("각기", cj(G, I, D, G, "next", G, I).display)
        assertEquals("각키", cj(G, I, D, G, "next", G, G, I).display)
        assertEquals("가키", cj(G, I, D, G, G, I).display) // without "next" the same key cycles ㄱ → ㅋ
    }

    @Test fun cheonjiinCycleEndsAfterAVowel() {
        val m = cj(G, I, D)
        assertFalse(m.cycleOpen)
        assertEquals("가ㄱ", Cheonjiin.consonant(Message("가"), G).display)
        assertTrue(Cheonjiin.consonant(Message("가"), G).cycleOpen)
    }

    @Test fun cheonjiinBackspaceRemovesOneStroke() {
        var m = cj(G, I, D, D) // 갸
        assertEquals("갸", m.display)
        m = m.backspace(); assertEquals("가", m.display)
        m = m.backspace(); assertEquals("기", m.display)
        m = m.backspace(); assertEquals("ㄱ", m.display)
    }

    @Test fun cheonjiinDotsAloneShowAsDots() {
        assertEquals("ㄱㆍ", cj(G, D).display)
        assertEquals("ㄱ‥", cj(G, D, D).display)
        assertEquals("ㅑ", cj(I, D, D).display)
    }
}
