package com.andrewjsohn.malpan.lips

import kotlin.math.hypot
import kotlin.math.max
import kotlin.math.min

/**
 * Turns MediaPipe's face points and blendshape scores into the numbers that describe his mouth in one frame.
 *
 * Pure Kotlin (no Android), so it is unit-tested. Distances are divided by the distance between the outer eye
 * corners, so how far he is from the tablet does not matter.
 */
object LipFeatures {
    /** MediaPipe's mouth blendshapes (0–1 each). */
    val BLENDSHAPES = listOf(
        "jawOpen", "mouthClose", "mouthFunnel", "mouthPucker", "mouthLeft", "mouthRight",
        "mouthSmileLeft", "mouthSmileRight", "mouthFrownLeft", "mouthFrownRight",
        "mouthStretchLeft", "mouthStretchRight", "mouthRollLower", "mouthRollUpper",
        "mouthShrugLower", "mouthShrugUpper", "mouthPressLeft", "mouthPressRight",
        "mouthLowerDownLeft", "mouthLowerDownRight", "mouthUpperUpLeft", "mouthUpperUpRight",
        "mouthDimpleLeft", "mouthDimpleRight",
    )

    /** The lip shape numbers after the blendshapes: inner width, inner height, outer width, outer height. */
    const val GEOMETRY = 4

    /** Numbers per frame. */
    val SIZE = BLENDSHAPES.size + GEOMETRY

    /** The largest value each number is expected to reach (blendshapes 1; lip sizes / eye distance about 2). */
    fun range(i: Int): Float = if (i < BLENDSHAPES.size) 1f else 2f

    // Point numbers in MediaPipe's face mesh.
    const val OUTER_LEFT = 61
    const val OUTER_RIGHT = 291
    const val OUTER_TOP = 0
    const val OUTER_BOTTOM = 17
    const val INNER_LEFT = 78
    const val INNER_RIGHT = 308
    const val INNER_TOP = 13
    const val INNER_BOTTOM = 14
    const val EYE_R = 33
    const val EYE_L = 263
    const val POINTS = 468

    /**
     * [x], [y]: MediaPipe's normalised points (0–1 of the picture's width and height); [aspect] the picture's width /
     * height, so distances come out the same both ways. Null when the face is not there or is degenerate.
     */
    fun extract(x: FloatArray, y: FloatArray, aspect: Float, scores: Map<String, Float>): FloatArray? {
        if (x.size < POINTS || y.size < POINTS) return null
        fun d(a: Int, b: Int) = hypot((x[a] - x[b]) * aspect, y[a] - y[b])
        val face = d(EYE_R, EYE_L)
        if (face < 1e-3f) return null
        val f = FloatArray(SIZE)
        BLENDSHAPES.forEachIndexed { i, name -> f[i] = (scores[name] ?: 0f).coerceIn(0f, 1f) }
        val g = BLENDSHAPES.size
        f[g] = d(INNER_LEFT, INNER_RIGHT) / face
        f[g + 1] = d(INNER_TOP, INNER_BOTTOM) / face
        f[g + 2] = d(OUTER_LEFT, OUTER_RIGHT) / face
        f[g + 3] = d(OUTER_TOP, OUTER_BOTTOM) / face
        return f
    }

    /**
     * Where to crop for the mouth view, in pixels of an upright picture [w] × [h]: the middle of the mouth and the
     * eye distance (which sets the crop's size, so it stays steady while the mouth opens and closes). [x], [y] as in
     * [extract], for that upright picture.
     */
    fun mouthSpot(x: FloatArray, y: FloatArray, w: Int, h: Int): MouthSpot? {
        if (x.size < POINTS || y.size < POINTS) return null
        val eye = hypot((x[EYE_R] - x[EYE_L]) * w, (y[EYE_R] - y[EYE_L]) * h)
        if (eye < 4f) return null
        val cx = (x[OUTER_LEFT] + x[OUTER_RIGHT] + x[OUTER_TOP] + x[OUTER_BOTTOM]) / 4 * w
        val cy = (y[OUTER_LEFT] + y[OUTER_RIGHT] + y[OUTER_TOP] + y[OUTER_BOTTOM]) / 4 * h
        return MouthSpot(cx, cy, eye)
    }
}

/** The middle of the mouth and the eye distance, in pixels. */
data class MouthSpot(val cx: Float, val cy: Float, val eye: Float)

/** A crop rectangle in pixels. */
data class Crop(val left: Float, val top: Float, val width: Float, val height: Float) {
    val right get() = left + width
    val bottom get() = top + height
}

/**
 * Keeps the mouth crop steady: it follows the mouth smoothly (small jitters are ignored), with a margin round the lips,
 * at [aspect] (width / height) — the same as the pictures shown.
 */
class CropSmoother(private val aspect: Float = 5f / 3f, private val widthPerEye: Float = 1.7f) {
    private var cx = Float.NaN
    private var cy = 0f
    private var eye = 0f

    fun reset() { cx = Float.NaN }

    /** The crop for this frame's [spot], kept inside a [w] × [h] picture. */
    fun update(spot: MouthSpot, w: Int, h: Int): Crop {
        if (cx.isNaN()) {
            cx = spot.cx; cy = spot.cy; eye = spot.eye
        } else {
            // Deadband: the crop moves only when the mouth has really moved, so the picture does not swim.
            val dead = eye * 0.03f
            fun follow(cur: Float, to: Float, a: Float): Float {
                val dd = to - cur
                return if (kotlin.math.abs(dd) <= dead) cur else cur + (dd - kotlin.math.sign(dd) * dead) * a
            }
            cx = follow(cx, spot.cx, 0.35f)
            cy = follow(cy, spot.cy, 0.35f)
            eye += (spot.eye - eye) * 0.08f
        }
        var cw = eye * widthPerEye
        var ch = cw / aspect
        // Never bigger than the picture.
        if (cw > w) { cw = w.toFloat(); ch = cw / aspect }
        if (ch > h) { ch = h.toFloat(); cw = ch * aspect }
        // A little below the lips' middle, so an opened jaw stays in view.
        val midY = cy + ch * 0.06f
        val left = (cx - cw / 2).coerceIn(0f, max(0f, w - cw))
        val top = (midY - ch / 2).coerceIn(0f, max(0f, h - ch))
        return Crop(left, top, min(cw, w.toFloat()), min(ch, h.toFloat()))
    }
}
