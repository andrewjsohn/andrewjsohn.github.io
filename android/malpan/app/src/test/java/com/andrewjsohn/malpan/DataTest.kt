package com.andrewjsohn.malpan

import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.MachineTranslator
import com.andrewjsohn.malpan.data.MessageTranslator
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Predictor
import com.andrewjsohn.malpan.data.Words
import com.andrewjsohn.malpan.hangul.Jamo
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.band
import com.andrewjsohn.malpan.ui.components.hitTest
import androidx.compose.ui.geometry.Offset
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DataTest {
    @Test fun predictorMatchesHalfTypedSyllables() {
        val p = Predictor(listOf("물", "무서워요", "가방", "감사합니다", "가족"))
        assertEquals(listOf("물", "무서워요"), p.suggest("무"))
        assertEquals(listOf("가방"), p.suggest("갑"))
        assertEquals(listOf("감사합니다"), p.suggest("감"))
        assertTrue(p.suggest("").isEmpty())
        assertTrue(p.suggest("abc").isEmpty())
    }

    @Test fun predictorPutsLearnedWordsFirstAndNeverRepeatsInput() {
        val p = Predictor(listOf("가방", "가족"))
        p.update(phrases = listOf("가족 불러 주세요"), counts = mapOf("가족" to 5))
        assertEquals("가족", p.suggest("가")[0])
        assertFalse("가족" in p.suggest("가족"))
        assertTrue("가족 불러 주세요" in p.suggest("가족"))
    }

    @Test fun builtInVocabularyIsAllHangul() {
        for (w in com.andrewjsohn.malpan.data.Vocabulary.words) assertTrue(w, w.all { Jamo.isSyllable(it) })
    }

    @Test fun painReports() {
        val chest = Pain.parts.first { it.ko == "가슴" }
        val head = Pain.parts.first { it.ko == "머리" }
        val r = Pain.report(chest, 7, Pain.kinds[0])
        assertEquals("가슴이 아파요. 통증은 10점 중 7점이에요. 찌르는 듯이 아파요.", r.ko)
        assertEquals("My chest hurts. My pain is 7 out of 10. It's a stabbing pain.", r.en)
        assertEquals("머리가 아파요.", Pain.report(head, null, null).ko)
        assertEquals("My whole body hurts.", Pain.report(Pain.parts.last(), null, null).en)
        assertEquals("My eyes hurt.", Pain.report(Pain.parts.first { it.ko == "눈" }, null, null).en)
        assertEquals("", Pain.report(null, null, null).ko)
        assertEquals(listOf(0, 1, 1, 1, 2, 2, 2, 3, 3, 3, 3), (0..10).map(Pain::band))
    }

    @Test fun particles() {
        assertEquals("이", Pain.subjectParticle("눈"))
        assertEquals("가", Pain.subjectParticle("다리"))
        assertEquals("이", Pain.subjectParticle("온몸"))
    }

    private class FakeMachine(val ready: Boolean = true) : MachineTranslator {
        val asked = mutableListOf<String>()
        override suspend fun translate(text: String, from: String, to: String): String? {
            asked += text
            return if (ready) "[$text]" else null
        }
        override suspend fun isDownloaded(lang: String) = ready
        override suspend fun download(lang: String, wifiOnly: Boolean) = ready
    }

    @Test fun translatorUsesHandWrittenEnglishPerSentence() = runTest {
        val machine = FakeMachine()
        val t = MessageTranslator(machine)
        t.setPhrases(DefaultPhrases.categories.flatMap { it.phrases })
        val r = t.translate("물 주세요. 추워요! 집에 갈래", "en")
        assertEquals("Water, please. I'm cold. [집에 갈래]", r.text)
        assertTrue(r.complete)
        assertEquals(listOf("집에 갈래"), machine.asked)
        // Spacing and punctuation don't stop a match.
        assertEquals("Water, please.", t.translate("물주세요", "en").text)
        // ...but a question mark does.
        assertEquals("[네?]", t.translate("네?", "en").text)
    }

    @Test fun translatorReportsMissingPack() = runTest {
        val t = MessageTranslator(FakeMachine(ready = false))
        t.setPhrases(DefaultPhrases.categories.flatMap { it.phrases })
        val r = t.translate("물 주세요. 집에 갈래", "en")
        assertEquals("Water, please.", r.text)
        assertFalse(r.complete)
        assertEquals(listOf("집에 갈래"), r.missing)
    }

    @Test fun sentenceSplitting() {
        assertEquals(listOf("물 주세요.", "추워요?", "네"), MessageTranslator.splitSentences("물 주세요. 추워요? 네"))
        assertEquals(emptyList<String>(), MessageTranslator.splitSentences(" . ? "))
    }

    @Test fun defaultPhrasesHaveEnglishAndNoDuplicatesWithinATopic() {
        for (c in DefaultPhrases.categories) {
            assertEquals(c.id, c.phrases.size, c.phrases.map { it.ko }.distinct().size)
            for (p in c.phrases) assertTrue(p.ko, p.en.isNotBlank())
        }
        for (p in DefaultPhrases.staffQuestions) assertTrue(p.ko.isNotBlank() && p.en.isNotBlank())
    }

    @Test fun wordEdits() {
        val t = "물 좀 주세요"
        assertEquals(listOf("물", "좀", "주세요"), Words.split(t))
        assertEquals("물 주세요", Words.delete(t, 1))
        assertEquals("좀 물 주세요" to 0, Words.move(t, 1, -1))
        assertEquals(t to 0, Words.move(t, 0, -1))
        assertEquals("물 많이 주세요", Words.replace(t, 1, "많이"))
        assertEquals(listOf(0 until 1, 2 until 3, 4 until 7), Words.ranges(t))
    }

    @Test fun hitTestingLeavesNoDeadGaps() {
        // Three equal bands across 320 px with 10 px gaps: [0,100) gap [110,210) gap [220,320]
        val w = listOf(1f, 1f, 1f)
        assertEquals(0, band(w, 320f, 10f, 0f))
        assertEquals(0, band(w, 320f, 10f, 104f)) // first half of the gap
        assertEquals(1, band(w, 320f, 10f, 106f)) // second half of the gap
        assertEquals(1, band(w, 320f, 10f, 214f))
        assertEquals(2, band(w, 320f, 10f, 216f))
        assertEquals(2, band(w, 320f, 10f, 320f))
        // Weighted: 1 : 2
        assertEquals(1, band(listOf(1f, 2f), 300f, 0f, 101f))
        assertEquals(0, band(listOf(1f, 2f), 300f, 0f, 99f))

        val rows = listOf(listOf(Key("a", "a") {}, Key("b", "b") {}), listOf(Key("c", "c", weight = 2f) {}, Key("d", "d") {}))
        assertEquals(0 to 1, hitTest(rows, listOf(1f, 1f), 200f, 200f, 0f, Offset(150f, 50f)))
        assertEquals(1 to 0, hitTest(rows, listOf(1f, 1f), 300f, 200f, 0f, Offset(150f, 150f)))
        assertEquals(1 to 1, hitTest(rows, listOf(1f, 1f), 300f, 200f, 0f, Offset(250f, 150f)))
    }
}
