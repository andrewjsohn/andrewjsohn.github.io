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
        "오른쪽 목 주사줄(중심정맥관) 자리가 아프거나 불편해요. 확인해 주세요.",
        "It hurts or is uncomfortable where the central line goes in, on the RIGHT side of my neck. Please check it.",
    )

    @Test fun centralLineWithScoreAndKind() = check(
        dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), 6, stings,
        "오른쪽 목 주사줄(중심정맥관) 자리가 불편해요. 불편한 정도는 10점 중 6점이에요. 따가워요. 확인해 주세요.",
        "It's uncomfortable where the central line goes in, on the RIGHT side of my neck. My discomfort is 6 out of 10. It stings. Please check it.",
    )

    @Test fun movingAtTheNeckMeansTurningTheHead() = check(
        dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), 6, moving,
        "오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 통증은 10점 중 6점이에요. 고개를 움직이면 아파요. 확인해 주세요.",
        "It hurts where the central line goes in, on the RIGHT side of my neck. My pain is 6 out of 10. It hurts when I turn my head. Please check it.",
    )

    @Test fun bodyPlaces() {
        check(body(Spot.NECK_SIDE, Side.RIGHT), null, null, "오른쪽 목이 아프거나 불편해요.", "The RIGHT side of my neck hurts or is uncomfortable.")
        check(body(Spot.SHOULDER, Side.LEFT), null, null, "왼쪽 어깨가 아프거나 불편해요.", "My LEFT shoulder hurts or is uncomfortable.")
        check(body(Spot.ARM_HAND, Side.RIGHT), null, null, "오른쪽 팔이나 손이 아프거나 불편해요.", "My RIGHT arm or hand hurts or is uncomfortable.")
        check(body(Spot.THROAT), null, null, "목구멍이 아프거나 불편해요.", "My throat hurts or is uncomfortable.")
        check(body(Spot.HEEL, Side.LEFT), null, null, "왼쪽 뒤꿈치가 아프거나 불편해요.", "My LEFT heel hurts or is uncomfortable.")
        check(body(Spot.TAILBONE), null, null, "꼬리뼈가 아프거나 불편해요.", "My tailbone hurts or is uncomfortable.")
        check(body(Spot.MOUTH_INSIDE), null, null, "입 안이 아프거나 불편해요.", "The inside of my mouth hurts or is uncomfortable.")
        check(body(Spot.WHOLE), null, null, "온몸이 아프거나 불편해요.", "My whole body hurts or is uncomfortable.")
        check(body(Spot.UPPER_BACK), null, null, "등 가운데가 아프거나 불편해요.", "The middle of my upper back hurts or is uncomfortable.")
        check(body(Spot.LOW_BACK), null, null, "허리 가운데가 아프거나 불편해요.", "The middle of my lower back hurts or is uncomfortable.")
        check(body(Spot.MOUTH), null, null, "입이나 입술이 아프거나 불편해요.", "My mouth or lips hurt or are uncomfortable.")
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
            "콧줄(비위관) 자리가 불편해요. 줄이 당겨요. 확인해 주세요.",
            "It's uncomfortable where the feeding tube is, in my nose. The line is pulling. Please check it.",
        )
        check(
            dev(DeviceKind.RESTRAINT, Side.RIGHT), null, tight,
            "오른쪽 손목 묶은 것(억제대) 자리가 불편해요. 눌리고 조여요. 확인해 주세요.",
            "It's uncomfortable where the restraint is, on my RIGHT wrist. It is pressing, too tight. Please check it.",
        )
        // Not a tube: it just pulls.
        check(dev(DeviceKind.BP_CUFF, Side.LEFT), null, pulling, "왼쪽 위팔 혈압 커프 자리가 불편해요. 당겨요. 확인해 주세요.", "It's uncomfortable under the blood-pressure cuff, on my LEFT upper arm. It is pulling. Please check it.")
    }

    // ---------------------------------------------------------------- discomfort

    private fun feel(ko: String) = Pain.discomfortKinds.first { it.ko == ko }

    @Test fun discomfortEndsTheOpeningSentence() {
        check(body(Spot.SHOULDER, Side.RIGHT), null, feel("가려워요"), "오른쪽 어깨가 가려워요.", "My RIGHT shoulder itches.")
        check(body(Spot.SHOULDER, Side.RIGHT), null, feel("불편해요"), "오른쪽 어깨가 불편해요.", "My RIGHT shoulder feels uncomfortable.")
        check(body(Spot.LEG_FOOT, Side.LEFT), null, feel("저려요"), "왼쪽 다리나 발이 저려요.", "My LEFT leg or foot feels numb and tingly.")
        check(body(Spot.NAPE), null, feel("뻐근해요"), "뒷목이 뻐근해요.", "The back of my neck feels stiff.")
        check(body(Spot.CHEST), null, feel("답답해요"), "가슴이 답답해요.", "My chest feels tight, like it's hard to breathe.")
        check(body(Spot.ARM_HAND, Side.RIGHT), null, feel("부은 것 같아요"), "오른쪽 팔이나 손이 부은 것 같아요.", "My RIGHT arm or hand feels swollen.")
        check(body(Spot.FOREHEAD), null, feel("뜨거워요"), "머리가 뜨거워요.", "My head feels hot.")
        check(body(Spot.HEEL, Side.LEFT), null, feel("차가워요"), "왼쪽 뒤꿈치가 차가워요.", "My LEFT heel feels cold.")
        check(body(Spot.UPPER_BACK), null, feel("가려워요"), "등 가운데가 가려워요.", "The middle of my upper back itches.")
    }

    @Test fun discomfortAtTheNeck() {
        check(body(Spot.NECK_SIDE, Side.LEFT), null, feel("뻐근해요"), "왼쪽 목이 뻐근해요.", "The LEFT side of my neck feels stiff.")
        check(body(Spot.THROAT), null, feel("가려워요"), "목구멍이 가려워요.", "My throat itches.")
        // Pain words keep their neck special case.
        check(body(Spot.NECK_SIDE, Side.RIGHT), null, Pain.kinds.last(), "오른쪽 목이 아파요. 고개를 움직이면 아파요.", "The RIGHT side of my neck hurts. It hurts when I turn my head.")
    }

    @Test fun discomfortAfterAPluralPlace() {
        check(body(Spot.MOUTH), null, feel("가려워요"), "입이나 입술이 가려워요.", "My mouth or lips itch.")
        check(body(Spot.MOUTH), null, feel("부은 것 같아요"), "입이나 입술이 부은 것 같아요.", "My mouth or lips feel swollen.")
    }

    @Test fun discomfortScore() {
        check(
            body(Spot.SHOULDER, Side.RIGHT), 4, feel("가려워요"),
            "오른쪽 어깨가 가려워요. 불편한 정도는 10점 중 4점이에요.",
            "My RIGHT shoulder itches. My discomfort is 4 out of 10.",
        )
        // A pain word keeps the pain score.
        check(body(Spot.CHEST), 7, Pain.kinds[0], "가슴이 아파요. 통증은 10점 중 7점이에요. 찌르는 듯이 아파요.", "My chest hurts. My pain is 7 out of 10. It's a stabbing pain.")
        // No word chosen yet: neither pain nor discomfort is claimed, and the score is plain.
        check(body(Spot.CHEST), 7, null, "가슴이 아프거나 불편해요. 10점 중 7점이에요.", "My chest hurts or is uncomfortable. It's 7 out of 10.")
    }

    @Test fun discomfortAtALine() {
        check(
            dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), 3, pulling,
            "오른쪽 목 주사줄(중심정맥관) 자리가 불편해요. 불편한 정도는 10점 중 3점이에요. 줄이 당겨요. 확인해 주세요.",
            "It's uncomfortable where the central line goes in, on the RIGHT side of my neck. My discomfort is 3 out of 10. The line is pulling. Please check it.",
        )
        // A body discomfort word at a line is said straight away ("…자리가 가려워요."); 불편해요 is not said twice.
        check(dev(DeviceKind.NG), null, feel("가려워요"), "콧줄(비위관) 자리가 가려워요. 확인해 주세요.", "It itches where the feeding tube is, in my nose. Please check it.")
        check(dev(DeviceKind.NG), null, feel("불편해요"), "콧줄(비위관) 자리가 불편해요. 확인해 주세요.", "It's uncomfortable where the feeding tube is, in my nose. Please check it.")
        // Moving still hurts.
        check(dev(DeviceKind.NG), null, moving, "콧줄(비위관) 자리가 아파요. 움직이면 아파요. 확인해 주세요.", "It hurts where the feeding tube is, in my nose. It hurts when I move. Please check it.")
    }

    @Test fun discomfortLyingDown() = check(
        body(Spot.REPOSITION), 5, feel("불편해요"),
        "누운 자세가 불편해요. 불편한 정도는 10점 중 5점이에요. 자세를 바꿔 주세요.",
        "Lying like this is uncomfortable. My discomfort is 5 out of 10. Please change my position.",
    )

    private fun line(label: String) = Pain.deviceKinds.first { it.label == label }

    /** Bleeding, leaking and coming out are said first, never as discomfort, with a plain score. */
    @Test fun lineProblemsComeFirst() {
        check(
            dev(DeviceKind.CENTRAL_LINE, Side.LEFT), 7, line("피가 나요"),
            "왼쪽 목 주사줄(중심정맥관) 자리에서 피가 나요. 10점 중 7점이에요. 확인해 주세요.",
            "It is bleeding where the central line goes in, on the LEFT side of my neck. It's 7 out of 10. Please check it.",
        )
        check(
            dev(DeviceKind.NG), null, line("빠질 것 같아요"),
            "콧줄(비위관)이 빠질 것 같아요. 확인해 주세요.",
            "The feeding tube feels like it is coming out. Please check it.",
        )
        check(
            dev(DeviceKind.FOLEY), 4, line("빠질 것 같아요"),
            "소변줄(유치도뇨관)이 빠질 것 같아요. 10점 중 4점이에요. 확인해 주세요.",
            "The urinary catheter feels like it is coming out. It's 4 out of 10. Please check it.",
        )
        check(
            dev(DeviceKind.ECG), null, line("빠질 것 같아요"),
            "심전도 스티커(심전도 전극)가 빠질 것 같아요. 확인해 주세요.",
            "The ECG stickers feel like they are coming off. Please check it.",
        )
        check(
            dev(DeviceKind.PERIPHERAL_IV, Side.RIGHT), null, line("젖었어요·새요"),
            "오른쪽 팔 주사(말초정맥주사) 붙인 곳이 젖었어요(새요). 확인해 주세요.",
            "The dressing is wet or leaking where my IV goes in, on my RIGHT arm. Please check it.",
        )
        listOf("피가 나요", "빠질 것 같아요", "젖었어요·새요").forEach { l ->
            val r = Pain.report(dev(DeviceKind.CENTRAL_LINE, Side.RIGHT), 5, line(l))
            assertFalse(r.ko, r.ko.contains("불편") || r.ko.contains("아파") || r.ko.contains("통증"))
            assertFalse(r.en, r.en.contains("uncomfortable") || r.en.contains("discomfort") || r.en.contains("pain"))
        }
    }

    /** Feeling first (big-box flow): the sentence says the feeling from the start, at every kind of place. */
    @Test fun feelingFirstSentences() {
        fun f(x: Pain.Feeling) = x.kind
        val shoulder = body(Spot.SHOULDER, Side.RIGHT)
        check(shoulder, null, f(Pain.Feeling.PAIN), "오른쪽 어깨가 아파요.", "My RIGHT shoulder hurts.")
        check(shoulder, null, f(Pain.Feeling.DISCOMFORT), "오른쪽 어깨가 불편해요.", "My RIGHT shoulder feels uncomfortable.")
        check(shoulder, null, f(Pain.Feeling.NUMB), "오른쪽 어깨가 저려요.", "My RIGHT shoulder feels numb and tingly.")
        check(shoulder, null, f(Pain.Feeling.ITCHY), "오른쪽 어깨가 간지러워요.", "My RIGHT shoulder itches.")
        // Plural place.
        val mouth = body(Spot.MOUTH)
        check(mouth, null, f(Pain.Feeling.PAIN), "입이나 입술이 아파요.", "My mouth or lips hurt.")
        check(mouth, null, f(Pain.Feeling.NUMB), "입이나 입술이 저려요.", "My mouth or lips feel numb and tingly.")
        check(mouth, null, f(Pain.Feeling.ITCHY), "입이나 입술이 간지러워요.", "My mouth or lips itch.")
        // The neck (이 after a final consonant) and the middle of the back.
        check(body(Spot.NECK_SIDE, Side.LEFT), null, f(Pain.Feeling.NUMB), "왼쪽 목이 저려요.", "The LEFT side of my neck feels numb and tingly.")
        check(body(Spot.THROAT), null, f(Pain.Feeling.ITCHY), "목구멍이 간지러워요.", "My throat itches.")
        check(body(Spot.UPPER_BACK), null, f(Pain.Feeling.PAIN), "등 가운데가 아파요.", "The middle of my upper back hurts.")
        // His line.
        val neck = dev(DeviceKind.CENTRAL_LINE, Side.RIGHT)
        check(neck, null, f(Pain.Feeling.ITCHY), "오른쪽 목 주사줄(중심정맥관) 자리가 간지러워요. 확인해 주세요.", "It itches where the central line goes in, on the RIGHT side of my neck. Please check it.")
        check(neck, null, f(Pain.Feeling.NUMB), "오른쪽 목 주사줄(중심정맥관) 자리가 저려요. 확인해 주세요.", "It feels numb and tingly where the central line goes in, on the RIGHT side of my neck. Please check it.")
        check(neck, null, f(Pain.Feeling.PAIN), "오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 확인해 주세요.", "It hurts where the central line goes in, on the RIGHT side of my neck. Please check it.")
        check(neck, null, f(Pain.Feeling.DISCOMFORT), "오른쪽 목 주사줄(중심정맥관) 자리가 불편해요. 확인해 주세요.", "It's uncomfortable where the central line goes in, on the RIGHT side of my neck. Please check it.")
        check(dev(DeviceKind.ECG), null, f(Pain.Feeling.ITCHY), "심전도 스티커(심전도 전극) 자리가 간지러워요. 확인해 주세요.", "It itches under the ECG stickers. Please check it.")
        // With a score: 통증 for pain, 불편한 정도 for the others.
        check(shoulder, 4, f(Pain.Feeling.PAIN), "오른쪽 어깨가 아파요. 통증은 10점 중 4점이에요.", "My RIGHT shoulder hurts. My pain is 4 out of 10.")
        check(shoulder, 4, f(Pain.Feeling.NUMB), "오른쪽 어깨가 저려요. 불편한 정도는 10점 중 4점이에요.", "My RIGHT shoulder feels numb and tingly. My discomfort is 4 out of 10.")
        // Lying in one position.
        check(body(Spot.REPOSITION), null, f(Pain.Feeling.PAIN), "누운 자세가 아파요. 자세를 바꿔 주세요.", "Lying like this hurts. Please change my position.")
        check(body(Spot.REPOSITION), null, f(Pain.Feeling.DISCOMFORT), "누운 자세가 불편해요. 자세를 바꿔 주세요.", "Lying like this is uncomfortable. Please change my position.")
        // Numb or itchy from lying: said once, straight away (never "불편해요. 저려요.").
        check(body(Spot.REPOSITION), null, f(Pain.Feeling.NUMB), "이렇게 누워 있으니 저려요. 자세를 바꿔 주세요.", "Lying like this, it feels numb and tingly. Please change my position.")
        check(body(Spot.REPOSITION), null, f(Pain.Feeling.ITCHY), "이렇게 누워 있으니 간지러워요. 자세를 바꿔 주세요.", "Lying like this, it itches. Please change my position.")
        check(body(Spot.REPOSITION), 3, f(Pain.Feeling.ITCHY), "이렇게 누워 있으니 간지러워요. 불편한 정도는 10점 중 3점이에요. 자세를 바꿔 주세요.", "Lying like this, it itches. My discomfort is 3 out of 10. Please change my position.")
        // Step ③ at 누운 자세 always has the word the sentence says (itchy included).
        assertTrue(Pain.discomfortKindsFor(body(Spot.REPOSITION)).any { it.label == "가려워요" })
        for (feeling in Pain.Feeling.entries) {
            val r = Pain.report(body(Spot.REPOSITION), null, feeling.kind)
            assertFalse(r.ko, r.ko.contains("불편해요. ") && feeling != Pain.Feeling.DISCOMFORT)
        }
        // Every place on the body, every feeling: the feeling, its particle, never 아프거나 불편해요.
        for (spot in Spot.entries.filter { it.area != Pain.Area.DEVICE && it != Spot.REPOSITION }) for (side in if (spot.sided) listOf(Side.RIGHT, Side.LEFT, null) else listOf(null)) {
            val place = Place(spot, side)
            for (feeling in Pain.Feeling.entries) {
                val r = Pain.report(Where.Body(place), null, feeling.kind)
                assertEquals("${place.say}${Pain.subjectParticle(place.say)} ${feeling.ko}.", r.ko)
                assertFalse(r.en, r.en.contains(" or is uncomfortable") || r.en.contains("{side}") || r.en.contains("  "))
            }
        }
    }

    @Test fun feelingFollowsTheWord() {
        assertEquals(Pain.Feeling.PAIN, Pain.Feeling.of(Pain.kinds[0]))
        assertEquals(Pain.Feeling.PAIN, Pain.Feeling.of(Pain.painGeneral))
        assertEquals(Pain.Feeling.NUMB, Pain.Feeling.of(Pain.discomfortKinds.first { it.label == "저려요" }))
        assertEquals(Pain.Feeling.ITCHY, Pain.Feeling.of(Pain.itchy))
        assertEquals(Pain.Feeling.ITCHY, Pain.Feeling.of(Pain.discomfortKinds.first { it.label == "가려워요" }))
        assertEquals(Pain.Feeling.DISCOMFORT, Pain.Feeling.of(Pain.discomfortKinds.first { it.label == "뻐근해요" }))
        // A line's own words say nothing about the feeling.
        assertEquals(null, Pain.Feeling.of(pulling))
        assertEquals(null, Pain.Feeling.of(Pain.deviceKinds.first { it.problem }))
        for (f in Pain.Feeling.entries) assertEquals(f, Pain.Feeling.of(f.kind))
    }

    /** 답답해요 is a stuffy nose, a tight chest or a tight throat; elsewhere tight and heavy. */
    @Test fun tightMeansSomethingDifferentBySpot() {
        val t = feel("답답해요")
        check(body(Spot.NOSE), 5, t, "코가 답답해요. 불편한 정도는 10점 중 5점이에요.", "My nose feels stuffy and blocked. My discomfort is 5 out of 10.")
        check(body(Spot.CHEST), null, t, "가슴이 답답해요.", "My chest feels tight, like it's hard to breathe.")
        check(body(Spot.THROAT), null, t, "목구멍이 답답해요.", "My throat feels tight and blocked.")
        check(body(Spot.BELLY), null, t, "배가 답답해요.", "My stomach feels tight and heavy.")
        // At a line in the nose.
        check(dev(DeviceKind.NG), null, t, "콧줄(비위관) 자리가 답답해요. 확인해 주세요.", "It feels stuffy and blocked where the feeding tube is, in my nose. Please check it.")
        assertEquals("It feels stuffy and blocked.", Pain.kindText(t, body(Spot.NOSE)).en)
        assertEquals("It feels tight and heavy.", Pain.kindText(t, body(Spot.SHOULDER, Side.LEFT)).en)
    }

    /** Lying in one position: only the words that make sense without saying where. */
    @Test fun lyingDownOffersFewerDiscomfortWords() {
        assertEquals(listOf("불편해요", "가려워요", "저려요", "뻐근해요", "답답해요"), Pain.discomfortKindsFor(body(Spot.REPOSITION)).map { it.label })
        assertEquals(Pain.discomfortKinds, Pain.discomfortKindsFor(body(Spot.SHOULDER, Side.RIGHT)))
        assertEquals(Pain.discomfortKinds, Pain.discomfortKindsFor(dev(DeviceKind.NG)))
    }

    /** Every discomfort key's English has its subject ("It feels numb and tingly", not "numb and tingly"). */
    @Test fun discomfortKeyEnglishHasItsSubject() {
        Pain.discomfortKinds.forEach { assertTrue(it.en, it.en.startsWith("It ")) }
        assertEquals("It feels numb and tingly.", feel("저려요").en)
    }

    @Test fun whichWordsAreDiscomfort() {
        assertTrue(Pain.kinds.none { it.discomfort })
        assertTrue(Pain.discomfortKinds.all { it.discomfort && it.say != null && !it.ko.contains("아파") })
        assertEquals(listOf("움직이면 아파요"), Pain.deviceKinds.filter { !it.discomfort && !it.problem }.map { it.ko })
        assertEquals(listOf("피가 나요", "줄이 빠질 것 같아요", "붙인 곳이 젖었어요(새요)").sorted(), Pain.deviceKinds.filter { it.problem }.map { it.ko }.sorted())
        assertTrue(Pain.deviceKinds.none { it.problem && it.discomfort })
        // Every key word is different on its own page.
        listOf(Pain.kinds, Pain.discomfortKinds, Pain.deviceKinds).forEach { l -> assertEquals(l.size, l.map { it.label }.toSet().size) }
    }

    @Test fun unknownSideAndBracketsInThePlainWord() = check(
        dev(DeviceKind.PERIPHERAL_IV), null, null,
        "팔 주사(말초정맥주사) 자리가 아프거나 불편해요. 확인해 주세요.",
        "It hurts or is uncomfortable where my IV goes in. Please check it.",
    )

    @Test fun reposition() = check(body(Spot.REPOSITION), null, null, "누운 자세가 아프거나 불편해요. 자세를 바꿔 주세요.", "Lying like this hurts or is uncomfortable. Please change my position.")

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
        assertEquals("오른쪽 목 센트럴(중심정맥관) 자리가 아프거나 불편해요.", Pain.report(Where.AtDevice(own), null, null).ko.substringBefore(" 확인"))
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
