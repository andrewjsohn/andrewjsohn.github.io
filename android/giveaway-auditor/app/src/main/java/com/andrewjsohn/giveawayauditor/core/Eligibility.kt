package com.andrewjsohn.giveawayauditor.core

import java.time.Instant

/** One account that appears in at least one source, with what it did and whether it qualifies. */
data class Candidate(
    /** "id:<user id>" or, for accounts only known by name (imported), "u:<lower-case username>". */
    val key: String,
    val username: String,
    val userId: String?,
    val met: Set<Criterion>,
    val missing: List<Criterion>,
    val excludedReason: String?,
    val replyIds: List<String>,
    /** Criteria this account meets only through the host's hand confirmation or an imported list. */
    val hostSupplied: Set<Criterion>,
) {
    val eligible: Boolean get() = missing.isEmpty() && excludedReason == null
}

data class EligibilityReport(
    val required: List<Criterion>,
    val missingSources: List<Criterion>,
    val candidates: List<Candidate>,
) {
    val eligible: List<Candidate> get() = if (missingSources.isEmpty()) candidates.filter { it.eligible } else emptyList()
    val ready: Boolean get() = missingSources.isEmpty() && eligible.isNotEmpty()
}

/**
 * Who qualifies. verify.py re-implements exactly these steps (see `eligible_keys` there), so any
 * change here must be made there too:
 *
 *  1. Only sources of required criteria count. A criterion counts as collected if it has a source
 *     list or at least one hand confirmation.
 *  2. Comments must answer the post itself (direct-reply scope) and be posted by the deadline,
 *     when those details are known.
 *  3. Accounts are matched by user id. Entries known only by username (imported) attach to the
 *     account with that username, or else stand alone.
 *  4. Hand confirmations and exclusions match by username (case-insensitive).
 *  5. The host's own account is excluded when that rule is on.
 */
object Eligibility {
    fun parseCutoff(s: String): Instant? = s.trim().takeIf { it.isNotEmpty() }?.let { runCatching { Instant.parse(it) }.getOrNull() }

    /** Whether a reply counts as the "comment" entry under the settings. */
    fun replyCounts(e: SourceEntry, settings: Settings, postId: String?, cutoff: Instant?): Boolean {
        if (settings.commentScope == CommentScope.DIRECT_REPLY && postId != null && e.inReplyToId != null && e.inReplyToId != postId) return false
        if (cutoff != null && e.evidenceTime != null) {
            val t = runCatching { Instant.parse(e.evidenceTime) }.getOrNull() ?: return false
            if (t.isAfter(cutoff)) return false
        }
        return true
    }

    private class Acc(val key: String, val username: String, val userId: String?) {
        val met = mutableSetOf<Criterion>()
        val viaApi = mutableSetOf<Criterion>()
        val replies = mutableListOf<String>()
    }

    fun compute(project: Project, settings: Settings): EligibilityReport {
        val required = settings.required()
        val missingSources = required.filter { c -> c !in project.sources && project.manualMarks.none { it.criterion == c } }
        val postId = project.post?.postId
        val cutoff = parseCutoff(settings.replyCutoffUtc)
        val hostKey = project.post?.authorUsername?.takeIf { it.isNotEmpty() }?.let(Canonical::key)
        val hostId = project.post?.authorId

        val byKey = LinkedHashMap<String, Acc>()
        val nameToKey = HashMap<String, String>()

        fun add(acc: Acc, c: Criterion, e: SourceEntry) {
            acc.met += c
            if (e.origin != SourceEntry.ORIGIN_IMPORT) acc.viaApi += c
            if (c == Criterion.COMMENT && e.evidenceId != null) acc.replies += e.evidenceId
        }

        // Pass 1: entries with a user id. Pass 2: name-only entries.
        for (withId in listOf(true, false)) {
            for (c in required) {
                val src = project.sources[c] ?: continue
                for (e in src.entries.sortedWith(Canonical.SOURCE_ORDER)) {
                    if ((e.userId != null) != withId) continue
                    if (c == Criterion.COMMENT && !replyCounts(e, settings, postId, cutoff)) continue
                    val name = Canonical.key(e.username)
                    val acc = if (e.userId != null) {
                        val k = "id:${e.userId}"
                        nameToKey.putIfAbsent(name, k)
                        byKey.getOrPut(k) { Acc(k, e.username, e.userId) }
                    } else {
                        val k = nameToKey.getOrPut(name) { "u:$name" }
                        byKey.getOrPut(k) { Acc(k, e.username, null) }
                    }
                    add(acc, c, e)
                }
            }
        }

        // Hand confirmations count only for accounts some source already found.
        for (mk in project.manualMarks) {
            if (mk.criterion !in required) continue
            nameToKey[Canonical.key(mk.username)]?.let { byKey[it] }?.met?.add(mk.criterion)
        }

        val excluded = project.exclusions.associateBy { Canonical.key(it.username) }
        val candidates = byKey.values.map { a ->
            val isHost = settings.excludeHost && ((hostId != null && a.userId == hostId) || Canonical.key(a.username) == hostKey)
            val reason = if (isHost) "Host account" else excluded[Canonical.key(a.username)]?.reason?.let { "Excluded: $it" }
            Candidate(a.key, a.username, a.userId, a.met, required.filter { it !in a.met }, reason, a.replies, a.met - a.viaApi)
        }.sortedBy { Canonical.key(it.username) }

        return EligibilityReport(required, missingSources, candidates)
    }

    fun rulesSummary(settings: Settings, post: PostInfo?): String = buildString {
        append("Post ").append(post?.postId ?: "?").append(" by @").append(post?.authorUsername ?: "?").append(". ")
        append("Required: ").append(settings.required().joinToString(", ") { it.label }).append(". ")
        if (settings.requireComment) {
            append("Comments: ").append(settings.commentScope.label.lowercase())
            parseCutoff(settings.replyCutoffUtc)?.let { append(", posted by ").append(it) }
            append(". ")
        }
        if (settings.excludeHost) append("Host account excluded. ")
        append("Winners: ").append(settings.winners).append(", alternates: ").append(settings.alternates).append('.')
    }

    /** How each required rule was checked, for the lock record (plain words for reviewers). */
    fun verificationSummary(project: Project, settings: Settings, report: EligibilityReport): String = settings.required().joinToString(" ") { c ->
        val src = project.sources[c]
        val byOrigin = src?.entries.orEmpty().groupingBy { it.origin }.eachCount()
        val marks = project.manualMarks.count { it.criterion == c }
        val relied = report.eligible.count { c in it.hostSupplied }
        buildString {
            append(c.label).append(": ")
            val parts = mutableListOf<String>()
            byOrigin[SourceEntry.ORIGIN_API]?.let { parts += "$it from X API" + if (src?.complete == false) " (incomplete)" else "" }
            byOrigin[SourceEntry.ORIGIN_TIMELINE]?.let { parts += "$it found in entrants' own timelines" }
            byOrigin[SourceEntry.ORIGIN_IMPORT]?.let { parts += "$it from host-imported lists" + if (c == Criterion.COMMENT) " (not checked against reply scope/deadline)" else "" }
            if (marks > 0) parts += "$marks confirmed by the host by hand"
            append(parts.joinToString(", ").ifEmpty { "none" })
            if (relied > 0) append("; $relied eligible entrants rely on host-supplied data for this")
            append('.')
        }
    }
}
