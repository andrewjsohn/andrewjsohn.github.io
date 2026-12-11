package com.andrewjsohn.malpan

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.AppData
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Pain.Device
import com.andrewjsohn.malpan.data.Pain.DeviceKind
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.QuickTree
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertTrue
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.Tab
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
import org.junit.Assert.assertNotEquals
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * The family's own frequent phrases (자주 쓰는 말), 내 문장 and his saved lines are never replaced: data saved by the
 * version before discomfort was added loads unchanged, and using the app (settings, the pain board with discomfort
 * words) keeps them.
 */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class SavedDataKeptTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var dir: File
    private val file get() = File(dir, "malpan.json")

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        dir = File.createTempFile("malpan", "").let { it.delete(); it.mkdirs(); it }
    }

    @After fun tearDown() { Dispatchers.resetMain(); dir.deleteRecursively() }

    /** The caregiver's edited list: reordered, reworded, one removed, two of her own added. */
    private val custom = listOf(
        Phrase("가래 뽑아 주세요", "Please suction me."),
        Phrase("물 조금만 주세요", "Just a little water, please."),
        Phrase("아내 불러 주세요", "Please call my wife."),
        Phrase("등 좀 긁어 주세요", ""),
        Phrase("TV 꺼 주세요", "Please turn off the TV."),
    )
    private val mine = listOf(Phrase("손 잡아 줘", "Hold my hand."), Phrase("집에 가고 싶어", "I want to go home."))
    private val lines = listOf(Device(DeviceKind.CENTRAL_LINE, Side.RIGHT, word = "센트럴", addedAt = 11L), Device(DeviceKind.NG, addedAt = 12L))

    /** A data file as the previous version's Store wrote it (only the keys that matter here; the rest are defaults). */
    private fun oldFile(): String {
        fun p(x: Phrase) = """{"ko":"${x.ko}","en":"${x.en}"}"""
        return """
            {"settings":{"keyboard":"GROUPS","groupBoxes":5,"groupPanelBox":true,"orientation":"LANDSCAPE",
             "painDevices":[{"kind":"CENTRAL_LINE","side":"RIGHT","word":"센트럴","addedAt":11},{"kind":"NG","side":null,"word":null,"addedAt":12}],
             "startOnHome":true,
             "quickPhrases":[${custom.joinToString(",") { p(it) }}]},
             "categories":[{"id":"${DefaultPhrases.SAVED}","ko":"내 문장","en":"My phrases","phrases":[${mine.joinToString(",") { p(it) }}]}],
             "history":[],"wordCounts":{},"phrasesVersion":${DefaultPhrases.VERSION}}
        """.trimIndent()
    }

    private fun vm(scope: TestScope): MainViewModel =
        MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(file, dispatcher), FakeVoice(), FakeMachine(), FakeInk())

    private fun check(v: MainViewModel) {
        assertEquals(custom, v.settings.quickPhrases)
        assertEquals(lines, v.settings.painDevices)
        assertEquals(mine, v.data.value.categories.first { it.id == DefaultPhrases.SAVED }.phrases)
    }

    private fun checkFile() {
        val d = Store(file, dispatcher).loadBlocking()
        assertEquals(custom, d.settings.quickPhrases)
        assertEquals(lines, d.settings.painDevices)
        assertEquals(mine, d.categories.first { it.id == DefaultPhrases.SAVED }.phrases)
    }

    @Test fun oldFileLoadsUnchanged() = runTest(dispatcher) {
        file.writeText(oldFile())
        assertNotEquals(DefaultPhrases.quick, custom)
        val v = vm(this)
        advanceUntilIdle()
        check(v)
        // The board shows her list, in her order.
        assertEquals(custom.map { it.ko }, v.quickNav.groups.flatten().map { it.label })
    }

    @Test fun usingTheAppKeepsThem() = runTest(dispatcher) {
        file.writeText(oldFile())
        val v = vm(this)
        advanceUntilIdle()
        // Unrelated settings.
        v.updateSettings { it.copy(dark = true) }
        v.updateSettings { it.copy(showEnglish = false, groupBoxes = 6) }
        v.updateSettings { it.withoutHelperMode() }
        v.updateSettings { it.withHelperMode() }
        // The pain board, with a discomfort word, and saving a line that is already his.
        v.chooseHome(MainViewModel.HomeChoice.PAIN)
        v.painWhere(Pain.Where.Body(Pain.Place(Pain.Spot.SHOULDER, Side.RIGHT)))
        v.painLevel(3)
        v.painDiscomfort(true)
        v.painKind(Pain.discomfortKinds[1])
        v.saveDevice(lines[0])
        v.painReset()
        v.setTab(Tab.HOME)
        advanceUntilIdle()
        check(v)
        checkFile()
        // And again after the app is opened anew.
        val again = vm(this)
        advanceUntilIdle()
        check(again)
    }

    /** Her plain list is saved exactly as before: each phrase only {"ko","en"}, nothing added. */
    @Test fun herListIsSavedInTheSameFormat() = runTest(dispatcher) {
        file.writeText(oldFile())
        val v = vm(this)
        advanceUntilIdle()
        v.updateSettings { it.copy(dark = true) }
        advanceUntilIdle()
        val saved = kotlinx.serialization.json.Json.parseToJsonElement(file.readText()).jsonObject["settings"]!!.jsonObject["quickPhrases"]!!.jsonArray
        assertEquals(custom.size, saved.size)
        for ((i, e) in saved.withIndex()) {
            assertEquals(setOf("ko", "en"), e.jsonObject.keys)
            assertEquals(custom[i].ko, e.jsonObject["ko"]!!.jsonPrimitive.content)
        }
        check(v)
    }

    /** Groups added to her list (examples, her own, inside them): her phrases stay, in her order, and it all reloads. */
    @Test fun groupsAddedToHerListRoundTrip() = runTest(dispatcher) {
        file.writeText(oldFile())
        val v = vm(this)
        advanceUntilIdle()
        v.addExampleQuickGroups()
        v.addQuickGroup(Phrase("아내", "wife"))
        val wife = v.settings.quickPhrases.indexOfFirst { it.ko == "아내" }
        v.addQuick(Phrase("아내 불러 주세요 지금", "Call my wife now."), listOf(wife))
        v.addQuickGroup(Phrase("밤", "night"), listOf(wife))
        advanceUntilIdle()
        val tree = v.settings.quickPhrases
        assertEquals(custom, tree.take(custom.size))
        assertEquals(QuickTree.examples, tree.subList(custom.size, custom.size + 2))
        assertEquals(listOf(Phrase("아내 불러 주세요 지금", "Call my wife now."), Phrase("밤", "night", group = true)), tree.last().children)
        // An empty group stays a group after saving and loading.
        val again = vm(this)
        advanceUntilIdle()
        assertEquals(tree, again.settings.quickPhrases)
        assertTrue(again.settings.quickPhrases.last().children.last().group)
        // The board shows her phrases first, in her order, then the groups (the empty one too is reachable once it has something).
        assertEquals(custom.map { it.ko } + listOf("대소변", "추워요·더워요", "아내"), again.quickNav.items.map { it.label })
        assertEquals(lines, again.settings.painDevices)
    }

    @Test fun fileWrittenByThisStoreRoundTrips() = runTest(dispatcher) {
        val d = AppData().let { it.copy(settings = it.settings.copy(quickPhrases = custom, painDevices = lines)) }
        Store(file, dispatcher).save(d)
        assertEquals(d.settings.quickPhrases, Store(file, dispatcher).loadBlocking().settings.quickPhrases)
        val v = vm(this)
        advanceUntilIdle()
        assertEquals(custom, v.settings.quickPhrases)
        assertEquals(lines, v.settings.painDevices)
    }
}
