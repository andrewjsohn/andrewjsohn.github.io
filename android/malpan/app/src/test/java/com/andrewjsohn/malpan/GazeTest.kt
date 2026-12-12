package com.andrewjsohn.malpan

import com.andrewjsohn.malpan.gaze.FaceStatus
import com.andrewjsohn.malpan.gaze.GazeFeatures
import com.andrewjsohn.malpan.gaze.GazeModel
import com.andrewjsohn.malpan.gaze.GazeReading
import com.andrewjsohn.malpan.gaze.GazeSmoother
import com.andrewjsohn.malpan.gaze.LookBoard
import com.andrewjsohn.malpan.gaze.LookController
import com.andrewjsohn.malpan.gaze.LookItem
import com.andrewjsohn.malpan.gaze.LookNav
import com.andrewjsohn.malpan.gaze.LookPage
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import kotlinx.serialization.json.float
import kotlinx.serialization.json.int
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.random.Random

/** Look mode's logic without the camera: the board, the gaze model, smoothing, calibration, and real face points. */
class GazeTest {

    // ------------------------------------------------------------------ the board

    @Test fun groupsKeepOrderCoverEverythingAndAreNeverEmpty() {
        for (page in LookPage.entries) for (boxes in LookController.CHOICES) {
            val items = LookBoard.items(page, listOf("주세요", "주사"))
            val groups = LookBoard.split(items, boxes)
            assertEquals(boxes, groups.size)
            assertTrue(groups.all { it.isNotEmpty() })
            assertEquals(items, groups.flatten())
        }
        // Fewer items than boxes: one each.
        val three = LookBoard.items(LookPage.VOWELS, emptyList()).take(3)
        assertEquals(listOf(1, 1, 1), LookBoard.split(three, 6).map { it.size })
        // One box (never offered, but a saved setting could say so): everything in it, as before.
        assertEquals(listOf(three), LookBoard.split(three, 1))
    }

    @Test fun groupsShareTheUseEvenly() {
        val items = LookBoard.items(LookPage.CONSONANTS, emptyList())
        val total = items.sumOf { it.weight.toDouble() }
        for (boxes in LookController.CHOICES) {
            val shares = LookBoard.split(items, boxes).map { g -> g.sumOf { it.weight.toDouble() } / total }
            // Within about one big letter of an even share.
            shares.forEach { assertTrue("$boxes boxes: $shares", it < 1.0 / boxes + 0.16) }
        }
    }

    /** Average presses per pick on a page, weighted by how often each thing is used. */
    private fun averagePresses(page: LookPage, boxes: Int): Double {
        val items = LookBoard.items(page, emptyList())
        val tree = LookBoard.tree(items, boxes)
        return items.indices.sumOf { items[it].weight.toDouble() * tree.depthOf(it) } / items.sumOf { it.weight.toDouble() }
    }

    @Test fun commonThingsTakeOnePressAndTheAverageIsLow() {
        // With the usual 6 boxes, the commonest letters (and turning the page, after a 받침) have a box of their own.
        val c = LookBoard.split(LookBoard.items(LookPage.CONSONANTS, emptyList()), 6)
        val v = LookBoard.split(LookBoard.items(LookPage.VOWELS, emptyList()), 6)
        for (l in listOf("ㄱ", "ㄴ", "ㅇ")) assertTrue("$l: $c", c.any { it.size == 1 && it[0].label == l })
        for (id in listOf("jㅏ", "jㅡ", "jㅣ", "flip")) assertTrue("$id: $v", v.any { it.size == 1 && it[0].id == id })
        // Before, every letter took 2 presses at 6 boxes; now common ones take 1.
        assertTrue(averagePresses(LookPage.CONSONANTS, 6) < 1.7)
        assertTrue(averagePresses(LookPage.VOWELS, 6) < 1.6)
    }

    /** Every way of cutting [w] (in order) into trees with up to [boxes] boxes: the least Σ weight × presses. */
    private fun bruteForce(w: List<Double>, boxes: Int): Double {
        fun shown(lo: Int, hi: Int): Double {
            val k = minOf(boxes, hi - lo)
            fun cut(s: Int, parts: Int): Double {
                if (parts == 1) return if (hi - s == 1) 0.0 else shown(s, hi)
                var best = Double.MAX_VALUE
                for (e in s + 1..hi - parts + 1) {
                    val first = if (e - s == 1) 0.0 else shown(s, e)
                    best = minOf(best, first + cut(e, parts - 1))
                }
                return best
            }
            return (lo until hi).sumOf { w[it] } + cut(lo, k)
        }
        return shown(0, w.size)
    }

    @Test fun theCutsAreTheBestPossible() {
        val rnd = java.util.Random(7)
        repeat(40) {
            val n = 3 + rnd.nextInt(6)
            val boxes = 2 + rnd.nextInt(3)
            val w = List(n) { 0.1 + rnd.nextInt(30).toDouble() }
            val items = w.mapIndexed { i, x -> LookItem("i$i", "$i", "", LookItem.Kind.CONSONANT, x.toFloat()) }
            val tree = LookBoard.tree(items, boxes)
            val got = items.indices.sumOf { w[it] * tree.depthOf(it) }
            assertEquals("$w in $boxes boxes", bruteForce(w, boxes), got, 1e-3)
        }
    }

    /** Looks needed to reach [target]: open the group holding it until it is chosen. */
    private fun looksFor(boxes: Int, page: LookPage, target: String, suggestions: List<String> = emptyList()): Int {
        val nav = LookNav(boxes)
        nav.show(page, suggestions)
        repeat(20) { step ->
            val z = nav.groups.indexOfFirst { g -> g.any { it.label == target } }
            assertTrue("$target not on screen", z >= 0)
            val chosen = nav.open(z)
            if (chosen != null) {
                assertEquals(target, chosen.label)
                return step + 1
            }
        }
        error("never reached $target")
    }

    @Test fun everyChoiceIsReachableAndCommonOnesTakeFewerLooks() {
        for (boxes in LookController.CHOICES) for (page in LookPage.entries) {
            LookBoard.items(page, listOf("물")).forEach { item ->
                val n = looksFor(boxes, page, item.label, listOf("물"))
                val most = when (boxes) { 2 -> 7; 3 -> 5; 4 -> 4; else -> 4 }
                assertTrue("$boxes boxes, ${item.label}: $n looks", n <= most)
            }
        }
        // With two boxes, ㅇ (the commonest consonant) and ㅏ need fewer looks than rare ㅃ and ㅞ.
        assertTrue(looksFor(2, LookPage.CONSONANTS, "ㅇ") < looksFor(2, LookPage.CONSONANTS, "ㅃ"))
        assertTrue(looksFor(2, LookPage.VOWELS, "ㅏ") < looksFor(2, LookPage.VOWELS, "ㅞ"))
    }

    @Test fun backGoesUpOneGroup() {
        val nav = LookNav(2)
        nav.show(LookPage.CONSONANTS, emptyList())
        val top = nav.groups.map { it.map(LookItem::label) }
        assertNull(nav.open(0))
        assertTrue(nav.deep)
        assertTrue(nav.back())
        assertEquals(top, nav.groups.map { it.map(LookItem::label) })
        assertTrue(!nav.back())
    }

    // ------------------------------------------------------------------ the gaze model

    private fun cluster(center: FloatArray, sd: Float, n: Int, rnd: Random) =
        List(n) { FloatArray(center.size) { j -> center[j] + sd * gaussian(rnd) } }

    private fun gaussian(rnd: Random): Float {
        // Box-Muller.
        val u = rnd.nextDouble(1e-9, 1.0); val v = rnd.nextDouble()
        return (kotlin.math.sqrt(-2 * kotlin.math.ln(u)) * kotlin.math.cos(2 * Math.PI * v)).toFloat()
    }

    private fun centers(k: Int, spread: Float, rnd: Random) = List(k) { FloatArray(GazeFeatures.SIZE) { rnd.nextFloat() * spread } }

    @Test fun wellSeparatedGazeIsToldApart() {
        val rnd = Random(1)
        val c = centers(4, 3f, rnd)
        val train = c.map { cluster(it, 0.3f, 20, rnd) }
        val test = c.map { cluster(it, 0.3f, 20, rnd) }
        val acc = GazeModel.accuracy(train, test)!!
        assertTrue("accuracy $acc", acc > 0.95f)
    }

    @Test fun muddledGazeScoresLow() {
        val rnd = Random(2)
        val c = centers(6, 0.2f, rnd)
        val train = c.map { cluster(it, 1f, 20, rnd) }
        val test = c.map { cluster(it, 1f, 20, rnd) }
        val acc = GazeModel.accuracy(train, test)!!
        assertTrue("accuracy $acc", acc < 0.6f)
    }

    @Test fun farAwayGazeMatchesNoBox() {
        val rnd = Random(3)
        val c = centers(2, 3f, rnd)
        val m = GazeModel.train(c.map { cluster(it, 0.2f, 20, rnd) })!!
        assertEquals(1, m.classify(c[1]))
        assertNull(m.classify(FloatArray(GazeFeatures.SIZE) { 50f }))
        // One number far off (a twitch) doesn't reject every box.
        assertEquals(1, m.classify(c[1].copyOf().also { it[3] += 50f }))
        assertNull(GazeModel.train(listOf(cluster(c[0], 0.2f, 20, rnd), cluster(c[1], 0.2f, 2, rnd))))
    }

    @Test fun smoothingIgnoresAGlanceButFollowsALook() {
        val rnd = Random(4)
        val c = centers(2, 3f, rnd)
        val m = GazeModel.train(c.map { cluster(it, 0.2f, 20, rnd) })!!
        val s = GazeSmoother(alpha = 1f, holdMs = 300, lostMs = 700)
        var t = 0L
        fun at(z: Int) = s.update(GazeReading(c[z], FaceStatus.OK, t.also { t += 50 }), m)
        // From nothing lit, a box lights after half the hold (150 ms), not on a single frame.
        assertNull(at(0))
        repeat(2) { at(0) }
        assertEquals(0, at(0))
        repeat(4) { assertEquals(0, at(1)) } // 150 ms on box 1: a glance
        assertEquals(0, at(0))
        repeat(6) { at(1) } // 250 ms
        assertEquals(1, at(1)) // 300 ms
        // A blink doesn't drop it; a long gap does.
        assertEquals(1, s.update(GazeReading.none(FaceStatus.EYES_CLOSED, t + 200), m))
        assertNull(s.update(GazeReading.none(FaceStatus.NO_FACE, t + 800), m))
    }

    // ------------------------------------------------------------------ calibration and use

    @Test fun calibrateThenLook() {
        val rnd = Random(5)
        val c = centers(3, 3f, rnd)
        val look = LookController(3)
        var t = 0L
        fun feed(z: Int?, frames: Int) = repeat(frames) {
            val r = if (z == null) GazeReading.none(FaceStatus.NO_FACE, t) else GazeReading(cluster(c[z], 0.2f, 1, rnd)[0], FaceStatus.OK, t)
            look.onReading(r)
            t += 50
        }
        assertEquals(LookController.Phase.CALIBRATE, look.phase)
        val targets = mutableListOf<Int>()
        repeat(look.steps) { step ->
            assertEquals(step, look.step)
            targets += look.target
            feed(look.target, 3)
            assertNull(look.confirm())
            assertTrue(look.recording)
            // Frames without a face and frames in the settling time don't count.
            feed(null, 3)
            feed(look.target, 3) // still within the settling time
            assertEquals(0f, look.progress)
            feed(look.target, LookController.SAMPLES)
        }
        assertEquals(listOf(0, 1, 2, 2, 1, 0), targets)
        assertEquals(LookController.Phase.RESULT, look.phase)
        assertTrue("score ${look.score}", look.score!! > 0.95f)
        assertNotNull(look.model)

        look.confirm()
        assertEquals(LookController.Phase.READY, look.phase)
        feed(2, 10)
        assertEquals(2, look.looked)
        assertEquals(2, look.confirm())
        feed(0, 10)
        assertEquals(0, look.confirm())
        assertTrue(!look.drifted)
        // Gaze that matches no box for a while: he or the phone has moved.
        repeat(70) { look.onReading(GazeReading(FloatArray(GazeFeatures.SIZE) { 80f }, FaceStatus.OK, t)); t += 50 }
        assertTrue(look.drifted)
        assertNull(look.confirm())
    }

    @Test fun redoACalibrationStep() {
        val look = LookController(2)
        var t = 0L
        look.onReading(GazeReading(FloatArray(GazeFeatures.SIZE), FaceStatus.OK, t))
        look.confirm()
        repeat(LookController.SAMPLES + 10) { t += 50; look.onReading(GazeReading(FloatArray(GazeFeatures.SIZE) { 1f }, FaceStatus.OK, t)) }
        assertEquals(1, look.step)
        look.redoStep()
        assertEquals(0, look.step)
        assertTrue(!look.recording)
        look.confirm()
        assertTrue(look.recording)
        look.redoStep()
        assertTrue(!look.recording)
        assertEquals(0f, look.progress)
    }

    // ------------------------------------------------------------------ real face points from MediaPipe

    /** Face points MediaPipe found in a test portrait, and in copies with both irises moved 4 pixels left or right. */
    private fun fixture(name: String, scores: Map<String, Float>? = null): GazeReading {
        val text = javaClass.classLoader!!.getResource("gaze/$name.json")!!.readText()
        val o = Json.parseToJsonElement(text).jsonObject
        val x = o["x"]!!.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
        val y = o["y"]!!.jsonArray.map { it.jsonPrimitive.float }.toFloatArray()
        val w = o["w"]!!.jsonPrimitive.int
        val h = o["h"]!!.jsonPrimitive.int
        val s = scores ?: o["scores"]!!.jsonObject.mapValues { it.value.jsonPrimitive.float }
        return GazeFeatures.extract(x, y, w.toFloat() / h, s, 0)
    }

    @Test fun realFacePointsGiveSensibleGaze() {
        val ahead = fixture("ahead")
        assertEquals(FaceStatus.OK, ahead.status)
        val f = ahead.features!!
        assertEquals(GazeFeatures.SIZE, f.size)
        // Iris partway along each eye, between the lids, eyes open, head about straight.
        for (i in listOf(0, 3)) assertTrue("along ${f[i]}", f[i] in 0.2f..0.8f)
        for (i in listOf(1, 4)) assertTrue("between lids ${f[i]}", f[i] in -0.5f..1.5f)
        for (i in listOf(2, 5)) assertTrue("open ${f[i]}", f[i] in 0.08f..0.6f)
        assertTrue("turn ${f[6]}", kotlin.math.abs(f[6]) < 0.3f)
    }

    @Test fun movingTheIrisesMovesTheGaze() {
        val ahead = fixture("ahead").features!!
        val left = fixture("irises_left").features!!
        val right = fixture("irises_right").features!!
        // His right eye is on the left of the picture with its outer corner leftmost, so irises moved left go
        // toward its outer corner (further "along"); his left eye's inner corner is leftmost (less "along").
        assertTrue("right eye ${left[0]} ${ahead[0]} ${right[0]}", left[0] > ahead[0] && ahead[0] > right[0])
        assertTrue("left eye ${left[3]} ${ahead[3]} ${right[3]}", left[3] < ahead[3] && ahead[3] < right[3])
        // MediaPipe's own look scores agree: irises moved right = his left eye looks out, his right eye looks in.
        val outLeft = 8 + GazeFeatures.LOOK_SCORES.indexOf("eyeLookOutLeft")
        assertTrue(right[outLeft] > left[outLeft])
        // And a model calibrated on the two looks (with camera noise) tells them apart.
        val rnd = Random(6)
        val m = GazeModel.train(listOf(left, right).map { c -> List(20) { FloatArray(c.size) { j -> c[j] + 0.01f * gaussian(rnd) } } })!!
        assertEquals(0, m.classify(left))
        assertEquals(1, m.classify(right))
    }

    @Test fun shutEyesAndMissingFacesAreSkipped() {
        assertEquals(FaceStatus.EYES_CLOSED, fixture("ahead", mapOf("eyeBlinkLeft" to 0.9f, "eyeBlinkRight" to 0.8f)).status)
        assertNull(fixture("ahead", mapOf("eyeBlinkLeft" to 0.9f, "eyeBlinkRight" to 0.8f)).features)
        // One eye shut (a wink, or a drooping lid) still counts.
        assertEquals(FaceStatus.OK, fixture("ahead", mapOf("eyeBlinkLeft" to 0.9f)).status)
        assertEquals(FaceStatus.NO_FACE, GazeFeatures.extract(FloatArray(10), FloatArray(10), 1f, emptyMap(), 0).status)
    }
}
