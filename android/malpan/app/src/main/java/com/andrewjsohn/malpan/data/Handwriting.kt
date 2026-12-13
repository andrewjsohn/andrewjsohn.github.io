package com.andrewjsohn.malpan.data

import com.google.mlkit.common.model.DownloadConditions
import com.google.mlkit.common.model.RemoteModelManager
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognition
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModel
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognitionModelIdentifier
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizer
import com.google.mlkit.vision.digitalink.recognition.DigitalInkRecognizerOptions
import com.google.mlkit.vision.digitalink.recognition.Ink
import com.google.mlkit.vision.digitalink.recognition.RecognitionContext
import com.google.mlkit.vision.digitalink.recognition.WritingArea
import kotlinx.coroutines.tasks.await

/** One finger stroke on the drawing pad: points as (x, y, time in ms). */
data class Stroke(val points: List<Triple<Float, Float, Long>>)

/** Reads handwritten Korean. */
interface HandwritingReader {
    suspend fun isDownloaded(): Boolean
    suspend fun download(wifiOnly: Boolean): Boolean
    /** Best guesses for what was written, most likely first; empty if the model isn't on the phone. */
    suspend fun read(strokes: List<Stroke>, width: Float, height: Float, before: String): List<String>
}

/** ML Kit Digital Ink Recognition with its Korean model (about 20 MB, downloaded once). Runs on the phone. */
class MlKitHandwriting : HandwritingReader {
    private val model: DigitalInkRecognitionModel? = runCatching {
        DigitalInkRecognitionModelIdentifier.fromLanguageTag("ko")?.let { DigitalInkRecognitionModel.builder(it).build() }
    }.getOrNull()
    private val models = RemoteModelManager.getInstance()
    private var recognizer: DigitalInkRecognizer? = null

    override suspend fun isDownloaded(): Boolean {
        val m = model ?: return false
        return runCatching { models.isModelDownloaded(m).await() }.getOrDefault(false)
    }

    override suspend fun download(wifiOnly: Boolean): Boolean {
        val m = model ?: return false
        if (isDownloaded()) return true
        val conditions = DownloadConditions.Builder().apply { if (wifiOnly) requireWifi() }.build()
        return runCatching { models.download(m, conditions).await(); true }.getOrDefault(false)
    }

    override suspend fun read(strokes: List<Stroke>, width: Float, height: Float, before: String): List<String> {
        val m = model ?: return emptyList()
        if (strokes.isEmpty() || !isDownloaded()) return emptyList()
        val r = recognizer ?: DigitalInkRecognition.getClient(DigitalInkRecognizerOptions.builder(m).build())
            .also { recognizer = it }
        val ink = Ink.builder().apply {
            for (s in strokes) {
                val b = Ink.Stroke.builder()
                for ((x, y, t) in s.points) b.addPoint(Ink.Point.create(x, y, t))
                addStroke(b.build())
            }
        }.build()
        val context = RecognitionContext.builder()
            .setPreContext(before.takeLast(20))
            .setWritingArea(WritingArea(width, height))
            .build()
        return runCatching {
            r.recognize(ink, context).await().candidates.map { it.text }.filter { it.isNotBlank() }.distinct()
        }.getOrDefault(emptyList())
    }
}
