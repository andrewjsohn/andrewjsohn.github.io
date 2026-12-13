package com.andrewjsohn.malpan.gaze

import android.content.Context
import android.os.SystemClock
import android.util.Size
import androidx.camera.core.CameraSelector
import androidx.camera.core.ImageAnalysis
import androidx.camera.core.ImageProxy
import androidx.camera.core.resolutionselector.ResolutionSelector
import androidx.camera.core.resolutionselector.ResolutionStrategy
import androidx.camera.lifecycle.ProcessCameraProvider
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.core.content.ContextCompat
import androidx.lifecycle.LifecycleOwner
import com.google.mediapipe.framework.image.BitmapImageBuilder
import com.google.mediapipe.tasks.core.BaseOptions
import com.google.mediapipe.tasks.core.Delegate
import com.google.mediapipe.tasks.vision.core.ImageProcessingOptions
import com.google.mediapipe.tasks.vision.core.RunningMode
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarker
import com.google.mediapipe.tasks.vision.facelandmarker.FaceLandmarkerResult
import kotlinx.coroutines.channels.BufferOverflow
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import java.util.concurrent.ExecutorService
import java.util.concurrent.Executors

/** Where gaze readings come from: the front camera on the phone, a stand-in in tests. */
interface GazeSource {
    val readings: SharedFlow<GazeReading>

    /** A problem to show the helper (camera or face model would not start), or null. */
    val error: StateFlow<String?>

    /** True if the camera permission must be granted before [start]. */
    val needsCameraPermission: Boolean

    /** [rotation] is the screen's rotation (Surface.ROTATION_*), so pictures are turned upright for face finding. */
    fun start(owner: LifecycleOwner, rotation: Int)
    fun stop()
}

/** Makes the gaze source for look mode. Tests swap in a fake. */
val LocalGazeSource = staticCompositionLocalOf<(Context) -> GazeSource> { { CameraGaze(it) } }

/**
 * Front camera → MediaPipe Face Landmarker (on the phone, no internet) → [GazeReading]s, about 15–30 a second.
 * Pictures are looked at one by one and thrown away; nothing is saved or sent anywhere.
 */
class CameraGaze(context: Context) : GazeSource {
    private val context = context.applicationContext
    private val _readings = MutableSharedFlow<GazeReading>(extraBufferCapacity = 8, onBufferOverflow = BufferOverflow.DROP_OLDEST)
    override val readings: SharedFlow<GazeReading> = _readings
    private val _error = MutableStateFlow<String?>(null)
    override val error: StateFlow<String?> = _error
    override val needsCameraPermission = true

    private var executor: ExecutorService? = null
    private var provider: ProcessCameraProvider? = null
    private var analysis: ImageAnalysis? = null

    // Only touched on the analysis thread.
    private var landmarker: FaceLandmarker? = null
    private var lastStamp = 0L
    private var failures = 0

    @Volatile private var running = false

    override fun start(owner: LifecycleOwner, rotation: Int) {
        if (running) return
        running = true
        _error.value = null
        val exec = Executors.newSingleThreadExecutor()
        executor = exec
        exec.execute {
            try {
                landmarker = FaceLandmarker.createFromOptions(
                    context,
                    FaceLandmarker.FaceLandmarkerOptions.builder()
                        .setBaseOptions(BaseOptions.builder().setModelAssetPath(MODEL).setDelegate(Delegate.CPU).build())
                        .setRunningMode(RunningMode.VIDEO)
                        .setNumFaces(1)
                        .setOutputFaceBlendshapes(true)
                        .setMinFaceDetectionConfidence(0.5f)
                        .setMinFacePresenceConfidence(0.5f)
                        .setMinTrackingConfidence(0.5f)
                        .build(),
                )
            } catch (t: Throwable) {
                _error.value = "얼굴 인식을 시작하지 못했어요 · Face tracking failed to start (${t.javaClass.simpleName}: ${t.message})"
            }
        }
        val future = ProcessCameraProvider.getInstance(context)
        future.addListener({
            if (!running) return@addListener
            try {
                val p = future.get()
                provider = p
                val a = ImageAnalysis.Builder()
                    .setResolutionSelector(
                        ResolutionSelector.Builder()
                            .setResolutionStrategy(ResolutionStrategy(Size(640, 480), ResolutionStrategy.FALLBACK_RULE_CLOSEST_HIGHER_THEN_LOWER))
                            .build(),
                    )
                    .setBackpressureStrategy(ImageAnalysis.STRATEGY_KEEP_ONLY_LATEST)
                    .setOutputImageFormat(ImageAnalysis.OUTPUT_IMAGE_FORMAT_RGBA_8888)
                    // Otherwise CameraX uses the rotation from when it was first set up, which may still be upright.
                    .setTargetRotation(rotation)
                    .build()
                a.setAnalyzer(exec, ::analyze)
                analysis?.let { p.unbind(it) }
                p.bindToLifecycle(owner, CameraSelector.DEFAULT_FRONT_CAMERA, a)
                analysis = a
            } catch (t: Throwable) {
                _error.value = "앞 카메라를 열지 못했어요 · Couldn't open the front camera (${t.javaClass.simpleName}: ${t.message})"
            }
        }, ContextCompat.getMainExecutor(context))
    }

    private fun analyze(image: ImageProxy) {
        image.use { img ->
            val lm = landmarker ?: return
            if (!running) return
            try {
                val rotation = img.imageInfo.rotationDegrees
                val bitmap = img.toBitmap()
                // VIDEO mode needs strictly increasing times.
                val now = SystemClock.uptimeMillis().coerceAtLeast(lastStamp + 1)
                lastStamp = now
                val result = lm.detectForVideo(
                    BitmapImageBuilder(bitmap).build(),
                    ImageProcessingOptions.builder().setRotationDegrees(rotation).build(),
                    now,
                )
                // Points come back in the picture as given (not turned), so its own width/height make them square.
                val aspect = bitmap.width.toFloat() / bitmap.height
                failures = 0
                _readings.tryEmit(read(result, aspect, now))
            } catch (t: Throwable) {
                // One bad frame is skipped; only a run of them is shown to the helper.
                if (++failures >= 30) _error.value = "얼굴 인식 오류 · Face tracking error (${t.javaClass.simpleName}: ${t.message})"
            }
        }
    }

    private fun read(result: FaceLandmarkerResult, aspect: Float, now: Long): GazeReading {
        val face = result.faceLandmarks().firstOrNull() ?: return GazeReading.none(FaceStatus.NO_FACE, now)
        val x = FloatArray(face.size) { face[it].x() }
        val y = FloatArray(face.size) { face[it].y() }
        val scores = HashMap<String, Float>()
        result.faceBlendshapes().ifPresent { all -> all.firstOrNull()?.forEach { scores[it.categoryName()] = it.score() } }
        return GazeFeatures.extract(x, y, aspect, scores, now)
    }

    override fun stop() {
        running = false
        analysis?.let { a ->
            a.clearAnalyzer()
            runCatching { provider?.unbind(a) }
        }
        analysis = null
        executor?.let { exec ->
            exec.execute { landmarker?.close(); landmarker = null }
            exec.shutdown()
        }
        executor = null
    }

    companion object {
        /** MediaPipe's face landmarker model (Apache 2.0), in the app's assets. */
        const val MODEL = "face_landmarker.task"
    }
}
