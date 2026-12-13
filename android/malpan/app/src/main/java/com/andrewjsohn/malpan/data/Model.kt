package com.andrewjsohn.malpan.data

import kotlinx.serialization.EncodeDefault
import kotlinx.serialization.ExperimentalSerializationApi
import kotlinx.serialization.Serializable

/**
 * A ready-made sentence: what the patient sees in Korean, and what staff hear in English.
 *
 * In the frequent phrases (자주 쓰는 말) it may instead be a group (묶음, [group]): then [ko] / [en] are the group's name
 * and [children] what it opens into (sentences and further groups). A group is marked by [group], not by having
 * children, so a new, still empty group stays a group. Both are left out of the saved file when they are their
 * defaults, so a plain sentence is saved exactly as before (`{"ko":…,"en":…}`) and older files load unchanged.
 */
@OptIn(ExperimentalSerializationApi::class)
@Serializable
data class Phrase(
    val ko: String,
    val en: String = "",
    @EncodeDefault(EncodeDefault.Mode.NEVER) val group: Boolean = false,
    @EncodeDefault(EncodeDefault.Mode.NEVER) val children: List<Phrase> = emptyList(),
)

@Serializable
data class Category(val id: String, val ko: String, val en: String, val phrases: List<Phrase>)

/** How the 글자 (letters) keyboard is laid out. */
@Serializable
enum class KeyboardKind {
    CHEONJIIN,
    BIG_JAMO,

    /**
     * Letters in a few big groups: choosing a group splits it into smaller groups, until one letter is left. For a
     * helper pointing at the boxes for him (he squeezes a hand at the right one), it needs only a few big boxes.
     */
    GROUPS,
}

/** When a key counts as chosen. */
@Serializable
enum class SelectOn {
    /** As soon as the finger touches it. */
    PRESS,

    /** When the finger lifts, so a finger that lands on the wrong key can slide to the right one first. */
    RELEASE,
}

/** Single-signal access for when pointing at a key is too hard. */
@Serializable
enum class ScanMode {
    OFF,

    /** Rows light up in turn; any touch (or switch press) picks the lit row, then the lit key. */
    AUTO,

    /** Nothing moves by itself: a swipe in any direction moves the light, a tap picks. */
    STEP,
}

/** Which way the screen faces. */
@Serializable
enum class ScreenOrientation {
    PORTRAIT,

    /** Sideways (either way round): the message sits on the left and the keys get most of the screen. */
    LANDSCAPE,

    /** Follows how the phone is held. */
    AUTO,
}

/**
 * A big copy of the key under the finger, for when a helper points at the letters for him (he squeezes a hand or
 * nods at the right one) and the pointing finger hides the key itself.
 */
@Serializable
enum class KeyPreview {
    OFF,

    /** Just above the finger (beside it near the top of the screen). */
    NEAR_FINGER,

    /** Always in the same place: over the message area. */
    MESSAGE_AREA,
}

/** The settings "Try it" (helper mode) changes, as they were before, so "Back to normal" can put them back. */
@Serializable
data class HelperBackup(
    val keyboard: KeyboardKind,
    val selectOn: SelectOn,
    val holdMs: Int,
    val scan: ScanMode,
    val orientation: ScreenOrientation,
    val keyPreview: KeyPreview,
)

@Serializable
data class Settings(
    val keyboard: KeyboardKind = KeyboardKind.CHEONJIIN,
    val selectOn: SelectOn = SelectOn.RELEASE,
    /**
     * The shortest press that counts (0 = any). With [SelectOn.RELEASE] the key under the finger is chosen on lift only
     * if the finger has been on that key at least this long (a bar fills); a shorter brush or bump is ignored. With
     * [SelectOn.PRESS] the key is chosen once the finger has rested on it this long.
     */
    val holdMs: Int = 0,
    /** Touches this soon after a key was chosen are ignored, so a shaky finger doesn't type twice. */
    val repeatGuardMs: Int = 350,
    /**
     * The caregiver's small buttons (the tabs, the message panel's buttons, the 쓰기 page's strip) respond at once:
     * the hold time applies only to the big keys he presses. The repeat guard and [multiTouchGuard] still apply.
     */
    val smallButtonsInstant: Boolean = true,
    /**
     * While two places touch the screen at once (a finger and a knuckle), no key is chosen: a press is cancelled if a
     * second touch appears, and a press that starts while another touch is down is ignored until both lift.
     */
    val multiTouchGuard: Boolean = true,
    val scan: ScanMode = ScanMode.OFF,
    val scanMs: Int = 1500,
    /** A Bluetooth or USB switch (or keyboard) sending Space/Enter acts as the scanning signal. */
    val switchKeys: Boolean = true,
    /** Volume buttons also act as the scanning signal. */
    val volumeKeys: Boolean = false,
    /** In the big-letter keyboard, flip between consonants and vowels automatically. */
    val autoFlip: Boolean = true,
    val messageScale: Float = 1f,
    val keyScale: Float = 1f,
    val speakKeys: Boolean = false,
    val haptics: Boolean = true,
    /** A tapped ready-made phrase is spoken to staff right away. */
    val phraseSpeaksNow: Boolean = true,
    /** Language staff speak (an ML Kit / BCP-47 code). */
    val staffLanguage: String = "en",
    val speechRate: Float = 0.9f,
    val dark: Boolean = false,
    val keepScreenOn: Boolean = true,
    /** How long the finger must be off the drawing pad before handwriting is read. */
    val inkPauseMs: Int = 900,
    /**
     * 쓰기 (handwriting) page: the tabs and the message panel are hidden there, so the writing pad and the guesses get
     * the whole screen. A slim strip along the top shows the message and a 처음 (home) button to leave the page.
     */
    val drawFullScreen: Boolean = true,
    /** 쓰기 page: a big 말하기 (speak) key beside the guesses. Off: speaking is done from another page or 보여주기. */
    val drawSpeak: Boolean = false,
    /**
     * Tapping the message (the panel's text, or a long press on the 쓰기 page's strip) opens the editor. Off by default:
     * a stray touch on the message would open the edit screen; the 고치기 button still does.
     */
    val tapMessageToEdit: Boolean = false,
    val orientation: ScreenOrientation = ScreenOrientation.PORTRAIT,
    val keyPreview: KeyPreview = KeyPreview.OFF,
    /** Say the key under the finger (in Korean) as the finger moves onto it, before anything is chosen. */
    val speakPointed: Boolean = false,
    /** Set while helper mode is on through "Try it": what to go back to. */
    val beforeHelper: HelperBackup? = null,
    /** Look mode (camera): how many big boxes the screen is split into. Fewer boxes are easier to tell apart. */
    val lookBoxes: Int = 2,
    /** Show a 눈 (eye) button with the tabs, to open look mode. */
    val lookButton: Boolean = false,
    /** In look mode, say the box he is looking at when it holds a single choice. */
    val lookSpeak: Boolean = false,
    /** Show a 입모양 (lips) button with the tabs, to open the mouth view and lip reading. */
    val lipButton: Boolean = true,
    /** Mouth view: shown as in a mirror (his right on the screen's right as he sees it). */
    val lipMirror: Boolean = true,
    /** Group keyboard ([KeyboardKind.GROUPS]): how many big boxes the letters are split into. */
    val groupBoxes: Int = 6,
    /** Show the small English under the keys and phrases (Yes, space, head…). Off: Korean only. */
    val showEnglish: Boolean = true,
    /**
     * Group keyboard, sideways: the panel's lower part (the English for staff and the message buttons) is given to
     * one more box, the last group, so there is room for one more box (5 boxes: 4 beside it and 1 under the message).
     */
    val groupPanelBox: Boolean = false,
    /** Group keyboard: also show ? and 말하기 in the boxes (off: the message panel's own buttons are used). */
    val groupAskSpeak: Boolean = false,
    /** His own tubes and lines (set up by the family): one-press keys at the top of the pain board. Empty at first. */
    val painDevices: List<Pain.Device> = emptyList(),
    /** Pain board: draw the body as in a mirror (his right on the screen's right) instead of facing him. */
    val bodyMirror: Boolean = false,
    /** Pain board: small body pictures on the keys. */
    val painPictures: Boolean = true,
    /**
     * Pain board, in helper mode or with the group keyboard: "where" starts with a few big boxes (his lines, head,
     * chest, arms, legs, back), each opening into its places, in boxes as big as the letter boxes.
     */
    val painBigBoxes: Boolean = true,
    /** The app opens on the 처음 (home) board: frequent phrases, spelling, or where it hurts. */
    val startOnHome: Boolean = true,
    /**
     * 자주 쓰는 말: the family's own short list of frequent phrases, in big boxes. Edited in Settings. Items may be
     * groups ([Phrase.group]) that open into more phrases; see [QuickTree].
     */
    val quickPhrases: List<Phrase> = DefaultPhrases.quick,
    /**
     * 자주 쓰는 말 board: its first box (top left, at every level) is 손글씨 / 쓰기, a pencil that opens the 쓰기
     * handwriting page; the phrases share the other boxes. Not with fewer than 3 boxes (it would take half the board).
     */
    val quickWriteBox: Boolean = true,
) {

    /**
     * Helper mode, all at once: sideways, big letters (or the groups, if chosen), big preview, chosen on lift, no
     * scanning. A short hold time (up to [HELPER_MAX_HOLD_MS]) is kept; a longer one is turned off.
     */
    fun withHelperMode(): Settings = copy(
        beforeHelper = beforeHelper ?: HelperBackup(keyboard, selectOn, holdMs, scan, orientation, keyPreview),
        orientation = ScreenOrientation.LANDSCAPE, keyboard = if (keyboard == KeyboardKind.GROUPS) keyboard else KeyboardKind.BIG_JAMO,
        keyPreview = if (keyPreview == KeyPreview.OFF) KeyPreview.NEAR_FINGER else keyPreview,
        selectOn = SelectOn.RELEASE, holdMs = if (holdMs <= HELPER_MAX_HOLD_MS) holdMs else 0, scan = ScanMode.OFF,
    )

    /** The pain board's "where" as big boxes (see [painBigBoxes]). */
    val painBig: Boolean get() = painBigBoxes && (helperModeOn || keyboard == KeyboardKind.GROUPS)

    val helperModeOn: Boolean
        get() = orientation == ScreenOrientation.LANDSCAPE && keyboard != KeyboardKind.CHEONJIIN && keyPreview != KeyPreview.OFF &&
            selectOn == SelectOn.RELEASE && holdMs <= HELPER_MAX_HOLD_MS && scan == ScanMode.OFF

    /**
     * Undoes [withHelperMode] (everything it changed goes back), and turns off reading the pointed key. The hold time is
     * put back only if helper mode turned it off (it was longer than [HELPER_MAX_HOLD_MS]) and it is still off; a hold
     * time chosen while helper mode was on is kept.
     */
    fun withoutHelperMode(): Settings {
        val b = beforeHelper
        val base = copy(beforeHelper = null, speakPointed = false)
        return if (b == null) base.copy(orientation = ScreenOrientation.PORTRAIT, keyPreview = KeyPreview.OFF)
        else base.copy(keyboard = b.keyboard, selectOn = b.selectOn, holdMs = if (b.holdMs > HELPER_MAX_HOLD_MS && holdMs == 0) b.holdMs else holdMs, scan = b.scan, orientation = b.orientation, keyPreview = b.keyPreview)
    }

    companion object {
        /**
         * The longest hold time helper mode keeps: a short minimum press (0.1 or 0.2 s) still lets the helper slide and
         * lift; longer holds make pointing slow.
         */
        const val HELPER_MAX_HOLD_MS = 200
    }
}

@Serializable
data class AppData(
    val settings: Settings = Settings(),
    val categories: List<Category> = DefaultPhrases.categories,
    /** Messages that were spoken, newest first. */
    val history: List<Phrase> = emptyList(),
    /** How often each word was used, to rank suggestions. */
    val wordCounts: Map<String, Int> = emptyMap(),
    val phrasesVersion: Int = DefaultPhrases.VERSION,
    /**
     * 입모양 (lips) mode: phrases the family taught by having him mouth them. Only numbers describing the mouth's
     * movement are kept (never pictures). Empty at first; older files without it load unchanged.
     */
    val lipPhrases: List<LipPhrase> = emptyList(),
)

/** A phrase taught to the lip reader, and the takes of him mouthing it. */
@Serializable
data class LipPhrase(val ko: String, val en: String = "", val takes: List<LipTake> = emptyList())

/**
 * One take of him mouthing a phrase: [dim] mouth numbers per frame, [fps] frames a second, each number one byte
 * (see `lips.LipCodec`), in base64. A few kilobytes at most.
 */
@Serializable
data class LipTake(val dim: Int, val fps: Int, val data: String)
