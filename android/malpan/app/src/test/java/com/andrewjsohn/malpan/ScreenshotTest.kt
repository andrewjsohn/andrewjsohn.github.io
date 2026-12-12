package com.andrewjsohn.malpan

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.CompositionLocalProvider
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.hangul.Message
import com.andrewjsohn.malpan.ui.InkUi
import com.andrewjsohn.malpan.ui.JamoPage
import com.andrewjsohn.malpan.ui.ListenUi
import com.andrewjsohn.malpan.ui.PacksUi
import com.andrewjsohn.malpan.ui.PainUi
import com.andrewjsohn.malpan.ui.TranslationUi
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyStyle
import com.andrewjsohn.malpan.ui.components.LocalScanNav
import com.andrewjsohn.malpan.ui.screens.CheonjiinKeyboard
import com.andrewjsohn.malpan.ui.screens.DrawScreen
import com.andrewjsohn.malpan.ui.screens.DrawActions
import com.andrewjsohn.malpan.ui.screens.EditActions
import com.andrewjsohn.malpan.ui.screens.EditScreen
import com.andrewjsohn.malpan.ui.screens.JamoKeyboard
import com.andrewjsohn.malpan.ui.screens.KeyboardActions
import com.andrewjsohn.malpan.ui.screens.ListenActions
import com.andrewjsohn.malpan.ui.screens.ListenScreen
import com.andrewjsohn.malpan.ui.screens.MessagePanel
import com.andrewjsohn.malpan.ui.screens.PainActions
import com.andrewjsohn.malpan.ui.screens.PainBoard
import com.andrewjsohn.malpan.ui.screens.PanelActions
import com.andrewjsohn.malpan.ui.screens.PhraseActions
import com.andrewjsohn.malpan.ui.screens.PhraseBoard
import com.andrewjsohn.malpan.ui.screens.SettingsActions
import com.andrewjsohn.malpan.ui.screens.SettingsScreen
import com.andrewjsohn.malpan.ui.screens.ShowActions
import com.andrewjsohn.malpan.ui.screens.ShowScreen
import com.andrewjsohn.malpan.ui.theme.LocalPalette
import com.andrewjsohn.malpan.ui.theme.MalpanTheme
import com.andrewjsohn.malpan.data.Category
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Draws each screen at Pixel 6 Pro size (411 × 891 dp) into build/shots/ for a visual check. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxxhdpi")
class ScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private val typing = com.andrewjsohn.malpan.hangul.Cheonjiin.let {
        "ㅁㅜㄹ ㅈㅜㅅㅔ".fold(Message()) { m, c -> if (c == ' ') m.insert(" ") else m.typeJamo(c) }
    }

    private fun shot(name: String, dark: Boolean = false, content: @Composable () -> Unit) {
        rule.mainClock.autoAdvance = false
        rule.setContent { MalpanTheme(dark) { Box(Modifier.fillMaxSize().background(LocalPalette.current.bg)) { content() } } }
        rule.mainClock.advanceTimeBy(500)
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    @Composable
    private fun Frame(message: Message = typing, translation: TranslationUi = TranslationUi("Please give me water", TranslationUi.State.DONE), body: @Composable (Modifier) -> Unit) {
        Column(Modifier.fillMaxSize().padding(top = 28.dp)) {
            MessagePanel(message, translation, canUndo = true, scale = 1f, staffLanguageName = "EN", actions = PanelActions())
            Box(Modifier.weight(1f).fillMaxWidth().padding(8.dp)) { body(Modifier.fillMaxSize()) }
            Box(Modifier.fillMaxWidth().height(74.dp + 24.dp).background(LocalPalette.current.panel))
        }
    }

    @Test fun cheonjiin() = shot("01-cheonjiin") {
        Frame { CheonjiinKeyboard(listOf("주세요", "주사"), cycleOpen = false, numbers = false, access = Access(), actions = KeyboardActions(), modifier = it) }
    }

    @Test fun cheonjiinCycleOpenDark() = shot("02-cheonjiin-dark", dark = true) {
        Frame(message = Message("각").let { com.andrewjsohn.malpan.hangul.Cheonjiin.consonant(Message("가"), 0) }) {
            CheonjiinKeyboard(emptyList(), cycleOpen = true, numbers = false, access = Access(), actions = KeyboardActions(), modifier = it)
        }
    }

    @Test fun bigLetters() = shot("03-big-consonants") {
        Frame { JamoKeyboard(JamoPage.CONSONANTS, emptyList(), Access(), KeyboardActions(), it) }
    }

    @Test fun bigVowels() = shot("04-big-vowels") {
        Frame { JamoKeyboard(JamoPage.VOWELS, listOf("물", "무서워요"), Access(), KeyboardActions(), it) }
    }

    @Test fun phraseTopics() = shot("05-phrase-topics") {
        Frame(Message(), TranslationUi()) {
            PhraseBoard(DefaultPhrases.categories, Category("recent", "최근", "Recent", emptyList()), null, emptyList(), 0, Access(), PhraseActions(), it)
        }
    }

    @Test fun phrasePage() = shot("06-phrase-needs") {
        val needs = DefaultPhrases.categories.first { it.id == "needs" }
        Frame(Message("화장실 가고 싶어요"), TranslationUi("I need to use the toilet.", TranslationUi.State.DONE)) {
            PhraseBoard(DefaultPhrases.categories, Category("recent", "최근", "Recent", emptyList()), "needs", needs.phrases, 1, Access(), PhraseActions(), it)
        }
    }

    @Test fun painLevel() = shot("07-pain-level") {
        Frame(Message("가슴이 아파요."), TranslationUi("My chest hurts.", TranslationUi.State.DONE)) {
            PainBoard(PainUi(step = 1, where = Pain.Where.Body(Pain.Place(Pain.Spot.CHEST)), level = 7), Access(), PainActions(), it)
        }
    }

    @Test fun painWhere() = shot("08-pain-where") {
        Frame(Message(), TranslationUi()) { PainBoard(PainUi(step = 0, where = Pain.Where.Body(Pain.Place(Pain.Spot.CHEST))), Access(), PainActions(), it) }
    }

    @Test fun draw() = shot("09-draw") {
        Frame { DrawScreen(InkUi(listOf("물", "몰", "뭘")), true, 900, Access(), DrawActions(), it) }
    }

    @Test fun scanning() = shot("10-scanning") {
        val nav = listOf(
            Key("nav:next", "화면 ▶", "next screen", style = KeyStyle.SELECTED, maxSp = 30) {},
            Key("nav:undo", "되돌리기", "undo", style = KeyStyle.ACTION, maxSp = 26) {},
            Key("nav:clear", "새로", "clear", style = KeyStyle.ACTION, maxSp = 30) {},
            Key("nav:help", "도와주세요", "Help!", color = androidx.compose.ui.graphics.Color(0xFFFFC400), maxSp = 26) {},
        )
        CompositionLocalProvider(LocalScanNav provides nav) {
            Frame { CheonjiinKeyboard(emptyList(), false, false, Access(scan = ScanMode.AUTO), KeyboardActions(), it) }
        }
    }

    @Test fun listen() = shot("11-listen") {
        Frame(Message(), TranslationUi()) {
            ListenScreen(ListenUi(heard = "Are you in pain?", korean = "아프세요?"), "en", "English", DefaultPhrases.staffQuestions, ListenActions(), it)
        }
    }

    @Test fun edit() = shot("12-edit") {
        EditScreen("물 좀 빨리 주세요", TranslationUi("Please give me water quickly", TranslationUi.State.DONE), true, false, EditActions())
    }

    @Test fun show() = shot("13-show") {
        ShowScreen("화장실 가고 싶어요", "I need to use the toilet.", "English", ShowActions())
    }

    @Test fun settings() = shot("14-settings") {
        SettingsScreen(Settings(), PacksUi(translation = true, handwriting = false), true, true, listOf("en" to "English"), SettingsActions())
    }

    @Test fun needsPack() = shot("15-needs-pack") {
        Frame(translation = TranslationUi("", TranslationUi.State.NEEDS_PACK)) {
            DrawScreen(InkUi(), false, 900, Access(), DrawActions(), it)
        }
    }
}
