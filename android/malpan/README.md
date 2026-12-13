# 말판 Malpan (Android)

A communication board for a Korean-speaking hospital patient who can't speak and has weak fingers. He writes in Hangul
with very large keys (or by finger-drawing letters). The message stays on screen in Korean with its English translation
under it, is easy to fix, and is spoken aloud in English for staff with one tap. Staff can answer by voice or by
picking a question, and he reads the reply in big Korean.

Made for a Pixel 6 Pro (portrait). Free and with no account. Messages never leave the phone: translation, handwriting
and speech all run on the device once the language packs are downloaded.

## What it does

| Tab | For | What it does |
| --- | --- | --- |
| **처음** (home) | patient + helper | The landing board the app opens on: three big boxes, **자주 쓰는 말** (a frequent phrase), **글자로 쓰기** (spell it) and **아프거나 불편한 곳** (pain or discomfort). See [The 처음 (home) board](#the-처음-home-board). |
| **글자** (letters) | patient | Two Hangul keyboards. **천지인**: the 12-key Korean phone keypad (ㅣ ㆍ ㅡ make every vowel; press a consonant key again for ㅋ ㄲ…), so each key is about 2.8 × 2 cm. **큰 글자** (big letters): one key per letter, with consonant and vowel pages that flip automatically. Word suggestions appear as big keys after a letter or two (갑 → 가방), learning his own words. |
| **쓰기** (write) | patient | Draw Korean letters with a finger; the phone reads them (Google ML Kit, on the device) and shows its best guesses as big keys. 한 획 지우기 takes back the last stroke. The page takes the whole screen: see [The 쓰기 (writing) page](#the-쓰기-writing-page). |
| **문장** (phrases) | patient | Huge **네 / 아니요** (yes / no) keys, a yellow **도와주세요! (Help!)** key that sounds an alarm and says "Please help me!" in English and Korean, and topics: needs, symptoms, feelings, questions, family, my phrases, recent. Five phrases a page with no scrolling. A tapped phrase is spoken in English straight away, using English written by hand (not machine-translated). |
| **아픔·불편** (pain & discomfort) | patient | Three steps: where (a body-shaped board, or one of his tubes and lines) → how much (0–10, coloured, with a read-back to check) → what kind: pain (stabbing, burning…) or, on the **불편해요 ▶** page, discomfort (uncomfortable, itchy, numb, stiff, tight, swollen, cold, hot); for a line, pulling, stinging, wet…. Builds "오른쪽 어깨가 가려워요. 불편한 정도는 10점 중 3점이에요." / "My RIGHT shoulder itches. My discomfort is 3 out of 10." or "오른쪽 목 주사줄(중심정맥관) 자리가 아파요. 통증은 10점 중 6점이에요. 움직이면 아파요. 확인해 주세요." Until a word is chosen it says "아프거나 불편해요" / "hurts or is uncomfortable". See [The pain board](#the-pain-board). |
| **듣기** (listen) | staff | Staff tap the microphone and speak English (or type); he reads it in big Korean. 18 common staff questions ("Are you in pain?", "Squeeze my hand") have hand-written Korean and are read out in Korean. Can also listen to Korean, to show family speech as big text. Big 네 / 아니요 / 모르겠어요 / 다시 말해 주세요 keys let him answer right there. |
| **입모양** (lips) | helper | His mouth, large and live from the front camera, with slow replay of the last 6 seconds, so you can read his lips; and an experimental reader that picks among phrases you taught it by recording him mouthing them. See [입모양 · Lips](#입모양--lips-camera-the-입모양-button-with-the-tabs). |

**The message panel** (always at the top) shows the Korean as he writes it, with the syllable still being built
underlined in blue and the English under it. Its buttons:
되돌리기 (undo, every step), 고치기 (edit), 새로 (clear), 저장 (save to My phrases), 보여주기 (full screen, can be
turned upside down for someone across the bed) and **말하기** (speak). **고치기** opens the **edit screen** (tapping the message itself does too, if *글을 누르면 고치기 화면* is turned on in Settings → 화면; it is off by default, so a stray touch on the message does nothing):
every word is a big button. Tap one, then delete it, move it earlier or later, or retype it. A helper can also edit
freely with the phone's own keyboard, with undo and redo. **여기에 쓰기** (write here) puts the cursor after the chosen
word, so the next letters he types go in the middle of the message; **끝으로 가기** (go to end) returns to the end.
If a translation pack is missing for part of the message, 말하기 says the English it has, then "The rest is in
Korean" and reads the rest in Korean.

## The 처음 (home) board

When the tablet is first shown to him, the helper asks one question with three big boxes: is it **자주 쓰는 말** (one of
his frequent phrases), **글자로 쓰기** (spelling something), or **아프거나 불편한 곳** (a place that hurts or is uncomfortable)? The boxes are laid
out exactly like the group keyboard (same grid, same ◀뒤로 / 전체 지우기 column on the right): sideways each is as wide
as a letter box and the full height; upright each is a full-width row; with the box under the message on, the third
sits there. They are chosen like any key (slide and lift, the big preview, scanning, TalkBack).

- The app opens on 처음 (Settings → 처음 화면 → 앱을 열면 처음 화면, on by default), and the 처음 tab is first in the tabs.
- **◀뒤로 at the top of a board goes home**: on the group keyboard (when nothing is left to take back), on the frequent
  phrases and on the pain board's regions its small line then says "처음으로 · home". Inside a box it still goes back a
  step, and right after a pick it still takes the pick back. The phone's back gesture also comes home.

**자주 쓰는 말 (frequent phrases).** The family's own short list (18 to start: 물 주세요, 입이 말라요, 가래 빼 주세요,
숨쉬기가 힘들어요, 자세 바꿔 주세요, **대소변 ▸**, **추워요·더워요 ▸**, 간호사 불러 주세요, 의사 선생님 불러 주세요, 잠깐
기다려 주세요, 다시 말해 주세요, 잘 모르겠어요, 불 꺼 주세요, 텔레비전 꺼 주세요, 자고 싶어요, 가족 보고 싶어요, 사랑해요,
고마워요, each with hand-written English). They are split evenly, in order, into the same big boxes as the letters (with
6 boxes, three to a box; a box lists its sentences in big lines), and narrowed down box by box. A box with one sentence
makes it the message (replacing what was there; undo or ◀뒤로 right after brings the old message back), and the board
goes back to its very top. Pain is left to the pain board. Keep sentences that belong together next to each other,
since they share a box.

**The 손글씨 box (write by hand).** The first box of the board (top left) is a blue box with a big pencil,
**손글씨 쓰기 / write by hand**: choosing it goes straight to the 쓰기 handwriting page, with no narrowing step. It is
there at the top of every level, inside groups too, always in the same place, so he always knows where to find it; the
sentences share the other boxes (with 6 boxes, five boxes of sentences; with 5 and the box under the message, three
beside the pencil and the last box of sentences under the message, never the pencil). Inside a box of several
sentences that has been opened it steps aside, so every box is for those sentences. With an empty list it sits beside
the note. It follows the same touch rules as every box (the hold time, two touches at once refused). Not shown while switch scanning is on (the 쓰기 page turns scanning off, so a switch user could not get back), nor with fewer
than 3 boxes (it would take half the board). **Settings → 자주 쓰는 말 → 자주 쓰는 말에 손글씨 칸** turns it off (on at
first, also for settings saved before it existed); turning it on or off, like changing the number of boxes, starts the
board again from its top.

**Groups (묶음).** An item can be a group that opens into its own sentences (and further groups, any depth). On the
board a group is tinted green with ▸ after its name (and an open-folder picture when it has a box to itself; in a box
with sentences it sits on a green band), so the helper knows it opens. Choosing it shows its contents in the big boxes,
split evenly again, and a thin line above the boxes says where he is ("자주 쓰는 말 › 추워요·더워요 › 추워요 ›").
**◀뒤로** goes back one step at a time: out of a narrowed box, then out of the group (to the boxes as they were when the
group was chosen), then up to the top and home; right after a pick it first takes the pick back (inside the group, as it
was). 전체 지우기 empties the message and goes to the top. A group with nothing to say in it is left off the board.
The two starting groups:

- **대소변** (toilet): 대변 보고 싶어요 (I need to have a bowel movement), 소변 보고 싶어요 (I need to pee), 변기 대 주세요
  (Please put the bedpan under me), 변기 빼 주세요 (Please take the bedpan away), 다 했어요 (I'm finished), 기저귀 갈아
  주세요 (Please change my diaper).
- **추워요·더워요** (cold / hot), with two groups inside: **추워요** (추워요, 이불 덮어 주세요, 이불 하나 더 주세요, 양말
  신겨 주세요, 온도 올려 주세요) and **더워요** (더워요, 이불 걷어 주세요, 양말 벗겨 주세요, 선풍기 틀어 주세요, 온도
  내려 주세요).

**Editing the list (Settings → 자주 쓰는 말).** One level is shown at a time, with where you are above it
(자주 쓰는 말 › 대소변; tap a part to go there) and **◀ 위로** to go up. Each row has ▲▼ to reorder, **고치기** (a group:
its name; what is inside stays), **옮기기** (move it into any group, or to 맨 위, the top level; a group cannot go into
itself), **삭제**, and for a group **열기 ▸** (tapping its name opens it too). Under the rows: **+ 말 추가**, **+ 묶음
추가** and **+ 지금 메시지 넣기** (the message on screen), all into the level shown. At the top level **예시 묶음 넣기**
adds the two example groups above at the end of the list if they are not there yet; it never replaces or changes
anything. **기본 목록으로** replaces the whole tree with the starting list. 삭제 and 기본 목록으로 ask first; deleting a
group says how many sentences go with it. The message panel's ☆ 저장 saves to 내 문장 only, so this list changes only
when you change it here.

App updates never replace a saved list: the starting list above is only for a new install or 기본 목록으로. A plain
sentence is saved exactly as before (`{"ko":…,"en":…}`); only groups carry `"group":true` and `"children"`, so a list
saved by an older version loads unchanged, and old backups restore. Tests check both. The hand-written English of every
sentence inside a group is used for the translation too.

## The 쓰기 (writing) page

He writes with a finger on the big pad; after a short pause (Settings → 손글씨) the phone reads it and up to five
guesses come up beside it, one per row, the best first (blue, with a ★). Tap one to add it to the message. Under the
guesses: **한 획 지우기** (undo the last stroke), **다시 쓰기** (clear the pad, in red), **⌫** and **띄어쓰기** (space).

So he has as much room as possible to write, the page takes the whole screen: the tabs and the message panel are
hidden there. A slim strip along the top keeps the message in sight (one line; when it is long, its start gives way to
"…" so the end being written stays visible; with *글을 누르면 고치기 화면* on, press and hold it to edit), with a small **설정** (and **눈** when the Look
button is on) and **◀ 처음** at its right end, to leave the page (the tabs and the panel come back at once). The
buttons sit above the guesses, not the pad, and there is a clear gap under the strip, so a stroke started a little too
high doesn't leave the page. Sideways the pad is about two-thirds of the width and keeps a margin from the left edge
(where a swipe would be taken as the system Back gesture); a phone held sideways shows the best three guesses, so each
stays big. Upright the guesses are two rows above the pad and the editing keys one row below it. Half-written strokes
survive turning the screen.

Two settings, under Settings → 손글씨 · Handwriting, bring things back:

- **쓰기 화면 넓게** (on by default): off puts the tabs and the message panel (with its 되돌리기, 고치기, 새로, 저장,
  보여주기, 말하기 buttons) back beside a smaller pad, as before. While scanning is on, the usual layout is always used.
- **쓰기 화면에 말하기 버튼** (off by default): a big green 말하기 (speak) key under the editing keys.

## The pain board

The pain board (tab **아픔·불편**) is for discomfort as well as pain: the same places and lines, then the words for
what he feels.

**Where.** The first page is laid out like his body, facing him: his line(s) at the top, then 머리·얼굴 (head and
face, its own page), then rows for the neck, shoulders and chest, arms and belly, legs and whole body. Every key has
the word with its side ("오른쪽 목", "왼쪽 어깨") and a small body picture with the place in red (the pictures hide on
small keys, so the Korean stays big). 등 쪽 turns to his back (upper back, low back, buttocks, tailbone, heels, and
"자세 바꿔 주세요" to be turned), 관·줄 전체 lists all the usual tubes and lines, and 다른 곳 opens the letters to
spell anywhere else.

**Sides are always HIS sides.** The strip above the keys says which side of the screen is which: facing him, his
right is on the screen's left (blue), his left on the right (orange). On the back page it is the other way round, as
when standing behind him. If the family reads it the other way, Settings → 아픔·불편 판 → 그림 좌우 → 거울 (mirror) swaps
the front and head pages. On day one, ask him to show a known side ("오른손 어디?") and pick the way that matches.

**How much, with a read-back.** Step ② shows the chosen place on the figure and in words: "오른쪽 목 · 주사줄 자리 —
맞아요?" ("RIGHT side of neck · central line site — right?"). The helper reads it to him and watches for a squeeze.
If the side is wrong, **⇄ 반대쪽** swaps right and left in one press; **◀ 아니요, 다시** goes back to the page the place
came from. Lines get their own words in step ③ (당겨요, 따가워요, 테이프 가려워요, 젖었어요·새요, 피가 나요, 빠질
것 같아요…) under the neutral title "③ 어때요? (What is it like?)", and the sentence ends with "확인해 주세요 · Please check it" so staff look at the site.

**Pain or discomfort (step ③).** Step ③ opens on the pain words (찌르듯이, 욱신욱신, 타는 듯이, 쑤셔요, 누르듯이,
저리고 아파요, 계속, 움직이면) under "③ 어떻게 아파요?". **불편해요 ▶** turns to the discomfort words, tinted lilac under
"③ 어떻게 불편해요?": 불편해요, 가려워요, 저려요, 뻐근해요, 답답해요, 부은 것 같아요, 차가워요, 뜨거워요 (**◀ 아파요**
turns back). A discomfort word changes the whole message so it no longer says 아파요:

- a place on his body ends in the word itself: "오른쪽 어깨가 가려워요." / "My RIGHT shoulder itches.", "오른쪽 어깨가
  불편해요." / "My RIGHT shoulder feels uncomfortable.", "입이나 입술이 부은 것 같아요." / "My mouth or lips feel swollen.";
- a line's place is 불편해요 with the line word after it: "오른쪽 목 주사줄(중심정맥관) 자리가 불편해요. 줄이 당겨요.
  확인해 주세요." / "It's uncomfortable where the central line goes in, on the RIGHT side of my neck. The line is
  pulling. Please check it." (the line words 당겨요, 따가워요, 눌려요·조여요, 테이프 가려워요 count as discomfort;
  움직이면 아파요 stays pain);
- a problem with a line (피가 나요, 젖었어요·새요, 빠질 것 같아요) is said first, not as discomfort, with a plain score:
  "왼쪽 목 주사줄(중심정맥관) 자리에서 피가 나요. 10점 중 7점이에요. 확인해 주세요." / "It is bleeding where the central
  line goes in, on the LEFT side of my neck. It's 7 out of 10. Please check it.", "콧줄(비위관)이 빠질 것 같아요." /
  "The feeding tube feels like it is coming out.";
- 답답해요 is said for the place: "My nose feels stuffy and blocked.", "My chest feels tight, like it's hard to breathe.",
  "My throat feels tight and blocked."; elsewhere "feels tight and heavy". For 자세 바꿔 주세요 (lying like this) the
  discomfort page has only 불편해요, 저려요, 뻐근해요 and 답답해요 (swollen, cold or hot would not say where);
- the score says "불편한 정도는 10점 중 N점이에요." / "My discomfort is N out of 10." instead of 통증.

Until a word is chosen the message claims neither: "오른쪽 어깨가 아프거나 불편해요. 10점 중 3점이에요." / "My RIGHT
shoulder hurts or is uncomfortable. It's 3 out of 10.", so an itch is never passed on as pain if he stops after the
score; a pain word then makes it "…아파요. 통증은 10점 중 3점이에요.". Step ② asks the neutral "② 얼마나 심해요? (How bad?)"
with 0 = 없음 (none), so the score fits either. For a line, 다른 느낌 ▶ shows the body words, and 불편해요 ▶ is there too. When
another place or line is chosen, a kept word stays and step ③ opens on its page.

**His tubes and lines.** The list starts empty. Up to three of his own lines sit at the very top of the first page as
one-press keys (with one line, a single scan signal picks it). To add his central line on the right side of his neck:

- Settings → 아픔·불편 판 → **+ 오른쪽 목 주사줄** (one tap), or **+ 추가**, choose 목 주사줄, then 오른쪽 (his right); or
- on the pain board: 관·줄 전체 ▶ → 목 주사줄 → **☆ 오른쪽 저장** (saves it and chooses it).

In Settings each line can be given its side, the family's own word (for example "센트럴", used on the key and in the
sentence), moved up or down, or removed; each shows how many days ago it was added, so the list can be checked when
staff change lines. The usual words (목 주사줄, 콧줄, 소변줄…) are plain ward words: check them with the nurses.
그림 보이기 turns the small pictures off.

**Feeling first, in big boxes.** In helper mode, or with the group keyboard, the pain board (from the home box
아프거나 불편한 곳 or from its tab) first asks what he feels, in four big boxes laid out like the group boxes: **아파요**
(pain, red), **불편해요** (uncomfortable, purple), **저려요** (numb, tingling, blue) and **간지러워요** (itchy, amber), each
with a picture and its English. Then come the regions and places below, and the sentence says the feeling from the
start: "오른쪽 어깨가 저려요." / "My RIGHT shoulder feels numb and tingly.", "입이나 입술이 간지러워요." / "My mouth or lips
itch.", "오른쪽 목 주사줄(중심정맥관) 자리가 간지러워요. 확인해 주세요." / "It itches where the central line goes in, on
the RIGHT side of my neck. Please check it." (a body word at a line's place is said straight away like this anywhere
on the board). The chosen feeling is shown in a thin line above the regions ("어디가 저려요? · Where is it numb?"), and
inside a region in the middle of the side strip. **◀뒤로** steps back one level: places → regions → feelings → home;
되돌리기 brings the message before back as anywhere. Step ② (how much) is offered as before, scored 통증 for 아파요 and
불편한 정도 for the others. Step ③ opens on the words of the feeling with it already chosen (불편해요, 저려요,
간지러워요 on the discomfort page; 아파요 on the pain page, where none is marked until a pain word is picked), so for
저려요 and 간지러워요 the sentence is already complete and step ③ can be skipped. Choosing another word there changes the
feeling with it (a pain word makes it 아파요, 저려요 makes it 저려요…), and choosing the chosen word again goes back to
the feeling's own word, never to nothing. For a line, step ③ still shows the line's own words (당겨요, 피가 나요…). The
usual (non-big-box) pages are unchanged.

**Where, in big boxes.** After the feeling, step ① shows regions in boxes as big as
the letter boxes, each with a body picture and its name huge: his own line (one box, so his only line is one press;
several share a **내 관·줄** box), **머리·얼굴·목**, **가슴·배·어깨**, **팔·손**, **다리·발**, **등·허리·엉덩이**, and
**관·줄 전체** (the full list of lines) when he has no line of his own. Every region keeps a box of its own, so with
5 boxes 팔·손 and 다리·발 share one **팔·다리** region (its four places: 오른쪽/왼쪽 팔·손, 오른쪽/왼쪽 다리·발), and with 4
boxes the chest and the back also share a **몸통 (앞·뒤)** region that opens into the two. A region opens into its places, sides spelled out
(오른쪽 목 · 목 앞·목구멍 · 왼쪽 목 · 뒷목 …, his right first when facing him), split evenly into the boxes and narrowed
down like the letters, with the side strip shown above them. Then ② how much and ③ what kind (pain or discomfort) as before; ◀ 아니요, 다시
in step ② comes back to the same boxes. The sentences are the same as on the usual pages. Turn it off in Settings →
아픔·불편 판 (짚어 주기·묶음: 큰 칸으로 고르기) to keep the body-shaped pages; without helper mode or groups they are always used.

## Pointing for him (helper mode, Settings → 짚어 주기)

For when he can only squeeze a hand or nod. A helper slides a finger slowly across the letters; when he signals at
the right one, the helper lifts the finger and that key is chosen. **한 번에 켜기 (Try it)** turns on all of this at
once; it also sets the keyboard to big letters, chooses a key on lift (a hold time over 0.2 s is turned off), and turns scanning off,
since those get in the way of pointing. **원래대로 (Back to normal)** puts every one of those settings back the way it was.
Turning the phone keeps what was typed, a half-drawn letter, and a running microphone.

- **Sideways screen.** The tabs become a narrow strip on the left and the message a column beside them. The keys get
  the rest, which is most of the screen, and the status bar is hidden (swipe from an edge to see it). Delete, space,
  numbers and speak move to a column on the right, so the letters use the full height. The screen can be upright,
  sideways (either way round), or turn with the phone.
- **Big copy of the key under your finger,** since the finger hides the key. It shows the letter and what the word
  will become if it is chosen (ㄹ after 물 주 → "줄"). It appears just above the finger, or beside it near the top
  of the screen. It can also always sit in the same place, over the message.
- **Say the key under your finger** (optional). The key is read in Korean once the finger rests on it briefly, so he
  can hear it as well as see it. A key that was just chosen is not read out.

- **Groups (묶음), narrowed down** (optional: 글자 고르기 → 묶음). Instead of every letter at once, the letters are
  split into a few big boxes (4, 6 or 8; 6 by default). Point at each box in turn; when he squeezes, lift. That box's
  letters spread over the boxes, and so on until one is left and typed. After a consonant come the vowels, and back.
  The letters stay in the usual order (ㄱㄴㄷ…, ㅏㅑㅓ…) and every box holds about the same number of them (box sizes
  differ by at most one; with 6 boxes, at most 5 in a box), so they are easy to find.
  Suggested words (in the first box, on their own), space and delete are in the boxes too; ? and speak are hidden
  unless **물음표·말하기도 묶음에** is on (also when the box under the message replaces the message buttons). **◀뒤로 (back a step)** undoes a wrong box, and right after a
  letter is typed it takes that letter back and shows the same boxes again;
  **전체 지우기 (clear all)** empties the message and starts again from the consonants (되돌리기, undo, brings the
  message back). The big copy, saying the pointed box, and scanning all work on the boxes as well.
  Boxes can be 4, 5, 6 or 8. Sideways, **왼쪽 아래도 묶음 칸으로** gives the panel's lower part (the English line
  and the message buttons) to the last box, so 5 boxes are 4 beside the message and 1 under it.
- **No English** (optional, Settings → 화면): hides the small English under keys and phrases, keeping only Korean.

Letters keep their size when the app is left and opened again: key labels are sized once for each key's size and
font, instead of being re-measured every time the app comes back.

## Look to choose (camera test, Settings → 눈으로 고르기)

For when pointing is too hard. The front camera follows where he looks, and the screen is split into a few **huge
boxes** (2 by default: left and right). The box he looks at lights up with a thick yellow frame. When he squeezes
your hand, press **✓**, and that box opens into smaller groups, until one letter is left and is typed. After a
consonant the board turns to vowels, and back again, just like the big keyboard. Suggested words, space, delete, ?,
and speak are on the board too.

- **Confirm without touching the phone:** a Bluetooth switch, or a cheap Bluetooth camera-shutter remote (it sends
  volume up), or the phone's volume buttons: up = ✓, down = back. Tapping a box also opens it.
- **Calibration first (about a minute):** each box turns yellow in turn. Have him look at it and press ✓; about a
  second of his gaze is recorded. It goes round twice, then shows how well his looks can be told apart. Above 90 %
  is good. If it is low, use fewer boxes, light his face, or move the phone straight in front of his eyes.
- **Boxes:** 2 is the most reliable but takes the most steps (about 5 per letter). 3, 4 or 6 boxes need fewer steps
  (about 4, 3 and 3) but need steadier gaze. Common letters (ㅇ, ㄱ, ㅏ…) take fewer steps than rare ones.
- **Set-up:** the phone sideways on a stand about an arm's length away, straight in front of his face, with his
  face upright to the camera and lit from the front. If he or the phone moves, the Recalibrate button turns yellow.
- The calibration is kept until the app is closed. Look mode stays the same way round while it is open.
- Everything runs on the phone (MediaPipe face landmarks, Apache 2.0). Camera pictures are never saved or sent.
  This is a test: phone-camera gaze is much rougher than a dedicated eye tracker.

## 입모양 · Lips (camera; the 입모양 button with the tabs)

He has a tracheostomy: he can move his lips and mouth words, but makes no sound. **입모양** (mouth shape) helps you
read what he mouths. The button sits with the tabs (down the side when sideways, along the bottom when upright); it
can be hidden in Settings → 입모양. The screen has three parts, chosen along its top:

- **보기 · Watch (the most reliable part).** The front camera finds his face and shows **only his mouth**, cropped,
  steady and as large as the screen allows, so you can read his lips more easily than by leaning over the bed. **▶ 다시
  보기 · Replay** plays the last 6 seconds again, slowly (¼×, ½× or 1×), over and over until you press **● 실시간 ·
  Live**. **❚❚ 멈춤 · Pause** holds one picture; **◀ 한 장 / 한 장 ▶** step one picture at a time. **좌우 반전** shows
  the picture as in a mirror (the default) or as others see him. If his face is not seen, the whole camera view is
  shown with "얼굴이 보이게 태블릿을 맞춰 주세요", so you can aim the tablet.
- **가르치기 · Teach (experimental).** Teach it a few phrases *he* wants to say. Press **+ 문장 고르기**, pick one of
  the frequent phrases or 내 문장, or type a new one (Korean and English). Press **● 녹화 · Record** and have him mouth
  it: the take starts when his mouth moves and ends by itself when his mouth has been still for about a second (or press
  **■ 멈춤**). A bar shows how much his mouth is moving. A take that is too short is refused with a hint. Record each
  phrase **2–3 times** (up to 5 are kept; tap a take, or 삭제 for a whole phrase, to delete it: it asks first, and a deleted take can't be brought back). **정확도 확인 · Check accuracy** tests each take
  against all the others and says "n개 중 m개 맞음", so you know how far to trust it.
- **읽기 · Read (experimental).** Once at least two phrases are taught, he mouths one; when his mouth stops, the three
  closest taught phrases appear as big keys, each with **확실 / 아마 / 글쎄** (sure / maybe / not sure). It says 확실 only when the guess is well ahead of the
  others and about as close as his own takes of that phrase are to each other, so never while each phrase has only one
  take (then it suggests recording more). Choosing one
  makes it the message, like choosing a frequent phrase (되돌리기 brings the old message back; it is spoken at once only
  if phrases are spoken at once in Settings). **↻ 다시** tries again.

**What it can and cannot do.** It does **not** read arbitrary Korean from his lips: no lip-reading model for Korean
runs on a tablet, and video must not leave the ICU. Reading only ever chooses among the phrases taught to it, by
comparing the movement of his mouth (MediaPipe's mouth shape scores and lip sizes, measured relative to his eyes) with
the taught takes (dynamic time warping, nearest take). It works best with a few phrases that look clearly different
on the lips, taught in the same position and light he will be in, and re-taught if he changes (swelling, a new tube
tie, dentures). Treat a guess as a suggestion to check with him (네 / 아니요), never as his answer. The mouth view, for
you to read, is the part to rely on.

**Privacy.** Everything runs on the tablet. Pictures are kept in memory only, for the last 6 seconds, and are never
saved or sent. For taught phrases only numbers describing the mouth's movement are saved (a few kilobytes a take);
they are included in the backup. The camera is released when the screen is closed or the app goes to the background.

## Made for weak fingers (Settings → 누르기 / 스캔)

- **The whole keyboard is the target.** There are no dead gaps: a touch between keys goes to the nearest one.
- **Slide to fix (default).** The key under the finger lights up and is chosen when the finger *lifts*, so a finger
  that lands on the wrong key can slide to the right one first.
- **Hold time** (0.1–1.5 s): the shortest press that counts, for fingers that brush or bump keys. A bar fills on the
  key under the finger. With *lifts* (the default) the key is chosen when the finger lifts, but only if it has been on
  that key at least the hold time; a quicker touch, or sliding onto a key and lifting at once, does nothing (slide to
  fix still works: rest on the right key until its bar fills, then lift). With *touches* the key is chosen once the bar
  is full. Helper mode keeps a hold time of 0.2 s or less.
- **Two touches at once are ignored (on by default).** While two places touch the screen (a finger on a key and a
  knuckle on the message, say), no key is chosen: a second touch cancels the press under way, and a press that starts
  while another touch is down is ignored until everything has lifted. A small note, 두 군데가 닿았어요 · Two touches,
  shows for a moment. On the 쓰기 pad the stroke being drawn is dropped. With *touches*, a key waits 0.09 s before
  choosing, so a knuckle landing just after the finger is caught too. Scanning is not affected.
- **Small buttons respond at once (on by default).** The caregiver's buttons (the tabs down the left or along the
  bottom, the message panel's 되돌리기 고치기 새로 저장 보여주기 말하기, and 처음 설정 눈 on the 쓰기 page) ignore the
  hold time; the big keys he presses always follow it. The two-touch check and the tremor filter apply to both, so a
  knuckle landing on 새로 or 말하기 while a finger is on a key does nothing.
- **Tremor filter.** Touches within 0.35 s (adjustable) of a chosen key are ignored, so a shake doesn't type twice.
- **Scanning,** for when pointing is too hard. Rows, then keys, light up in turn and *any touch anywhere* picks the
  lit one. Step mode moves the light with a swipe and picks with a tap. A Bluetooth button switch (paired as a
  keyboard, sending Space or Enter) or the volume buttons can be the signal. While scanning, a last row is added to every grid: 화면 ▶ (next screen), 되돌리기, 새로
and 도와주세요, so he can move around the whole app with one switch.
- Optional: letters read aloud in Korean as they're picked, vibration, bigger message text, dark screen,
  screen kept on, and the back gesture never closes the app by accident.

Phrases can be added, edited, reordered and deleted in Settings → 문장 관리, including "My phrases" saved from the panel.
Staff language defaults to English and can be any of ML Kit's 50+ languages.

## Tablets (Pixel Tablet)

The same app fits a tablet, sideways in its dock or upright. On a tablet the message, the English under it and the
buttons beside it are bigger (read from the bed or across the room), and settings keep to a readable column in the
middle. Android 16 and later decide which way round a tablet's screen is, not the app, so the screen setting has no
effect there and look mode starts whichever way the tablet is.

## First run

1. Open **설정 (Settings) → 언어팩 받기 (Download)** once on Wi-Fi or mobile data: Korean↔English translation
   (about 30 MB) and Korean handwriting (about 20 MB). After that it works offline. (It also tries quietly on Wi-Fi at start.)
2. Check that **Korean voice** and **English voice** show ✓. If not, tap **목소리 설정 (Voices)** and install them
   in Google's speech settings.
3. Choose the keyboard and touch settings that suit his hand.

This app does not replace a medical interpreter for consent, diagnosis or other important conversations.

## Backup (Settings → 백업)

**백업 · Back up** saves everything to one file: the frequent phrases as you have edited them, his saved lines,
내 문장, the phrases taught to 입모양, history and settings. Keep it somewhere safe, such as Google Drive or Downloads. **복원 · Restore** reads such
a file back. It first shows how many phrases and lines the file holds and asks before replacing anything. A file that
isn't a Malpan backup is refused and nothing changes.

Installing a new version of the app keeps everything. A backup only matters if the app ever has to be uninstalled,
for example if a new build is signed with a different key and Android refuses to install it over the old one.

## Build

```bash
./gradlew :app:assembleRelease      # app/build/outputs/apk/release/app-release.apk (sideload; signed with the debug key)
./gradlew :app:testDebugUnitTest    # Hangul engine, 천지인, translation, view model, screenshots
./gradlew :app:recordRoborazziDebug # screenshots of every screen at Pixel 6 Pro size into app/build/shots/
```

To install: copy the APK to the phone and open it (allow "install unknown apps" for the file manager), or
`adb install app/build/outputs/apk/release/app-release.apk`.

Same toolchain as `../hit-stay` (Kotlin, Jetpack Compose, Android 8.0+). Libraries: Google ML Kit Translation and
Digital Ink Recognition (free, on-device), Android TextToSpeech and SpeechRecognizer.
