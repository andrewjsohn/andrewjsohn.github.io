package com.andrewjsohn.malpan.gaze

import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableFloatStateOf
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue

/**
 * Look mode, minus the camera and the screen: calibration, then following which box he looks at.
 *
 * Calibration: each box lights up in turn. The helper has him look at it and presses ✓ (or the switch); about a second
 * of gaze is then recorded. That goes round all the boxes twice. Each round is checked against a model made from
 * the other, which gives an honest score of how well his gaze can be told apart at this number of boxes.
 */
class LookController(val boxes: Int, model: GazeModel? = null) {
    enum class Phase { CALIBRATE, RESULT, READY }

    var phase by mutableStateOf(if (model != null) Phase.READY else Phase.CALIBRATE)
        private set
    var model by mutableStateOf(model)
        private set

    /** Calibration step, 0 until [steps]. */
    var step by mutableIntStateOf(0)
        private set
    val steps: Int get() = boxes * ROUNDS

    /** The box to look at in this calibration step. */
    val target: Int get() = (step % boxes).let { if (step / boxes % 2 == 0) it else boxes - 1 - it }

    /** Recording this step's gaze (after ✓ was pressed). */
    var recording by mutableStateOf(false)
        private set
    var progress by mutableFloatStateOf(0f)
        private set

    /** How well the boxes could be told apart in calibration (0–1). */
    var score by mutableStateOf<Float?>(null)
        private set

    /** The box he looks at now (null: none, or not known). */
    var looked by mutableStateOf<Int?>(null)
        private set
    var face by mutableStateOf(FaceStatus.NO_FACE)
        private set

    /** His gaze has matched none of the calibrated boxes for a while: he or the phone has probably moved. */
    var drifted by mutableStateOf(false)
        private set

    /** Camera frames per second, for the helper's status line. */
    var fps by mutableIntStateOf(0)
        private set

    private val rounds = List(ROUNDS) { List(boxes) { ArrayList<FloatArray>() } }
    private var lastTime = Long.MIN_VALUE
    private var recordFrom = 0L
    private val smoother = GazeSmoother()
    private val frameTimes = ArrayDeque<Long>()

    fun onReading(r: GazeReading) {
        face = r.status
        lastTime = r.timeMs
        frameTimes.addLast(r.timeMs)
        while (frameTimes.isNotEmpty() && r.timeMs - frameTimes.first() > 1000) frameTimes.removeFirst()
        fps = frameTimes.size
        when (phase) {
            Phase.CALIBRATE -> if (recording) {
                val f = r.features ?: return
                if (r.timeMs < recordFrom) return
                val bucket = rounds[step / boxes][target]
                bucket += f
                progress = bucket.size / SAMPLES.toFloat()
                if (bucket.size >= SAMPLES) next()
            }
            Phase.READY -> {
                val m = model ?: return
                looked = smoother.update(r, m)
                // Only judged while his eyes are seen: a lost face is shown separately.
                if (r.features != null) drifted = smoother.farSince?.let { r.timeMs - it > DRIFT_MS } ?: false
            }
            Phase.RESULT -> {}
        }
    }

    /**
     * The helper's ✓ (on screen, a switch, or a volume key). In calibration it starts recording the lit box; after
     * calibration it starts using look mode. In use, returns the box he is looking at (null if none), to be opened.
     */
    fun confirm(): Int? {
        when (phase) {
            Phase.CALIBRATE -> if (!recording) {
                recording = true
                progress = 0f
                // His eyes may still be settling on the box when ✓ is pressed.
                recordFrom = if (lastTime == Long.MIN_VALUE) Long.MIN_VALUE else lastTime + SETTLE_MS
            }
            Phase.RESULT -> start()
            Phase.READY -> return looked
        }
        return null
    }

    /** Starts look mode with the calibration just made. */
    fun start() {
        if (model == null) return
        phase = Phase.READY
        smoother.reset()
        looked = null
        drifted = false
    }

    /** Throws the calibration away and starts it again. */
    fun recalibrate() {
        rounds.forEach { r -> r.forEach { it.clear() } }
        step = 0
        recording = false
        progress = 0f
        score = null
        model = null
        looked = null
        drifted = false
        smoother.reset()
        phase = Phase.CALIBRATE
    }

    /** Back one calibration step (the helper saw he looked away), redoing that box. */
    fun redoStep() {
        if (phase != Phase.CALIBRATE) return
        if (recording) {
            rounds[step / boxes][target].clear()
        } else if (step > 0) {
            step--
            rounds[step / boxes][target].clear()
        }
        recording = false
        progress = 0f
    }

    private fun next() {
        recording = false
        progress = 0f
        if (step + 1 < steps) { step++; return }
        val all = List(boxes) { z -> rounds.flatMap { it[z] } }
        val m = GazeModel.train(all) ?: return recalibrate()
        val a = GazeModel.accuracy(rounds[0], rounds[1])
        val b = GazeModel.accuracy(rounds[1], rounds[0])
        score = if (a != null && b != null) (a + b) / 2 else null
        model = m
        phase = Phase.RESULT
    }

    companion object {
        const val ROUNDS = 2
        /** Frames recorded per box per round (about a second). */
        const val SAMPLES = 20
        const val SETTLE_MS = 350L
        const val DRIFT_MS = 3000L

        /** How the boxes sit on a sideways screen: rows × columns. */
        fun grid(boxes: Int): Pair<Int, Int> = when (boxes) {
            2 -> 1 to 2
            3 -> 1 to 3
            4 -> 2 to 2
            else -> 2 to 3
        }

        val CHOICES = listOf(2, 3, 4, 6)
    }
}
