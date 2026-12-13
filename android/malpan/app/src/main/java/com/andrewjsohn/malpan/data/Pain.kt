package com.andrewjsohn.malpan.data

import com.andrewjsohn.malpan.hangul.Jamo
import kotlinx.serialization.Serializable

/**
 * Builds a pain report in Korean and English from where, how much and what kind.
 *
 * "Where" is a place on the body ([Place]: a [Spot] and, for spots that come in pairs, a [Side]) or one of his tubes
 * and lines ([Device]). Side always means the PATIENT's own side, whichever way the screen shows him.
 */
object Pain {
    @Serializable
    enum class Side(val ko: String, val en: String, val short: String) {
        RIGHT("오른쪽", "RIGHT", "R"),
        LEFT("왼쪽", "LEFT", "L");

        fun other(): Side = if (this == RIGHT) LEFT else RIGHT
    }

    enum class BodyView { FRONT, BACK }

    /** Areas of the body figure ([com.andrewjsohn.malpan.ui.components.BodyFigure]); _R / _L are the patient's own sides. */
    enum class Zone {
        HEAD, FOREHEAD, EYE_R, EYE_L, EAR_R, EAR_L, NOSE, MOUTH, OCCIPUT, NECK_R, NECK_L, THROAT, NAPE,
        SHOULDER_R, SHOULDER_L, CHEST, BELLY, ARM_R, ARM_L, HAND_R, HAND_L, GROIN, LEG_R, LEG_L, FOOT_R, FOOT_L,
        UPBACK_R, UPBACK_MID, UPBACK_L, LOWBACK_R, LOWBACK_MID, LOWBACK_L, BUTTOCK_R, BUTTOCK_L, SACRUM, HEEL_R, HEEL_L,
        CLAVICLE_R, CLAVICLE_L, FLANK_R, FLANK_L, WRIST_R, WRIST_L, WHOLE,
    }

    /** Which page of the pain board a spot is on. */
    enum class Area { FRONT, HEAD, BACK, DEVICE }

    /**
     * A place on the body.
     * - [ko]: the key's word ("목 앞·목구멍"); [say]: the noun used in the sentence ("목구멍"), its particle chosen on
     *   its last syllable.
     * - [en]: the key's short English ("throat"); [enSay]: the English subject, `{side}` standing for "RIGHT " or "".
     * - [enOn]: for a tube or line here, where it is ("on my {side} wrist").
     * - [mid] / [enMid] / [enMidSay]: for sided spots that also have a middle (등 가운데), its word, short English and
     *   English subject when no side is given.
     * - [site]: the short word put before a tube or line's name ("오른쪽 팔 링거"); [say] when not given.
     */
    @Serializable
    enum class Spot(
        val ko: String,
        val say: String,
        val en: String,
        val enSay: String,
        val sided: Boolean,
        val area: Area,
        val enOn: String = "on my {side}side",
        val mid: String? = null,
        val enMid: String? = null,
        val plural: Boolean = false,
        val enMidSay: String? = null,
        val site: String? = null,
    ) {
        NECK_SIDE("목", "목", "side of neck", "the {side}side of my neck", true, Area.FRONT, "on the {side}side of my neck"),
        THROAT("목 앞·목구멍", "목구멍", "throat", "my throat", false, Area.FRONT, "at my throat"),
        SHOULDER("어깨", "어깨", "shoulder", "my {side}shoulder", true, Area.FRONT, "on my {side}shoulder"),
        CHEST("가슴", "가슴", "chest", "my chest", false, Area.FRONT, "on my chest"),
        ARM_HAND("팔·손", "팔이나 손", "arm, hand", "my {side}arm or hand", true, Area.FRONT, "on my {side}arm", site = "팔"),
        BELLY("배", "배", "belly", "my stomach", false, Area.FRONT, "on my stomach"),
        LEG_FOOT("다리·발", "다리나 발", "leg, foot", "my {side}leg or foot", true, Area.FRONT, "on my {side}leg", site = "다리"),
        WHOLE("온몸", "온몸", "whole body", "my whole body", false, Area.FRONT),

        EYE("눈", "눈", "eye", "my {side}eye", true, Area.HEAD, "at my {side}eye"),
        EAR("귀", "귀", "ear", "my {side}ear", true, Area.HEAD, "at my {side}ear"),
        FOREHEAD("이마·머리", "머리", "forehead, head", "my head", false, Area.HEAD),
        NOSE("코·콧등", "코", "nose", "my nose", false, Area.HEAD, "in my nose"),
        MOUTH("입·입술", "입이나 입술", "mouth, lips", "my mouth or lips", false, Area.HEAD, "at my mouth", plural = true),
        MOUTH_INSIDE("입 안", "입 안", "teeth, gums, tongue", "the inside of my mouth", false, Area.HEAD),
        HEAD_WHOLE("머리 전체", "머리 전체", "whole head", "my whole head", false, Area.HEAD),

        OCCIPUT("뒤통수", "뒤통수", "back of head", "the back of my head", false, Area.BACK),
        NAPE("뒷목", "뒷목", "back of neck", "the back of my neck", false, Area.BACK),
        UPPER_BACK("등", "등", "upper back", "my {side}upper back", true, Area.BACK, mid = "등 가운데", enMid = "mid back", enMidSay = "the middle of my upper back"),
        LOW_BACK("허리", "허리", "low back", "my {side}lower back", true, Area.BACK, mid = "허리 가운데", enMid = "low back", enMidSay = "the middle of my lower back"),
        BUTTOCK("엉덩이", "엉덩이", "buttock", "my {side}buttock", true, Area.BACK),
        TAILBONE("엉치·꼬리뼈", "꼬리뼈", "tailbone", "my tailbone", false, Area.BACK),
        HEEL("뒤꿈치", "뒤꿈치", "heel", "my {side}heel", true, Area.BACK),

        /** "Lying like this hurts": a fixed sentence asking to be turned. */
        REPOSITION("자세 바꿔 주세요", "누운 자세", "please reposition me", "lying like this", false, Area.BACK),

        // Only where tubes and lines go in.
        WRIST("손목", "손목", "wrist", "my {side}wrist", true, Area.DEVICE, "on my {side}wrist"),
        UPPER_ARM("위팔", "위팔", "upper arm", "my {side}upper arm", true, Area.DEVICE, "on my {side}upper arm"),
        FINGER("손가락", "손가락", "finger", "my {side}finger", true, Area.DEVICE, "on my {side}hand"),
        CHEST_SIDE("옆구리", "옆구리", "side of chest", "the {side}side of my chest", true, Area.DEVICE, "on the {side}side of my chest"),
        UNDER_CLAVICLE("쇄골 아래", "쇄골 아래", "below collarbone", "below my {side}collarbone", true, Area.DEVICE, "below my {side}collarbone"),
        GROIN("사타구니", "사타구니", "groin", "my groin", false, Area.DEVICE),
        ;

        val view: BodyView get() = if (area == Area.BACK) BodyView.BACK else BodyView.FRONT

        /** The word before a tube or line's name. */
        val siteWord: String get() = site ?: say
    }

    /** A place on the body: a spot, and for a sided spot which of his sides (null: the middle, or not known). */
    data class Place(val spot: Spot, val side: Side? = null) {
        /** The key's word, side first: "오른쪽 목", "등 가운데". */
        val ko: String get() = if (side != null) "${side.ko} ${spot.ko}" else spot.mid ?: spot.ko
        /** The noun in the sentence: "오른쪽 팔이나 손". */
        val say: String get() = if (side != null) "${side.ko} ${spot.say}" else spot.mid ?: spot.say
        /** Short English for keys: "R shoulder". */
        val enKey: String get() = if (side != null) "${side.short} ${spot.en}" else if (spot.mid != null && spot.sided) spot.enMid!! else spot.en
        /** English for the read-back: "RIGHT side of neck". */
        val enName: String get() = if (side != null) "${side.en} ${spot.en}" else if (spot.mid != null && spot.sided) spot.enMid!! else spot.en

        /** The figure areas this place covers. */
        fun zones(): Set<Zone> = zonesOf(spot, side)
    }

    @Serializable
    enum class DeviceKind(
        val plain: String,
        val formal: String,
        val en: String,
        val enWhere: String,
        val spot: Spot,
        val sided: Boolean,
        /** A tube or line (it can pull or come out), not a sticker, cuff or clip. */
        val tube: Boolean,
    ) {
        CENTRAL_LINE("목 주사줄", "중심정맥관", "central line", "where the central line goes in", Spot.NECK_SIDE, true, true),
        SUBCLAVIAN_LINE("쇄골 아래 주사줄", "중심정맥관", "central line", "where the central line goes in", Spot.UNDER_CLAVICLE, true, true),
        PERIPHERAL_IV("팔 주사(링거)", "말초정맥주사", "IV", "where my IV goes in", Spot.ARM_HAND, true, true),
        ARTERIAL("손목 줄", "동맥관", "arterial line", "where the arterial line goes in", Spot.WRIST, true, true),
        ETT("입 숨관", "기관내관", "breathing tube", "where the breathing tube is", Spot.MOUTH, false, true),
        TRACH("목 숨관", "기관절개관", "tracheostomy tube", "around the trach tube", Spot.THROAT, false, true),
        NG("콧줄", "비위관", "feeding tube", "where the feeding tube is, in my nose", Spot.NOSE, false, true),
        OXYGEN("산소줄·마스크", "산소 줄·마스크", "oxygen tubing or mask", "where the oxygen tubing or mask presses", Spot.NOSE, false, false),
        FOLEY("소변줄", "유치도뇨관", "urinary catheter", "where the urinary catheter is", Spot.GROIN, false, true),
        CHEST_TUBE("가슴 관", "흉관", "chest tube", "where the chest tube goes in", Spot.CHEST_SIDE, true, true),
        DRAIN("배액관", "배액관", "drain", "where the drain goes in", Spot.BELLY, false, true),
        ECG("심전도 스티커", "심전도 전극", "ECG stickers", "under the ECG stickers", Spot.CHEST, false, false),
        BP_CUFF("혈압 커프", "혈압 커프", "blood-pressure cuff", "under the blood-pressure cuff", Spot.UPPER_ARM, true, false),
        FINGER_PROBE("손가락 집게", "산소포화도 센서", "finger clip", "under the finger clip", Spot.FINGER, true, false),
        RESTRAINT("묶은 것", "억제대", "restraint", "where the restraint is", Spot.WRIST, true, false),
        WOUND("상처·붕대", "상처 드레싱", "wound or dressing", "at the wound dressing", Spot.BELLY, false, false),
        ;

        /** The everyday word without anything in brackets: "팔 주사". */
        val word: String get() = plain.substringBefore("(").trim()
    }

    /** One of his tubes or lines. [word] is the family's own word for it ("센트럴"), used instead of the usual one. */
    @Serializable
    data class Device(val kind: DeviceKind, val side: Side? = null, val word: String? = null, val addedAt: Long = 0) {
        /** The word used for it: his own word, or the usual one without brackets. */
        val name: String get() = word?.trim()?.takeIf { it.isNotEmpty() } ?: kind.word

        /** Side and site words before the name, the site left out when the name already starts with it: "오른쪽 목 주사줄". */
        val ko: String get() {
            val site = if (side != null && !name.startsWith(kind.spot.siteWord)) "${kind.spot.siteWord} " else ""
            return (if (side != null) "${side.ko} " else "") + site + name
        }

        /** Short English for keys: "R side of neck · central line". */
        val enKey: String get() = if (side != null) "${side.short} ${kind.spot.en} · ${kind.en}" else kind.en

        fun zones(): Set<Zone> = if (kind.sided && side == null) zonesOf(kind.spot, Side.RIGHT) + zonesOf(kind.spot, Side.LEFT) else zonesOf(kind.spot, side)
    }

    /** What hurts: a place on the body, or the place where one of his tubes or lines is. */
    sealed interface Where {
        data class Body(val place: Place) : Where
        data class AtDevice(val device: Device) : Where

        val side: Side? get() = when (this) { is Body -> place.side; is AtDevice -> device.side }
        val sided: Boolean get() = side != null
        val view: BodyView get() = when (this) { is Body -> place.spot.view; is AtDevice -> BodyView.FRONT }
        fun zones(): Set<Zone> = when (this) { is Body -> place.zones(); is AtDevice -> device.zones() }
    }

    /**
     * What it feels like. [ko] / [en]: its own sentence ("찌르는 듯이 아파요", "It's a stabbing pain."); [label]: the
     * key's word. [discomfort]: not pain but discomfort (itchy, stiff, a line pulling…): the report then says 불편해요,
     * not 아파요, and scores "불편한 정도". [say] / [enOne] / [enMany]: for a discomfort felt in a place on his body, the
     * words that end its opening sentence instead ("오른쪽 어깨가 가려워요." / "My RIGHT shoulder itches."; [enMany]
     * after a plural place: "My mouth or lips itch.").
     * [problem]: not a feeling but something wrong with a tube or line (bleeding, leaking, coming out): the report
     * says that first, with no 아파요 / 불편해요.
     */
    data class Kind(
        val ko: String,
        val en: String,
        val label: String,
        val discomfort: Boolean = false,
        val say: String? = null,
        val enOne: String? = null,
        val enMany: String? = null,
        val problem: Boolean = false,
        /** Plain 아파요 with nothing more said (the 아파요 feeling, before a pain word is chosen). */
        val general: Boolean = false,
    )

    /** Just "it hurts": the 아파요 feeling's word, said in the opening sentence and not again. */
    val painGeneral = Kind("아파요", "It hurts.", "아파요", general = true)

    /** The family's word for itchy (간지럽다), used in the feeling-first flow in place of 가려워요. */
    val itchy = Kind("간지러워요", "It itches.", "간지러워요", true, "간지러워요", "itches", "itch")

    /**
     * What he feels, chosen first in the big-box pain flow (before where): 아파요, 불편해요, 저려요, 간지러워요. The
     * sentence then says it from the start ("오른쪽 어깨가 저려요."). [kind] is the word it stands for.
     */
    enum class Feeling(val ko: String, val en: String, val askKo: String, val askEn: String) {
        PAIN("아파요", "it hurts", "어디가 아파요?", "Where does it hurt?"),
        DISCOMFORT("불편해요", "uncomfortable", "어디가 불편해요?", "Where is it uncomfortable?"),
        NUMB("저려요", "numb, tingling", "어디가 저려요?", "Where is it numb?"),
        ITCHY("간지러워요", "itchy", "어디가 간지러워요?", "Where does it itch?"),
        ;

        val kind: Kind get() = when (this) {
            PAIN -> painGeneral
            DISCOMFORT -> discomfortKinds.first { it.label == "불편해요" }
            NUMB -> discomfortKinds.first { it.label == "저려요" }
            ITCHY -> itchy
        }

        companion object {
            /** The feeling a word belongs to (null: a tube or line's own word, which says nothing about it). */
            fun of(k: Kind?): Feeling? = when {
                k == null || k.problem -> null
                k.general || !k.discomfort -> PAIN
                k.label == "저려요" -> NUMB
                k.label == "간지러워요" || k.label == "가려워요" -> ITCHY
                k.say != null -> DISCOMFORT
                else -> null
            }
        }
    }

    val kinds: List<Kind> = listOf(
        Kind("찌르는 듯이 아파요", "It's a stabbing pain.", "찌르듯이"),
        Kind("욱신욱신 아파요", "It's a throbbing pain.", "욱신욱신"),
        Kind("타는 듯이 아파요", "It's a burning pain.", "타는 듯이"),
        Kind("쑤시고 아파요", "It's an aching pain.", "쑤셔요"),
        Kind("누르는 듯이 아파요", "It feels like pressure.", "누르듯이"),
        Kind("저리고 아파요", "It's numb, tingling and painful.", "저리고 아파요"),
        Kind("계속 아파요", "It hurts all the time.", "계속"),
        Kind("움직이면 아파요", "It hurts when I move.", "움직이면"),
    )

    /** Not pain but discomfort, in a place on his body (also offered for a tube or line's place). */
    val discomfortKinds: List<Kind> = listOf(
        Kind("불편해요", "It feels uncomfortable.", "불편해요", true, "불편해요", "feels uncomfortable", "feel uncomfortable"),
        Kind("가려워요", "It itches.", "가려워요", true, "가려워요", "itches", "itch"),
        Kind("저려요", "It feels numb and tingly.", "저려요", true, "저려요", "feels numb and tingly", "feel numb and tingly"),
        Kind("뻐근해요", "It feels stiff.", "뻐근해요", true, "뻐근해요", "feels stiff", "feel stiff"),
        Kind("답답해요", "It feels tight and heavy.", "답답해요", true, "답답해요", "feels tight and heavy", "feel tight and heavy"),
        Kind("부은 것 같아요", "It feels swollen.", "부은 것 같아요", true, "부은 것 같아요", "feels swollen", "feel swollen"),
        Kind("차가워요", "It feels cold.", "차가워요", true, "차가워요", "feels cold", "feel cold"),
        Kind("뜨거워요", "It feels hot.", "뜨거워요", true, "뜨거워요", "feels hot", "feel hot"),
    )

    /**
     * The discomfort words step ③ offers for this place: lying in one position (누운 자세) gets only the words that
     * make sense without saying where (not swollen, cold or hot; itchy stays, so the 간지러워요 feeling is always shown).
     */
    fun discomfortKindsFor(where: Where?): List<Kind> =
        if (where is Where.Body && where.place.spot == Spot.REPOSITION) {
            discomfortKinds.filter { it.label in setOf("불편해요", "가려워요", "저려요", "뻐근해요", "답답해요") }
        } else discomfortKinds

    /** What a tube, line, sticker or cuff feels like (bleeding, leaking and coming out are [Kind.problem]s). */
    val deviceKinds: List<Kind> = listOf(
        Kind("줄이 당겨요", "The line is pulling.", "당겨요", discomfort = true),
        Kind("따가워요", "It stings.", "따가워요", discomfort = true),
        Kind("눌리고 조여요", "It is pressing, too tight.", "눌려요·조여요", discomfort = true),
        Kind("테이프 붙인 곳이 가려워요", "The tape itches.", "테이프 가려워요", discomfort = true),
        Kind("붙인 곳이 젖었어요(새요)", "The dressing is wet or leaking.", "젖었어요·새요", problem = true),
        Kind("피가 나요", "It is bleeding.", "피가 나요", problem = true),
        Kind("줄이 빠질 것 같아요", "It feels like it is coming out.", "빠질 것 같아요", problem = true),
        Kind("움직이면 아파요", "It hurts when I move.", "움직이면 아파요"),
    )

    /** 이 after a syllable with a final consonant, 가 otherwise (머리가, 눈이). */
    fun subjectParticle(word: String): String {
        val last = word.lastOrNull() ?: return "가"
        return if (Jamo.isSyllable(last) && (last.code - 0xAC00) % 28 != 0) "이" else "가"
    }

    private val neckSpots = setOf(Spot.NECK_SIDE, Spot.THROAT, Spot.NAPE)

    /**
     * True when [a] and [b] are the same choice: the same place, or the same tube or line (kind and side; his own word
     * and when it was saved don't matter).
     */
    fun same(a: Where?, b: Where?): Boolean = when {
        a is Where.AtDevice && b is Where.AtDevice -> a.device.kind == b.device.kind && a.device.side == b.device.side
        else -> a == b
    }

    private fun sideText(template: String, side: Side?) = template.replace("{side}", side?.let { "${it.en} " } ?: "")

    /** The kind's words for this place: moving means turning the head at the neck, and a cuff or sticker just pulls. */
    fun kindText(kind: Kind, where: Where?): Phrase {
        val spot = when (where) { is Where.Body -> where.place.spot; is Where.AtDevice -> where.device.kind.spot; null -> null }
        if (kind.ko == "움직이면 아파요" && spot in neckSpots) return Phrase("고개를 움직이면 아파요", "It hurts when I turn my head.")
        if (kind.ko == "줄이 당겨요" && where is Where.AtDevice && !where.device.kind.tube) return Phrase("당겨요", "It is pulling.")
        feltEn(kind, spot)?.let { return Phrase(kind.ko, "It ${it.first}.") }
        return Phrase(kind.ko, kind.en)
    }

    /**
     * English for a discomfort that means something else in some places, as (after one thing, after several): 답답해요
     * is a stuffy nose, a tight chest (hard to breathe) or a tight throat. Null: the kind's own words.
     */
    private fun feltEn(kind: Kind, spot: Spot?): Pair<String, String>? {
        if (kind.label != "답답해요") return null
        return when (spot) {
            Spot.NOSE -> "feels stuffy and blocked" to "feel stuffy and blocked"
            Spot.CHEST, Spot.CHEST_SIDE -> "feels tight, like it's hard to breathe" to "feel tight, like it's hard to breathe"
            Spot.THROAT -> "feels tight and blocked" to "feel tight and blocked"
            else -> null
        }
    }

    /** A problem with a tube or line, said first: ("…자리에서 피가 나요.", "It is bleeding where…"). */
    private fun problemText(kind: Kind, d: Device, formal: String): Phrase {
        val k = d.kind
        val on = if (d.side != null) ", ${sideText(k.spot.enOn, d.side)}" else ""
        return when (kind.label) {
            "피가 나요" -> Phrase("${d.ko}$formal 자리에서 피가 나요.", "It is bleeding ${k.enWhere}$on.")
            "젖었어요·새요" -> Phrase("${d.ko}$formal 붙인 곳이 젖었어요(새요).", "The dressing is wet or leaking ${k.enWhere}$on.")
            else -> {
                val many = k == DeviceKind.ECG
                val out = if (k.tube) "out" else "off"
                Phrase(
                    "${d.ko}$formal${subjectParticle(d.ko)} 빠질 것 같아요.",
                    "The ${k.en} ${if (many) "feel like they are" else "feels like it is"} coming $out$on.",
                )
            }
        }
    }

    /** The place on its own, for the read-back: ("오른쪽 목 · 주사줄 자리", "RIGHT side of neck · central line site"). */
    fun placeName(where: Where): Phrase = when (where) {
        is Where.Body -> Phrase(where.place.ko, where.place.enName)
        is Where.AtDevice -> {
            val d = where.device
            val site = d.side?.let { Place(d.kind.spot, it) }
            val name = if (site != null && d.name.startsWith(d.kind.spot.say)) d.name.removePrefix(d.kind.spot.say).trim() else d.name
            Phrase(
                listOfNotNull(site?.ko, "$name 자리").joinToString(" · "),
                listOfNotNull(site?.enName, "${d.kind.en} site").joinToString(" · "),
            )
        }
    }

    /**
     * The report as (Korean, English); any part can be missing. A pain [kind] says 아파요 and scores 통증. A discomfort
     * kind (가려워요, 줄이 당겨요…) says so instead: a place on his body ends in the kind's own words ("오른쪽 어깨가
     * 가려워요."), a tube or line's place is 불편해요 with the kind after it, and the score is 불편한 정도. A problem with
     * a line (피가 나요…) is said first. Until a kind is chosen it says 아프거나 불편해요 and a plain score, so an itch is
     * never passed on as pain if he stops early.
     */
    fun report(where: Where?, level: Int?, kind: Kind?): Phrase {
        val ko = mutableListOf<String>()
        val en = mutableListOf<String>()
        var closingKo: String? = null
        var closingEn: String? = null
        val discomfort = kind?.discomfort == true
        val problem = kind?.problem == true
        val pain = kind != null && !discomfort && !problem
        // Whether the opening sentence already says what kind it is (then it is not said again).
        var kindSaid = false
        when (where) {
            null -> {}
            is Where.Body -> {
                val place = where.place
                // A felt word other than 불편해요 (저려요, 간지러워요, 뻐근해요…) is said straight away, once:
                // "이렇게 누워 있으니 저려요." / "Lying like this, it feels numb and tingly."
                val feltLying = kind?.takeIf { it.discomfort && it.say != null && it.say != "불편해요" }
                if (place.spot == Spot.REPOSITION && feltLying != null) {
                    ko += "이렇게 누워 있으니 ${feltLying.say}."
                    en += "Lying like this, it ${feltLying.enOne}."
                    kindSaid = true
                    closingKo = "자세를 바꿔 주세요."
                    closingEn = "Please change my position."
                } else if (place.spot == Spot.REPOSITION) {
                    ko += "누운 자세가 ${when { pain -> "아파요"; discomfort -> "불편해요"; else -> "아프거나 불편해요" }}."
                    en += "Lying like this ${when { pain -> "hurts"; discomfort -> "is uncomfortable"; else -> "hurts or is uncomfortable" }}."
                    kindSaid = (discomfort && kind?.say == "불편해요") || kind?.general == true
                    closingKo = "자세를 바꿔 주세요."
                    closingEn = "Please change my position."
                } else {
                    val say = if (place.side == null && place.spot.enMidSay != null) place.spot.enMidSay else place.spot.enSay
                    val subject = sideText(say, place.side).replaceFirstChar { it.uppercase() }
                    val many = place.spot.plural
                    val felt = kind?.takeIf { it.discomfort && it.say != null }
                    if (felt != null) {
                        val words = feltEn(felt, place.spot) ?: (felt.enOne to felt.enMany)
                        ko += "${place.say}${subjectParticle(place.say)} ${felt.say}."
                        en += "$subject ${if (many) words.second else words.first}."
                        kindSaid = true
                    } else {
                        val word = when { pain -> "아파요"; discomfort -> "불편해요"; else -> "아프거나 불편해요" }
                        ko += "${place.say}${subjectParticle(place.say)} $word."
                        en += "$subject " + when {
                            pain -> if (many) "hurt." else "hurts."
                            discomfort -> if (many) "feel uncomfortable." else "feels uncomfortable."
                            else -> if (many) "hurt or are uncomfortable." else "hurts or is uncomfortable."
                        }
                        kindSaid = kind?.general == true
                    }
                }
            }
            is Where.AtDevice -> {
                val d = where.device
                val k = d.kind
                val formal = if (k.formal.replace(" ", "") != d.name.replace(" ", "")) "(${k.formal})" else ""
                if (problem && kind != null) {
                    val t = problemText(kind, d, formal)
                    ko += t.ko
                    en += t.en
                    kindSaid = true
                } else {
                    val on = if (d.side != null) ", ${sideText(k.spot.enOn, d.side)}" else ""
                    // A body feeling (가려워요, 저려요…) at a line's place is said straight away: "…자리가 간지러워요."
                    val felt = kind?.takeIf { it.discomfort && it.say != null && it.say != "불편해요" }
                    if (felt != null) {
                        val words = feltEn(felt, k.spot) ?: (felt.enOne to felt.enMany)
                        ko += "${d.ko}$formal 자리가 ${felt.say}."
                        en += "It ${words.first} ${k.enWhere}$on."
                        kindSaid = true
                    } else {
                        ko += "${d.ko}$formal 자리가 ${when { pain -> "아파요"; discomfort -> "불편해요"; else -> "아프거나 불편해요" }}."
                        en += when { pain -> "It hurts "; discomfort -> "It's uncomfortable "; else -> "It hurts or is uncomfortable " } + k.enWhere + on + "."
                        kindSaid = (discomfort && kind?.say == "불편해요") || kind?.general == true
                    }
                }
                closingKo = "확인해 주세요."
                closingEn = "Please check it."
            }
        }
        if (level != null) {
            when {
                discomfort -> { ko += "불편한 정도는 10점 중 ${level}점이에요."; en += "My discomfort is $level out of 10." }
                pain || (where == null && kind == null) -> { ko += "통증은 10점 중 ${level}점이에요."; en += "My pain is $level out of 10." }
                else -> { ko += "10점 중 ${level}점이에요."; en += "It's $level out of 10." }
            }
        }
        if (kind != null && !kindSaid) {
            val t = kindText(kind, where)
            ko += "${t.ko}."
            en += t.en
        }
        closingKo?.let { ko += it }
        closingEn?.let { en += it }
        return Phrase(ko.joinToString(" "), en.joinToString(" "))
    }

    /** The same place on his other side (RIGHT ↔ LEFT); unchanged when it has no side. */
    fun flip(where: Where): Where = when (where) {
        is Where.Body -> where.copy(place = where.place.copy(side = where.place.side?.other()))
        is Where.AtDevice -> where.copy(device = where.device.copy(side = where.device.side?.other()))
    }

    /** The figure areas for a spot on a side (both sides' areas never: a sided spot with no side is its middle). */
    fun zonesOf(spot: Spot, side: Side?): Set<Zone> {
        val r = side != Side.LEFT
        fun s(right: Zone, left: Zone) = if (r) right else left
        return when (spot) {
            Spot.NECK_SIDE -> if (side == null) setOf(Zone.NECK_R, Zone.NECK_L) else setOf(s(Zone.NECK_R, Zone.NECK_L))
            Spot.THROAT -> setOf(Zone.THROAT)
            Spot.SHOULDER -> setOf(s(Zone.SHOULDER_R, Zone.SHOULDER_L))
            Spot.CHEST -> setOf(Zone.CHEST)
            Spot.ARM_HAND -> setOf(s(Zone.ARM_R, Zone.ARM_L), s(Zone.HAND_R, Zone.HAND_L))
            Spot.BELLY -> setOf(Zone.BELLY)
            Spot.LEG_FOOT -> setOf(s(Zone.LEG_R, Zone.LEG_L), s(Zone.FOOT_R, Zone.FOOT_L))
            Spot.WHOLE -> setOf(Zone.WHOLE)
            Spot.EYE -> setOf(s(Zone.EYE_R, Zone.EYE_L))
            Spot.EAR -> setOf(s(Zone.EAR_R, Zone.EAR_L))
            Spot.FOREHEAD -> setOf(Zone.FOREHEAD)
            Spot.NOSE -> setOf(Zone.NOSE)
            Spot.MOUTH, Spot.MOUTH_INSIDE -> setOf(Zone.MOUTH)
            Spot.HEAD_WHOLE -> setOf(Zone.HEAD)
            Spot.OCCIPUT -> setOf(Zone.OCCIPUT)
            Spot.NAPE -> setOf(Zone.NAPE)
            Spot.UPPER_BACK -> setOf(if (side == null) Zone.UPBACK_MID else s(Zone.UPBACK_R, Zone.UPBACK_L))
            Spot.LOW_BACK -> setOf(if (side == null) Zone.LOWBACK_MID else s(Zone.LOWBACK_R, Zone.LOWBACK_L))
            Spot.BUTTOCK -> setOf(s(Zone.BUTTOCK_R, Zone.BUTTOCK_L))
            Spot.TAILBONE -> setOf(Zone.SACRUM)
            Spot.HEEL -> setOf(s(Zone.HEEL_R, Zone.HEEL_L))
            Spot.REPOSITION -> setOf(Zone.UPBACK_MID, Zone.LOWBACK_MID, Zone.SACRUM, Zone.HEEL_R, Zone.HEEL_L)
            Spot.WRIST -> setOf(s(Zone.WRIST_R, Zone.WRIST_L))
            Spot.UPPER_ARM -> setOf(s(Zone.ARM_R, Zone.ARM_L))
            Spot.FINGER -> setOf(s(Zone.HAND_R, Zone.HAND_L))
            Spot.CHEST_SIDE -> setOf(s(Zone.FLANK_R, Zone.FLANK_L))
            Spot.UNDER_CLAVICLE -> setOf(s(Zone.CLAVICLE_R, Zone.CLAVICLE_L))
            Spot.GROIN -> setOf(Zone.GROIN)
        }
    }

    /** Colour band for a 0–10 pain score: 0 none, 1–3 mild, 4–6 moderate, 7–10 severe. */
    fun band(level: Int): Int = when (level) {
        0 -> 0
        in 1..3 -> 1
        in 4..6 -> 2
        else -> 3
    }
}
