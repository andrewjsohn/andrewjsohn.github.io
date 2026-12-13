package com.andrewjsohn.malpan.lips

import kotlin.math.max
import kotlin.math.sqrt

/** One mouth frame: its numbers ([LipFeatures]) and when it was seen (ms on a steady clock). */
class TimedFeatures(val timeMs: Long, val f: FloatArray)

/**
 * Finds where he starts and stops mouthing something, from how fast the mouth numbers change ("moving energy"),
 * with two thresholds (hysteresis): it starts when the energy stays above the upper one for a moment, and ends when
 * it has stayed below the lower one for [stillMs]. The thresholds rise above the camera's own jitter, measured while
 * he is still.
 */
class MotionSegmenter(
    val stillMs: Long = 800,
    val preMs: Long = 400,
    val maxMs: Long = 4000,
    /** Shortest time the mouth must really be moving (not counting the slowing down after) for a phrase. */
    val minMs: Long = 300,
) {
    sealed interface Result {
        class Segment(val frames: List<TimedFeatures>) : Result
        class Rejected(val reason: Reason) : Result
    }

    enum class Reason { TOO_SHORT, NO_MOVEMENT, FACE_LOST }

    /** Smoothed moving energy (changes per second). */
    var energy = 0f
        private set

    /** Energy as a share of the start threshold, for the helper's meter (1 = enough to start). */
    val level: Float get() = (energy / on).coerceIn(0f, 2f)

    /** Mouth is moving (a segment is being captured). */
    var moving = false
        private set

    private var floor = 0f
    private val on get() = max(ON_MIN, floor * 2.5f)
    private val off get() = max(OFF_MIN, floor * 1.6f)

    private var smooth: FloatArray? = null
    private var lastT = Long.MIN_VALUE
    private var lastSeen = Long.MIN_VALUE
    private var above = 0
    private val history = ArrayDeque<TimedFeatures>()
    private val frames = ArrayList<TimedFeatures>()
    private var startT = 0L
    private var lastMoving = 0L
    private var active = 0L

    fun reset() {
        energy = 0f; moving = false; smooth = null; lastT = Long.MIN_VALUE; above = 0
        history.clear(); frames.clear()
    }

    /** Feeds one frame ([f] null: no face). Returns a finished (or refused) segment, else null. */
    fun feed(t: Long, f: FloatArray?): Result? {
        if (f == null) {
            if (moving && lastSeen != Long.MIN_VALUE && t - lastSeen > FACE_GAP_MS) return end(faceLost = true)
            return null
        }
        lastSeen = t
        val prev = smooth
        val s = if (prev == null || prev.size != f.size) f.copyOf() else FloatArray(f.size) { prev[it] + (f[it] - prev[it]) * SMOOTH }
        val dt = if (lastT == Long.MIN_VALUE) 0L else t - lastT
        var inst = 0f
        if (prev != null && prev.size == f.size && dt in 1..500) {
            var sum = 0f
            for (i in s.indices) {
                val d = (s[i] - prev[i]) / LipFeatures.range(i)
                sum += d * d
            }
            inst = sqrt(sum / s.size) * 1000f / dt * GAIN
            energy += (inst - energy) * 0.4f
        }
        smooth = s
        lastT = t
        val frame = TimedFeatures(t, f)
        if (!moving) {
            // While still, learn how much the numbers jitter on their own.
            if (energy < on) floor += (energy - floor) * 0.03f
            history.addLast(frame)
            while (history.isNotEmpty() && t - history.first().timeMs > preMs) history.removeFirst()
            above = if (energy > on) above + 1 else 0
            if (above >= 2) {
                moving = true
                frames.clear(); frames.addAll(history)
                startT = history.first().timeMs
                lastMoving = t
                active = 0L
            }
            return null
        }
        frames += frame
        if (inst > on && dt in 1..500) active += dt
        if (energy > off) lastMoving = t
        if (t - startT >= maxMs) return end()
        if (t - lastMoving >= stillMs) return end()
        return null
    }

    /** Ends now (the helper pressed stop): what was captured so far, or null if nothing had started. */
    fun finish(): Result? = if (moving) end() else null

    private fun end(faceLost: Boolean = false): Result {
        val stop = lastMoving + TAIL_MS
        val kept = frames.filter { it.timeMs <= stop }
        val dur = active
        moving = false
        above = 0
        frames.clear(); history.clear()
        return when {
            kept.size < 3 -> Result.Rejected(if (faceLost) Reason.FACE_LOST else Reason.NO_MOVEMENT)
            dur < minMs -> Result.Rejected(Reason.TOO_SHORT)
            else -> Result.Segment(kept)
        }
    }

    companion object {
        const val ON_MIN = 0.35f
        const val OFF_MIN = 0.2f
        const val SMOOTH = 0.6f
        const val GAIN = 1f
        const val TAIL_MS = 150L
        const val FACE_GAP_MS = 600L
    }
}

/** Puts a segment on an even clock ([fps] frames a second), so takes recorded at different frame rates compare. */
object Resample {
    fun even(frames: List<TimedFeatures>, fps: Int = LipCodec.FPS): List<FloatArray> {
        if (frames.isEmpty()) return emptyList()
        val step = 1000.0 / fps
        val t0 = frames.first().timeMs
        val span = frames.last().timeMs - t0
        val n = (span / step).toInt() + 1
        val out = ArrayList<FloatArray>(n)
        var j = 0
        for (k in 0 until n) {
            val t = t0 + k * step
            while (j < frames.size - 2 && frames[j + 1].timeMs < t) j++
            val a = frames[j]
            val b = frames[minOf(j + 1, frames.size - 1)]
            val w = if (b.timeMs == a.timeMs) 0f else ((t - a.timeMs) / (b.timeMs - a.timeMs)).toFloat().coerceIn(0f, 1f)
            out += FloatArray(a.f.size) { a.f[it] + (b.f[it] - a.f[it]) * w }
        }
        return out
    }
}
