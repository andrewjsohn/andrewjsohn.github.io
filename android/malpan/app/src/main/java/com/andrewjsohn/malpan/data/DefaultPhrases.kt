package com.andrewjsohn.malpan.data

/**
 * Ready-made bilingual phrases for a hospital stay, written for a Korean-speaking patient and English-speaking staff.
 * The English is written by hand (not machine-translated), so it is what staff hear for these phrases.
 * Everything here can be edited, reordered or added to in Settings → 문장 관리.
 */
object DefaultPhrases {
    const val VERSION = 2

    const val ANSWERS = "answers"
    const val SAVED = "saved"

    /**
     * 자주 쓰는 말 (frequent phrases): the first board choice on the 처음 (home) board, in big boxes. Short, the
     * everyday needs of a patient in intensive care who can't speak, in threes that belong together (with 6 boxes each
     * box holds one three). Pain is left to the pain board. The family changes this list in Settings.
     *
     * Two of them are groups that open into more (대소변: toilet needs; 추워요·더워요: cold or hot, and what to do about
     * it). This list is only for a new install, or 기본 목록으로 (reset): a list the family already saved is never
     * replaced by it.
     */
    val quick: List<Phrase> = listOf(
        Phrase("물 주세요", "Water, please."),
        Phrase("입이 말라요", "My mouth is dry."),
        Phrase("가래 빼 주세요", "Please suction my phlegm."),
        Phrase("숨쉬기가 힘들어요", "It's hard to breathe."),
        Phrase("자세 바꿔 주세요", "Please change my position."),
        QuickTree.toilet,
        QuickTree.coldHot,
        Phrase("간호사 불러 주세요", "Please call the nurse."),
        Phrase("의사 선생님 불러 주세요", "Please call the doctor."),
        Phrase("잠깐 기다려 주세요", "Please wait a moment."),
        Phrase("다시 말해 주세요", "Please say that again."),
        Phrase("잘 모르겠어요", "I'm not sure."),
        Phrase("불 꺼 주세요", "Please turn off the light."),
        Phrase("텔레비전 꺼 주세요", "Please turn off the TV."),
        Phrase("자고 싶어요", "I want to sleep."),
        Phrase("가족 보고 싶어요", "I want to see my family."),
        Phrase("사랑해요", "I love you."),
        Phrase("고마워요", "Thank you."),
    )

    val categories: List<Category> = listOf(
        Category(
            ANSWERS, "대답", "Answers",
            listOf(
                Phrase("네", "Yes."),
                Phrase("아니요", "No."),
                Phrase("모르겠어요", "I don't know."),
                Phrase("잠깐만요", "Wait a moment, please."),
                Phrase("다시 말해 주세요", "Please say that again."),
                Phrase("천천히 말해 주세요", "Please speak slowly."),
                Phrase("괜찮아요", "I'm okay."),
                Phrase("고맙습니다", "Thank you."),
                Phrase("미안합니다", "I'm sorry."),
                Phrase("조금", "A little."),
                Phrase("많이", "A lot."),
                Phrase("나중에요", "Later, please."),
            ),
        ),
        Category(
            "needs", "필요해요", "Needs",
            listOf(
                Phrase("물 주세요", "Water, please."),
                Phrase("화장실 가고 싶어요", "I need to use the toilet."),
                Phrase("소변 보고 싶어요", "I need to urinate."),
                Phrase("대변 보고 싶어요", "I need to have a bowel movement."),
                Phrase("기저귀를 갈아 주세요", "Please change my diaper."),
                Phrase("가래를 뽑아 주세요", "Please suction my phlegm."),
                Phrase("숨쉬기가 힘들어요", "It's hard to breathe."),
                Phrase("자세를 바꿔 주세요", "Please change my position."),
                Phrase("일으켜 주세요", "Please help me sit up."),
                Phrase("눕혀 주세요", "Please help me lie down."),
                Phrase("추워요", "I'm cold."),
                Phrase("더워요", "I'm hot."),
                Phrase("이불 덮어 주세요", "Please cover me with a blanket."),
                Phrase("입이 말라요", "My mouth is dry."),
                Phrase("배고파요", "I'm hungry."),
                Phrase("안경 주세요", "My glasses, please."),
                Phrase("불 꺼 주세요", "Please turn off the light."),
                Phrase("불 켜 주세요", "Please turn on the light."),
                Phrase("조용히 해 주세요", "Please keep it quiet."),
                Phrase("자고 싶어요", "I want to sleep."),
                Phrase("간호사 불러 주세요", "Please call the nurse."),
                Phrase("의사 선생님 불러 주세요", "Please call the doctor."),
                Phrase("가족 불러 주세요", "Please call my family."),
                Phrase("통역사 불러 주세요", "Please call a Korean interpreter."),
            ),
        ),
        Category(
            "body", "몸이 안 좋아요", "Symptoms",
            listOf(
                Phrase("아파요", "I'm in pain."),
                Phrase("많이 아파요", "I'm in a lot of pain."),
                Phrase("진통제 주세요", "Please give me pain medicine."),
                Phrase("숨이 차요", "I'm short of breath."),
                Phrase("가슴이 답답해요", "My chest feels tight."),
                Phrase("답답해요", "I feel stifled: my chest may feel tight or I may be short of breath."),
                Phrase("어지러워요", "I feel dizzy."),
                Phrase("속이 메스꺼워요", "I feel nauseous."),
                Phrase("토할 것 같아요", "I think I'm going to vomit."),
                Phrase("가려워요", "I'm itchy."),
                Phrase("저려요", "It feels numb and tingly."),
                Phrase("열이 나요", "I feel feverish."),
                Phrase("기침이 나요", "I keep coughing."),
                Phrase("목이 따가워요", "My throat is sore."),
                Phrase("튜브가 불편해요", "The tube is uncomfortable."),
                Phrase("주사 맞은 곳이 아파요", "The IV site hurts."),
                Phrase("잠이 안 와요", "I can't sleep."),
                Phrase("변비가 있어요", "I'm constipated."),
                Phrase("설사를 해요", "I have diarrhea."),
            ),
        ),
        Category(
            "feelings", "기분", "Feelings",
            listOf(
                Phrase("무서워요", "I'm scared."),
                Phrase("불안해요", "I'm anxious."),
                Phrase("마음이 답답해요", "I feel frustrated."),
                Phrase("외로워요", "I feel lonely."),
                Phrase("슬퍼요", "I'm sad."),
                Phrase("피곤해요", "I'm tired."),
                Phrase("지루해요", "I'm bored."),
                Phrase("기분이 좋아요", "I feel good."),
                Phrase("좀 나아졌어요", "I feel a little better."),
                Phrase("더 나빠졌어요", "I feel worse."),
            ),
        ),
        Category(
            "questions", "질문", "Questions",
            listOf(
                Phrase("지금 몇 시예요?", "What time is it?"),
                Phrase("오늘 며칠이에요?", "What is the date today?"),
                Phrase("여기가 어디예요?", "Where am I?"),
                Phrase("가족은 언제 와요?", "When is my family coming?"),
                Phrase("제 상태가 어때요?", "How am I doing?"),
                Phrase("이건 무슨 약이에요?", "What is this medicine?"),
                Phrase("무슨 검사예요?", "What is this test for?"),
                Phrase("언제 먹을 수 있어요?", "When can I eat?"),
                Phrase("언제 집에 갈 수 있어요?", "When can I go home?"),
                Phrase("의사 선생님은 언제 와요?", "When will the doctor come?"),
                Phrase("이 튜브는 언제 빼요?", "When will this tube come out?"),
            ),
        ),
        Category(
            "family", "가족", "Family",
            listOf(
                Phrase("사랑해요", "I love you."),
                Phrase("보고 싶어요", "I miss you."),
                Phrase("고마워요", "Thank you."),
                Phrase("걱정하지 마세요", "Don't worry."),
                Phrase("집에 가고 싶어요", "I want to go home."),
                Phrase("옆에 있어 주세요", "Please stay with me."),
                Phrase("손 잡아 주세요", "Please hold my hand."),
                Phrase("전화 걸어 주세요", "Please make a phone call for me."),
                Phrase("기도해 주세요", "Please pray for me."),
                Phrase("텔레비전 켜 주세요", "Please turn on the TV."),
            ),
        ),
        Category(SAVED, "내 문장", "My phrases", emptyList()),
    )

    /**
     * Things staff can show or say to the patient (Listen screen), with hand-written Korean.
     * Here [Phrase.en] is what staff pick and [Phrase.ko] is what the patient sees and hears.
     */
    val staffQuestions: List<Phrase> = listOf(
        Phrase("아프세요?", "Are you in pain?"),
        Phrase("어디가 아프세요?", "Where does it hurt?"),
        Phrase("0부터 10까지, 얼마나 아프세요?", "From 0 to 10, how bad is the pain?"),
        Phrase("숨쉬기 괜찮으세요?", "Is your breathing okay?"),
        Phrase("뭐가 필요하세요?", "What do you need?"),
        Phrase("화장실 가고 싶으세요?", "Do you need the toilet?"),
        Phrase("물 드릴까요?", "Would you like some water?"),
        Phrase("약을 드릴게요", "I'm going to give you medicine."),
        Phrase("주사를 놓을게요", "I'm going to give you an injection."),
        Phrase("피를 뽑을게요", "I'm going to take a blood sample."),
        Phrase("몸을 돌려 드릴게요", "I'm going to turn you."),
        Phrase("가래를 뽑을게요", "I'm going to suction you."),
        Phrase("검사하러 갈 거예요", "We are going for a test."),
        Phrase("제 손을 꽉 잡아 보세요", "Squeeze my hand."),
        Phrase("발가락을 움직여 보세요", "Wiggle your toes."),
        Phrase("곧 돌아올게요", "I'll be right back."),
        Phrase("가족에게 연락할게요", "I will contact your family."),
        Phrase("통역사를 부를게요", "I will call an interpreter."),
    )
}
