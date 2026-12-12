package com.andrewjsohn.giveawayauditor.core

import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

/** The lock and draw steps as pure functions, shared by the app and the tests. */
object Steps {
    data class Chain(val hash: String, val publicKey: String, val scheme: String, val genesis: Long, val period: Long)
    data class Beacon(val round: Long, val randomness: String, val signature: String, val previousSignature: String?)

    fun fmt(sec: Long): String = DateTimeFormatter.ofPattern("MMM d, HH:mm:ss 'UTC'").withZone(ZoneOffset.UTC).format(Instant.ofEpochSecond(sec))

    fun commitmentText(n: Int, hash: String, round: Long, roundTime: Long, winners: Int, picks: Int, logHead: String, chain: String = Drand.QUICKNET_CHAIN_HASH): String {
        val alternates = picks - winners
        return "🔒 Giveaway entries locked: $n eligible.\n" +
            "List SHA-256: $hash\n" +
            "Draw: drand ${if (chain == Drand.QUICKNET_CHAIN_HASH) "quicknet" else "chain ${chain.take(12)}"} round $round (${fmt(roundTime)}), " +
            "dchoose -c $picks ($winners winner${if (winners == 1) "" else "s"}${if (alternates > 0) " + $alternates alternate${if (alternates == 1) "" else "s"}" else ""}).\n" +
            "Log: ${logHead.take(16)}"
    }

    /** Freezes the eligible list and picks the first drand round at least `roundDelaySeconds` away. */
    fun lock(project: Project, settings: Settings, chain: Chain, relay: String, nowMs: Long): Project {
        val post = project.post ?: throw IllegalStateException("Load the post first.")
        val report = Eligibility.compute(project, settings)
        if (!report.ready) throw IllegalStateException(
            if (report.missingSources.isNotEmpty()) "Collect these first: ${report.missingSources.joinToString { it.label }}." else "Nobody is eligible yet.")
        val dupes = report.eligible.groupBy { Canonical.key(it.username) }.filterValues { it.size > 1 }
        if (dupes.isNotEmpty()) throw IllegalStateException(
            "Two eligible accounts share a username (an account was renamed and its old name reused): " +
                dupes.values.joinToString { g -> g.joinToString(" / ") { "@${it.username} (id ${it.userId ?: "?"})" } } +
                ". Tap Re-fetch everything to refresh usernames, or exclude one of them.")
        val entries = Canonical.sortEntries(report.eligible.map { Entry(it.username, it.userId) })
        val listHash = Draw.listHash(entries)
        val round = Drand.firstRoundAtOrAfter(nowMs / 1000 + settings.roundDelaySeconds.coerceAtLeast(30), chain.genesis, chain.period)
        val roundTime = Drand.roundTime(round, chain.genesis, chain.period)
        val winners = settings.winners.coerceAtLeast(1)
        val picks = winners + settings.alternates.coerceAtLeast(0)
        val logHead = project.log.lastOrNull()?.hash ?: AuditLog.GENESIS
        val rules = Eligibility.rulesSummary(settings, post) + " How each rule was checked: " + Eligibility.verificationSummary(project, settings, report)
        val lock = Lock(nowMs, post.postId, settings, logHead, entries, listHash, Draw.ALGORITHM, picks, winners, chain.hash, chain.publicKey,
            chain.scheme, chain.genesis, chain.period, round, roundTime, rules,
            commitmentText(entries.size, listHash, round, roundTime, winners, picks, logHead, chain.hash))
        return project.copy(lock = lock, draw = null, commitment = null, log = AuditLog.append(project.log, nowMs, "LIST_LOCKED", mapOf(
            "eligible" to "${entries.size}", "list_sha256" to listHash, "drand_chain" to chain.hash, "drand_round" to "$round",
            "round_time" to Instant.ofEpochSecond(roundTime).toString(), "picks" to "$picks", "winners" to "$winners",
            "algorithm" to Draw.ALGORITHM, "rules" to rules, "relay" to relay, "log_head" to logHead,
        )))
    }

    fun draw(project: Project, beacon: Beacon, relaysOk: List<String>, relaysFailed: List<String>, nowMs: Long): Project {
        val l = project.lock ?: throw IllegalStateException("Lock the list first.")
        check(project.draw == null) { "Already drawn." }
        check(beacon.round == l.round) { "Wrong round." }
        check(Drand.randomnessMatches(beacon.signature, beacon.randomness)) { "randomness is not SHA-256(signature)" }
        val picks = Draw.pick(l.entries, beacon.randomness, l.picks, l.winners)
        val result = DrawResult(nowMs, beacon.round, beacon.randomness, beacon.signature, beacon.previousSignature, relaysOk, relaysFailed, picks)
        return project.copy(draw = result, log = AuditLog.append(project.log, nowMs, "DRAW", mapOf(
            "drand_round" to "${beacon.round}", "randomness" to beacon.randomness, "signature" to beacon.signature,
            "relays_agreeing" to relaysOk.joinToString(" "),
            "picks" to picks.joinToString(" ") { "${it.rank}:${it.username}" },
            "list_sha256" to l.listSha256,
        )))
    }
}
