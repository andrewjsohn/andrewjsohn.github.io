package com.andrewjsohn.malpan.data

import com.andrewjsohn.malpan.hangul.Jamo

/** Builds a pain report in Korean and English from where, how much and what kind. */
object Pain {
    data class Part(val ko: String, val en: String, val plural: Boolean = false)
    data class Kind(val ko: String, val en: String, val label: String)

    val parts: List<Part> = listOf(
        Part("머리", "head"), Part("눈", "eyes", plural = true), Part("귀", "ear"), Part("입", "mouth"),
        Part("목", "neck or throat"), Part("어깨", "shoulder"), Part("가슴", "chest"), Part("배", "stomach"),
        Part("등", "back"), Part("허리", "lower back"), Part("팔", "arm"), Part("손", "hand"),
        Part("엉덩이", "bottom"), Part("다리", "leg"), Part("발", "foot"), Part("온몸", "whole body"),
    )

    val kinds: List<Kind> = listOf(
        Kind("찌르는 듯이 아파요", "It's a stabbing pain.", "찌르듯이"),
        Kind("욱신욱신 아파요", "It's a throbbing pain.", "욱신욱신"),
        Kind("타는 듯이 아파요", "It's a burning pain.", "타는 듯이"),
        Kind("쑤시고 아파요", "It's an aching pain.", "쑤셔요"),
        Kind("누르는 듯이 아파요", "It feels like pressure.", "누르듯이"),
        Kind("저리고 아파요", "It's numb, tingling and painful.", "저려요"),
        Kind("계속 아파요", "It hurts all the time.", "계속"),
        Kind("움직이면 아파요", "It hurts when I move.", "움직이면"),
    )

    /** 이 after a syllable with a final consonant, 가 otherwise (머리가, 눈이). */
    fun subjectParticle(word: String): String {
        val last = word.lastOrNull() ?: return "가"
        return if (Jamo.isSyllable(last) && (last.code - 0xAC00) % 28 != 0) "이" else "가"
    }

    /** The report as (Korean, English); any part can be missing. */
    fun report(part: Part?, level: Int?, kind: Kind?): Phrase {
        val ko = mutableListOf<String>()
        val en = mutableListOf<String>()
        if (part != null) {
            ko += "${part.ko}${subjectParticle(part.ko)} 아파요."
            en += if (part.en == "whole body") "My whole body hurts." else "My ${part.en} ${if (part.plural) "hurt" else "hurts"}."
        }
        if (level != null) {
            ko += "통증은 10점 중 ${level}점이에요."
            en += "My pain is $level out of 10."
        }
        if (kind != null) {
            ko += "${kind.ko}."
            en += kind.en
        }
        return Phrase(ko.joinToString(" "), en.joinToString(" "))
    }

    /** Colour band for a 0–10 pain score: 0 none, 1–3 mild, 4–6 moderate, 7–10 severe. */
    fun band(level: Int): Int = when (level) {
        0 -> 0
        in 1..3 -> 1
        in 4..6 -> 2
        else -> 3
    }
}
