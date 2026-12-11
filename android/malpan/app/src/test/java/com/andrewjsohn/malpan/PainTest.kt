package com.andrewjsohn.malpan

import com.andrewjsohn.malpan.data.AppData
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Pain.Device
import com.andrewjsohn.malpan.data.Pain.DeviceKind
import com.andrewjsohn.malpan.data.Pain.Place
import com.andrewjsohn.malpan.data.Pain.Side
import com.andrewjsohn.malpan.data.Pain.Spot
import com.andrewjsohn.malpan.data.Pain.Where
import com.andrewjsohn.malpan.data.Pain.Zone
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.components.Body
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The pain board's sentences (Korean and English, word for word), its data, and the body figure's geometry. */
class PainTest {
    private fun body(spot: Spot, side: Side? = null) = Where.Body(Place(spot, side))
    private fun dev(kind: DeviceKind, side: Side? = null) = Where.AtDevice(Device(kind, side))
    private val stings = Pain.deviceKinds.first { it.label == "따가워요" }
    private val moving = Pain.deviceKinds.first { it.label == "움직이면 아파요" }
    private val pulling = Pain.deviceKinds.first { it.label == "당겨요" }
    private val tight = Pain.deviceKinds.first { it.label == "눌려요·조여요" }

    private fun check(where: Where?, level: Int?, kind: Pain.Kind?, ko: String, en: String) {
        val r = Pain.report(where, level, kind)
        assertEquals(ko, r.ko)
        assertEquals(en, r.en)
    }

    @Test fun rightNeckCentralLineInOnePress() = check(
        dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), null, null,
        "오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 확인해 주세요.",
        "It hurts where the central line goes in, on the RIGHT side of my neck. Please check it.",
    )

    @Test fun centralLineWithScoreAndKind() = check(
        dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), 6, stings,
        "오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 통증은 10점 중 6점이에요. 따가워요. 확인해 주세요.",
        "It hurts where the central line goes in, on the RIGHT side of my neck. My pain is 6 out of 10. It stings. Please check it.",
    )

    @Test fun movingAtTheNeckMeansTurningTheHead() = check(
        dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), 6, moving,
        "오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 통증은 10점 중 6점이에요. 고개를 움직이면 아파요. 확인해 주세요.",
        "It hurts where the central line goes in, on the RIGHT side of my neck. My pain is 6 out of 10. It hurts when I turn my head. Please check it.",
    )

    @Test fun bodyPlaces() {
        check(body(Spot.NECK_SIDE, Side.RIGHT), null, null, "오른쪽 목이 아파요.", "The RIGHT side of my neck hurts.")
        check(body(Spot.SHOULDER, Side.LEFT), null, null, "왼쪽 어깨가 아파요.", "My LEFT shoulder hurts.")
        check(body(Spot.ARM_HAND, Side.RIGHT), null, null, "오른쪽 팔이나 손이 아파요.", "My RIGHT arm or hand hurts.")
        check(body(Spot.THROAT), null, null, "목구멍이 아파요.", "My throat hurts.")
        check(body(Spot.HEEL, Side.LEFT), null, null, "왼쪽 뒤꿈치가 아파요.", "My LEFT heel hurts.")
        check(body(Spot.TAILBONE), null, null, "꼬리뼈가 아파요.", "My tailbone hurts.")
        check(body(Spot.MOUTH_INSIDE), null, null, "입 안이 아파요.", "The inside of my mouth hurts.")
        check(body(Spot.WHOLE), null, null, "온몸이 아파요.", "My whole body hurts.")
        check(body(Spot.UPPER_BACK), null, null, "등 가운데가 아파요.", "The middle of my upper back hurts.")
        check(body(Spot.LOW_BACK), null, null, "허리 가운데가 아파요.", "The middle of my lower back hurts.")
        check(body(Spot.MOUTH), null, null, "입이나 입술이 아파요.", "My mouth or lips hurt.")
    }

    @Test fun hisOwnWordAfterAShortSiteWord() {
        assertEquals("오른쪽 팔 링거", Pain.Device(DeviceKind.PERIPHERAL_IV, Side.RIGHT, word = "링거").ko)
        assertEquals("오른쪽 팔 주사", Pain.Device(DeviceKind.PERIPHERAL_IV, Side.RIGHT).ko)
        assertEquals("왼쪽 손가락 손", Pain.Device(DeviceKind.FINGER_PROBE, Side.LEFT, word = "손").ko)
        assertEquals("왼쪽 손가락 집게", Pain.Device(DeviceKind.FINGER_PROBE, Side.LEFT).ko)
    }

    @Test fun devices() {
        check(
            dev(DeviceKind.NG), null, pulling,
            "콧줄(비위관) 자리가 아파요. 줄이 당겨요. 확인해 주세요.",
            "It hurts where the feeding tube is, in my nose. The line is pulling. Please check it.",
        )
        check(
            dev(DeviceKind.RESTRAINT, Side.RIGHT), null, tight,
            "오른쪽 손목 묶은 것(억제대) 자리가 아파요. 눌리고 조여요. 확인해 주세요.",
            "It hurts where the restraint is, on my RIGHT wrist. It is pressing, too tight. Please check it.",
        )
        // Not a tube: it just pulls.
        check(dev(DeviceKind.BP_CUFF, Side.LEFT), null, pulling, "왼쪽 위팔 혈압 커프 자리가 아파요. 당겨요. 확인해 주세요.", "It hurts under the blood-pressure cuff, on my LEFT upper arm. It is pulling. Please check it.")
    }

    @Test fun unknownSideAndBracketsInThePlainWord() = check(
        dev(DeviceKind.PERIPHERAL_IV), null, null,
        "팔 주사(말초정맥주사) 자리가 아파요. 확인해 주세요.",
        "It hurts where my IV goes in. Please check it.",
    )

    @Test fun reposition() = check(body(Spot.REPOSITION), null, null, "누운 자세가 아파요. 자세를 바꿔 주세요.", "Lying like this hurts. Please change my position.")

    @Test fun particlesOnTheSaidWord() {
        assertEquals("이", Pain.subjectParticle("팔이나 손"))
        assertEquals("가", Pain.subjectParticle("어깨"))
        assertEquals("가", Pain.subjectParticle("자리"))
        assertEquals("이", Pain.subjectParticle("입 안"))
    }

    @Test fun flipSwapsHisSides() {
        assertEquals(body(Spot.SHOULDER, Side.LEFT), Pain.flip(body(Spot.SHOULDER, Side.RIGHT)))
        assertEquals(dev(DeviceKind.CENTRAL_LINE, Side.LEFT), Pain.flip(dev(DeviceKind.CENTRAL_LINE, Side.RIGHT)))
        assertEquals(body(Spot.CHEST), Pain.flip(body(Spot.CHEST)))
        assertEquals(dev(DeviceKind.NG), Pain.flip(dev(DeviceKind.NG)))
    }

    @Test fun theSiteWordIsNotSaidTwice() {
        assertEquals("오른쪽 목 주사줄", Device(DeviceKind.CENTRAL_LINE, Side.RIGHT).ko)
        assertFalse(Pain.report(dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), null, null).ko.contains("목 목"))
        assertEquals("왼쪽 팔 주사", Device(DeviceKind.PERIPHERAL_IV, Side.LEFT).ko)
        assertEquals("오른쪽 손가락 집게", Device(DeviceKind.FINGER_PROBE, Side.RIGHT).ko)
        assertEquals("오른쪽 쇄골 아래 주사줄", Device(DeviceKind.SUBCLAVIAN_LINE, Side.RIGHT).ko)
        // His own word replaces the usual one, and the site is then said.
        val own = Device(DeviceKind.CENTRAL_LINE, Side.RIGHT, word = "센트럴")
        assertEquals("오른쪽 목 센트럴(중심정맥관) 자리가 아파요.", Pain.report(Where.AtDevice(own), null, null).ko.substringBefore(" 확인"))
    }

    @Test fun readBackNames() {
        assertEquals("오른쪽 목 · 주사줄 자리", Pain.placeName(dev(DeviceKind.CENTRAL_LINE, Side.RIGHT)).ko)
        assertEquals("RIGHT side of neck · central line site", Pain.placeName(dev(DeviceKind.CENTRAL_LINE, Side.RIGHT)).en)
        assertEquals("왼쪽 어깨", Pain.placeName(body(Spot.SHOULDER, Side.LEFT)).ko)
        assertEquals("콧줄 자리", Pain.placeName(dev(DeviceKind.NG)).ko)
    }

    @Test fun settingsKeepHisLines() {
        val dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        try {
            val file = File(dir, "d.json")
            val lines = listOf(Device(DeviceKind.CENTRAL_LINE, Side.RIGHT, "센트럴", 1234L), Device(DeviceKind.NG))
            runBlocking { Store(file, Dispatchers.Unconfined).save(AppData(settings = Settings(painDevices = lines, bodyMirror = true, painPictures = false))) }
            val s = Store(file).loadBlocking().settings
            assertEquals(lines, s.painDevices)
            assertTrue(s.bodyMirror)
            assertFalse(s.painPictures)
            // A file saved before the pain board had lines loads with none.
            file.writeText("""{"settings":{"keyboard":"BIG_JAMO","holdMs":600}}""")
            val old = Store(file).loadBlocking().settings
            assertEquals(emptyList<Device>(), old.painDevices)
            assertFalse(old.bodyMirror)
            assertTrue(old.painPictures)
            assertEquals(600, old.holdMs)
        } finally {
            dir.deleteRecursively()
        }
    }

    // ------------------------------------------------------------ the body figure

    @Test fun figureSides() {
        fun cx(z: Zone, v: Pain.BodyView, m: Boolean) = Body.zoneRect(z, v, m).center.x
        assertTrue(cx(Zone.NECK_R, Pain.BodyView.FRONT, false) < 50f)
        assertTrue(cx(Zone.NECK_R, Pain.BodyView.BACK, false) > 50f)
        assertTrue(cx(Zone.NECK_R, Pain.BodyView.FRONT, true) > 50f)
        assertTrue(cx(Zone.HEEL_L, Pain.BodyView.BACK, false) < 50f)
        assertTrue(Body.deviceAnchor(DeviceKind.CENTRAL_LINE, Side.RIGHT).x < 50f)
        assertTrue(Body.deviceAnchor(DeviceKind.CENTRAL_LINE, Side.LEFT).x > 50f)
    }

    @Test fun everyZoneIsInsideTheBox() {
        for (z in Zone.entries) for (v in Pain.BodyView.entries) for (m in listOf(false, true)) {
            val r = Body.zoneRect(z, v, m)
            assertTrue("$z $v $m: $r", r.left >= 0f && r.top >= 0f && r.right <= Body.W && r.bottom <= Body.H && r.width > 0f && r.height > 0f)
        }
        for (k in DeviceKind.entries) for (s in listOf(Side.RIGHT, Side.LEFT, null)) {
            val a = Body.deviceAnchor(k, s)
            assertTrue("$k $s", a.x in 0f..Body.W && a.y in 0f..Body.H)
        }
    }

    @Test fun everyPlaceHasZonesOnTheRightSide() {
        for (spot in Spot.entries) for (side in if (spot.sided) listOf(Side.RIGHT, Side.LEFT, null) else listOf(null)) {
            val zones = Place(spot, side).zones()
            assertTrue("$spot $side", zones.isNotEmpty())
            if (side == Side.RIGHT) assertTrue("$spot $side $zones", zones.all { !it.name.endsWith("_L") })
            if (side == Side.LEFT) assertTrue("$spot $side $zones", zones.all { !it.name.endsWith("_R") })
            zones.forEach { Body.zoneShape(it) }
        }
    }
}
