package com.andrewjsohn.malpan.data

import com.andrewjsohn.malpan.hangul.Jamo

/**
 * Word suggestions, so a few letters can finish a whole word. Matching is jamo by jamo, so a half-typed syllable
 * already matches: "갑" (ㄱ ㅏ ㅂ) suggests 가방 (ㄱ ㅏ ㅂ ㅏ ㅇ) and "무" suggests 물.
 * Words the patient has used before come first.
 */
class Predictor(private val vocabulary: List<String> = Vocabulary.words) {
    private data class Entry(val word: String, val jamo: String, val rank: Int)

    private var entries: List<Entry> = build(vocabulary, emptyList())

    /** Rebuilds the word list from the built-in words, the phrases and the patient's own word counts. */
    fun update(phrases: List<String>, counts: Map<String, Int>) {
        val learned = counts.entries.sortedByDescending { it.value }.map { it.key }
        entries = build(learned + vocabulary, phrases)
    }

    private fun build(words: List<String>, phrases: List<String>): List<Entry> {
        val seen = HashSet<String>()
        val out = ArrayList<Entry>()
        (words + phrases).forEachIndexed { i, w ->
            val clean = w.trim()
            if (clean.isNotEmpty() && seen.add(clean)) out += Entry(clean, key(clean), i)
        }
        return out
    }

    private fun key(s: String) = Jamo.typedJamo(s.replace(" ", "")).joinToString("")

    /** Up to [limit] completions for [prefix] (the word being typed). Never suggests exactly what was typed. */
    fun suggest(prefix: String, limit: Int = 3): List<String> {
        val p = prefix.trim()
        if (p.isEmpty() || p.none { Jamo.isHangul(it) }) return emptyList()
        val k = key(p)
        return entries.asSequence()
            .filter { it.jamo.startsWith(k) && it.word != p }
            .sortedWith(compareBy<Entry> { it.rank }.thenBy { it.word.length })
            .map { it.word }
            .take(limit)
            .toList()
    }
}

/** Everyday and hospital words, roughly most useful first. */
object Vocabulary {
    val words: List<String> = """
        네 아니요 물 아파요 화장실 간호사 의사 선생님 가족 아내 남편 아들 딸 엄마 아빠 형 누나 언니 오빠 동생 손자 손녀
        주세요 해주세요 싶어요 있어요 없어요 괜찮아요 고맙습니다 감사합니다 미안해요 사랑해요 보고 집에 가고
        약 진통제 주사 수액 산소 가래 기침 숨 호흡 가슴 머리 배 등 허리 다리 팔 손 발 목 입 눈 귀 코 이빨 어깨 엉덩이
        추워요 더워요 배고파요 목말라요 졸려요 피곤해요 무서워요 불안해요 답답해요 어지러워요 메스꺼워요 가려워요 저려요
        이불 베개 담요 안경 보청기 틀니 휴대폰 전화 텔레비전 라디오 불 창문 문 침대 휠체어 의자
        소변 대변 기저귀 휠체어 목욕 세수 양치 면도 머리카락 손톱 옷 양말 신발 수건 휴지
        밥 죽 국 우유 주스 커피 차 얼음 과일 빵 음식 식사 아침 점심 저녁
        오늘 내일 어제 지금 나중에 언제 어디 누구 무엇 뭐 왜 어떻게 얼마나 몇 시 몇 시간 며칠 조금 많이 너무 아주 좀 다시 빨리 천천히
        병원 병실 중환자실 수술 검사 결과 퇴원 입원 엑스레이 혈압 열 체온 피 혈액 소변줄 튜브 기관 콧줄 산소마스크
        왼쪽 오른쪽 위 아래 앞 뒤 안 밖 여기 저기 거기
        좋아요 싫어요 나빠요 아니에요 맞아요 틀려요 몰라요 알아요 기다려 주세요 도와주세요 불러 주세요 바꿔 주세요 꺼 주세요 켜 주세요
        일으켜 눕혀 돌려 닦아 긁어 만져 잡아 열어 닫아 올려 내려
        통역사 목사님 신부님 스님 기도 교회 성당 절
        한국어 영어 한국 미국 이름 주소 생일 나이
        하나 둘 셋 넷 다섯 여섯 일곱 여덟 아홉 열
        월요일 화요일 수요일 목요일 금요일 토요일 일요일
    """.trimIndent().split(Regex("\\s+")).filter { it.isNotBlank() }.distinct()
}
