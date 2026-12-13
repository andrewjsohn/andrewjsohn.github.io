package com.andrewjsohn.malpan

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.LipPhrase
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.lips.LipCodec
import com.andrewjsohn.malpan.ui.MainViewModel
import kotlinx.coroutines.Dispatchers
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File
import kotlin.random.Random

/** 입모양: taught phrases are saved, backed up and restored like the rest; older files and backups load unchanged. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class LipsDataTest {
    private fun dir() = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
    private fun vm(dir: File, voice: FakeVoice = FakeVoice()) = MainViewModel(
        ApplicationProvider.getApplicationContext<Application>(),
        Store(File(dir, "d.json"), Dispatchers.Unconfined), voice, FakeMachine(), FakeInk(),
    )
    private val rnd = Random(20)
    private fun take(p: Int) = LipCodec.encode(LipSynth.take(p, 1200, rnd))

    @Test fun takesAreSavedAndKeptSmall() {
        val d = dir()
        val v = vm(d)
        v.addLipTake("물 주세요", "Water, please.", take(0))
        v.addLipTake("물 주세요", "", take(0))
        v.addLipTake("추워요", "I'm cold.", take(1))
        assertEquals(listOf("물 주세요", "추워요"), v.data.value.lipPhrases.map { it.ko })
        assertEquals(2, v.data.value.lipPhrases[0].takes.size)
        assertEquals("Water, please.", v.data.value.lipPhrases[0].en)
        // At most five takes a phrase: the oldest goes.
        val extra = List(6) { take(0) }
        extra.forEach { v.addLipTake("물 주세요", "", it) }
        assertEquals(extra.takeLast(LipCodec.MAX_TAKES), v.data.value.lipPhrases[0].takes)
        // Saved: a reopened app has them.
        org.robolectric.shadows.ShadowLooper.idleMainLooper(1, java.util.concurrent.TimeUnit.SECONDS)
        assertEquals(v.data.value.lipPhrases, vm(d).data.value.lipPhrases)
        assertTrue("file is ${File(d, "d.json").length()} bytes", File(d, "d.json").length() < 60_000)

        v.deleteLipTake("물 주세요", 0)
        assertEquals(LipCodec.MAX_TAKES - 1, v.data.value.lipPhrases[0].takes.size)
        // A delete for a take that is no longer at that place (an old button) deletes nothing.
        val gone = extra[0]
        v.deleteLipTake("물 주세요", 0, expected = gone)
        assertEquals(LipCodec.MAX_TAKES - 1, v.data.value.lipPhrases[0].takes.size)
        val first = v.data.value.lipPhrases[0].takes[0]
        v.deleteLipTake("물 주세요", 0, expected = first)
        assertEquals(LipCodec.MAX_TAKES - 2, v.data.value.lipPhrases[0].takes.size)
        v.deleteLipPhrase("추워요")
        assertEquals(listOf("물 주세요"), v.data.value.lipPhrases.map { it.ko })
    }

    /** A file from before lips mode (no lipPhrases, no lip settings): everything else loads as it was. */
    @Test fun anOldFileLoadsUnchanged() {
        val d = dir()
        File(d, "d.json").writeText(
            """{"settings":{"keyboard":"GROUPS","groupBoxes":5,"lookButton":true,"quickPhrases":[{"ko":"석션 해 주세요","en":"Please suction me."}]},
            "categories":[{"id":"saved","ko":"내 문장","en":"My phrases","phrases":[{"ko":"손 잡아 줘","en":"Hold my hand."}]}],"history":[],"wordCounts":{}}""",
        )
        val v = vm(d)
        assertEquals(listOf(Phrase("석션 해 주세요", "Please suction me.")), v.settings.quickPhrases)
        assertEquals(listOf(Phrase("손 잡아 줘", "Hold my hand.")), v.data.value.categories.first { it.id == DefaultPhrases.SAVED }.phrases)
        assertEquals(5, v.settings.groupBoxes)
        assertTrue(v.settings.lookButton)
        assertEquals(emptyList<LipPhrase>(), v.data.value.lipPhrases)
        assertTrue(v.settings.lipButton)
        // Both offered for teaching.
        assertEquals(listOf("석션 해 주세요", "손 잡아 줘"), v.lipCandidates().map { it.ko })
    }

    @Test fun backupCarriesTaughtPhrases() {
        val a = vm(dir())
        a.addLipTake("물 주세요", "Water, please.", take(0))
        a.addLipTake("추워요", "I'm cold.", take(1))
        val text = a.backupText()
        val b = vm(dir())
        val d = b.readBackup(text)
        assertNotNull(d)
        b.restoreBackup(d!!)
        assertEquals(a.data.value.lipPhrases, b.data.value.lipPhrases)

        // An old backup (no lipPhrases) restores; its phrases come back and the taught list is what the backup had (none).
        val old = """{"settings":{"quickPhrases":[{"ko":"아내 불러 주세요","en":""}]},"categories":[{"id":"saved","ko":"내 문장","en":"My phrases","phrases":[]}],"history":[],"wordCounts":{}}"""
        val c = vm(dir())
        c.restoreBackup(c.readBackup(old)!!)
        assertEquals(listOf(Phrase("아내 불러 주세요", "")), c.settings.quickPhrases)
        assertEquals(emptyList<LipPhrase>(), c.data.value.lipPhrases)
    }

    @Test fun choosingAGuessSetsTheMessageAndUndoBringsTheOldOneBack() {
        val voice = FakeVoice()
        val v = vm(dir(), voice)
        v.setText("안녕")
        v.chooseLipPhrase(LipPhrase("물 주세요", "Water, please."))
        assertEquals("물 주세요", v.message.value.display)
        // Spoken like any phrase (the setting is on by default), with its own English.
        Thread.sleep(100)
        assertTrue(voice.spoken.toString(), voice.spoken.any { it.first == "Water, please." })
        v.undo()
        assertEquals("안녕", v.message.value.display)

        // With phrases not spoken at once, it is only put in the message.
        v.updateSettings { it.copy(phraseSpeaksNow = false) }
        voice.spoken.clear()
        v.chooseLipPhrase(LipPhrase("추워요", "I'm cold."))
        assertEquals("추워요", v.message.value.display)
        assertTrue(voice.spoken.isEmpty())
    }
}
