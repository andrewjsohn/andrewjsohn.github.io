package com.andrewjsohn.malpan.speech

import android.content.Context
import android.content.Intent
import android.media.AudioManager
import android.media.ToneGenerator
import android.os.Bundle
import android.os.Handler
import android.os.Looper
import android.speech.RecognitionListener
import android.speech.RecognizerIntent
import android.speech.SpeechRecognizer
import android.speech.tts.TextToSpeech
import java.util.Locale

/** Text-to-speech in any language the phone has a voice for (Pixel phones have English and Korean). */
class Speaker(context: Context) {
    @Volatile private var ready = false
    private var pending: List<Pair<String, Locale>>? = null
    private var rate = 0.9f
    private val tts: TextToSpeech = TextToSpeech(context.applicationContext) { status ->
        ready = status == TextToSpeech.SUCCESS
        pending?.let { pending = null; speakAll(it) }
    }

    fun setRate(r: Float) { rate = r }

    /** True when there is a voice for [locale] on the phone (or one can be downloaded). */
    fun hasVoice(locale: Locale): Boolean =
        ready && tts.isLanguageAvailable(locale) >= TextToSpeech.LANG_AVAILABLE

    fun speak(text: String, locale: Locale) = speakAll(listOf(text to locale))

    /** Speaks each piece in turn, each in its own language; anything already being said is cut off. */
    fun speakAll(parts: List<Pair<String, Locale>>) {
        val clean = parts.filter { it.first.isNotBlank() }
        if (clean.isEmpty()) return
        if (!ready) { pending = clean; return }
        tts.setSpeechRate(rate)
        clean.forEachIndexed { i, (text, locale) ->
            // The language is read when each piece is queued, so pieces in different languages can follow each other.
            tts.language = locale
            tts.speak(text, if (i == 0) TextToSpeech.QUEUE_FLUSH else TextToSpeech.QUEUE_ADD, null, "malpan-${System.nanoTime()}-$i")
        }
    }

    /** A short, loud alarm tone to get attention. */
    fun alarm() {
        runCatching {
            val tone = ToneGenerator(AudioManager.STREAM_ALARM, ToneGenerator.MAX_VOLUME)
            tone.startTone(ToneGenerator.TONE_CDMA_EMERGENCY_RINGBACK, 1500)
            Handler(Looper.getMainLooper()).postDelayed({ tone.release() }, 1800)
        }
    }

    fun stop() { if (ready) tts.stop() }

    fun shutdown() = tts.shutdown()
}

/** Speech-to-text for the Listen screen, so staff can speak and the patient reads it in Korean. */
class Listener(private val context: Context) {
    interface Callback {
        fun onPartial(text: String)
        fun onFinal(text: String)
        fun onError(message: String)
        fun onListening(listening: Boolean)
    }

    private var recognizer: SpeechRecognizer? = null

    val available: Boolean get() = SpeechRecognizer.isRecognitionAvailable(context)

    fun start(languageTag: String, callback: Callback) {
        stop()
        val r = SpeechRecognizer.createSpeechRecognizer(context)
        recognizer = r
        r.setRecognitionListener(object : RecognitionListener {
            override fun onReadyForSpeech(params: Bundle?) = callback.onListening(true)
            override fun onBeginningOfSpeech() {}
            override fun onRmsChanged(rmsdB: Float) {}
            override fun onBufferReceived(buffer: ByteArray?) {}
            override fun onEndOfSpeech() {}
            override fun onError(error: Int) {
                callback.onListening(false)
                callback.onError(
                    when (error) {
                        SpeechRecognizer.ERROR_NO_MATCH, SpeechRecognizer.ERROR_SPEECH_TIMEOUT -> "못 알아들었어요 · Didn't catch that"
                        SpeechRecognizer.ERROR_INSUFFICIENT_PERMISSIONS -> "마이크 권한이 필요해요 · Microphone permission needed"
                        SpeechRecognizer.ERROR_NETWORK, SpeechRecognizer.ERROR_NETWORK_TIMEOUT -> "인터넷 연결 확인 · Check the connection"
                        else -> "다시 해 보세요 · Please try again"
                    },
                )
            }
            override fun onResults(results: Bundle?) {
                callback.onListening(false)
                results?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()?.let(callback::onFinal)
            }
            override fun onPartialResults(partialResults: Bundle?) {
                partialResults?.getStringArrayList(SpeechRecognizer.RESULTS_RECOGNITION)?.firstOrNull()
                    ?.takeIf { it.isNotBlank() }?.let(callback::onPartial)
            }
            override fun onEvent(eventType: Int, params: Bundle?) {}
        })
        val intent = Intent(RecognizerIntent.ACTION_RECOGNIZE_SPEECH).apply {
            putExtra(RecognizerIntent.EXTRA_LANGUAGE_MODEL, RecognizerIntent.LANGUAGE_MODEL_FREE_FORM)
            putExtra(RecognizerIntent.EXTRA_LANGUAGE, languageTag)
            putExtra(RecognizerIntent.EXTRA_PARTIAL_RESULTS, true)
            putExtra(RecognizerIntent.EXTRA_SPEECH_INPUT_COMPLETE_SILENCE_LENGTH_MILLIS, 2000L)
        }
        r.startListening(intent)
    }

    fun stop() {
        recognizer?.run { cancel(); destroy() }
        recognizer = null
    }
}
