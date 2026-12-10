package com.andrewjsohn.malpan

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.HandwritingReader
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.MachineTranslator
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.data.Stroke
import com.andrewjsohn.malpan.hangul.Cheonjiin
import com.andrewjsohn.malpan.ui.JamoPage
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.TranslationUi
import com.andrewjsohn.malpan.ui.Voice
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.ExperimentalCoroutinesApi
import kotlinx.coroutines.test.StandardTestDispatcher
import kotlinx.coroutines.test.TestScope
import kotlinx.coroutines.test.advanceUntilIdle
import kotlinx.coroutines.test.resetMain
import kotlinx.coroutines.test.runTest
import kotlinx.coroutines.test.setMain
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import java.util.Locale

class FakeVoice : Voice {
    val spoken = mutableListOf<Pair<String, Locale>>()
    override fun speak(text: String, locale: Locale) { spoken += text to locale }
    override fun stop() {}
    override fun setRate(rate: Float) {}
    override fun hasVoice(locale: Locale) = true
}

class FakeMachine(var ready: Boolean = true) : MachineTranslator {
    override suspend fun translate(text: String, from: String, to: String): String? = if (ready) "<$from>$to:$text" else null
    override suspend fun isDownloaded(lang: String) = ready
    override suspend fun download(lang: String, wifiOnly: Boolean) = ready
}

class FakeInk : HandwritingReader {
    override suspend fun isDownloaded() = true
    override suspend fun download(wifiOnly: Boolean) = true
    override suspend fun read(strokes: List<Stroke>, width: Float, height: Float, before: String) = listOf("물", "몰", "뭘")
}

@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class ViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var dir: File
    private lateinit var voice: FakeVoice
    private lateinit var machine: FakeMachine

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        dir = createTempDirectoryCompat()
        voice = FakeVoice()
        machine = FakeMachine()
    }

    @After fun tearDown() { Dispatchers.resetMain(); dir.deleteRecursively() }

    private fun createTempDirectoryCompat(): File = File.createTempFile("malpan", "").let { it.delete(); it.mkdirs(); it }

    private fun vm() = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), dispatcher), voice, machine, FakeInk())

    private fun test(block: suspend TestScope.(MainViewModel) -> Unit) = runTest(dispatcher) {
        val v = vm()
        advanceUntilIdle()
        block(v)
    }

    @Test fun typingTranslatesAfterAPause() = test { v ->
        "ㅈㅣㅂ".forEach(v::typeJamo)
        assertEquals("집", v.message.value.display)
        assertEquals(TranslationUi.State.WORKING, v.translation.value.state)
        advanceUntilIdle()
        assertEquals(TranslationUi.State.DONE, v.translation.value.state)
        assertEquals("<ko>en:집", v.translation.value.text)
    }

    @Test fun readyMadePhraseUsesHandWrittenEnglishAndSpeaksAtOnce() = test { v ->
        v.choosePhrase(Phrase("물 주세요", "Water, please."))
        advanceUntilIdle()
        assertEquals("물 주세요", v.message.value.display)
        assertEquals("Water, please.", v.translation.value.text)
        assertEquals(listOf("Water, please." to Locale.forLanguageTag("en")), voice.spoken)
        // and it went into the recent list
        assertEquals("물 주세요", v.data.value.history.first().ko)
    }

    @Test fun speakFallsBackToKoreanWithoutAPack() = test { v ->
        machine.ready = false
        "ㅈㅣㅂ".forEach(v::typeJamo)
        advanceUntilIdle()
        assertEquals(TranslationUi.State.NEEDS_PACK, v.translation.value.state)
        v.speak()
        advanceUntilIdle()
        assertEquals("집" to Locale.KOREAN, voice.spoken.single())
    }

    @Test fun undoAndRedo() = test { v ->
        "ㄱㅏ".forEach(v::typeJamo)
        v.clear()
        assertEquals("", v.message.value.display)
        v.undo()
        assertEquals("가", v.message.value.display)
        v.undo()
        assertEquals("ㄱ", v.message.value.display)
        v.redo(); v.redo()
        assertEquals("", v.message.value.display)
        assertTrue(v.canUndo.value)
        assertFalse(v.canRedo.value)
    }

    @Test fun cheonjiinSpaceEndsCycleThenSpaces() = test { v ->
        v.cjConsonant(0); v.cjStroke(Cheonjiin.PERSON); v.cjStroke(Cheonjiin.HEAVEN); v.cjConsonant(0) // 각
        assertTrue(v.message.value.cycleOpen)
        v.cjSpace()
        assertFalse(v.message.value.cycleOpen)
        assertEquals("각", v.message.value.display)
        v.cjSpace()
        assertEquals("각 ", v.message.value.display)
    }

    @Test fun punctuationKeyCycles() = test { v ->
        v.typeJamo('ㄴ'); v.typeJamo('ㅔ')
        v.punctuation(); assertEquals("네.", v.message.value.display)
        v.punctuation(); assertEquals("네?", v.message.value.display)
        v.punctuation(); assertEquals("네!", v.message.value.display)
        v.typeJamo('ㄱ')
        v.punctuation(); assertEquals("네!ㄱ.", v.message.value.display)
    }

    @Test fun bigLetterKeyboardFlipsBetweenConsonantsAndVowels() = test { v ->
        v.updateSettings { it.copy(keyboard = KeyboardKind.BIG_JAMO) }
        assertEquals(JamoPage.CONSONANTS, v.jamoPage.value)
        v.typeJamo('ㄱ'); assertEquals(JamoPage.VOWELS, v.jamoPage.value)
        v.typeJamo('ㅏ'); assertEquals(JamoPage.CONSONANTS, v.jamoPage.value)
        v.updateSettings { it.copy(autoFlip = false) }
        v.typeJamo('ㄴ'); assertEquals(JamoPage.CONSONANTS, v.jamoPage.value)
    }

    @Test fun suggestionsCompleteTheWord() = test { v ->
        "ㄱㅏㅈ".forEach(v::typeJamo)
        assertTrue(v.suggestions.value.toString(), "가족" in v.suggestions.value)
        v.chooseSuggestion("가족")
        assertEquals("가족 ", v.message.value.display)
        assertTrue(v.suggestions.value.isEmpty())
    }

    @Test fun painBoardBuildsTheMessage() = test { v ->
        v.painPart(Pain.parts.first { it.ko == "배" })
        v.painLevel(8)
        advanceUntilIdle()
        assertEquals("배가 아파요. 통증은 10점 중 8점이에요.", v.message.value.display)
        assertEquals("My stomach hurts. My pain is 8 out of 10.", v.translation.value.text)
        assertEquals(2, v.pain.value.step)
    }

    @Test fun saveMessageAndManagePhrases() = test { v ->
        v.choosePhrase(Phrase("물 주세요", "Water, please."))
        advanceUntilIdle()
        v.saveMessage(); v.saveMessage()
        val saved = v.data.value.categories.first { it.id == DefaultPhrases.SAVED }.phrases
        assertEquals(listOf(Phrase("물 주세요", "Water, please.")), saved)
        v.addPhrase(DefaultPhrases.SAVED, Phrase("안경", "Glasses"))
        v.movePhrase(DefaultPhrases.SAVED, 1, -1)
        assertEquals("안경", v.data.value.categories.first { it.id == DefaultPhrases.SAVED }.phrases[0].ko)
        v.deletePhrase(DefaultPhrases.SAVED, 0)
        assertEquals(1, v.data.value.categories.first { it.id == DefaultPhrases.SAVED }.phrases.size)
    }

    @Test fun dataSurvivesARestart() = test { v ->
        v.updateSettings { it.copy(holdMs = 600, staffLanguage = "es") }
        v.addPhrase(DefaultPhrases.SAVED, Phrase("안경", "Glasses"))
        advanceUntilIdle()
        val again = vm()
        assertEquals(600, again.settings.holdMs)
        assertEquals("es", again.settings.staffLanguage)
        assertEquals("안경", again.data.value.categories.first { it.id == DefaultPhrases.SAVED }.phrases.single().ko)
    }

    @Test fun damagedSaveFileStartsFresh() = runTest(dispatcher) {
        File(dir, "d.json").writeText("{ not json")
        val v = vm()
        advanceUntilIdle()
        assertEquals(DefaultPhrases.categories.size, v.data.value.categories.size)
    }

    @Test fun handwritingCandidatesInsert() = test { v ->
        v.readInk(listOf(Stroke(listOf(Triple(0f, 0f, 0L), Triple(1f, 1f, 1L)))), 100f, 100f)
        advanceUntilIdle()
        assertEquals(listOf("물", "몰", "뭘"), v.ink.value.candidates)
        v.chooseInk("물")
        assertEquals("물", v.message.value.display)
        assertTrue(v.ink.value.candidates.isEmpty())
    }

    @Test fun listeningTranslatesStaffSpeechToKorean() = test { v ->
        v.heard("Are you cold", final = true)
        advanceUntilIdle()
        assertEquals("<en>ko:Are you cold", v.listen.value.korean)
        v.showStaffPhrase(DefaultPhrases.staffQuestions[0])
        assertEquals("아프세요?", v.listen.value.korean)
        assertEquals("아프세요?" to Locale.KOREAN, voice.spoken.last())
    }

    @Test fun staffLanguageChangeRetranslates() = test { v ->
        v.choosePhrase(Phrase("물 주세요", "Water, please."))
        advanceUntilIdle()
        v.updateSettings { it.copy(staffLanguage = "es") }
        advanceUntilIdle()
        assertEquals("<ko>es:물 주세요", v.translation.value.text)
    }
}
