package com.andrewjsohn.malpan

import com.andrewjsohn.malpan.data.LipPhrase
import com.andrewjsohn.malpan.data.LipTake
import com.andrewjsohn.malpan.lips.CropSmoother
import com.andrewjsohn.malpan.lips.Dtw
import com.andrewjsohn.malpan.lips.LipCodec
import com.andrewjsohn.malpan.lips.LipConfidence
import com.andrewjsohn.malpan.lips.LipController
import com.andrewjsohn.malpan.lips.LipFeatures
import com.andrewjsohn.malpan.lips.LipRecognizer
import com.andrewjsohn.malpan.lips.MotionSegmenter
import com.andrewjsohn.malpan.lips.MouthPlayer
import com.andrewjsohn.malpan.lips.MouthReel
import com.andrewjsohn.malpan.lips.MouthSpot
import com.andrewjsohn.malpan.lips.Resample
import com.andrewjsohn.malpan.lips.TimedFeatures
import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.abs
import kotlin.math.sin
import kotlin.random.Random

/** Made-up mouth movements: each "phrase" moves a few mouth numbers in its own rhythm. */
object LipSynth {
    val SIZE = LipFeatures.SIZE

    /** A still mouth (with a little camera jitter). */
    fun still(rnd: Random): FloatArray = FloatArray(SIZE) { k -> base(k) + (rnd.nextFloat() - 0.5f) * 0.01f }

    private fun base(k: Int) = if (k < LipFeatures.BLENDSHAPES.size) 0.05f else 0.6f

    /**
     * Phrase [p] mouthed over [ms] milliseconds (its shape stretched to fit), sampled every [stepMs], with [noise].
     * Each phrase uses its own three numbers, rhythm and phase.
     */
    fun phrase(p: Int, ms: Long, rnd: Random, stepMs: Long = 33, noise: Float = 0.02f): List<FloatArray> {
        val n = (ms / stepMs).toInt()
        val feats = listOf(p % SIZE, (p * 5 + 2) % SIZE, (p * 11 + 7) % SIZE, (p * 3 + 13) % SIZE, (p * 7 + 20) % SIZE)
        val freq = 2.0 + p * 0.7
        return List(n) { i ->
            val u = i.toDouble() / n // 0..1 along the phrase, whatever its speed
            FloatArray(SIZE) { k ->
                val j = feats.indexOf(k)
                val v = if (j < 0) 0f else (0.4 * sin(2 * PI * (freq * u + j * 0.2)) * sin(PI * u)).toFloat().let { abs(it) }
                (base(k) + v + (rnd.nextFloat() - 0.5f) * noise).coerceIn(0f, LipFeatures.range(k))
            }
        }
    }

    /** Still, then phrase [p] for [ms], then still: as timed frames from [t0]. */
    fun timed(p: Int?, ms: Long, rnd: Random, t0: Long = 0, stillBefore: Long = 1000, stillAfter: Long = 1300, stepMs: Long = 33): List<TimedFeatures> {
        val out = ArrayList<TimedFeatures>()
        var t = t0
        repeat((stillBefore / stepMs).toInt()) { out += TimedFeatures(t, still(rnd)); t += stepMs }
        if (p != null) for (f in phrase(p, ms, rnd, stepMs)) { out += TimedFeatures(t, f); t += stepMs }
        repeat((stillAfter / stepMs).toInt()) { out += TimedFeatures(t, still(rnd)); t += stepMs }
        return out
    }

    /** A phrase as stored (on the even clock), [ms] long. */
    fun take(p: Int, ms: Long, rnd: Random) = Resample.even(phrase(p, ms, rnd).mapIndexed { i, f -> TimedFeatures(i * 33L, f) })
}

class LipsLogicTest {
    private fun face(scale: Float, dx: Float = 0f, open: Float = 0.1f): Pair<FloatArray, FloatArray> {
        val x = FloatArray(478) { 0.5f }
        val y = FloatArray(478) { 0.5f }
        fun set(i: Int, px: Float, py: Float) { x[i] = 0.5f + dx + px * scale; y[i] = 0.5f + py * scale }
        set(LipFeatures.EYE_R, -0.1f, -0.1f); set(LipFeatures.EYE_L, 0.1f, -0.1f)
        set(LipFeatures.OUTER_LEFT, -0.08f, 0.15f); set(LipFeatures.OUTER_RIGHT, 0.08f, 0.15f)
        set(LipFeatures.OUTER_TOP, 0f, 0.13f - open / 2); set(LipFeatures.OUTER_BOTTOM, 0f, 0.17f + open / 2)
        set(LipFeatures.INNER_LEFT, -0.06f, 0.15f); set(LipFeatures.INNER_RIGHT, 0.06f, 0.15f)
        set(LipFeatures.INNER_TOP, 0f, 0.15f - open / 2); set(LipFeatures.INNER_BOTTOM, 0f, 0.15f + open / 2)
        return x to y
    }

    @Test fun lipShapeDoesNotDependOnDistance() {
        val (x1, y1) = face(1f)
        val (x2, y2) = face(1.8f, dx = 0.05f)
        val scores = mapOf("jawOpen" to 0.4f, "mouthPucker" to 1.3f)
        val a = LipFeatures.extract(x1, y1, 1f, scores)!!
        val b = LipFeatures.extract(x2, y2, 1f, scores)!!
        for (k in a.indices) assertEquals("number $k", a[k], b[k], 1e-4f)
        assertEquals(LipFeatures.SIZE, a.size)
        assertEquals(0.4f, a[0], 0f)
        assertEquals("scores are kept within 0–1", 1f, a[LipFeatures.BLENDSHAPES.indexOf("mouthPucker")], 0f)
        val g = LipFeatures.BLENDSHAPES.size
        // Outer width 0.16 over eye distance 0.2.
        assertEquals(0.8f, a[g + 2], 1e-4f)
        // A wider-open mouth: taller inner height.
        val (x3, y3) = face(1f, open = 0.3f)
        assertTrue(LipFeatures.extract(x3, y3, 1f, scores)!![g + 1] > a[g + 1] * 2)
        // Too few points (no face): nothing.
        assertNull(LipFeatures.extract(FloatArray(10), FloatArray(10), 1f, scores))
    }

    @Test fun cropStaysSteadyAndInside() {
        val s = CropSmoother(5f / 3f)
        val c1 = s.update(MouthSpot(320f, 300f, 100f), 640, 480)
        assertEquals(170f, c1.width, 0.1f)
        assertEquals(102f, c1.height, 0.1f)
        // A jitter of a pixel or two does not move the crop.
        val c2 = s.update(MouthSpot(321.5f, 299f, 101f), 640, 480)
        assertEquals(c1.left, c2.left, 0.5f)
        assertEquals(c1.top, c2.top, 0.5f)
        // Near the edge it stays inside the picture.
        repeat(30) { s.update(MouthSpot(630f, 470f, 100f), 640, 480) }
        val c3 = s.update(MouthSpot(630f, 470f, 100f), 640, 480)
        assertTrue(c3.right <= 640.01f && c3.bottom <= 480.01f && c3.left >= 0 && c3.top >= 0)
    }

    // ------------------------------------------------------------------ segmentation

    private fun segments(frames: List<TimedFeatures>, seg: MotionSegmenter = MotionSegmenter()): List<MotionSegmenter.Result> =
        frames.mapNotNull { seg.feed(it.timeMs, it.f) }

    @Test fun findsTheStartAndEndOfAMovement() {
        val rnd = Random(1)
        val frames = LipSynth.timed(2, 1200, rnd)
        val r = segments(frames)
        assertEquals(1, r.size)
        val s = r[0] as MotionSegmenter.Result.Segment
        val start = s.frames.first().timeMs
        val end = s.frames.last().timeMs
        // Moving from 1000 to 2200 ms: the segment covers it, without a long still tail.
        assertTrue("start $start", start in 600L..1150L)
        assertTrue("end $end", end in 2000L..2500L)
    }

    @Test fun stillnessAndATwitchAreNotPhrases() {
        val rnd = Random(2)
        assertTrue(segments(LipSynth.timed(null, 0, rnd, stillBefore = 3000)).isEmpty())
        // A twitch: a big jump for one frame, then still.
        val seg = MotionSegmenter()
        val out = ArrayList<MotionSegmenter.Result>()
        var t = 0L
        repeat(30) { seg.feed(t, LipSynth.still(rnd))?.let(out::add); t += 33 }
        repeat(3) { seg.feed(t, FloatArray(LipFeatures.SIZE) { 0.9f })?.let(out::add); t += 33 }
        repeat(40) { seg.feed(t, LipSynth.still(rnd))?.let(out::add); t += 33 }
        assertTrue(out.none { it is MotionSegmenter.Result.Segment })
    }

    @Test fun twoPhrasesInARowAreTwoSegments() {
        val rnd = Random(3)
        val a = LipSynth.timed(1, 1000, rnd)
        val b = LipSynth.timed(4, 1500, rnd, t0 = a.last().timeMs + 33)
        val r = segments(a + b)
        assertEquals(2, r.count { it is MotionSegmenter.Result.Segment })
    }

    @Test fun aLongMovementIsCutAtTheLimit() {
        val rnd = Random(4)
        // He keeps mouthing for 7 s (one phrase after another, no pause).
        val moving = (0 until 5).flatMap { LipSynth.phrase(it % 3, 1400, rnd) }
        var t = 0L
        val frames = List(30) { TimedFeatures(t, LipSynth.still(rnd)).also { t += 33 } } +
            moving.map { TimedFeatures(t, it).also { t += 33 } }
        val r = segments(frames)
        val s = r.first() as MotionSegmenter.Result.Segment
        assertTrue(s.frames.last().timeMs - s.frames.first().timeMs <= 4100)
    }

    // ------------------------------------------------------------------ DTW

    @Test fun dtwOfTheSameMovementIsZero() {
        val a = LipSynth.take(3, 1500, Random(5))
        assertEquals(0f, Dtw.distance(a, a), 0f)
    }

    @Test fun aSlowerTakeMatchesItsOwnPhrase() {
        val rnd = Random(6)
        val phrases = List(4) { LipSynth.take(it, 1200, rnd) }
        val slow = LipSynth.take(2, 1700, rnd)
        val costs = phrases.map { Dtw.distance(slow, it) }
        assertEquals(2, costs.indices.minBy { costs[it] })
        // Clearly closer than any other phrase.
        assertTrue(costs.toString(), costs.filterIndexed { i, _ -> i != 2 }.all { it > costs[2] * 2 })
    }

    @Test fun dtwKeepsToItsBand() {
        val rnd = Random(7)
        val a = LipSynth.take(1, 2000, rnd)
        // The same movement starting 8 frames later: a narrow band can't line it up, a wide one can.
        val b = List(8) { a.first() } + a.dropLast(8)
        val narrow = Dtw.distance(a, b, radius = 1)
        val wide = Dtw.distance(a, b, radius = 10)
        assertTrue("narrow $narrow, wide $wide", narrow > wide * 2)
        // Radius 0 on equal lengths is the plain frame-by-frame distance.
        val plain = a.indices.sumOf { i -> kotlin.math.sqrt(a[i].indices.sumOf { k -> ((a[i][k] - b[i][k]) * (a[i][k] - b[i][k])).toDouble() } / a[i].size) } / (2 * a.size)
        assertEquals(plain.toFloat(), Dtw.distance(a, b, radius = 0), 1e-4f)
    }

    // ------------------------------------------------------------------ recogniser

    private fun taught(rnd: Random, phrases: Int = 4, takes: Int = 3) =
        List(phrases) { p -> List(takes) { LipSynth.take(p, (900 + rnd.nextInt(700)).toLong(), rnd) } }

    @Test fun ranksTheRightPhraseFirstAndIsSure() {
        val rnd = Random(8)
        val r = LipRecognizer(taught(rnd))
        val g = r.guesses(LipSynth.take(2, 1400, rnd))
        assertEquals(3, g.size)
        assertEquals(2, g[0].phrase)
        assertEquals(LipConfidence.SURE, g[0].confidence)
        assertTrue(g[0].cost <= g[1].cost && g[1].cost <= g[2].cost)
    }

    @Test fun aBlendOfTwoPhrasesIsNotSure() {
        val rnd = Random(9)
        val r = LipRecognizer(taught(rnd))
        val a = LipSynth.take(0, 1200, rnd)
        val b = LipSynth.take(1, 1200, rnd)
        val mix = a.indices.map { i -> FloatArray(a[i].size) { k -> (a[i][k] + b[i][k]) / 2 } }
        val g = r.guesses(mix)
        assertTrue(g[0].phrase in 0..1)
        assertTrue("${g[0].confidence}", g[0].confidence != LipConfidence.SURE)
    }

    /** Each phrase taught once: the reader can't know how close is close, so even a clear winner is not called sure. */
    @Test fun oneTakePerPhraseIsNeverSure() {
        val rnd = Random(13)
        val r = LipRecognizer(taught(rnd, takes = 1))
        assertNull(r.typical)
        for (p in 0 until 4) {
            val g = r.guesses(LipSynth.take(p, 1300, rnd))
            assertTrue("${g[0].confidence}", g[0].confidence != LipConfidence.SURE)
        }
        // Something never taught (a different movement): not sure either, with takes taught twice.
        val r2 = LipRecognizer(taught(rnd))
        val g = r2.guesses(LipSynth.take(7, 1300, rnd))
        assertTrue("${g[0].confidence}", g[0].confidence != LipConfidence.SURE)
    }

    /** The controller's phrases are screen state, decoded once: counts follow every change. */
    @Test fun controllerCountsTaughtPhrases() {
        val rnd = Random(14)
        val c = LipController()
        assertEquals(0, c.taughtCount)
        assertTrue(c.fewTakes && !c.canRead)
        val one = listOf(LipPhrase("a", takes = listOf(LipCodec.encode(LipSynth.take(0, 1000, rnd)))), LipPhrase("b", takes = listOf(LipCodec.encode(LipSynth.take(1, 1000, rnd)))))
        c.phrases = one
        assertEquals(2, c.taughtCount)
        assertTrue(c.canRead && c.fewTakes)
        c.phrases = one.mapIndexed { i, p -> if (i == 0) p.copy(takes = p.takes + LipCodec.encode(LipSynth.take(0, 1200, rnd))) else p } +
            LipPhrase("damaged", takes = listOf(LipTake(dim = 3, fps = 15, data = "AAAA")))
        assertEquals(2, c.taughtCount)
        assertTrue(!c.fewTakes)
        c.phrases = one.take(1)
        assertEquals(1, c.taughtCount)
        assertTrue(!c.canRead)
    }

    @Test fun crossValidationCountsTakes() {
        val rnd = Random(10)
        val takes = taught(rnd) + listOf(listOf(LipSynth.take(5, 1000, rnd)))
        val (right, total) = LipRecognizer.crossValidate(takes)
        // The phrase taught once is not counted.
        assertEquals(12, total)
        assertTrue("$right of $total", right >= 11)
        // One phrase only: nothing to tell apart.
        assertEquals(0 to 0, LipRecognizer.crossValidate(taught(rnd, phrases = 1)))
    }

    // ------------------------------------------------------------------ storage

    @Test fun takesAreStoredAsSmallNumbers() {
        val rnd = Random(11)
        val seq = LipSynth.take(1, 1500, rnd)
        val t = LipCodec.encode(seq)
        assertEquals(LipFeatures.SIZE, t.dim)
        assertEquals(LipCodec.FPS, t.fps)
        val back = LipCodec.decode(t)!!
        assertEquals(seq.size, back.size)
        for (i in seq.indices) for (k in seq[i].indices) assertEquals(seq[i][k], back[i][k], LipFeatures.range(k) / 255f)
        assertTrue("a 1.5 s take is ${t.data.length} characters", t.data.length < 1500)
        assertEquals(1500.0, LipCodec.ms(t).toDouble(), 100.0)
        // Taken by a version with other numbers, or damaged: left out, nothing breaks.
        assertNull(LipCodec.decode(t.copy(dim = 10)))
        assertNull(LipCodec.decode(LipTake(LipFeatures.SIZE, 15, "not base64!!")))
        // At most 4 s.
        assertTrue(LipCodec.decode(LipCodec.encode(LipSynth.take(1, 8000, rnd)))!!.size <= LipCodec.MAX_MS * LipCodec.FPS / 1000)
    }

    // ------------------------------------------------------------------ controller

    @Test fun teachThenRead() {
        val rnd = Random(12)
        val saved = ArrayList<LipPhrase>()
        lateinit var c: LipController
        c = LipController(onTake = { ko, en, take ->
            val i = saved.indexOfFirst { it.ko == ko }
            if (i < 0) saved += LipPhrase(ko, en, listOf(take)) else saved[i] = saved[i].copy(takes = saved[i].takes + take)
            c.phrases = saved.toList()
        })
        var t = 0L
        fun feed(p: Int?, ms: Long) {
            for (f in LipSynth.timed(p, ms, rnd, t0 = t)) { c.onFrame(f.timeMs, f.f); t = f.timeMs + 33 }
        }
        c.switchTo(LipController.Mode.READ)
        assertTrue(!c.canRead && !c.listening)

        c.switchTo(LipController.Mode.TEACH)
        val names = listOf("물 주세요" to "Water, please.", "가래 빼 주세요" to "Suction, please.", "추워요" to "I'm cold.")
        names.forEachIndexed { p, (ko, en) ->
            c.teach(ko, en)
            repeat(2) {
                c.record()
                assertTrue(c.recording)
                feed(p, 1100L + it * 300)
                assertEquals(LipController.Hint.SAVED, c.hint)
                assertTrue(!c.recording)
            }
        }
        assertEquals(3, c.taughtCount)
        assertEquals(listOf(2, 2, 2), saved.map { it.takes.size })

        // A twitch is refused with a hint, and nothing is saved.
        c.record()
        repeat(20) { c.onFrame(t, LipSynth.still(rnd)); t += 33 }
        repeat(4) { c.onFrame(t, FloatArray(LipFeatures.SIZE) { 0.8f }); t += 33 }
        repeat(40) { c.onFrame(t, LipSynth.still(rnd)); t += 33 }
        assertTrue(c.hint == LipController.Hint.TOO_SHORT || c.hint == LipController.Hint.NO_MOVEMENT)
        assertEquals(listOf(2, 2, 2), saved.map { it.takes.size })

        runBlocking { c.checkAccuracy() }
        assertEquals(6, c.accuracy!!.second)

        c.switchTo(LipController.Mode.READ)
        assertTrue(c.listening)
        feed(1, 1300)
        assertEquals(3, c.results.size)
        assertEquals("가래 빼 주세요", c.results[0].phrase.ko)
        assertTrue(!c.listening)
        // Movement while results are shown doesn't replace them.
        feed(0, 1000)
        assertEquals("가래 빼 주세요", c.results[0].phrase.ko)
        c.listen()
        assertTrue(c.listening && c.results.isEmpty())
        feed(0, 1000)
        assertEquals("물 주세요", c.results[0].phrase.ko)
    }

    // ------------------------------------------------------------------ replay

    @Test fun reelKeepsOnlyTheLastSeconds() {
        val reel = MouthReel<Int>(maxMs = 6000, maxFrames = 1000)
        for (i in 0 until 600) reel.add(i * 33L, i)
        assertTrue(reel.durationMs <= 6000)
        assertEquals(599, reel.snapshot().last().image)
        val capped = MouthReel<Int>(maxMs = 6000, maxFrames = 50)
        for (i in 0 until 600) capped.add(i * 33L, i)
        assertEquals(50, capped.size)
    }

    @Test fun replayRunsSlowAndLoops() {
        val frames = List(31) { MouthReel.Frame(it * 100L, it) } // 3 s
        assertEquals(0, MouthReel.indexAt(frames, 0, 0.5f))
        // Half speed: 1 s of real time is 0.5 s of his movement.
        assertEquals(5, MouthReel.indexAt(frames, 1000, 0.5f))
        assertEquals(10, MouthReel.indexAt(frames, 1000, 1f))
        // The end holds for a moment, then it starts again.
        assertEquals(30, MouthReel.indexAt(frames, 6300, 0.5f))
        assertEquals(1, MouthReel.indexAt(frames, 6600 + 200, 0.5f))
    }

    @Test fun playerFreezesStepsAndReplays() {
        val reel = MouthReel<Int>()
        for (i in 0 until 20) reel.add(i * 50L, i)
        val p = MouthPlayer<Int>()
        assertNull(p.shown)
        p.freeze(reel)
        assertEquals(19, p.shown)
        p.step(-3)
        assertEquals(16, p.shown)
        p.step(100)
        assertEquals(19, p.shown)
        // New pictures keep coming into the reel; the held copy doesn't change.
        reel.add(2000L, 99)
        assertEquals(19, p.shown)
        p.replay(reel)
        p.tick(1000); p.tick(1000 + 400)
        assertEquals(MouthPlayer.State.REPLAY, p.state)
        assertEquals(4, p.shown) // 400 ms at ½× = 200 ms in
        p.live()
        assertNull(p.shown)
        assertNotNull(reel.snapshot().last())
    }
}
