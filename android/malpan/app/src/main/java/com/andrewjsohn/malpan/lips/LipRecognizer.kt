package com.andrewjsohn.malpan.lips

import com.andrewjsohn.malpan.data.LipTake
import java.util.Base64
import kotlin.math.ceil
import kotlin.math.max
import kotlin.math.min
import kotlin.math.roundToInt
import kotlin.math.sqrt

/** Dynamic Time Warping: how different two mouth movements are, allowing one to be said faster or slower. */
object Dtw {
    /**
     * Length-normalised cost of the best alignment of [a] and [b] (0 = the same). Frames are compared by Euclidean
     * distance (divided by √size). The path stays within a Sakoe-Chiba band of [band] × the longer length around the
     * diagonal (made at least wide enough for the lengths to differ); [radius] sets the band in frames instead.
     */
    fun distance(a: List<FloatArray>, b: List<FloatArray>, band: Float = 0.25f, radius: Int? = null): Float {
        val n = a.size
        val m = b.size
        if (n == 0 || m == 0) return Float.POSITIVE_INFINITY
        val r = radius ?: max(2, ceil(band * max(n, m)).toInt())
        val inf = Float.POSITIVE_INFINITY
        var prev = FloatArray(m + 1) { inf }
        var cur = FloatArray(m + 1) { inf }
        prev[0] = 0f
        for (i in 1..n) {
            cur.fill(inf)
            // The diagonal, stretched for different lengths.
            val c = i.toDouble() * m / n
            val lo = max(1, (c - r).toInt())
            val hi = min(m, ceil(c + r).toInt())
            for (j in lo..hi) {
                val d = frame(a[i - 1], b[j - 1])
                val best = min(prev[j - 1], min(prev[j], cur[j - 1]))
                if (best < inf) cur[j] = d + best
            }
            val t = prev; prev = cur; cur = t
        }
        val total = prev[m]
        return if (total == inf) inf else total / (n + m)
    }

    private fun frame(x: FloatArray, y: FloatArray): Float {
        var s = 0f
        for (k in x.indices) { val d = x[k] - y[k]; s += d * d }
        return sqrt(s / x.size)
    }
}

/** How sure a reading is. */
enum class LipConfidence(val ko: String, val en: String) { SURE("확실", "sure"), LIKELY("아마", "maybe"), UNSURE("글쎄", "not sure") }

/** One guess: which taught phrase ([phrase], its place in the list), its cost, and how sure. */
data class LipGuess(val phrase: Int, val cost: Float, val confidence: LipConfidence)

/**
 * Recognises only the phrases taught to it: nearest neighbour over all the takes, by [Dtw] on numbers z-normalised
 * with the taught takes' own spread. [takes] is, for each phrase, its takes (each a sequence on [LipCodec.FPS]).
 */
class LipRecognizer(private val takes: List<List<List<FloatArray>>>) {
    private val dim = takes.firstNotNullOfOrNull { p -> p.firstNotNullOfOrNull { t -> t.firstOrNull()?.size } } ?: LipFeatures.SIZE
    private val mean = FloatArray(dim)
    private val std = FloatArray(dim) { 1f }
    private val normalised: List<List<List<FloatArray>>>

    init {
        var count = 0
        val sum = DoubleArray(dim)
        val sq = DoubleArray(dim)
        for (p in takes) for (t in p) for (f in t) if (f.size == dim) {
            count++
            for (k in 0 until dim) { sum[k] += f[k]; sq[k] += f[k].toDouble() * f[k] }
        }
        if (count > 0) for (k in 0 until dim) {
            val m = sum[k] / count
            mean[k] = m.toFloat()
            // A floor, so a number that hardly moved in teaching is not blown up into noise.
            std[k] = max(sqrt(max(0.0, sq[k] / count - m * m)).toFloat(), STD_FLOOR * LipFeatures.range(k))
        }
        normalised = takes.map { p -> p.map(::normalise) }
    }

    fun normalise(seq: List<FloatArray>): List<FloatArray> = seq.filter { it.size == dim }.map { f -> FloatArray(dim) { (f[it] - mean[it]) / std[it] } }

    /** Phrases that can be told apart (with at least one take). */
    val phraseCount: Int get() = takes.count { it.isNotEmpty() }

    /** Each phrase's best (lowest) cost against [seq], best first. Phrases without takes are left out. */
    fun rank(seq: List<FloatArray>): List<Pair<Int, Float>> {
        val q = normalise(seq)
        return normalised.mapIndexedNotNull { i, p ->
            if (p.isEmpty()) null else i to p.minOf { Dtw.distance(q, it) }
        }.sortedBy { it.second }
    }

    /**
     * The typical cost between two takes of the same phrase (the median of each take's nearest sibling), or null if no
     * phrase has two takes. A reading much further than this from everything was probably not a taught phrase.
     */
    val typical: Float? by lazy {
        val d = normalised.flatMap { p ->
            if (p.size < 2) emptyList() else p.indices.map { i -> p.indices.filter { it != i }.minOf { Dtw.distance(p[i], p[it]) } }
        }.sorted()
        if (d.isEmpty()) null else d[d.size / 2]
    }

    /** Up to [n] guesses, best first, each with how sure it is (from how far ahead of the next it is). */
    fun guesses(seq: List<FloatArray>, n: Int = 3): List<LipGuess> {
        val r = rank(seq)
        if (r.isEmpty()) return emptyList()
        val best = r[0].second
        val t = typical
        val far = t != null && best > t * FAR
        // 확실 (sure) needs more than being ahead of the rest: the movement must also be about as close to the phrase
        // as its own takes are to each other. With no phrase taught twice that can't be known, so never sure.
        val near = t != null && best <= t * NEAR
        return r.take(n).mapIndexed { k, (phrase, cost) ->
            val c = if (k == 0) {
                val second = r.getOrNull(1)?.second
                val ratio = if (second == null || second <= 0f) 0f else best / second
                when {
                    far -> LipConfidence.UNSURE
                    (second == null || ratio < SURE_RATIO) && near -> LipConfidence.SURE
                    second == null || ratio < SURE_RATIO -> LipConfidence.LIKELY
                    ratio < LIKELY_RATIO -> LipConfidence.LIKELY
                    else -> LipConfidence.UNSURE
                }
            } else {
                // A runner-up nearly as close as the best is still a fair guess.
                if (!far && best > 0f && best / cost >= LIKELY_RATIO) LipConfidence.LIKELY else LipConfidence.UNSURE
            }
            LipGuess(phrase, cost, c)
        }
    }

    companion object {
        const val STD_FLOOR = 0.03f
        const val SURE_RATIO = 0.7f
        const val LIKELY_RATIO = 0.87f
        const val FAR = 2.5f

        /** The best must be within this × [typical] to be called 확실 (sure). */
        const val NEAR = 1.5f

        /**
         * Leave-one-take-out check: each take is read by a recogniser taught everything else. Only takes whose phrase
         * has another take count (a phrase taught once can't be recognised without that take). Returns
         * (right, counted).
         */
        fun crossValidate(takes: List<List<List<FloatArray>>>): Pair<Int, Int> {
            var right = 0
            var total = 0
            for (p in takes.indices) for (t in takes[p].indices) {
                if (takes[p].size < 2) continue
                if (takes.count { it.isNotEmpty() } < 2) continue
                val rest = takes.mapIndexed { i, list -> if (i == p) list.filterIndexed { j, _ -> j != t } else list }
                val guess = LipRecognizer(rest).rank(takes[p][t]).firstOrNull()?.first
                total++
                if (guess == p) right++
            }
            return right to total
        }
    }
}

/** Stores a take compactly: each number quantised to a byte (over its [LipFeatures.range]), base64. Numbers only. */
object LipCodec {
    /** Frames a second takes are stored at. */
    const val FPS = 15

    /** At most this many takes per phrase (the oldest goes) and this long a take. */
    const val MAX_TAKES = 5
    const val MAX_MS = 4000

    fun encode(seq: List<FloatArray>): LipTake {
        val dim = seq.firstOrNull()?.size ?: LipFeatures.SIZE
        val kept = seq.take(MAX_MS * FPS / 1000)
        val bytes = ByteArray(kept.size * dim)
        kept.forEachIndexed { i, f ->
            for (k in 0 until dim) {
                val v = ((f.getOrElse(k) { 0f } / LipFeatures.range(k)).coerceIn(0f, 1f) * 255f).roundToInt()
                bytes[i * dim + k] = v.toByte()
            }
        }
        return LipTake(dim = dim, fps = FPS, data = Base64.getEncoder().encodeToString(bytes))
    }

    /** The take's frames, or null if it was stored by a version with other numbers (or is damaged). */
    fun decode(t: LipTake): List<FloatArray>? {
        if (t.dim != LipFeatures.SIZE || t.fps <= 0) return null
        val bytes = runCatching { Base64.getDecoder().decode(t.data) }.getOrNull() ?: return null
        if (bytes.isEmpty() || bytes.size % t.dim != 0) return null
        val frames = (0 until bytes.size / t.dim).map { i ->
            FloatArray(t.dim) { k -> (bytes[i * t.dim + k].toInt() and 0xFF) / 255f * LipFeatures.range(k) }
        }
        // Stored at another rate (none yet): stretch to ours.
        if (t.fps == FPS) return frames
        val timed = frames.mapIndexed { i, f -> TimedFeatures((i * 1000L) / t.fps, f) }
        return Resample.even(timed, FPS)
    }

    /** Length of a take in milliseconds. */
    fun ms(t: LipTake): Int {
        if (t.dim <= 0 || t.fps <= 0) return 0
        val bytes = t.data.length * 3 / 4 - t.data.takeLast(2).count { it == '=' }
        return (bytes / t.dim) * 1000 / t.fps
    }
}
