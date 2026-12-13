package com.andrewjsohn.malpan.gaze

import kotlin.math.abs
import kotlin.math.hypot

/** Whether the camera could see what it needs in one frame. */
enum class FaceStatus { NO_FACE, EYES_CLOSED, OK }

/**
 * One camera frame, reduced to a handful of numbers that change with where the eyes point ([features], null when
 * the face isn't seen or the eyes are shut). Camera pictures are never kept: only these numbers leave the camera code.
 */
class GazeReading(
    val features: FloatArray?,
    val status: FaceStatus,
    /** Milliseconds on a steady clock (only differences matter). */
    val timeMs: Long,
) {
    companion object {
        fun none(status: FaceStatus, timeMs: Long) = GazeReading(null, status, timeMs)
    }
}

/**
 * Turns MediaPipe's face points (478 of them, irises included) and its "eye look" scores into gaze numbers.
 *
 * Nothing here knows where the screen is: a short calibration (look at each box in turn) teaches [GazeModel] which
 * numbers go with which box, so the phone can sit at any angle beside the bed.
 */
object GazeFeatures {
    // Point numbers in MediaPipe's face mesh. "Right" is his right eye (on the left of an unmirrored picture).
    const val R_OUTER = 33
    const val R_INNER = 133
    const val R_UPPER = 159
    const val R_LOWER = 145
    const val R_IRIS = 468
    const val L_INNER = 362
    const val L_OUTER = 263
    const val L_UPPER = 386
    const val L_LOWER = 374
    const val L_IRIS = 473
    const val NOSE_TIP = 1
    const val POINTS = 478

    /** MediaPipe's own estimates of where each eye looks (0–1 each). */
    val LOOK_SCORES = listOf(
        "eyeLookInLeft", "eyeLookOutLeft", "eyeLookUpLeft", "eyeLookDownLeft",
        "eyeLookInRight", "eyeLookOutRight", "eyeLookUpRight", "eyeLookDownRight",
    )

    /** Number of gaze numbers per frame. */
    const val SIZE = 8 + 8

    /** Above this blink score for both eyes, the eyes count as shut and the frame is skipped. */
    const val BLINK = 0.55f

    /**
     * [x] and [y] are MediaPipe's normalized point positions (0–1 across the picture's width and height); [aspect] is
     * the picture's width / height, so distances come out the same in both directions. [scores] are the face
     * blendshape scores by name (may be empty).
     */
    fun extract(x: FloatArray, y: FloatArray, aspect: Float, scores: Map<String, Float>, timeMs: Long): GazeReading {
        if (x.size < POINTS || y.size < POINTS) return GazeReading.none(FaceStatus.NO_FACE, timeMs)
        val blinkL = scores["eyeBlinkLeft"] ?: 0f
        val blinkR = scores["eyeBlinkRight"] ?: 0f
        if (blinkL > BLINK && blinkR > BLINK) return GazeReading.none(FaceStatus.EYES_CLOSED, timeMs)
        fun px(i: Int) = x[i] * aspect
        fun py(i: Int) = y[i]

        val right = eye(px(R_INNER), py(R_INNER), px(R_OUTER), py(R_OUTER), px(R_UPPER), py(R_UPPER), px(R_LOWER), py(R_LOWER), px(R_IRIS), py(R_IRIS))
        val left = eye(px(L_INNER), py(L_INNER), px(L_OUTER), py(L_OUTER), px(L_UPPER), py(L_UPPER), px(L_LOWER), py(L_LOWER), px(L_IRIS), py(L_IRIS))
        if (right == null || left == null) return GazeReading.none(FaceStatus.NO_FACE, timeMs)
        // Without blendshapes, nearly shut lids also mean "skip".
        if (scores.isEmpty() && right[2] < 0.06f && left[2] < 0.06f) return GazeReading.none(FaceStatus.EYES_CLOSED, timeMs)

        // Head turn and tilt: where the nose tip sits relative to the line between the eyes.
        val rcx = (px(R_INNER) + px(R_OUTER)) / 2; val rcy = (py(R_INNER) + py(R_OUTER)) / 2
        val lcx = (px(L_INNER) + px(L_OUTER)) / 2; val lcy = (py(L_INNER) + py(L_OUTER)) / 2
        val d = hypot(lcx - rcx, lcy - rcy)
        if (d < 1e-4f) return GazeReading.none(FaceStatus.NO_FACE, timeMs)
        val ax = (lcx - rcx) / d; val ay = (lcy - rcy) / d
        val nx = px(NOSE_TIP) - (rcx + lcx) / 2; val ny = py(NOSE_TIP) - (rcy + lcy) / 2
        val yaw = (nx * ax + ny * ay) / d
        val pitch = (-nx * ay + ny * ax) / d

        val f = FloatArray(SIZE)
        f[0] = right[0]; f[1] = right[1]; f[2] = right[2]
        f[3] = left[0]; f[4] = left[1]; f[5] = left[2]
        f[6] = yaw; f[7] = pitch
        LOOK_SCORES.forEachIndexed { i, name -> f[8 + i] = scores[name] ?: 0f }
        return GazeReading(f, FaceStatus.OK, timeMs)
    }

    /**
     * One eye: how far along the eye the iris sits (0 = inner corner, 1 = outer), where it sits between the lids
     * (0 = upper lid, 1 = lower), and how open the eye is (lid gap / eye width). Null for a degenerate eye.
     */
    internal fun eye(
        innerX: Float, innerY: Float, outerX: Float, outerY: Float,
        upperX: Float, upperY: Float, lowerX: Float, lowerY: Float,
        irisX: Float, irisY: Float,
    ): FloatArray? {
        val w = hypot(outerX - innerX, outerY - innerY)
        if (w < 1e-4f) return null
        val ux = (outerX - innerX) / w; val uy = (outerY - innerY) / w
        // Across the eye (perpendicular to corner-to-corner).
        val vx = -uy; val vy = ux
        fun along(px: Float, py: Float) = ((px - innerX) * ux + (py - innerY) * uy) / w
        fun across(px: Float, py: Float) = ((px - innerX) * vx + (py - innerY) * vy) / w
        val top = across(upperX, upperY)
        val bottom = across(lowerX, lowerY)
        val gap = bottom - top
        val between = if (abs(gap) < 1e-4f) 0.5f else (across(irisX, irisY) - top) / gap
        return floatArrayOf(along(irisX, irisY), between, abs(gap))
    }
}
