package com.andrewjsohn.malpan.gaze

/**
 * Which box he is looking at, learned from calibration: for every box, the average gaze numbers while he looked at
 * it. A new frame goes to the box whose average it is closest to, each number weighed by how steady it was during
 * calibration (so jittery numbers count for less).
 *
 * Deliberately simple: with only a few big boxes, picking "the nearest of a few" is much more forgiving than trying
 * to work out an exact point on the screen.
 */
class GazeModel private constructor(
    val zones: Int,
    private val centers: Array<FloatArray>,
    private val variance: FloatArray,
) {
    /** Distance from [f] to each box's average, in "typical wobbles" squared, averaged over the numbers. */
    fun distances(f: FloatArray): FloatArray = FloatArray(zones) { z ->
        val c = centers[z]
        var sum = 0f
        for (j in f.indices) {
            val d = f[j] - c[j]
            // Capped, so one number far off (a twitch, a lid) can't outweigh all the others.
            sum += minOf(d * d / variance[j], CAP)
        }
        sum / f.size
    }

    /** The nearest box, or null when even the nearest is far off (looking away, or he has moved a lot since). */
    fun classify(f: FloatArray): Int? {
        val d = distances(f)
        var best = 0
        for (z in 1 until zones) if (d[z] < d[best]) best = z
        return if (d[best] > FAR) null else best
    }

    companion object {
        /** Share of a number's overall spread mixed into its steadiness, so no single number gets all the say. */
        private const val SHRINK = 0.2f
        /** Beyond this (about 3.5 "wobbles" on average) a frame matches no box. */
        const val FAR = 12f
        /** Most any one number can add (6 "wobbles"). */
        const val CAP = 36f
        /**
         * Smallest wobble each number is given: eye and head ratios move by a few hundredths between frames, look
         * scores (0–1) by a few. Without it, a number that barely moved during calibration would decide everything.
         */
        private fun floor(j: Int): Float = if (j < 8) 0.02f * 0.02f else 0.04f * 0.04f
        const val MIN_SAMPLES = 5

        /** [samples] holds, for each box, the gaze numbers recorded while he looked at it. Null if too few. */
        fun train(samples: List<List<FloatArray>>): GazeModel? {
            val k = samples.size
            if (k < 2 || samples.any { it.size < MIN_SAMPLES }) return null
            val dims = samples[0][0].size
            val centers = Array(k) { z ->
                FloatArray(dims) { j -> samples[z].sumOf { it[j].toDouble() }.toFloat() / samples[z].size }
            }
            val n = samples.sumOf { it.size }
            val all = FloatArray(dims) { j -> samples.sumOf { s -> s.sumOf { it[j].toDouble() } }.toFloat() / n }
            val variance = FloatArray(dims) { j ->
                var within = 0.0
                var total = 0.0
                samples.forEachIndexed { z, s ->
                    s.forEach {
                        val a = it[j] - centers[z][j]; within += a * a
                        val b = it[j] - all[j]; total += b * b
                    }
                }
                val w = (within / (n - k).coerceAtLeast(1)).toFloat()
                val t = (total / (n - 1).coerceAtLeast(1)).toFloat()
                maxOf((1 - SHRINK) * w + SHRINK * t, floor(j))
            }
            return GazeModel(k, centers, variance)
        }

        /** Share of [test]'s frames that a model trained on [train] puts in the right box (0–1), or null. */
        fun accuracy(train: List<List<FloatArray>>, test: List<List<FloatArray>>): Float? {
            val m = train(train) ?: return null
            var right = 0
            var all = 0
            test.forEachIndexed { z, s -> s.forEach { all++; if (m.classify(it) == z) right++ } }
            return if (all == 0) null else right.toFloat() / all
        }
    }
}

/**
 * Steadies the box choice between frames: the numbers are averaged over the last few frames, a new box has to win
 * for [holdMs] before the highlight moves to it, and a short blink or lost frame doesn't drop the highlight.
 */
class GazeSmoother(private val alpha: Float = 0.35f, private val holdMs: Long = 300, private val lostMs: Long = 700) {
    private var avg: FloatArray? = null
    private var lastSeen = Long.MIN_VALUE
    private var pending = false
    private var candidate: Int? = null
    private var candidateSince = 0L

    /** The box shown as "looked at" now (null: none). */
    var current: Int? = null
        private set

    /** Frames in a row (in time) that matched no box at all. */
    var farSince: Long? = null
        private set

    fun reset() {
        avg = null; pending = false; candidate = null; current = null; farSince = null; lastSeen = Long.MIN_VALUE
    }

    fun update(r: GazeReading, model: GazeModel): Int? {
        val f = r.features
        if (f == null) {
            if (lastSeen != Long.MIN_VALUE && r.timeMs - lastSeen > lostMs) { current = null; pending = false; avg = null; farSince = null }
            return current
        }
        lastSeen = r.timeMs
        val a = avg?.takeIf { it.size == f.size }?.let { prev -> FloatArray(f.size) { prev[it] + alpha * (f[it] - prev[it]) } } ?: f.copyOf()
        avg = a
        val z = model.classify(a)
        if (z == null) {
            if (farSince == null) farSince = r.timeMs
        } else {
            farSince = null
        }
        when {
            z == current -> pending = false
            !pending || z != candidate -> { pending = true; candidate = z; candidateSince = r.timeMs }
            // From nothing lit, a box lights a little sooner than it takes to move from one box to another.
            r.timeMs - candidateSince >= (if (current == null) holdMs / 2 else holdMs) -> { current = z; pending = false }
        }
        return current
    }
}
