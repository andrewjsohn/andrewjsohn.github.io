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
        val v = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), dispatcher), FakeVoice(), FakeMachine(), FakeInk())
        advanceUntilIdle()
        block(v)
    }

    private val neckLine = Where.AtDevice(Device(DeviceKind.CENTRAL_LINE, Side.RIGHT))

    @Test fun hisNeckLineInOnePress() = test { v ->
        v.painWhere(neckLine)
        advanceUntilIdle()
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 확인해 주세요.", v.message.value.display)
        assertEquals("It hurts where the central line goes in, on the RIGHT side of my neck. Please check it.", v.translation.value.text)
        assertEquals(1, v.pain.value.step)
        // Wrong side: one press swaps it.
        v.painFlipSide()
        assertEquals("왼쪽 목 주사줄(중심정맥관) 자리가 아파요. 확인해 주세요.", v.message.value.display)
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
        assertEquals("손목 줄(동맥관) 자리가 아파요. 확인해 주세요.", v.message.value.display)
        // No side to swap.
        v.painFlipSide()
        assertEquals("손목 줄(동맥관) 자리가 아파요. 확인해 주세요.", v.message.value.display)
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
        // Saving again doesn't add it twice; picking it from the full list now goes straight to it.
        v.painReset()
        v.painPickDevice(DeviceKind.CENTRAL_LINE)
        assertEquals(1, v.pain.value.step)
        assertEquals(1, v.settings.painDevices.size)
        v.saveDevice(Device(DeviceKind.NG))
        v.moveDevice(1, -1)
        assertEquals(DeviceKind.NG, v.settings.painDevices[0].kind)
        v.removeDevice(0)
        assertEquals(listOf(DeviceKind.CENTRAL_LINE), v.settings.painDevices.map { it.kind })
    }

    @Test fun theSamePlaceTwiceTakesItBack() = test { v ->
        val w = Where.Body(Place(Spot.SHOULDER, Side.LEFT))
        v.painWhere(w)
        assertEquals("왼쪽 어깨가 아파요.", v.message.value.display)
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
        assertEquals("오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 통증은 10점 중 5점이에요. 따가워요. 확인해 주세요.", v.message.value.display)
        assertFalse(v.pain.value.bodyKinds)
    }

    @Test fun somewhereElseOpensTheLetters() = test { v ->
        v.setTab(Tab.PAIN)
        v.painOther()
        assertEquals(Tab.LETTERS, v.tab.value)
    }
}
