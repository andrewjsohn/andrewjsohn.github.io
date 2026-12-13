package com.andrewjsohn.malpan.lips

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import com.andrewjsohn.malpan.data.LipPhrase
import com.andrewjsohn.malpan.data.LipTake
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

/** A guess shown to him: a taught phrase and how sure the reader is. */
data class LipResult(val phrase: LipPhrase, val confidence: LipConfidence)

/**
 * 입모양 (lips) mode without the camera or the screen: it is fed mouth numbers frame by frame ([onFrame]).
 *
 * - [Mode.WATCH]: only the mouth view (shown by the screen); this just keeps the face status.
 * - [Mode.TEACH]: the helper picks a phrase and presses 녹화; the next movement of his mouth is captured (it ends by
 *   itself once the mouth has been still for a moment) and handed to [onTake] to be saved.
 * - [Mode.READ]: each movement is captured the same way and compared with the taught takes; the best three phrases
 *   are offered ([results]).
 */
class LipController(private val onTake: (ko: String, en: String, take: LipTake) -> Unit = { _, _, _ -> }) {
    enum class Mode { WATCH, TEACH, READ }

    enum class Hint { SAVED, TOO_SHORT, NO_MOVEMENT, FACE_LOST, NOTHING_MATCHED }

    var mode by mutableStateOf(Mode.WATCH)
        private set

    /** His face (and mouth) is seen in the latest frame. */
    var face by mutableStateOf(false)
        private set
    var fps by mutableIntStateOf(0)
        private set

    /** The mouth-moving meter (1 = enough to start a capture). */
    var level by mutableFloatStateOf(0f)
        private set
    var moving by mutableStateOf(false)
        private set

    /** The phrase being taught (ko, en), or null. */
    var teaching by mutableStateOf<Pair<String, String>?>(null)
        private set

    /** Teaching: waiting for (or capturing) a take. */
    var recording by mutableStateOf(false)
        private set

    /** What happened to the last capture, for the helper. */
    var hint by mutableStateOf<Hint?>(null)
        private set

    /** The last accuracy check: (right, counted), or null. */
    var accuracy by mutableStateOf<Pair<Int, Int>?>(null)
        private set
    var checking by mutableStateOf(false)
        private set

    /** Reading: waiting for him to mouth something (false while results are shown). */
    var listening by mutableStateOf(false)
        private set
    var results by mutableStateOf<List<LipResult>>(emptyList())
        private set

    /**
     * The taught phrases (from the saved data). Compose state, so the screen shows a change at once even when no camera
     * frames arrive. Their takes are decoded once here, not on every read.
     */
    var phrases: List<LipPhrase>
        get() = shown
        set(v) {
            if (v == shown) return
            shown = v
            decoded = v.map { p -> p.takes.mapNotNull(LipCodec::decode) }
            taughtCount = decoded.count { it.isNotEmpty() }
            fewTakes = decoded.none { it.size >= 2 }
            recognizer = null
            accuracy = null
            if (mode == Mode.READ && !canRead) { listening = false; results = emptyList() }
            else if (mode == Mode.READ && !listening && results.isEmpty()) listen()
        }
    private var shown by mutableStateOf<List<LipPhrase>>(emptyList())

    /** Each phrase's takes as numbers (the same order as [phrases]). */
    private var decoded: List<List<List<FloatArray>>> = emptyList()

    /** Phrases with at least one take. */
    var taughtCount by mutableIntStateOf(0)
        private set

    /** No phrase has two takes yet: the reader can't tell how far apart takes of one phrase are, so it is never sure. */
    var fewTakes by mutableStateOf(true)
        private set

    /** Reading needs at least two taught phrases (with one there is nothing to choose between). */
    val canRead: Boolean get() = taughtCount >= 2

    private val segmenter = MotionSegmenter(maxMs = LipCodec.MAX_MS.toLong())
    private var recognizer: Pair<List<LipPhrase>, LipRecognizer>? = null
    private val frameTimes = ArrayDeque<Long>()

    fun switchTo(m: Mode) {
        if (m == mode) return
        mode = m
        recording = false
        hint = null
        results = emptyList()
        segmenter.reset()
        moving = false
        listening = m == Mode.READ && canRead
    }

    fun onFrame(timeMs: Long, features: FloatArray?) {
        face = features != null
        frameTimes.addLast(timeMs)
        while (frameTimes.isNotEmpty() && timeMs - frameTimes.first() > 1000) frameTimes.removeFirst()
        fps = frameTimes.size
        val r = segmenter.feed(timeMs, features)
        level = segmenter.level
        moving = segmenter.moving
        val capturing = (mode == Mode.TEACH && recording) || (mode == Mode.READ && listening)
        if (r != null && capturing) handle(r)
    }

    /** Teaching: choose the phrase to teach. */
    fun teach(ko: String, en: String) {
        teaching = ko.trim() to en.trim()
        recording = false
        hint = null
    }

    /** Teaching: 녹화 (record): the next mouth movement becomes a take. */
    fun record() {
        if (teaching == null) return
        if (mode != Mode.TEACH) switchTo(Mode.TEACH)
        segmenter.reset()
        recording = true
        hint = null
    }

    /** Stops a take now (or gives up waiting for one). */
    fun stop() {
        val r = segmenter.finish()
        if (r != null) handle(r) else if (recording) recording = false
    }

    /** Reading: 다시 (try again): forget the guesses and watch for the next phrase. */
    fun listen() {
        results = emptyList()
        hint = null
        segmenter.reset()
        listening = canRead
    }

    private fun handle(r: MotionSegmenter.Result) {
        when (r) {
            is MotionSegmenter.Result.Rejected -> {
                hint = when (r.reason) {
                    MotionSegmenter.Reason.TOO_SHORT -> Hint.TOO_SHORT
                    MotionSegmenter.Reason.NO_MOVEMENT -> Hint.NO_MOVEMENT
                    MotionSegmenter.Reason.FACE_LOST -> Hint.FACE_LOST
                }
                if (mode == Mode.TEACH) recording = false
            }
            is MotionSegmenter.Result.Segment -> {
                val seq = Resample.even(r.frames)
                when (mode) {
                    Mode.TEACH -> {
                        val (ko, en) = teaching ?: return
                        recording = false
                        hint = Hint.SAVED
                        onTake(ko, en, LipCodec.encode(seq))
                    }
                    Mode.READ -> read(seq)
                    Mode.WATCH -> {}
                }
            }
        }
    }

    /** Reads a captured movement (also used directly by tests). */
    fun read(seq: List<FloatArray>) {
        val (list, rec) = recognizerNow() ?: return
        val g = rec.guesses(seq)
        listening = false
        results = g.map { LipResult(list[it.phrase], it.confidence) }
        if (results.isEmpty()) { hint = Hint.NOTHING_MATCHED; listening = true }
    }

    private fun recognizerNow(): Pair<List<LipPhrase>, LipRecognizer>? {
        recognizer?.let { return it }
        val keep = phrases.indices.filter { decoded[it].isNotEmpty() }
        if (keep.size < 2) return null
        val r = keep.map { phrases[it] } to LipRecognizer(keep.map { decoded[it] })
        recognizer = r
        return r
    }

    /** 정확도 확인: leave-one-take-out over the taught takes. */
    suspend fun checkAccuracy() {
        checking = true
        val takes = decoded
        accuracy = withContext(Dispatchers.Default) { LipRecognizer.crossValidate(takes) }
        checking = false
    }
}
