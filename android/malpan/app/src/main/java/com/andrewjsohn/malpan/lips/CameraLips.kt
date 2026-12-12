package com.andrewjsohn.malpan.lips

import android.content.Context
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.Matrix
import android.graphics.Paint
import android.graphics.Rect
import android.graphics.RectF
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.andrewjsohn.malpan.gaze.CameraGaze
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/**
 * One camera frame for 입모양 mode: the mouth numbers ([features], null when the face is not seen) and a small picture
 * of the mouth ([image]: cropped to the mouth when the face is seen, otherwise the whole view, so the tablet can be
 * aimed). Pictures stay in memory only.
 */
class LipFrame(val timeMs: Long, val features: FloatArray?, val image: ImageBitmap?) {
    val face: Boolean get() = features != null
}

/** Where 입모양 frames come from: the front camera, or a stand-in in tests. */
interface LipSource {
    val frames: SharedFlow<LipFrame>
    val error: StateFlow<String?>
    val needsCameraPermission: Boolean

    /** [rotation] is the screen's rotation (Surface.ROTATION_*), so pictures are turned upright. */
    fun start(owner: LifecycleOwner, rotation: Int)
    fun stop()
}

/** Makes the lips source. Tests swap in a fake. */
val LocalLipSource = staticCompositionLocalOf<(Context) -> LipSource> { { CameraLips(it) } }

/**
 * Front camera → upright picture → MediaPipe face landmarks (on the tablet, no internet) → mouth numbers and a mouth
 * crop, about 15–30 times a second. Nothing is written to storage or sent anywhere.
 */
class CameraLips(context: Context) : LipSource {
    private val context = context.applicationContext
    private val _frames = MutableSharedFlow<LipFrame>(extraBufferCapacity = 4, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val frames: SharedFlow<LipFrame> = _frames
    private val _error = MutableStateFlow<String?>(null)
    override val error: StateFlow<String?> = _error
    override val needsCameraPermission = true

    private var provider: ProcessCameraProvider? = null

    /**
     * One run of the camera, from [start] to [stop]. Each run has its own thread, face tracker and pictures, so a quick
     * stop and start (the screen turning, the app going to the background and back) can never close or overwrite the
     * new run's tracker from the old run's thread.
     */
    private inner class Session(val exec: ExecutorService) {
        /** False once [stop] let this run go (read on the camera thread too). */
        @Volatile var alive = true

        /** The tracker could not start: nothing to show, so the camera is not opened (or is let go). */
        @Volatile var failed = false

        /** Main thread only. */
        var analysis: ImageAnalysis? = null

        // Only touched on this run's thread.
        var landmarker: FaceLandmarker? = null
        var upright: Bitmap? = null
        var lastStamp = 0L
        var failures = 0
        val smoother = CropSmoother(OUT_W.toFloat() / OUT_H)
    }

    /** The current run (main thread only). */
    private var session: Session? = null
    private val paint = Paint(Paint.FILTER_BITMAP_FLAG)
    private val main by lazy { ContextCompat.getMainExecutor(context) }

    override fun start(owner: LifecycleOwner, rotation: Int) {
        if (session != null) return
        _error.value = null
        val s = Session(Executors.newSingleThreadExecutor())
        session = s
        s.exec.execute {
            try {
                val lm = FaceLandmarker.createFromOptions(
                    context,
                    FaceLandmarker.FaceLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath(CameraGaze.MODEL).setDelegate(Delegate.CPU).build())
                        .setRunningMode(RunningMode.VIDEO)
                        .setNumFaces(1)
                        .setOutputFaceBlendshapes(true)
                        .setMinFaceDetectionConfidence(0.5f)
                        .setMinFacePresenceConfidence(0.5f)
                        .setMinTrackingConfidence(0.5f)
                        .build(),
                )
                // Stopped while it was being made: the stop's clean-up ran (or runs) before this one; close it here.
                if (s.alive) s.landmarker = lm else lm.close()
            } catch (t: Throwable) {
                s.failed = true
                _error.value = "얼굴 인식을 시작하지 못했어요 · Face tracking failed to start (${t.javaClass.simpleName}: ${t.message})"
                // Nothing can be shown: let the camera go rather than leave it on behind the error.
                main.execute { if (session === s) stop() }
            }
        }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            // Only the run that asked may open the camera (an older run's answer can arrive after a restart).
            if (session !== s || !s.alive || s.failed) return@addListener
            try {
                val p = future.get()
                provider = p
                val a = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            // A little more than look mode: the mouth is a small part of the picture.
                            .setResolutionStrategy(ResolutionStrategy(Size(960, 720), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    .setTargetRotation(rotation)
                    .build()
                a.setAnalyzer(s.exec) { analyze(s, it) }
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, a)
                s.analysis = a
            } catch (t: Throwable) {
                _error.value = "앞 카메라를 열지 못했어요 · Couldn't open the front camera (${t.javaClass.simpleName}: ${t.message})"
            }
        }, main)
    }

    private fun analyze(s: Session, image: ImageProxy) {
        image.use { img ->
            if (!s.alive) return
            val lm = s.landmarker ?: return
            try {
                val src = img.toBitmap()
                val pic = turnUpright(s, src, img.imageInfo.rotationDegrees)
                // VIDEO mode needs strictly increasing times.
                val now = SystemClock.uptimeMillis().coerceAtLeast(s.lastStamp + 1)
                s.lastStamp = now
                val result = lm.detectForVideo(BitmapImageBuilder(pic).build(), now)
                val face = result.faceLandmarks().firstOrNull()
                s.failures = 0
                if (face == null) {
                    s.smoother.reset()
                    _frames.tryEmit(LipFrame(now, null, crop(pic, wholeView(pic.width, pic.height))))
                    return
                }
                val x = FloatArray(face.size) { face[it].x() }
                val y = FloatArray(face.size) { face[it].y() }
                val scores = HashMap<String, Float>()
                result.faceBlendshapes().ifPresent { all -> all.firstOrNull()?.forEach { scores[it.categoryName()] = it.score() } }
                val features = LipFeatures.extract(x, y, pic.width.toFloat() / pic.height, scores)
                val spot = LipFeatures.mouthSpot(x, y, pic.width, pic.height)
                val c = if (spot != null) s.smoother.update(spot, pic.width, pic.height) else wholeView(pic.width, pic.height)
                _frames.tryEmit(LipFrame(now, features, crop(pic, c)))
            } catch (t: Throwable) {
                if (++s.failures == FAILURES) {
                    _error.value = "얼굴 인식 오류 · Face tracking error (${t.javaClass.simpleName}: ${t.message})"
                    // The error card is shown: the camera is let go too.
                    main.execute { if (session === s) stop() }
                }
            }
        }
    }

    /** The camera's picture turned upright, drawn into one reused bitmap (the camera thread is its only user). */
    private fun turnUpright(s: Session, src: Bitmap, degrees: Int): Bitmap {
        if (degrees % 360 == 0) return src
        val w = if (degrees % 180 == 0) src.width else src.height
        val h = if (degrees % 180 == 0) src.height else src.width
        val out = s.upright?.takeIf { it.width == w && it.height == h } ?: Bitmap.createBitmap(w, h, Bitmap.Config.ARGB_8888).also { s.upright = it }
        val m = Matrix()
        m.postTranslate(-src.width / 2f, -src.height / 2f)
        m.postRotate(degrees.toFloat())
        m.postTranslate(w / 2f, h / 2f)
        Canvas(out).drawBitmap(src, m, paint)
        return out
    }

    /** A small new picture of [c] (RGB 565: half the memory; the replay keeps a few seconds of them). */
    private fun crop(pic: Bitmap, c: Crop): ImageBitmap {
        val out = Bitmap.createBitmap(OUT_W, OUT_H, Bitmap.Config.RGB_565)
        Canvas(out).drawBitmap(
            pic,
            Rect(c.left.toInt(), c.top.toInt(), c.right.toInt().coerceAtMost(pic.width), c.bottom.toInt().coerceAtMost(pic.height)),
            RectF(0f, 0f, OUT_W.toFloat(), OUT_H.toFloat()),
            paint,
        )
        return out.asImageBitmap()
    }

    private fun wholeView(w: Int, h: Int): Crop {
        // The middle of the picture at the crop's shape, so the helper can see where the camera points.
        val aspect = OUT_W.toFloat() / OUT_H
        var cw = w.toFloat(); var ch = cw / aspect
        if (ch > h) { ch = h.toFloat(); cw = ch * aspect }
        return Crop((w - cw) / 2, (h - ch) / 2, cw, ch)
    }

    override fun stop() {
        val s = session ?: return
        session = null
        s.alive = false
        s.analysis?.let { a ->
            a.clearAnalyzer()
            runCatching { provider?.unbind(a) }
        }
        s.analysis = null
        // This run's tracker is closed on this run's own thread, after any frame it is working on.
        s.exec.execute { s.landmarker?.close(); s.landmarker = null; s.upright = null; s.smoother.reset() }
        s.exec.shutdown()
    }

    companion object {
        /** Size of the mouth pictures (5 : 3). */
        const val OUT_W = 250
        const val OUT_H = 150

        /** This many failed frames in a row is an error (shown, and the camera is let go). */
        const val FAILURES = 30
    }
}
