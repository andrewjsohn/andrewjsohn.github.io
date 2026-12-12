package com.andrewjsohn.giveawayauditor

import com.andrewjsohn.giveawayauditor.core.AuditExport
import com.andrewjsohn.giveawayauditor.core.AuditLog
import com.andrewjsohn.giveawayauditor.core.Canonical
import com.andrewjsohn.giveawayauditor.core.CommitmentPost
import com.andrewjsohn.giveawayauditor.core.Steps
import com.andrewjsohn.giveawayauditor.core.CommentScope
import com.andrewjsohn.giveawayauditor.core.Criterion
import com.andrewjsohn.giveawayauditor.core.Drand
import com.andrewjsohn.giveawayauditor.core.Draw
import com.andrewjsohn.giveawayauditor.core.DrawResult
import com.andrewjsohn.giveawayauditor.core.Eligibility
import com.andrewjsohn.giveawayauditor.core.Entry
import com.andrewjsohn.giveawayauditor.core.Exclusion
import com.andrewjsohn.giveawayauditor.core.Hex
import com.andrewjsohn.giveawayauditor.core.Lock
import com.andrewjsohn.giveawayauditor.core.ManualMark
import com.andrewjsohn.giveawayauditor.core.PostInfo
import com.andrewjsohn.giveawayauditor.core.Project
import com.andrewjsohn.giveawayauditor.core.Settings
import com.andrewjsohn.giveawayauditor.core.Sha256
import com.andrewjsohn.giveawayauditor.core.SourceEntry
import com.andrewjsohn.giveawayauditor.core.SourceList
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.int
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.jsonPrimitive
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

class DrawTest {
    /** Vectors produced by running drand's real dchoose 1.0.6 CLI with -r (see README). */
    @Test
    fun matchesRealDchooseOutput() {
        val text = javaClass.classLoader!!.getResource("dchoose_vectors.json")!!.readText()
        val vectors = Json.parseToJsonElement(text).jsonArray
        assertTrue(vectors.size >= 8)
        for (v in vectors) {
            val o = v.jsonObject
            val entries = o["entries"]!!.jsonArray.map { Canonical.parseEntryList(it.jsonPrimitive.content).single() }
            val picks = o["picks"]!!.jsonPrimitive.int
            val expected = o["winners"]!!.jsonArray.map { it.jsonPrimitive.content }
            val got = Draw.pick(entries, o["randomness"]!!.jsonPrimitive.content, picks, 1).map { Canonical.line(Entry(it.username, it.userId)) }
            assertEquals("n=${entries.size} picks=$picks", expected, got)
            assertEquals(o["listSha256"]!!.jsonPrimitive.content, Draw.listHash(Canonical.sortEntries(entries)))
        }
    }

    @Test
    fun picksAreDistinctAndFlagAlternates() {
        val entries = (1..50).map { Entry("user$it", "$it") }
        val r = Sha256.hex("x")
        val p = Draw.pick(entries, r, 4, 1)
        assertEquals(4, p.size)
        assertEquals(4, p.map { it.username }.toSet().size)
        assertFalse(p[0].isAlternate)
        assertTrue(p.drop(1).all { it.isAlternate })
        assertEquals(listOf(50, 49, 48, 47), p.map { it.poolSize })
        // Input order doesn't matter: the list is canonically sorted first.
        assertEquals(p, Draw.pick(entries.shuffled(java.util.Random(1)), r, 4, 1))
    }

    @Test
    fun roughlyUniform() {
        val entries = (1..10).map { Entry("u$it") }
        val counts = IntArray(10)
        repeat(20_000) { i -> counts[entries.indexOfFirst { e -> e.username == Draw.pick(entries, Sha256.hex("r$i"), 1, 1)[0].username }]++ }
        counts.forEach { assertTrue("count $it", it in 1800..2200) }
    }
}

class DrandTest {
    @Test
    fun roundMath() {
        val g = 1692803367L
        assertEquals(1L, Drand.firstRoundAtOrAfter(g, g, 3))
        assertEquals(2L, Drand.firstRoundAtOrAfter(g + 1, g, 3))
        assertEquals(2L, Drand.firstRoundAtOrAfter(g + 3, g, 3))
        assertEquals(3L, Drand.firstRoundAtOrAfter(g + 4, g, 3))
        for (t in listOf(g + 10, g + 1_000_001, 1_800_000_000L)) {
            val r = Drand.firstRoundAtOrAfter(t, g, 3)
            assertTrue(Drand.roundTime(r, g, 3) >= t)
            assertTrue(Drand.roundTime(r - 1, g, 3) < t)
        }
    }

    @Test
    fun randomnessIsHashOfSignature() {
        val sig = "aa".repeat(48)
        val rnd = Hex.encode(Sha256.bytes(Hex.decode(sig)))
        assertTrue(Drand.randomnessMatches(sig, rnd))
        assertFalse(Drand.randomnessMatches(sig, "00".repeat(32)))
    }
}

class AuditLogTest {
    @Test
    fun chainDetectsTampering() {
        var log = AuditLog.append(emptyList(), 1000, "A", mapOf("k" to "v"))
        log = AuditLog.append(log, 2000, "B", mapOf("multi" to "line\nvalue", "z" to "1"))
        log = AuditLog.append(log, 3000, "C", emptyMap())
        assertNull(AuditLog.firstBroken(log))
        val tampered = log.toMutableList().also { it[1] = it[1].copy(details = mapOf("multi" to "other")) }
        assertEquals(2, AuditLog.firstBroken(tampered))
        assertEquals(2, AuditLog.firstBroken(log.filterIndexed { i, _ -> i != 1 }))
    }
}

class EligibilityTest {
    private val post = PostInfo("100", "1", "Host", "2026-12-05T22:05:11.000Z", fetchedAtMs = 0)

    private fun src(c: Criterion, vararg e: SourceEntry) = SourceList(c, "test", 0, e.toList(), true, "", "x")

    private fun project() = Project(
        post = post,
        sources = mapOf(
            Criterion.LIKE to src(Criterion.LIKE, SourceEntry("alice", "2"), SourceEntry("Bob", "3"), SourceEntry("Host", "1")),
            Criterion.RETWEET to src(Criterion.RETWEET, SourceEntry("alice", "2"), SourceEntry("bob", "3"), SourceEntry("carol", "4"), SourceEntry("Host", "1")),
            Criterion.FOLLOW to src(Criterion.FOLLOW, SourceEntry("alice", "2"), SourceEntry("bob", "3"), SourceEntry("carol", "4")),
            Criterion.COMMENT to src(Criterion.COMMENT,
                SourceEntry("alice", "2", "201", "2026-12-06T10:00:00.000Z", "100"),
                SourceEntry("bob", "3", "202", "2026-12-13T10:00:00.000Z", "100"),
                SourceEntry("carol", "4", "203", "2026-12-06T10:00:00.000Z", "999"),
                SourceEntry("Host", "1", "204", "2026-12-06T10:00:00.000Z", "100")),
        ),
    )

    @Test
    fun lockRefusesTwoEligibleAccountsWithTheSameName() {
        // Account 2 was @alice when collected; account 9 took the name @alice later and also entered.
        fun both(c: Criterion) = src(c, SourceEntry("alice", "2"), SourceEntry("Alice", "9"),
            SourceEntry("x", "8", if (c == Criterion.COMMENT) "300" else null, if (c == Criterion.COMMENT) "2026-12-06T10:00:00.000Z" else null, if (c == Criterion.COMMENT) "100" else null))
        val p = Project(post = post, sources = Criterion.entries.associateWith { c ->
            if (c == Criterion.COMMENT) src(c, SourceEntry("alice", "2", "201", "2026-12-06T10:00:00.000Z", "100"), SourceEntry("Alice", "9", "205", "2026-12-06T10:00:00.000Z", "100"))
            else both(c) })
        val chain = Steps.Chain(Drand.QUICKNET_CHAIN_HASH, "pk", "bls-unchained-g1-rfc9380", 1692803367, 3)
        val e = runCatching { Steps.lock(p, Settings(replyCutoffUtc = ""), chain, "relay", 1_765_000_000_000) }.exceptionOrNull()
        assertTrue(e?.message ?: "no error", e?.message?.contains("share a username") == true)
    }

    @Test
    fun requiresEverythingCaseInsensitively() {
        val r = Eligibility.compute(project(), Settings())
        assertEquals(listOf("alice", "Bob"), r.eligible.map { it.username })
        val carol = r.candidates.first { it.username == "carol" }
        assertEquals(listOf(Criterion.LIKE, Criterion.COMMENT), carol.missing) // her reply answers another comment
        assertEquals("Host account", r.candidates.first { it.username == "Host" }.excludedReason)
    }

    @Test
    fun cutoffScopeExclusionsAndManualMarks() {
        val s = Settings(replyCutoffUtc = "2026-12-12T23:59:59Z", commentScope = CommentScope.ANY_IN_THREAD)
        var p = project()
        var r = Eligibility.compute(p, s)
        assertEquals(listOf("alice"), r.eligible.map { it.username }) // bob's reply is after the deadline; carol has no like
        p = p.copy(manualMarks = listOf(ManualMark("CAROL", Criterion.LIKE, 0)), exclusions = listOf(Exclusion("ALICE", "bot", 0)))
        r = Eligibility.compute(p, s)
        assertEquals(listOf("carol"), r.eligible.map { it.username })
        assertEquals("Excluded: bot", r.candidates.first { it.username == "alice" }.excludedReason)
    }

    @Test
    fun missingSourceMeansNobodyEligible() {
        val p = project().let { it.copy(sources = it.sources - Criterion.FOLLOW) }
        val r = Eligibility.compute(p, Settings())
        assertEquals(listOf(Criterion.FOLLOW), r.missingSources)
        assertTrue(r.eligible.isEmpty())
        assertFalse(r.ready)
        // ...unless that rule is off.
        assertEquals(2, Eligibility.compute(p, Settings(requireFollow = false)).eligible.size)
    }

    @Test
    fun usernameParsing() {
        assertEquals("abc_1", Canonical.normalizeUsername(" @abc_1 "))
        assertEquals("Glowy_Jelly", Canonical.normalizeUsername("https://x.com/Glowy_Jelly"))
        assertEquals("jack", Canonical.normalizeUsername("twitter.com/jack/status/20"))
        assertNull(Canonical.normalizeUsername("not a name"))
        assertNull(Canonical.normalizeUsername("waytoolongusername123"))
    }
}

/** Builds a realistic giveaway with the real steps, exports it and runs verify.py on it (and on tampered copies). */
class ExportTest {
    private val post = PostInfo("2129336305997762783", "42", "Glowy_Jelly", "2026-12-05T22:05:11.000Z", fetchedAtMs = 0, likeCount = 400)
    private val chain = Steps.Chain(Drand.QUICKNET_CHAIN_HASH, "pk", "bls-unchained-g1-rfc9380", 1692803367, 3)
    private val t0 = 1_765_560_000_000L

    private fun src(c: Criterion, e: List<SourceEntry>, complete: Boolean = true) =
        SourceList(c, "test", t0, e, complete, "", Sha256.hex(Canonical.sourceCsv(e)))

    fun scenario(): Project {
        val people = (1..40).map { "Fan_$it" to "${5000 + it}" }
        fun api(skip: (Int) -> Boolean) = people.filterIndexed { i, _ -> !skip(i) }.map { SourceEntry(it.first, it.second) }
        // Fan_1, Fan_6, Fan_11... aren't in the API likers. Fan_1 comes from an imported list (attaches by name), Fan_6 by hand.
        val likes = api { it % 5 == 0 } + SourceEntry("fan_1", origin = SourceEntry.ORIGIN_IMPORT)
        val reposts = api { it % 7 == 3 }.take(30) + SourceEntry("Fan_32", "5032", "999", origin = SourceEntry.ORIGIN_TIMELINE)
        val follows = api { it == 11 } + SourceEntry("Glowy_Jelly", "42")
        val comments = people.mapIndexed { i, (n, id) -> SourceEntry(n, id, "77$i", if (i == 8) "2026-12-13T00:00:00.000Z" else "2026-12-06T00:00:00.000Z",
            if (i == 9) "123" else post.postId) } + SourceEntry("Glowy_Jelly", "42", "780", "2026-12-06T00:00:00.000Z", post.postId)
        var p = Project(post = post)
        p = p.copy(log = AuditLog.append(p.log, t0, "POST_LOADED", mapOf("post_id" to post.postId)))
        p = p.copy(sources = mapOf(Criterion.LIKE to src(Criterion.LIKE, likes, complete = false), Criterion.RETWEET to src(Criterion.RETWEET, reposts),
            Criterion.FOLLOW to src(Criterion.FOLLOW, follows), Criterion.COMMENT to src(Criterion.COMMENT, comments)))
        p = p.copy(manualMarks = listOf(ManualMark("FAN_6", Criterion.LIKE, t0)), exclusions = listOf(Exclusion("Fan_2", "bot", t0)))
        p = p.copy(log = AuditLog.append(p.log, t0 + 1, "MANUAL_MARK_ADDED", mapOf("username" to "FAN_6")))
        val settings = Settings(replyCutoffUtc = "2026-12-12T23:59:59Z", winners = 1, alternates = 2)
        p = Steps.lock(p, settings, chain, "https://api.drand.sh", t0 + 60_000)
        val l = p.lock!!
        // Commitment posted 30 s after locking (ids encode time: (ms - epoch) << 22).
        val postedAt = t0 + 90_000
        p = p.copy(commitment = CommitmentPost("https://x.com/Glowy_Jelly/status/${(postedAt - 1288834974657L) shl 22}", "${(postedAt - 1288834974657L) shl 22}", postedAt, postedAt + 5))
        val sig = Sha256.hex("sig").repeat(3).take(96)
        p = Steps.draw(p, Steps.Beacon(l.round, Hex.encode(Sha256.bytes(Hex.decode(sig))), sig, null), listOf("https://api.drand.sh"), emptyList(), l.roundTimeSec * 1000 + 2000)
        return p
    }

    @Test
    fun eligibilityOfScenario() {
        val p = scenario()
        val l = p.lock!!
        val names = l.entries.map { it.username }.toSet()
        assertTrue("Fan_1 liked via import", "Fan_1" in names)
        assertTrue("Fan_6 liked via hand confirmation", "Fan_6" in names)
        assertTrue("Fan_32 reposted (timeline)", "Fan_32" in names)
        assertFalse("Fan_2 excluded", "Fan_2" in names)
        assertFalse("Fan_9 replied after the deadline", "Fan_9" in names)
        assertFalse("Fan_10's reply answered someone else", "Fan_10" in names)
        assertFalse("Fan_11 didn't like", "Fan_11" in names)
        assertFalse("Fan_12 doesn't follow", "Fan_12" in names)
        assertFalse("Fan_36 isn't among the 30 reposters", "Fan_36" in names)
        assertFalse("host", "Glowy_Jelly" in names)
        assertTrue(names.size > 15)
        assertTrue(l.commitmentText.contains(l.listSha256) && l.commitmentText.contains("dchoose -c 3 (1 winner + 2 alternates)"))
        assertTrue(l.rules.contains("confirmed by the host by hand"))
    }

    private fun python(): String? = listOf("python3", "python").firstOrNull { runCatching { ProcessBuilder(it, "--version").start().waitFor() == 0 }.getOrDefault(false) }

    private fun write(p: Project, dir: File, edit: (MutableMap<String, ByteArray>) -> Unit = {}): File {
        val files = AuditExport.files(p, Settings(), "test", 1_765_600_000_000, File("src/main/assets/verify.py").readText()).toMutableMap()
        edit(files)
        dir.deleteRecursively(); dir.mkdirs()
        files.forEach { (name, bytes) -> File(dir, name).apply { parentFile!!.mkdirs() }.writeBytes(bytes) }
        return dir
    }

    private fun verify(py: String, dir: File): Pair<Int, String> {
        val proc = ProcessBuilder(py, "-I", "verify.py", "--offline").directory(dir).redirectErrorStream(true).start()
        val out = proc.inputStream.bufferedReader().readText()
        return proc.waitFor() to out
    }

    @Test
    fun verifyPyAcceptsRealBundleAndCatchesTampering() {
        val p = scenario()
        val dir = write(p, File("build/sample-audit"))
        File("build/sample-audit.zip").writeBytes(AuditExport.zip(AuditExport.files(p, Settings(), "test", 1_765_600_000_000, File("src/main/assets/verify.py").readText())))
        val py = python() ?: return
        val (code, out) = verify(py, dir)
        assertTrue(out, out.contains("RESULT: PASSED, WITH") && !out.contains("FAIL ")) // offline + host-supplied data warnings
        assertEquals(out, 2, code)

        val json = Json { prettyPrint = true; encodeDefaults = true }
        fun tampered(name: String, change: (Project) -> Project, edit: (MutableMap<String, ByteArray>) -> Unit = {}): String {
            val (c, o) = verify(py, write(change(p), File("build/tamper-$name"), edit))
            assertEquals("$name should fail:\n$o", 1, c)
            return o
        }
        // Add a friend to the locked list (and recompute every hash so the file still matches).
        tampered("extra-entrant", { q ->
            val entries = Canonical.sortEntries(q.lock!!.entries + Entry("Friend", "1"))
            q.copy(lock = q.lock.copy(entries = entries, listSha256 = Draw.listHash(entries)))
        }).let { assertTrue(it, it.contains("FAIL  rebuilt eligible list") || it.contains("FAIL  commitment text")) }
        // Swap the winner.
        tampered("winner", { q -> q.copy(draw = q.draw!!.copy(picks = q.draw.picks.map { if (it.rank == 1) it.copy(username = "Friend") else it })) })
        // Commitment posted after the round.
        tampered("late-commitment", { q ->
            val at = q.lock!!.roundTimeSec * 1000 + 10_000
            val id = (at - 1288834974657L) shl 22
            q.copy(commitment = CommitmentPost("https://x.com/a/status/$id", "$id", at, at))
        })
        // Hide a hand confirmation by editing the log (chain then breaks, or the log head in the commitment no longer matches).
        tampered("log-edit", { q -> q.copy(log = q.log.filterNot { it.type == "MANUAL_MARK_ADDED" }) })
        // A discarded lock after its round was public.
        tampered("late-discard", { q ->
            val d = AuditLog.append(emptyList(), 1, "LOCK_DISCARDED", mapOf("round_time_sec" to "1", "drand_round" to "1", "list_sha256" to "x", "reason" to "r"))
            var log = d
            for (e in q.log) log = AuditLog.append(log, e.atMs, e.type, e.details)
            q.copy(log = log)
        })
        // Missing source file.
        tampered("missing-source", { it }) { it.remove("sources/follow.csv") }
        assertTrue(json.encodeToString(Project.serializer(), p).isNotEmpty())
    }
}
