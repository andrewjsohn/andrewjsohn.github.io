package com.andrewjsohn.malpan

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Pain.Device
import com.andrewjsohn.malpan.data.Pain.DeviceKind
import com.andrewjsohn.malpan.data.Pain.Place
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Pain.Spot
import com.andrewjsohn.malpan.data.Pain.Where
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.PainPage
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
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/** The pain board's steps in the view model: where (body, his lines, the side), the read-back swap, back. */
@OptIn(ExperimentalCoroutinesApi::class)
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class PainViewModelTest {
    private val dispatcher = StandardTestDispatcher()
    private lateinit var dir: File

    @Before fun setUp() {
        Dispatchers.setMain(dispatcher)
        dir = File.createTempFile("malpan", "").let { it.delete(); it.mkdirs(); it }
    }

    @After fun tearDown() { Dispatchers.resetMain(); dir.deleteRecursively() }

    private fun test(block: suspend TestScope.(MainViewModel) -> Unit) = runTest(dispatcher) {
        val v = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), dispatcher), FakeVoice(), FakeMachine(), FakeInk()).apply { setTab(com.andrewjsohn.malpan.ui.Tab.LETTERS) }
        advanceUntilIdle()
        block(v)
    }

    private val neckLine = Where.AtDevice(Device(DeviceKind.CENTRAL_LINE, Side.RIGHT))

    @Test fun hisNeckLineInOnePress() = test { v ->
        v.painWhere(neckLine)
        advanceUntilIdle()
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 아프거나 불편해요. 확인해 주세요.", v.message.value.display)
        assertEquals("It hurts or is uncomfortable where the central line goes in, on the RIGHT side of my neck. Please check it.", v.translation.value.text)
        assertEquals(1, v.pain.value.step)
        // Wrong side: one press swaps it.
        v.painFlipSide()
        assertEquals("왼쪽 목 주사줄(중심정맥관) 자리가 아프거나 불편해요. 확인해 주세요.", v.message.value.display)
    }

    @Test fun unsidedLinesSkipTheSide() = test { v ->
        v.painPage(PainPage.DEVICES)
        v.painPickDevice(DeviceKind.FOLEY)
        assertEquals(1, v.pain.value.step)
        assertEquals(Where.AtDevice(Device(DeviceKind.FOLEY)), v.pain.value.where)
    }

    @Test fun sidedLinesAskTheSide() = test { v ->
        v.painPage(PainPage.DEVICES)
        v.painPickDevice(DeviceKind.ARTERIAL)
        assertEquals(PainPage.DEVICE_SIDE, v.pain.value.page)
        assertEquals(0, v.pain.value.step)
        v.painDeviceSide(null)
        assertEquals(1, v.pain.value.step)
        assertEquals("손목 줄(동맥관) 자리가 아프거나 불편해요. 확인해 주세요.", v.message.value.display)
        // No side to swap.
        v.painFlipSide()
        assertEquals("손목 줄(동맥관) 자리가 아프거나 불편해요. 확인해 주세요.", v.message.value.display)
        // Back goes to the lines page.
        v.painBack()
        assertEquals(PainPage.DEVICES, v.pain.value.page)
        assertEquals(0, v.pain.value.step)
    }

    @Test fun savingHisLineFromTheSidePage() = test { v ->
        assertTrue(v.settings.painDevices.isEmpty())
        v.painPickDevice(DeviceKind.CENTRAL_LINE)
        v.painSaveDevice(Side.RIGHT)
        assertEquals(listOf(DeviceKind.CENTRAL_LINE to Side.RIGHT), v.settings.painDevices.map { it.kind to it.side })
        assertTrue(v.settings.painDevices[0].addedAt > 0)
        assertEquals(1, v.pain.value.step)
        assertTrue(v.message.value.display.startsWith("오른쪽 목 주사줄"))
        // The chosen line is the saved one: its shortcut shows it chosen, and the read-back says it was saved.
        assertEquals(v.settings.painDevices[0], (v.pain.value.where as Where.AtDevice).device)
        assertTrue(v.pain.value.justSaved)
        // From the full list, a sided line still asks the side (both sides and the save keys stay reachable).
        v.painReset()
        v.painPickDevice(DeviceKind.CENTRAL_LINE)
        assertEquals(PainPage.DEVICE_SIDE, v.pain.value.page)
        assertEquals(0, v.pain.value.step)
        assertEquals(1, v.settings.painDevices.size)
        v.saveDevice(Device(DeviceKind.NG))
        v.moveDevice(1, -1)
        assertEquals(DeviceKind.NG, v.settings.painDevices[0].kind)
        v.removeDevice(0)
        assertEquals(listOf(DeviceKind.CENTRAL_LINE), v.settings.painDevices.map { it.kind })
    }

    @Test fun aLineFeelingIsDroppedForABodyPlace() = test { v ->
        v.painWhere(neckLine)
        v.painLevel(6)
        v.painKind(Pain.deviceKinds[0])
        v.painBack()
        v.painWhere(neckLine) // toggled off
        assertNull(v.pain.value.where)
        v.painWhere(Where.Body(Place(Spot.SHOULDER, Side.RIGHT)))
        assertNull(v.pain.value.kind)
        assertEquals("오른쪽 어깨가 아프거나 불편해요. 10점 중 6점이에요.", v.message.value.display)
    }

    @Test fun theSameSideAgainOnTheSidePageKeepsIt() = test { v ->
        v.painPickDevice(DeviceKind.ARTERIAL)
        v.painDeviceSide(Side.RIGHT)
        v.painBack()
        v.painPickDevice(DeviceKind.ARTERIAL)
        v.painDeviceSide(Side.RIGHT)
        assertEquals(1, v.pain.value.step)
        assertEquals(Where.AtDevice(Device(DeviceKind.ARTERIAL, Side.RIGHT)), v.pain.value.where)
        assertTrue(v.message.value.display.startsWith("오른쪽 손목 줄"))
    }

    @Test fun theSidePageUsesHisOwnWord() = test { v ->
        v.saveDevice(Device(DeviceKind.CENTRAL_LINE, Side.RIGHT, word = "센트럴"))
        v.saveDevice(Device(DeviceKind.CENTRAL_LINE, Side.LEFT))
        v.painPickDevice(DeviceKind.CENTRAL_LINE)
        v.painDeviceSide(Side.RIGHT)
        assertEquals("오른쪽 목 센트럴(중심정맥관) 자리가 아프거나 불편해요. 확인해 주세요.", v.message.value.display)
        // His shortcut (with its word) counts as the same choice: pressing it takes it back.
        v.painWhere(Where.AtDevice(v.settings.painDevices[0]))
        assertNull(v.pain.value.where)
    }

    @Test fun theSaveKeyTakesTheSaveBack() = test { v ->
        v.painPickDevice(DeviceKind.ARTERIAL)
        v.painSaveDevice(Side.LEFT)
        assertEquals(1, v.settings.painDevices.size)
        v.painBack()
        v.painPickDevice(DeviceKind.ARTERIAL)
        v.painSaveDevice(Side.LEFT)
        assertTrue(v.settings.painDevices.isEmpty())
    }

    @Test fun theSamePlaceTwiceTakesItBack() = test { v ->
        val w = Where.Body(Place(Spot.SHOULDER, Side.LEFT))
        v.painWhere(w)
        assertEquals("왼쪽 어깨가 아프거나 불편해요.", v.message.value.display)
        v.painWhere(w)
        assertNull(v.pain.value.where)
        assertEquals("", v.message.value.display)
    }

    @Test fun backReturnsToThePageOfThePlace() = test { v ->
        v.painWhere(Where.Body(Place(Spot.HEEL, Side.LEFT)))
        v.painBack()
        assertEquals(PainPage.BACK, v.pain.value.page)
        v.painWhere(Where.Body(Place(Spot.EAR, Side.RIGHT)))
        v.painBack()
        assertEquals(PainPage.HEAD, v.pain.value.page)
        v.painWhere(Where.Body(Place(Spot.CHEST)))
        v.painBack()
        assertEquals(PainPage.FRONT, v.pain.value.page)
        v.painWhere(neckLine)
        v.painBack()
        assertEquals(PainPage.FRONT, v.pain.value.page)
    }

    @Test fun lineWordsOnlyForLines() = test { v ->
        v.painWhere(Where.Body(Place(Spot.CHEST)))
        v.painLevel(5)
        v.painKind(Pain.kinds[0])
        assertEquals("가슴이 아파요. 통증은 10점 중 5점이에요. 찌르는 듯이 아파요.", v.message.value.display)
        // Switching to a line drops the body pain word.
        v.painWhere(neckLine)
        assertNull(v.pain.value.kind)
        v.painKind(Pain.deviceKinds[1])
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 불편해요. 불편한 정도는 10점 중 5점이에요. 따가워요. 확인해 주세요.", v.message.value.display)
        assertFalse(v.pain.value.bodyKinds)
    }

    @Test fun discomfortWords() = test { v ->
        v.painWhere(Where.Body(Place(Spot.SHOULDER, Side.RIGHT)))
        v.painLevel(4)
        assertEquals("오른쪽 어깨가 아프거나 불편해요. 10점 중 4점이에요.", v.message.value.display)
        v.painDiscomfort(true)
        assertTrue(v.pain.value.discomfort)
        v.painKind(Pain.discomfortKinds.first { it.ko == "가려워요" })
        assertEquals("오른쪽 어깨가 가려워요. 불편한 정도는 10점 중 4점이에요.", v.message.value.display)
        assertEquals("My RIGHT shoulder itches. My discomfort is 4 out of 10.", v.translation.value.text)
        // The other side keeps the word.
        v.painFlipSide()
        assertEquals("왼쪽 어깨가 가려워요. 불편한 정도는 10점 중 4점이에요.", v.message.value.display)
        // Another body place keeps it too.
        v.painWhere(Where.Body(Place(Spot.CHEST)))
        assertEquals("가슴이 가려워요. 불편한 정도는 10점 중 4점이에요.", v.message.value.display)
        // Taking the word back: no word, so neither pain nor discomfort is claimed.
        v.painKind(Pain.discomfortKinds.first { it.ko == "가려워요" })
        assertEquals("가슴이 아프거나 불편해요. 10점 중 4점이에요.", v.message.value.display)
        v.painReset()
        assertFalse(v.pain.value.discomfort)
    }

    /** Step ③ opens on the page that shows the word in the message, never on a page that hides it. */
    @Test fun theKindsPageFollowsTheKeptWord() = test { v ->
        v.painWhere(Where.Body(Place(Spot.SHOULDER, Side.RIGHT)))
        v.painLevel(4)
        v.painDiscomfort(true)
        v.painDiscomfort(false)
        v.painKind(Pain.kinds[0])
        // He looks at the discomfort page, then picks another place: the pain word is kept, so its page shows.
        v.painDiscomfort(true)
        v.painWhere(Where.Body(Place(Spot.LEG_FOOT, Side.LEFT)))
        assertEquals(Pain.kinds[0], v.pain.value.kind)
        assertFalse(v.pain.value.discomfort)
        assertTrue(v.pain.value.kind in com.andrewjsohn.malpan.ui.screens.painKindsShown(v.pain.value))
        // A kept discomfort word opens the discomfort page.
        v.painDiscomfort(true)
        v.painKind(Pain.discomfortKinds.first { it.label == "가려워요" })
        v.painDiscomfort(false)
        v.painWhere(Where.Body(Place(Spot.CHEST)))
        assertTrue(v.pain.value.discomfort)
        assertTrue(v.pain.value.kind in com.andrewjsohn.malpan.ui.screens.painKindsShown(v.pain.value))
        // No word: a look at the discomfort page is forgotten for the next place or line.
        v.painKind(Pain.discomfortKinds.first { it.label == "가려워요" })
        assertNull(v.pain.value.kind)
        v.painWhere(neckLine)
        v.painBodyKinds(true)
        assertFalse(v.pain.value.discomfort)
        assertEquals(Pain.kinds, com.andrewjsohn.malpan.ui.screens.painKindsShown(v.pain.value))
    }

    /** Swollen, cold or hot don't say where when lying down: they are dropped there. */
    @Test fun lyingDownDropsPlaceWords() = test { v ->
        v.painWhere(Where.Body(Place(Spot.SHOULDER, Side.RIGHT)))
        v.painKind(Pain.discomfortKinds.first { it.label == "부은 것 같아요" })
        v.painWhere(Where.Body(Place(Spot.REPOSITION)))
        assertNull(v.pain.value.kind)
        v.painWhere(Where.Body(Place(Spot.SHOULDER, Side.RIGHT)))
        v.painKind(Pain.discomfortKinds.first { it.label == "저려요" })
        v.painWhere(Where.Body(Place(Spot.REPOSITION)))
        assertEquals("저려요", v.pain.value.kind?.label)
        v.painDiscomfort(true)
        assertFalse(com.andrewjsohn.malpan.ui.screens.painKindsShown(v.pain.value).any { it.label == "차가워요" })
    }

    @Test fun somewhereElseOpensTheLetters() = test { v ->
        v.setTab(Tab.PAIN)
        v.painOther()
        assertEquals(Tab.LETTERS, v.tab.value)
    }
}
