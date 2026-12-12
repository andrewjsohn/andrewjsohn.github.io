package com.andrewjsohn.giveawayauditor.core

import kotlinx.serialization.Serializable
import kotlinx.serialization.json.Json
import java.io.ByteArrayOutputStream
import java.time.Instant
import java.util.zip.ZipEntry
import java.util.zip.ZipOutputStream

@Serializable
data class SourceSummary(
    val criterion: Criterion,
    val method: String,
    val fetchedAt: String,
    val count: Int,
    val complete: Boolean,
    val note: String,
    val file: String,
    val sha256: String,
)

@Serializable
data class AuditDocument(
    val format: String = "giveaway-audit-v1",
    val app: String,
    val exportedAt: String,
    val post: PostInfo?,
    val settings: Settings,
    val sources: List<SourceSummary>,
    val exclusions: List<Exclusion>,
    val manualMarks: List<ManualMark>,
    /** SHA-256 of sources/manual_marks.csv (empty when there are none). */
    val manualMarksSha256: String,
    val lock: Lock?,
    val commitment: CommitmentPost?,
    val draw: DrawResult?,
    val log: List<AuditEvent>,
    val logIntact: Boolean,
    /** Earlier giveaways started over on this device (see NEW_GIVEAWAY in the log). */
    val deviceHistory: List<PastGiveaway>,
)

/** Builds the audit bundle (a ZIP) an outside reviewer can check without this app. */
object AuditExport {
    private val json = Json { prettyPrint = true; encodeDefaults = true }

    fun sourceFile(c: Criterion) = "sources/${c.name.lowercase()}.csv"

    fun document(project: Project, settings: Settings, appVersion: String, nowMs: Long, history: List<PastGiveaway> = emptyList()): AuditDocument = AuditDocument(
        app = "Giveaway Auditor $appVersion (Android)",
        exportedAt = Instant.ofEpochMilli(nowMs).toString(),
        post = project.post,
        settings = settings,
        sources = project.sources.values.sortedBy { it.criterion.ordinal }.map {
            SourceSummary(it.criterion, it.method, Instant.ofEpochMilli(it.fetchedAtMs).toString(), it.entries.size, it.complete, it.note, sourceFile(it.criterion), it.sha256)
        },
        exclusions = project.exclusions,
        manualMarks = project.manualMarks,
        manualMarksSha256 = if (project.manualMarks.isEmpty()) "" else Sha256.hex(manualCsv(project.manualMarks)),
        lock = project.lock,
        commitment = project.commitment,
        draw = project.draw,
        log = project.log,
        logIntact = AuditLog.firstBroken(project.log) == null,
        deviceHistory = history,
    )

    fun files(project: Project, settings: Settings, appVersion: String, nowMs: Long, verifyPy: String, history: List<PastGiveaway> = emptyList()): Map<String, ByteArray> {
        val out = LinkedHashMap<String, ByteArray>()
        val doc = document(project, settings, appVersion, nowMs, history)
        out["README.txt"] = readme(project).toByteArray()
        out["audit.json"] = json.encodeToString(AuditDocument.serializer(), doc).toByteArray()
        project.lock?.let { out["eligible_entries.txt"] = Canonical.entryList(it.entries).toByteArray() }
        out["participants.csv"] = participantsCsv(project, settings).toByteArray()
        for (s in project.sources.values) out[sourceFile(s.criterion)] = Canonical.sourceCsv(s.entries).toByteArray()
        if (project.manualMarks.isNotEmpty()) out["sources/manual_marks.csv"] = manualCsv(project.manualMarks).toByteArray()
        out["audit_log.txt"] = logText(project.log).toByteArray()
        out["verify.py"] = verifyPy.toByteArray()
        return out
    }

    fun zip(files: Map<String, ByteArray>): ByteArray {
        val bos = ByteArrayOutputStream()
        ZipOutputStream(bos).use { z ->
            for ((name, data) in files) {
                z.putNextEntry(ZipEntry(name))
                z.write(data)
                z.closeEntry()
            }
        }
        return bos.toByteArray()
    }

    /** Every account found, judged by the rules in force when the list was locked (or the current ones). */
    fun participantsCsv(project: Project, settings: Settings): String {
        val report = Eligibility.compute(project, project.lock?.settings ?: settings)
        return buildString {
            append("username,user_id,eligible,")
            append(Criterion.entries.joinToString(",") { it.name.lowercase() })
            append(",excluded_reason,reply_ids,host_supplied\n")
            for (c in report.candidates) {
                append(c.username).append(',').append(c.userId ?: "").append(',').append(c.eligible && report.missingSources.isEmpty()).append(',')
                append(Criterion.entries.joinToString(",") { if (it in c.met) "yes" else if (it in report.required) "no" else "n/a" })
                append(',').append(csvField(c.excludedReason ?: "")).append(',').append(c.replyIds.joinToString(" "))
                append(',').append(c.hostSupplied.joinToString(" ") { it.name.lowercase() }).append('\n')
            }
        }
    }

    fun logText(log: List<AuditEvent>): String = buildString {
        append("# seq | time (UTC) | type | details | prev_hash | hash\n")
        for (e in log) {
            append(e.seq).append(" | ").append(Instant.ofEpochMilli(e.atMs)).append(" | ").append(e.type).append(" | ")
            append(e.details.toSortedMap().entries.joinToString("; ") { "${it.key}=${it.value}" })
            append(" | ").append(e.prevHash).append(" | ").append(e.hash).append('\n')
        }
    }

    fun manualCsv(marks: List<ManualMark>): String = buildString {
        append("username,criterion,confirmed_at_utc,note\n")
        for (m in marks) append(m.username).append(',').append(m.criterion.name.lowercase()).append(',')
            .append(Instant.ofEpochMilli(m.atMs)).append(',').append(csvField(m.note)).append('\n')
    }

    private fun csvField(s: String) = if (s.any { it == ',' || it == '"' || it == '\n' }) "\"" + s.replace("\"", "\"\"") + "\"" else s

    fun readme(project: Project): String = buildString {
        val lock = project.lock
        val draw = project.draw
        appendLine("GIVEAWAY AUDIT BUNDLE")
        appendLine("=====================")
        appendLine()
        project.post?.let { appendLine("Post: https://x.com/${it.authorUsername}/status/${it.postId}") }
        if (lock != null) {
            appendLine("Entry list locked: ${Instant.ofEpochMilli(lock.lockedAtMs)}")
            appendLine("Eligible entrants: ${lock.entries.size}")
            appendLine("SHA-256 of eligible_entries.txt: ${lock.listSha256}")
            appendLine("Randomness source: drand chain ${lock.drandChainHash}, round ${lock.round} (${Instant.ofEpochSecond(lock.roundTimeSec)})")
            appendLine("Rules: ${lock.rules}")
            appendLine("Commitment text:")
            lock.commitmentText.lines().forEach { appendLine("    $it") }
            project.commitment?.let { appendLine("Commitment post: ${it.url} (posted ${Instant.ofEpochMilli(it.postedAtMs)})") }
                ?: appendLine("Commitment post: NOT RECORDED in the app. Ask the host for the link.")
        }
        if (draw != null) {
            appendLine()
            appendLine("drand round ${draw.round} randomness: ${draw.randomness}")
            for (p in draw.picks) appendLine("${if (p.isAlternate) "Alternate" else "Winner"} #${p.rank}: @${p.username} (index ${p.index} of ${p.poolSize})")
        }
        appendLine()
        appendLine("HOW THE WINNER WAS CHOSEN")
        appendLine("1. The app collected everyone who did each required action (sources/*.csv; the origin column")
        appendLine("   says whether a row came from the X API, an entrant's own timeline, or a list the host")
        appendLine("   imported) plus the host's hand confirmations (sources/manual_marks.csv), and kept only")
        appendLine("   accounts that did all of them. participants.csv shows every account and what it did.")
        appendLine("2. The eligible list was frozen into eligible_entries.txt (one 'username,user_id' line per")
        appendLine("   entrant, plain-sorted). Its SHA-256, the number of a FUTURE drand round, the number of")
        appendLine("   picks and the audit-log head were put in a commitment post for X. drand is a public")
        appendLine("   randomness beacon run by the League of Entropy; nobody, including the host, can know a")
        appendLine("   round's value before it is produced.")
        appendLine("3. After that round was published, winners were drawn with exactly the algorithm of drand's")
        appendLine("   own open-source tool dchoose (github.com/drand/dchoose):")
        appendLine("     H = hex(SHA-256(list)); state = SHA-256(H as text || randomness bytes)")
        appendLine("     each pick: state = SHA-256(state); index = state (little-endian) mod entries left;")
        appendLine("     that entry is picked and removed. Picks after the winners are alternates, in order.")
        appendLine()
        appendLine("HOW TO CHECK IT YOURSELF")
        appendLine("  python3 verify.py            (Python 3.8+, no extra packages)")
        appendLine("It rebuilds the eligible list from the source lists and the locked rules, re-hashes it,")
        appendLine("downloads the drand round and chain info from public relays, recomputes every pick, checks")
        appendLine("the commitment post was made before the round, and checks the audit log.")
        draw?.let { d ->
            appendLine("Or re-run the draw with drand's own tool (Node.js):")
            appendLine("  npx dchoose -f eligible_entries.txt -c ${lock?.picks ?: 1} -r ${d.randomness}")
            appendLine("which must print the same accounts in the same order.")
        }
        appendLine()
        appendLine("WHAT THIS CAN AND CAN'T PROVE")
        appendLine("- The draw itself is fully checkable: same list + same public randomness = same winners.")
        appendLine("- The list can't have been changed after the commitment post: its SHA-256 is in the post.")
        appendLine("- The binding evidence of WHEN things happened is the commitment post on X (its id encodes")
        appendLine("  its time). Times inside audit.json come from the host's phone. Open the commitment link,")
        appendLine("  check it shows the same SHA-256 and round, and check the host's timeline has no other")
        appendLine("  commitment posts for this giveaway (which would mean an earlier attempt was dropped).")
        appendLine("- The audit log is hash-chained and its head at lock time is in the commitment post, so")
        appendLine("  events before the lock can't be edited later. It is still written by the host's device.")
        appendLine("- Rows marked 'import' and hand confirmations are the host's word, not X data; see how many")
        appendLine("  eligible entrants rely on them in lock.rules and participants.csv (host_supplied).")
    }
}
