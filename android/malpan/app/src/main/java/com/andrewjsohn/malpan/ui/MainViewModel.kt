package com.andrewjsohn.malpan.ui

import android.app.Application
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.andrewjsohn.malpan.data.AppData
import com.andrewjsohn.malpan.data.Category
import com.andrewjsohn.malpan.data.DefaultPhrases
import com.andrewjsohn.malpan.data.HandwritingReader
import com.andrewjsohn.malpan.data.MachineTranslator
import com.andrewjsohn.malpan.data.MessageTranslator
import com.andrewjsohn.malpan.data.MlKitHandwriting
import com.andrewjsohn.malpan.data.MlKitTranslator
import com.andrewjsohn.malpan.data.Pain
import com.andrewjsohn.malpan.data.Phrase
import com.andrewjsohn.malpan.data.Predictor
import com.andrewjsohn.malpan.data.Settings
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.data.Stroke
import com.andrewjsohn.malpan.hangul.Cheonjiin
import com.andrewjsohn.malpan.hangul.Message
import com.andrewjsohn.malpan.speech.Speaker
import kotlinx.coroutines.Job
import kotlinx.coroutines.delay
import com.andrewjsohn.malpan.gaze.GazeModel
import com.andrewjsohn.malpan.gaze.LookItem
import com.andrewjsohn.malpan.gaze.LookNav
import com.andrewjsohn.malpan.gaze.LookPage
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import java.util.Locale

/**
 * The screens. [HOME] (처음) is the landing board: frequent phrases, spelling, or where it hurts or is uncomfortable. [QUICK] is the
 * frequent phrases in big boxes (reached from [HOME], not a tab of its own).
 */
enum class Tab { HOME, LETTERS, DRAW, PHRASES, PAIN, LISTEN, QUICK }
enum class Overlay { NONE, EDIT, SHOW, SETTINGS, PHRASES_MANAGER, LOOK }

/** The helper's buttons in look mode: ✓ (a switch, volume up, or the on-screen button) and back (volume down). */
enum class LookSignal { CONFIRM, BACK }

/** Pages of the big-letter keyboard. */
enum class JamoPage { CONSONANTS, DOUBLES, VOWELS, MORE_VOWELS, NUMBERS }

/** What staff will read and hear for the current message. */
data class TranslationUi(
    val text: String = "",
    val state: State = State.EMPTY,
    /** The Korean this translation belongs to. */
    val source: String = "",
    /** Korean sentences left untranslated (no language pack). */
    val missing: List<String> = emptyList(),
) {
    enum class State { EMPTY, WORKING, DONE, PARTIAL, NEEDS_PACK }
}

/** Pages of the pain board's first step (where). */
enum class PainPage { FRONT, LOWER, BACK, HEAD, DEVICES, DEVICES2, DEVICE_SIDE }

data class PainUi(
    val step: Int = 0,
    val where: Pain.Where? = null,
    val level: Int? = null,
    val kind: Pain.Kind? = null,
    val page: PainPage = PainPage.FRONT,
    /** A sided tube or line picked on the lines page, waiting for its side. */
    val pickDevice: Pain.DeviceKind? = null,
    /** Step ③ for a tube or line: show the ordinary pain words instead of the tube words. */
    val bodyKinds: Boolean = false,
    /** Step ③: show the discomfort words (불편해요, 가려워요…) instead of the pain words. */
    val discomfort: Boolean = false,
    /** The chosen line was just saved as one of his own (the read-back says so, and where to remove it). */
    val justSaved: Boolean = false,
)

data class InkUi(val candidates: List<String> = emptyList(), val reading: Boolean = false)

data class ListenUi(
    val listening: Boolean = false,
    val heard: String = "",
    val korean: String = "",
    val error: String = "",
    /** Language being listened to: staff language, or "ko" for family speaking Korean. */
    val language: String = "en",
)

/** Language packs on the phone, for Settings and the first-run banner. */
data class PacksUi(
    val translation: Boolean? = null,
    val handwriting: Boolean? = null,
    val downloading: Boolean = false,
    val failed: Boolean = false,
)

/** Something the UI must do: speak, buzz. Speech goes through [Voice] so tests can listen in. */
interface Voice {
    fun speak(text: String, locale: Locale) = speakAll(listOf(text to locale))
    /** Speaks several pieces one after another, each in its own language. */
    fun speakAll(parts: List<Pair<String, Locale>>)
    fun alarm() {}
    fun shutdown() {}
    fun stop()
    fun setRate(rate: Float)
    fun hasVoice(locale: Locale): Boolean
}

class SpeakerVoice(private val speaker: Speaker) : Voice {
    override fun speakAll(parts: List<Pair<String, Locale>>) = speaker.speakAll(parts)
    override fun alarm() = speaker.alarm()
    override fun shutdown() = speaker.shutdown()
    override fun stop() = speaker.stop()
    override fun setRate(rate: Float) = speaker.setRate(rate)
    override fun hasVoice(locale: Locale) = speaker.hasVoice(locale)
}

class MainViewModel(
    app: Application,
    private val store: Store,
    private val voice: Voice,
    machine: MachineTranslator,
    private val handwriting: HandwritingReader,
) : AndroidViewModel(app) {

    /** Production wiring; tests use the main constructor with fakes. */
    constructor(app: Application) : this(app, Store(app), SpeakerVoice(Speaker(app)), MlKitTranslator(), MlKitHandwriting())

    private val machineTranslator = machine
    private val translator = MessageTranslator(machine)
    private val predictor = Predictor()

    private val _data = MutableStateFlow(store.loadBlocking().let(::migrate))
    val data: StateFlow<AppData> = _data.asStateFlow()
    val settings: Settings get() = _data.value.settings

    private val _message = MutableStateFlow(Message())
    val message: StateFlow<Message> = _message.asStateFlow()
    private val undoStack = ArrayDeque<Message>()
    private val redoStack = ArrayDeque<Message>()
    private val _canUndo = MutableStateFlow(false)
    val canUndo: StateFlow<Boolean> = _canUndo.asStateFlow()
    private val _canRedo = MutableStateFlow(false)
    val canRedo: StateFlow<Boolean> = _canRedo.asStateFlow()

    private val _translation = MutableStateFlow(TranslationUi())
    val translation: StateFlow<TranslationUi> = _translation.asStateFlow()

    private val _suggestions = MutableStateFlow<List<String>>(emptyList())
    val suggestions: StateFlow<List<String>> = _suggestions.asStateFlow()

    private val _tab = MutableStateFlow(if (settings.startOnHome) Tab.HOME else Tab.LETTERS)
    val tab: StateFlow<Tab> = _tab.asStateFlow()
    private val _overlay = MutableStateFlow(Overlay.NONE)
    val overlay: StateFlow<Overlay> = _overlay.asStateFlow()

    private val _jamoPage = MutableStateFlow(JamoPage.CONSONANTS)
    val jamoPage: StateFlow<JamoPage> = _jamoPage.asStateFlow()
    private val _cjNumbers = MutableStateFlow(false)
    val cjNumbers: StateFlow<Boolean> = _cjNumbers.asStateFlow()

    /** Phrase board: null shows the topic list. */
    private val _category = MutableStateFlow<String?>(null)
    val category: StateFlow<String?> = _category.asStateFlow()
    private val _phrasePage = MutableStateFlow(0)
    val phrasePage: StateFlow<Int> = _phrasePage.asStateFlow()

    private val _pain = MutableStateFlow(PainUi())
    val pain: StateFlow<PainUi> = _pain.asStateFlow()

    private val _ink = MutableStateFlow(InkUi())
    val ink: StateFlow<InkUi> = _ink.asStateFlow()

    private val _listen = MutableStateFlow(ListenUi(language = settings.staffLanguage))
    val listen: StateFlow<ListenUi> = _listen.asStateFlow()

    private val _packs = MutableStateFlow(PacksUi())
    val packs: StateFlow<PacksUi> = _packs.asStateFlow()

    /** A press of a Bluetooth/USB switch (or volume key), for scanning. */
    private val _signals = MutableSharedFlow<Unit>(extraBufferCapacity = 4)
    val signals: SharedFlow<Unit> = _signals

    private val _lookSignals = MutableSharedFlow<LookSignal>(extraBufferCapacity = 4)
    val lookSignals: SharedFlow<LookSignal> = _lookSignals

    /**
     * Look-mode calibrations made since the app started, by number of boxes and screen rotation. Kept only in memory:
     * from one day to the next he lies differently, so it is done again.
     */
    val lookModels = HashMap<String, GazeModel>()

    /**
     * Where the group keyboard is: which page (consonants or vowels) and which group has been opened. Kept here so
     * it survives switching screens and turning the phone.
     */
    val groupNav = LookNav(settings.groupBoxes, even = true).also {
        it.setExtras(settings.groupAskSpeak, settings.groupAskSpeak)
        it.show(LookPage.CONSONANTS, emptyList())
    }

    /** The 자주 쓰는 말 (frequent phrases) board: the family's list split evenly into the big boxes, narrowed box by box. */
    val quickNav = LookNav(settings.groupBoxes, even = true).also { it.showItems(quickItems(settings.quickPhrases)) }

    /** The pain board's "where" in big boxes ([Settings.painBig]): regions, then their places. */
    val painNav = LookNav(settings.groupBoxes, even = true).also { it.showItems(painRegions(settings)) }

    /** Hand-written English for the message, when it came from a phrase or the pain screen. */
    private var knownEnglish: Pair<String, String>? = null
    private var translateJob: Job? = null
    private var saveJob: Job? = null
    private var lastKey: String? = null
    /** The pain report last put in the message, so the pain board only replaces its own text. */
    private var lastPainKo: String? = null
    private var painPrefix: String = ""
    private var recentSnapshot: List<Phrase> = emptyList()
    private var inkJob: Job? = null
    private var downloadJob: Job? = null

    init {
        voice.setRate(settings.speechRate)
        refreshPhraseIndex()
        downloadJob = viewModelScope.launch { refreshPacks(); downloadPacks(wifiOnly = true, quiet = true) }
    }

    // ---------------------------------------------------------------- message editing

    private fun change(key: String? = null, f: (Message) -> Message) {
        val before = _message.value
        val after = f(before)
        lastKey = key
        if (after == before) return
        undoStack.addLast(before)
        if (undoStack.size > 300) undoStack.removeFirst()
        redoStack.clear()
        setMessage(after)
    }

    private fun setMessage(m: Message) {
        _message.value = m
        if (lastPainKo != null && m.display.trim() != lastPainKo) { lastPainKo = null; _pain.value = PainUi(); painNav.top() }
        _canUndo.value = undoStack.isNotEmpty()
        _canRedo.value = redoStack.isNotEmpty()
        _suggestions.value = predictor.suggest(m.lastWord)
        // The group keyboard starts again from the top with the new words; only its own last pick can be taken back.
        groupNav.show(groupNav.page, _suggestions.value)
        if (m !== groupPick?.after) groupPick = null
        if (m !== quickPick?.after) quickPick = null
        scheduleTranslation()
    }

    fun typeJamo(c: Char) {
        change { it.typeJamo(c) }
        if (settings.autoFlip) {
            val page = _jamoPage.value
            _jamoPage.value = when {
                page == JamoPage.CONSONANTS || page == JamoPage.DOUBLES -> if (c in 'ㄱ'..'ㅎ') JamoPage.VOWELS else page
                page == JamoPage.VOWELS || page == JamoPage.MORE_VOWELS -> if (c in 'ㅏ'..'ㅣ') JamoPage.CONSONANTS else page
                else -> page
            }
        }
        speakKey(c.toString())
    }

    fun cjStroke(s: Char) { change { Cheonjiin.stroke(it, s) }; speakKey(null) }

    fun cjConsonant(key: Int) { change("cj$key") { Cheonjiin.consonant(it, key) }; speakKey(null) }

    /** 천지인 space key: ends a consonant cycle first, then types a space. */
    fun cjSpace() {
        if (_message.value.cycleOpen) change { Cheonjiin.next(it) } else space()
    }

    fun space() = change { m -> if (m.display.isEmpty() || m.display.endsWith(" ")) m.commit() else m.insert(" ") }

    /** The . ? ! , key: pressing it again changes the mark just typed. */
    fun punctuation() {
        val marks = ".?!,"
        val m = _message.value
        if (lastKey == "punct" && m.tokens.isEmpty() && m.text.isNotEmpty() && m.text.last() in marks) {
            val next = marks[(marks.indexOf(m.text.last()) + 1) % marks.length]
            change("punct") { Message(it.text.dropLast(1) + next) }
        } else {
            change("punct") { it.insert(".") }
        }
    }

    fun type(s: String) = change { it.insert(s) }

    /** Moves the cursor back to the end of the message (after writing in the middle). */
    fun cursorToEnd() = change { it.cursorToEnd() }

    /** From the edit screen: removes word [index] and puts the cursor there, so the big keys write in its place. */
    fun writeAt(text: String, index: Int) {
        val ranges = com.andrewjsohn.malpan.data.Words.ranges(text)
        val r = ranges.getOrNull(index) ?: return
        val before = text.substring(0, r.first)
        val after = text.substring(r.last + 1)
        change { Message.withCursor(before + after, before.length) }
        _overlay.value = Overlay.NONE
        if (_tab.value != Tab.LETTERS && _tab.value != Tab.DRAW) _tab.value = Tab.LETTERS
    }

    fun backspace() = change { it.backspace() }
    fun deleteWord() = change { it.deleteWord() }
    fun clear() = change { Message() }

    fun undo() {
        val prev = undoStack.removeLastOrNull() ?: return
        redoStack.addLast(_message.value)
        lastKey = null
        setMessage(prev)
    }

    fun redo() {
        val next = redoStack.removeLastOrNull() ?: return
        undoStack.addLast(_message.value)
        lastKey = null
        setMessage(next)
    }

    /** From the edit screen, where a helper can change anything with the phone's own keyboard. */
    fun setText(s: String) = change { Message(s) }

    fun chooseSuggestion(word: String) = change { it.replaceLastWord(word) }

    fun setJamoPage(p: JamoPage) { _jamoPage.value = p }

    // ---------------------------------------------------------------- choosing by groups (group keyboard, look mode)

    /**
     * Does what a chosen board item says, then shows [nav]'s next page from the top: vowels after a consonant and
     * consonants after a vowel (if flipping is on; always in look mode, where [alwaysFlip] is set).
     */
    fun chooseBoardItem(nav: LookNav, item: LookItem, alwaysFlip: Boolean = false) {
        val page = nav.page
        val flip = alwaysFlip || settings.autoFlip
        val next = when (item.kind) {
            LookItem.Kind.CONSONANT -> { typeJamo(item.value[0]); if (flip) LookPage.VOWELS else page }
            LookItem.Kind.VOWEL -> { typeJamo(item.value[0]); if (flip) LookPage.CONSONANTS else page }
            LookItem.Kind.WORD -> { chooseSuggestion(item.value); LookPage.CONSONANTS }
            LookItem.Kind.SPACE -> { space(); LookPage.CONSONANTS }
            LookItem.Kind.QUESTION -> { type("?"); LookPage.CONSONANTS }
            LookItem.Kind.BACKSPACE -> { backspace(); page }
            LookItem.Kind.FLIP -> if (page == LookPage.CONSONANTS) LookPage.VOWELS else LookPage.CONSONANTS
            LookItem.Kind.SPEAK -> { speak(); page }
            LookItem.Kind.PHRASE, LookItem.Kind.PLACE -> page
        }
        nav.show(next, _suggestions.value)
    }

    /** The group keyboard's last pick: where the board was just before it, and the message it made. */
    private class GroupPick(val before: LookNav.Snapshot, val typed: Boolean, val after: Message)
    private var groupPick: GroupPick? = null
        set(v) { field = v; _canTakeBackPick.value = v != null }
    private val _canTakeBackPick = MutableStateFlow(false)

    /** True when "back a step" can take back the last pick (the message is still what that pick made). */
    val canTakeBackPick: StateFlow<Boolean> = _canTakeBackPick.asStateFlow()

    /** Group keyboard: opens group [z], or does what is in it when only one thing is left. */
    fun openGroup(z: Int) {
        val before = groupNav.snapshot()
        val item = groupNav.open(z) ?: return
        val message = _message.value
        chooseBoardItem(groupNav, item)
        // Speaking changes nothing to take back; anything else (even just turning the page) can be taken back.
        if (item.kind != LookItem.Kind.SPEAK) groupPick = GroupPick(before, _message.value !== message, _message.value)
    }

    /**
     * Group keyboard: one step back. Inside a group, back up one level; right after a pick, take the pick back (undo
     * what it typed) and show the boxes as they were just before it, so the right one can be chosen.
     */
    fun groupBack() {
        if (groupNav.back()) return
        val pick = groupPick ?: return goHome()
        groupPick = null
        if (pick.typed && _message.value === pick.after) undo()
        groupNav.restore(pick.before)
    }

    /** Group keyboard: clears the whole message (undo brings it back) and starts again from the consonants. */
    fun groupClearAll() {
        clear()
        groupPick = null
        groupNav.show(LookPage.CONSONANTS, _suggestions.value)
    }
    fun setCjNumbers(on: Boolean) { _cjNumbers.value = on }

    // ---------------------------------------------------------------- 처음 (home) and 자주 쓰는 말 (frequent phrases)

    /** The 처음 board's three boxes, in order. */
    enum class HomeChoice { PHRASES, SPELL, PAIN }

    fun goHome() = setTab(Tab.HOME)

    /** A box on the 처음 board was chosen: each opens its board at the top. */
    fun chooseHome(c: HomeChoice) {
        when (c) {
            HomeChoice.PHRASES -> { quickNav.top(); quickPick = null; setTab(Tab.QUICK) }
            HomeChoice.SPELL -> { if (groupNav.deep) groupNav.top(); setTab(Tab.LETTERS) }
            HomeChoice.PAIN -> {
                _pain.update { it.copy(step = 0, page = PainPage.FRONT, pickDevice = null) }
                painNav.top()
                setTab(Tab.PAIN)
            }
        }
    }

    /** The 처음 board's 전체 지우기: clears the message (undo brings it back). */
    fun homeClearAll() = clear()

    private class QuickPick(val before: LookNav.Snapshot, val typed: Boolean, val after: Message)
    private var quickPick: QuickPick? = null
        set(v) { field = v; _canTakeBackQuick.value = v != null }
    private val _canTakeBackQuick = MutableStateFlow(false)
    val canTakeBackQuick: StateFlow<Boolean> = _canTakeBackQuick.asStateFlow()

    /** Frequent phrases: opens box [z]; a box with one phrase makes it the message, and the board goes to its top. */
    fun openQuick(z: Int) {
        val before = quickNav.snapshot()
        val item = quickNav.open(z) ?: return
        val p = item.data as? Phrase ?: return
        val m = _message.value
        choosePhrase(p)
        quickNav.top()
        // Picking the phrase that is already the message changes nothing, so ◀뒤로 must not undo an earlier edit.
        quickPick = QuickPick(before, _message.value !== m, _message.value)
    }

    /** Frequent phrases' ◀뒤로: up a level; right after a pick, takes it back; at the top, home. */
    fun quickBack() {
        if (quickNav.back()) return
        val pick = quickPick ?: return goHome()
        quickPick = null
        if (pick.typed && _message.value === pick.after) undo()
        quickNav.restore(pick.before)
    }

    fun quickClearAll() {
        clear()
        quickPick = null
        quickNav.top()
    }

    // The family's list of frequent phrases (Settings).
    fun addQuick(p: Phrase) {
        val ko = p.ko.trim()
        if (ko.isEmpty()) return
        updateSettings { s -> if (s.quickPhrases.any { it.ko == ko }) s else s.copy(quickPhrases = s.quickPhrases + p.copy(ko = ko, en = p.en.trim())) }
    }

    fun editQuick(i: Int, p: Phrase) = updateSettings { s ->
        if (i !in s.quickPhrases.indices || p.ko.isBlank()) s
        else s.copy(quickPhrases = s.quickPhrases.toMutableList().also { it[i] = p.copy(ko = p.ko.trim(), en = p.en.trim()) })
    }

    fun deleteQuick(i: Int) = updateSettings { s -> s.copy(quickPhrases = s.quickPhrases.filterIndexed { j, _ -> j != i }) }

    fun moveQuick(i: Int, by: Int) = updateSettings { s ->
        val l = s.quickPhrases.toMutableList()
        val j = i + by
        if (i !in l.indices || j !in l.indices) s else s.copy(quickPhrases = l.apply { add(j, removeAt(i)) })
    }

    fun resetQuick() = updateSettings { it.copy(quickPhrases = DefaultPhrases.quick) }

    /** Adds the message as it is now to the frequent phrases (with its English, if translated). */
    fun addMessageToQuick() {
        val ko = _message.value.display.trim()
        if (ko.isEmpty()) return
        addQuick(Phrase(ko, currentEnglish()))
    }

    private fun currentEnglish(): String =
        _translation.value.takeIf { it.state == TranslationUi.State.DONE && settings.staffLanguage == "en" && it.source == _message.value.display.trim() }?.text.orEmpty()

    // ---------------------------------------------------------------- pain "where" in big boxes

    /** Pain, big boxes: opens box [z]. A region opens into its places; a place goes on to how much. */
    fun openPainBox(z: Int) {
        val item = painNav.open(z) ?: return
        when (val b = item.data) {
            is PainBig.Box.Region -> painNav.enter(b.children)
            is PainBig.Box.Place -> painWhere(b.where, toggle = false)
            PainBig.Box.AllLines -> painPage(PainPage.DEVICES)
            else -> {}
        }
    }

    /** Pain, big boxes: ◀뒤로 goes up a level; at the top, home. */
    fun painBoxBack() { if (!painNav.back()) goHome() }

    /** Pain, big boxes: 전체 지우기 empties the message and starts the pain board again. */
    fun painClearAll() {
        _pain.value = PainUi()
        lastPainKo = null
        clear()
        painNav.top()
    }

    // ---------------------------------------------------------------- translation and speech

    private fun scheduleTranslation() {
        translateJob?.cancel()
        val ko = _message.value.display.trim()
        val to = settings.staffLanguage
        if (ko.isEmpty()) { _translation.value = TranslationUi(); return }
        val known = knownEnglish?.takeIf { it.first == ko && to == "en" && it.second.isNotBlank() }?.second
            ?: if (to == "en") translator.curatedEnglish(ko) else null
        if (known != null) { _translation.value = TranslationUi(known, TranslationUi.State.DONE, ko); return }
        _translation.update { it.copy(state = TranslationUi.State.WORKING) }
        translateJob = viewModelScope.launch {
            delay(450) // wait for a pause in typing
            _translation.value = translateNow(ko, to)
        }
    }

    private suspend fun translateNow(ko: String, to: String): TranslationUi {
        val r = translator.translate(ko, to)
        return when {
            r.complete -> TranslationUi(r.text, TranslationUi.State.DONE, ko)
            r.text.isNotEmpty() -> TranslationUi(r.text, TranslationUi.State.PARTIAL, ko, r.missing)
            else -> TranslationUi("", TranslationUi.State.NEEDS_PACK, ko, r.missing)
        }
    }

    private val staffLocale: Locale get() = Locale.forLanguageTag(settings.staffLanguage)

    /** Speaks the message to staff in their language, and remembers it. */
    fun speak() {
        val m = _message.value
        val ko = m.display.trim()
        if (ko.isEmpty()) return
        commitTyping()
        viewModelScope.launch {
            // Never speak the English of an older message: use the translation of exactly this text.
            var t = _translation.value
            if (t.source != ko || t.state == TranslationUi.State.WORKING) {
                translateJob?.cancel()
                t = translateNow(ko, settings.staffLanguage)
                if (_message.value.display.trim() == ko) _translation.value = t
            }
            val english = settings.staffLanguage == "en"
            val parts = ArrayList<Pair<String, Locale>>()
            when (t.state) {
                TranslationUi.State.DONE -> parts += t.text to staffLocale
                TranslationUi.State.PARTIAL -> {
                    parts += t.text to staffLocale
                    if (english) parts += "The rest is in Korean." to staffLocale
                    parts += t.missing.joinToString(" ") to Locale.KOREAN
                }
                else -> {
                    if (english) parts += "Message in Korean. No translation yet." to staffLocale
                    parts += ko to Locale.KOREAN
                }
            }
            voice.speakAll(parts.filter { it.first.isNotBlank() })
            // Only finished English is remembered; it may later be reused as hand-written English.
            remember(Phrase(ko, if (english && t.state == TranslationUi.State.DONE) t.text else ""))
        }
    }

    fun speakKorean() {
        val ko = _message.value.display.trim()
        if (ko.isNotEmpty()) voice.speak(ko, Locale.KOREAN)
    }

    fun speakText(text: String, locale: Locale) = voice.speak(text, locale)

    /** Says the key a finger is resting on (helper pointing), cutting off whatever was being said before. */
    fun speakPointed(text: String) = voice.speak(text, Locale.KOREAN)

    private fun commitTyping() {
        val m = _message.value
        if (m.tokens.isNotEmpty() || m.cycleOpen) _message.value = m.commit()
    }

    private fun speakKey(s: String?) {
        if (!settings.speakKeys) return
        val shown = s ?: _message.value.composing.takeLast(1)
        if (shown.isNotBlank()) voice.speak(shown, Locale.KOREAN)
    }

    private fun remember(p: Phrase) {
        updateData { d ->
            val counts = d.wordCounts.toMutableMap()
            p.ko.split(Regex("\\s+")).map { w -> w.filter { it.isLetterOrDigit() } }.filter { it.length >= 1 }
                .forEach { counts[it] = (counts[it] ?: 0) + 1 }
            d.copy(history = (listOf(p) + d.history.filter { it.ko != p.ko }).take(60), wordCounts = counts)
        }
        refreshPredictor()
    }

    // ---------------------------------------------------------------- phrases

    fun openCategory(id: String?) {
        // The recent list is frozen while it's open, so tapping a phrase doesn't reorder it under the finger.
        if (id == RECENT) recentSnapshot = _data.value.history
        _category.value = id; _phrasePage.value = 0
    }
    fun setPhrasePage(p: Int) { _phrasePage.value = p.coerceAtLeast(0) }

    /** History shown as a topic of its own. */
    fun recentCategory(d: AppData = _data.value) = Category(RECENT, "최근", "Recent", d.history)

    fun phrasesOf(id: String?): List<Phrase> = when (id) {
        null -> emptyList()
        RECENT -> recentSnapshot
        else -> _data.value.categories.firstOrNull { it.id == id }?.phrases.orEmpty()
    }

    /** A ready-made phrase was tapped: it becomes the message and (by default) is spoken right away. */
    fun choosePhrase(p: Phrase) {
        knownEnglish = p.en.takeIf { it.isNotBlank() }?.let { p.ko.trim() to it }
        change { Message(p.ko) }
        if (settings.phraseSpeaksNow) speak()
    }

    /** Saves the message into 내 문장 (my phrases). The frequent phrases are curated separately, in Settings. */
    fun saveMessage() {
        val ko = _message.value.display.trim()
        if (ko.isEmpty()) return
        val en = _translation.value.takeIf { it.state == TranslationUi.State.DONE && settings.staffLanguage == "en" }?.text.orEmpty()
        updateCategories { cats ->
            cats.map { c ->
                if (c.id == DefaultPhrases.SAVED && c.phrases.none { it.ko == ko }) c.copy(phrases = c.phrases + Phrase(ko, en)) else c
            }
        }
    }

    fun addPhrase(categoryId: String, p: Phrase) = updateCategories { cats ->
        cats.map { if (it.id == categoryId) it.copy(phrases = it.phrases + p) else it }
    }

    fun editPhrase(categoryId: String, index: Int, p: Phrase) = updateCategories { cats ->
        cats.map { c ->
            if (c.id == categoryId && index in c.phrases.indices) c.copy(phrases = c.phrases.toMutableList().also { it[index] = p }) else c
        }
    }

    fun deletePhrase(categoryId: String, index: Int) = updateCategories { cats ->
        cats.map { c ->
            if (c.id == categoryId && index in c.phrases.indices) c.copy(phrases = c.phrases.toMutableList().also { it.removeAt(index) }) else c
        }
    }

    fun movePhrase(categoryId: String, index: Int, by: Int) = updateCategories { cats ->
        cats.map { c ->
            val to = index + by
            if (c.id == categoryId && index in c.phrases.indices && to in c.phrases.indices) {
                c.copy(phrases = c.phrases.toMutableList().also { val p = it.removeAt(index); it.add(to, p) })
            } else c
        }
    }

    fun clearHistory() = updateData { it.copy(history = emptyList()) }

    fun resetPhrases() = updateCategories { cats ->
        val saved = cats.firstOrNull { it.id == DefaultPhrases.SAVED }
        DefaultPhrases.categories.map { if (it.id == DefaultPhrases.SAVED && saved != null) saved else it }
    }

    /** Machine-translates Korean for the phrase editor; null without the language pack. */
    suspend fun suggestEnglish(ko: String): String? =
        translator.translate(ko, "en").takeIf { it.complete && it.text.isNotBlank() }?.text

    private fun updateCategories(f: (List<Category>) -> List<Category>) {
        updateData { it.copy(categories = f(it.categories)) }
        refreshPhraseIndex()
    }

    private fun refreshPhraseIndex() {
        // Hand-written English comes from the phrase boards only, never from history.
        translator.setPhrases(_data.value.categories.flatMap { it.phrases } + settings.quickPhrases)
        refreshPredictor()
    }

    private fun refreshPredictor() {
        val d = _data.value
        predictor.update((d.categories.flatMap { it.phrases } + d.history).map { it.ko }, d.wordCounts)
    }

    /** One-touch call for help: an alarm tone, then "I need help, please." */
    fun help() {
        voice.alarm()
        knownEnglish = "도와주세요!" to "I need help, please!"
        change { Message("도와주세요!") }
        voice.speakAll(listOf("I need help, please!" to staffLocale, "도와주세요!" to Locale.KOREAN))
    }

    // ---------------------------------------------------------------- pain

    fun painStep(step: Int) = _pain.update { it.copy(step = step.coerceIn(0, 2)) }

    /**
     * A place (or line) was chosen: on to how much. Choosing the same one again takes it back, unless [toggle] is
     * false (a side or save key on the side page always chooses). A feeling is kept only if step ③ shows it for the
     * new place, and step ③ then opens on its page.
     */
    fun painWhere(w: Pain.Where, toggle: Boolean = true) {
        _pain.update {
            if (toggle && Pain.same(it.where, w)) it.copy(where = null, step = 0, justSaved = false)
            else {
                val bodyKinds = w is Pain.Where.AtDevice && it.bodyKinds
                val kinds = if (w is Pain.Where.AtDevice && !bodyKinds) Pain.deviceKinds else Pain.kinds + Pain.discomfortKindsFor(w)
                val kind = it.kind?.takeIf { k -> k in kinds }
                // Step ③ opens on the page that shows the kept word (the pain words when there is none).
                val discomfort = kind != null && kind in Pain.discomfortKinds
                it.copy(where = w, step = 1, pickDevice = null, kind = kind, bodyKinds = bodyKinds, discomfort = discomfort, justSaved = false)
            }
        }
        painMessage()
    }

    fun painPage(p: PainPage) = _pain.update { it.copy(page = p, step = 0) }

    /**
     * A line from the full list: sided lines ask which side (his saved side marked there, so the other side and the
     * save keys stay reachable); an unsided one of his own is chosen at once, with his own word.
     */
    fun painPickDevice(k: Pain.DeviceKind) {
        val own = settings.painDevices.filter { it.kind == k }
        when {
            k.sided -> _pain.update { it.copy(page = PainPage.DEVICE_SIDE, pickDevice = k, step = 0) }
            own.isNotEmpty() -> painWhere(Pain.Where.AtDevice(own[0]), toggle = false)
            else -> painWhere(Pain.Where.AtDevice(Pain.Device(k)), toggle = false)
        }
    }

    /** The side of the line picked on the lines page (null: not sure); his own saved line there, with his word. */
    fun painDeviceSide(s: Pain.Side?) {
        val k = _pain.value.pickDevice ?: return
        val d = settings.painDevices.firstOrNull { it.kind == k && it.side == s } ?: Pain.Device(k, s)
        painWhere(Pain.Where.AtDevice(d), toggle = false)
    }

    /**
     * The save key on the side page: saves the picked line, on [s], as one of his own and chooses it. If it is
     * already saved, the key takes the save back (the line stays chosen).
     */
    fun painSaveDevice(s: Pain.Side?) {
        val k = _pain.value.pickDevice ?: return
        val i = settings.painDevices.indexOfFirst { it.kind == k && it.side == s }
        if (i >= 0) { removeDevice(i); return }
        val d = Pain.Device(k, s, addedAt = System.currentTimeMillis())
        saveDevice(d)
        painWhere(Pain.Where.AtDevice(d), toggle = false)
        _pain.update { it.copy(justSaved = true) }
    }

    /** RIGHT ↔ LEFT, for when the side was wrong. */
    fun painFlipSide() {
        val w = _pain.value.where ?: return
        if (!w.sided) return
        _pain.update { it.copy(where = Pain.flip(w)) }
        painMessage()
    }

    /** Back to where, on the page the place came from. */
    fun painBack() = _pain.update {
        val page = when (val w = it.where) {
            null -> if (it.page == PainPage.DEVICE_SIDE && it.pickDevice == null) PainPage.DEVICES else it.page
            is Pain.Where.Body -> when (w.place.spot.area) {
                Pain.Area.HEAD -> PainPage.HEAD
                Pain.Area.BACK -> PainPage.BACK
                else -> if (it.page == PainPage.LOWER) PainPage.LOWER else PainPage.FRONT
            }
            is Pain.Where.AtDevice -> when (it.page) {
                PainPage.DEVICES, PainPage.DEVICES2 -> it.page
                PainPage.DEVICE_SIDE -> PainPage.DEVICES
                else -> PainPage.FRONT
            }
        }
        it.copy(step = 0, page = page)
    }

    /** Somewhere not on the board: spell it. */
    fun painOther() = setTab(Tab.LETTERS)

    fun painBodyKinds(on: Boolean) = _pain.update { it.copy(bodyKinds = on) }

    /** Step ③: the discomfort words (불편해요, 가려워요…) or the pain words. */
    fun painDiscomfort(on: Boolean) = _pain.update { it.copy(discomfort = on) }

    fun painLevel(l: Int) { _pain.update { it.copy(level = if (it.level == l) null else l, step = 2) }; painMessage() }
    fun painKind(k: Pain.Kind) { _pain.update { it.copy(kind = if (it.kind == k) null else k) }; painMessage() }
    fun painReset() { _pain.value = PainUi(); painNav.top(); painMessage() }

    // His own tubes and lines.
    fun saveDevice(d: Pain.Device) = updateSettings { s ->
        if (s.painDevices.any { it.kind == d.kind && it.side == d.side }) s
        else s.copy(painDevices = s.painDevices + d.copy(addedAt = if (d.addedAt == 0L) System.currentTimeMillis() else d.addedAt))
    }

    fun removeDevice(i: Int) = updateSettings { s -> s.copy(painDevices = s.painDevices.filterIndexed { j, _ -> j != i }) }

    fun moveDevice(i: Int, by: Int) = updateSettings { s ->
        val l = s.painDevices.toMutableList()
        val j = i + by
        if (i !in l.indices || j !in l.indices) s else s.copy(painDevices = l.apply { add(j, removeAt(i)) })
    }

    private fun painMessage() {
        val p = _pain.value
        val report = Pain.report(p.where, p.level, p.kind)
        val current = _message.value.display.trim()
        // Replace only the pain board's own text; anything else the patient wrote is kept, with the report after it.
        if (current != lastPainKo) painPrefix = current
        val keep = painPrefix
        val ko = listOf(keep, report.ko).filter { it.isNotEmpty() }.joinToString(" ")
        knownEnglish = if (keep.isEmpty()) report.ko to report.en else null
        lastPainKo = ko.takeIf { report.ko.isNotEmpty() }
        change { Message(ko) }
        if (report.ko.isEmpty()) lastPainKo = null
    }

    // ---------------------------------------------------------------- handwriting

    fun readInk(strokes: List<Stroke>, width: Float, height: Float) {
        if (strokes.isEmpty()) { _ink.value = InkUi(); return }
        inkJob?.cancel()
        _ink.value = InkUi(reading = true)
        inkJob = viewModelScope.launch {
            val c = handwriting.read(strokes, width, height, _message.value.head)
            _ink.value = InkUi(c.take(4), reading = false)
        }
    }

    /** A handwriting guess was chosen. Its last letter stays open, so a drawn ㄱ and a typed ㅏ still make 가. */
    fun chooseInk(text: String) { inkJob?.cancel(); change { it.insertOpen(text) }; _ink.value = InkUi() }
    fun clearInk() { inkJob?.cancel(); _ink.value = InkUi() }

    // ---------------------------------------------------------------- listening to staff

    fun setListenLanguage(lang: String) = _listen.update { it.copy(language = lang, heard = "", korean = "", error = "") }
    fun listening(on: Boolean) = _listen.update { it.copy(listening = on, error = if (on) "" else it.error) }
    fun listenError(msg: String) = _listen.update { it.copy(error = msg, listening = false) }

    /** Staff speech (or typing) to show the patient in Korean. */
    fun heard(text: String, final: Boolean) {
        val lang = _listen.value.language
        _listen.update { it.copy(heard = text, error = "") }
        if (!final) return
        if (lang == "ko") { _listen.update { it.copy(korean = text) }; return }
        viewModelScope.launch {
            val ko = machineTranslator.translate(text, lang, "ko")
            _listen.update { it.copy(korean = ko ?: "(번역 언어팩이 필요해요 · Language pack needed)") }
            if (ko != null) voice.speak(ko, Locale.KOREAN)
        }
    }

    /** A staff phrase with hand-written Korean: shown big and read out in Korean. */
    fun showStaffPhrase(p: Phrase) {
        _listen.update { it.copy(heard = p.en, korean = p.ko, error = "") }
        voice.speak(p.ko, Locale.KOREAN)
    }

    // ---------------------------------------------------------------- navigation, settings, packs

    fun setTab(t: Tab) { _tab.value = t; lastKey = null }
    fun open(o: Overlay) { commitTyping(); _overlay.value = o }
    fun close() { _overlay.value = Overlay.NONE }

    fun signal() { _signals.tryEmit(Unit) }

    fun lookSignal(s: LookSignal) { _lookSignals.tryEmit(s) }

    fun updateSettings(f: (Settings) -> Settings) {
        val before = settings
        updateData { it.copy(settings = f(it.settings)) }
        voice.setRate(settings.speechRate)
        groupNav.resize(settings.groupBoxes)
        groupNav.setExtras(settings.groupAskSpeak, settings.groupAskSpeak)
        quickNav.resize(settings.groupBoxes)
        painNav.resize(settings.groupBoxes)
        if (before.quickPhrases != settings.quickPhrases) {
            quickNav.showItems(quickItems(settings.quickPhrases))
            quickPick = null
            refreshPhraseIndex()
        }
        if (before.painDevices != settings.painDevices || before.bodyMirror != settings.bodyMirror || before.groupBoxes != settings.groupBoxes) {
            painNav.showItems(painRegions(settings))
        }
        if (before.staffLanguage != settings.staffLanguage) {
            _listen.update { it.copy(language = settings.staffLanguage) }
            scheduleTranslation()
            viewModelScope.launch { refreshPacks() }
        }
    }

    fun hasVoice(locale: Locale) = voice.hasVoice(locale)
    val staffVoiceLocale: Locale get() = staffLocale

    suspend fun refreshPacks() {
        val t = machineTranslator.isDownloaded("ko") && machineTranslator.isDownloaded(settings.staffLanguage)
        val h = handwriting.isDownloaded()
        _packs.update { it.copy(translation = t, handwriting = h) }
    }

    fun downloadPacksNow() {
        if (_packs.value.downloading) return
        downloadJob?.cancel() // a quiet Wi-Fi-only attempt gives way to the one the user asked for
        downloadJob = viewModelScope.launch { downloadPacks(wifiOnly = false, quiet = false) }
    }

    private suspend fun downloadPacks(wifiOnly: Boolean, quiet: Boolean) {
        _packs.update { it.copy(downloading = !quiet, failed = false) }
        val t = machineTranslator.download("ko", wifiOnly) && machineTranslator.download(settings.staffLanguage, wifiOnly)
        val h = handwriting.download(wifiOnly)
        _packs.update { PacksUi(translation = t, handwriting = h, downloading = false, failed = !quiet && !(t && h)) }
        if (t) scheduleTranslation()
    }

    /** Everything saved (settings, frequent phrases, his lines, 내 문장, history), as the text of a backup file. */
    fun backupText(): String = store.encode(_data.value)

    /** Checks a backup file without changing anything: null if it can't be read. */
    fun readBackup(text: String): AppData? = runCatching { migrate(store.decode(text)) }.getOrNull()

    /** Replaces everything with a backup read by [readBackup], and saves it straight away. */
    fun restoreBackup(d: AppData) {
        updateData { d.copy(settings = it.settings) }
        updateSettings { d.settings }
        refreshPhraseIndex()
        saveJob?.cancel()
        saveJob = viewModelScope.launch { runCatching { store.save(_data.value) } }
    }

    private fun updateData(f: (AppData) -> AppData) {
        _data.update(f)
        saveJob?.cancel()
        saveJob = viewModelScope.launch {
            delay(300)
            runCatching { store.save(_data.value) }
        }
    }

    override fun onCleared() {
        if (saveJob?.isActive == true) {
            saveJob?.cancel()
            runCatching { kotlinx.coroutines.runBlocking { store.save(_data.value) } }
        }
        voice.shutdown()
    }

    private fun migrate(d: AppData): AppData {
        // Make sure the 내 문장 topic exists even in data saved by an older version.
        if (d.categories.none { it.id == DefaultPhrases.SAVED }) {
            return d.copy(categories = d.categories + DefaultPhrases.categories.last())
        }
        return d
    }

    companion object {
        const val RECENT = "recent"

        /** The frequent phrases as board items, in their order. */
        fun quickItems(phrases: List<Phrase>): List<LookItem> =
            phrases.mapIndexed { i, p -> LookItem("q$i", p.ko, p.en, LookItem.Kind.PHRASE, 1f, data = p) }

        private fun painRegions(s: Settings) = PainBig.regions(s.painDevices, s.bodyMirror, s.groupBoxes)
    }
}
