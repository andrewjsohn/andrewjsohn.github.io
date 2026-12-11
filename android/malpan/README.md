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
| **글자** (letters) | patient | Two Hangul keyboards. **천지인**: the 12-key Korean phone keypad (ㅣ ㆍ ㅡ make every vowel; press a consonant key again for ㅋ ㄲ…), so each key is about 2.8 × 2 cm. **큰 글자** (big letters): one key per letter, with consonant and vowel pages that flip automatically. Word suggestions appear as big keys after a letter or two (갑 → 가방), learning his own words. |
| **쓰기** (write) | patient | Draw Korean letters with a finger; the phone reads them (Google ML Kit, on the device) and shows its best guesses as big keys. 한 획 지우기 takes back the last stroke. |
| **문장** (phrases) | patient | Huge **네 / 아니요** (yes / no) keys, a yellow **도와주세요! (Help!)** key that sounds an alarm and says "Please help me!" in English and Korean, and topics: needs, symptoms, feelings, questions, family, my phrases, recent. Five phrases a page with no scrolling. A tapped phrase is spoken in English straight away, using English written by hand (not machine-translated). |
| **통증** (pain) | patient | Three taps: where (16 body parts) → how much (0–10, coloured) → what kind (stabbing, burning…). Builds "가슴이 아파요. 통증은 10점 중 7점이에요." / "My chest hurts. My pain is 7 out of 10." |
| **듣기** (listen) | staff | Staff tap the microphone and speak English (or type); he reads it in big Korean. 18 common staff questions ("Are you in pain?", "Squeeze my hand") have hand-written Korean and are read out in Korean. Can also listen to Korean, to show family speech as big text. Big 네 / 아니요 / 모르겠어요 / 다시 말해 주세요 keys let him answer right there. |

**The message panel** (always at the top) shows the Korean as he writes it, with the syllable still being built
underlined in blue and the English under it. Its buttons:
되돌리기 (undo, every step), 고치기 (edit), 새로 (clear), 저장 (save to My phrases), 보여주기 (full screen, can be
turned upside down for someone across the bed) and **말하기** (speak). Tapping the message opens the **edit screen**:
every word is a big button. Tap one, then delete it, move it earlier or later, or retype it. A helper can also edit
freely with the phone's own keyboard, with undo and redo. **여기에 쓰기** (write here) puts the cursor after the chosen
word, so the next letters he types go in the middle of the message; **끝으로 가기** (go to end) returns to the end.
If a translation pack is missing for part of the message, 말하기 says the English it has, then "The rest is in
Korean" and reads the rest in Korean.

## Pointing for him (helper mode, Settings → 짚어 주기)

For when he can only squeeze a hand or nod. A helper slides a finger slowly across the letters; when he signals at
the right one, the helper lifts the finger and that key is chosen. **한 번에 켜기 (Try it)** turns on all of this at
once; it also sets the keyboard to big letters, chooses a key on lift with no hold time, and turns scanning off,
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
  The letters always stay in the usual order (ㄱㄴㄷ…, ㅏㅑㅓ…) so they are easy to find; only where one box ends and
  the next begins is chosen, to need the fewest presses for everyday Korean (see below). With 6 boxes, ㄱ ㄴ ㅇ and
  ㅏ ㅡ ㅣ have a box of their own (one press), as does turning back to the consonants after a 받침.
  Suggested words, space, delete, ? and speak are in the boxes too. **◀뒤로 (back a step)** undoes a wrong box, and right after a
  letter is typed it takes that letter back and shows the same boxes again;
  **전체 지우기 (clear all)** empties the message and starts again from the consonants (되돌리기, undo, brings the
  message back). The big copy, saying the pointed box, and scanning all work on the boxes as well.
  Boxes can be 4, 5, 6 or 8. Sideways, **왼쪽 아래도 묶음 칸으로** gives the panel's lower part (the English line
  and the message buttons) to the last box, so 5 boxes are 4 beside the message and 1 under it.
- **How the boxes are cut.** Each box's cuts are the best possible ones that keep the letters in order: the app
  works out, for every way of cutting, the average presses per letter weighted by how often each letter is used,
  and takes the least (an exact search, checked in the tests against trying every cut). How often each letter and
  action is used was measured by simulating typing everyday conversational Korean (question-and-answer sets and the
  app's own phrases); it agrees with published Korean letter counts (ㅇ by far the commonest consonant, then ㄴ ㄱ ㄹ;
  ㅏ ㅣ ㅓ the commonest vowels). Compared with the earlier equal-share boxes, where every letter took 2 presses with
  6 boxes, this needs about 19 % fewer presses for the same messages (4 boxes: about 10 %, 8 boxes: about 23 %). No
  letter is ever more than 4 presses away (with 4 or more boxes). ?, ⌫, space, speak and turning the page come after
  the letters, in that order, on both pages.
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

## Made for weak fingers (Settings → 누르기 / 스캔)

- **The whole keyboard is the target.** There are no dead gaps: a touch between keys goes to the nearest one.
- **Slide to fix (default).** The key under the finger lights up and is chosen when the finger *lifts*, so a finger
  that lands on the wrong key can slide to the right one first.
- **Hold time** (0.3–1.5 s). A key counts only after the finger rests on it (a bar fills), for fingers that brush keys.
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
