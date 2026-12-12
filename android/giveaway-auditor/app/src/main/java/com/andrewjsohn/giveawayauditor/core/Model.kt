package com.andrewjsohn.giveawayauditor.core

import kotlinx.serialization.Serializable

/** The four things the giveaway post asks an entrant to do. */
@Serializable
enum class Criterion(val label: String, val verb: String) {
    LIKE("Like", "liked the post"),
    RETWEET("Repost", "reposted (retweeted) the post"),
    FOLLOW("Follow", "follows the host"),
    COMMENT("Comment", "replied to the post");
}

/** Which replies count as the "comment" entry. */
@Serializable
enum class CommentScope(val label: String) {
    DIRECT_REPLY("Direct replies to the post only"),
    ANY_IN_THREAD("Any reply in the post's thread"),
}

/** Settings the host types in. Secrets (tokens) are stored separately and never exported. */
@Serializable
data class Settings(
    val postUrl: String = DEFAULT_POST_URL,
    val requireLike: Boolean = true,
    val requireRetweet: Boolean = true,
    val requireFollow: Boolean = true,
    val requireComment: Boolean = true,
    val commentScope: CommentScope = CommentScope.DIRECT_REPLY,
    /** ISO-8601 UTC time, e.g. 2026-12-12T23:59:59Z. Replies after this don't count. Blank = no cutoff. */
    val replyCutoffUtc: String = "",
    val excludeHost: Boolean = true,
    /** Search the full archive instead of the last 7 days for replies (needs an access level that allows it). */
    val fullArchiveSearch: Boolean = false,
    val winners: Int = 1,
    val alternates: Int = 2,
    val drandChainHash: String = Drand.QUICKNET_CHAIN_HASH,
    val drandRelays: String = Drand.DEFAULT_RELAYS.joinToString("\n"),
    /** Minimum seconds between locking the list and the drand round used for the draw. */
    val roundDelaySeconds: Int = 180,
    val apiBaseUrl: String = "https://api.x.com",
    val oauthClientId: String = "",
) {
    fun required(): List<Criterion> = buildList {
        if (requireLike) add(Criterion.LIKE)
        if (requireRetweet) add(Criterion.RETWEET)
        if (requireFollow) add(Criterion.FOLLOW)
        if (requireComment) add(Criterion.COMMENT)
    }

    fun relayList(): List<String> = drandRelays.lines().map { it.trim().trimEnd('/') }.filter { it.startsWith("https://") }

    companion object {
        const val DEFAULT_POST_URL = "https://x.com/Glowy_Jelly/status/2129336305997762783"
    }
}

/** One account found in one source (an API list or an imported file). */
@Serializable
data class SourceEntry(
    val username: String,
    val userId: String? = null,
    /** For replies: the reply's post id. */
    val evidenceId: String? = null,
    /** For replies: when the reply was posted (ISO-8601 from the API). */
    val evidenceTime: String? = null,
    /** For replies: the post id it answers (to tell direct replies from replies to other comments). */
    val inReplyToId: String? = null,
    /** Where this entry came from: "api" (list endpoint), "import" (host-supplied list) or "timeline" (per-entrant repost check). */
    val origin: String = ORIGIN_API,
) {
    companion object {
        const val ORIGIN_API = "api"
        const val ORIGIN_IMPORT = "import"
        const val ORIGIN_TIMELINE = "timeline"
    }
}

@Serializable
data class SourceList(
    val criterion: Criterion,
    /** How the list was obtained, e.g. "X API GET /2/tweets/{id}/liking_users" or "Imported file likes.txt". */
    val method: String,
    val fetchedAtMs: Long,
    val entries: List<SourceEntry>,
    /** False when the fetch stopped early (error, page limit). */
    val complete: Boolean,
    val note: String = "",
    /** SHA-256 of the canonical CSV of this list (see [Canonical.sourceCsv]). */
    val sha256: String,
)

@Serializable
data class PostInfo(
    val postId: String,
    val authorId: String,
    val authorUsername: String,
    val createdAt: String? = null,
    val text: String = "",
    val likeCount: Long? = null,
    val retweetCount: Long? = null,
    val replyCount: Long? = null,
    val quoteCount: Long? = null,
    val authorFollowers: Long? = null,
    val fetchedAtMs: Long,
)

/** The host's own confirmation that an account did something (e.g. seen in the X app's Likes list). */
@Serializable
data class ManualMark(val username: String, val criterion: Criterion, val atMs: Long, val note: String = "")

@Serializable
data class Exclusion(val username: String, val reason: String, val atMs: Long)

/** An eligible entrant as it appears in the locked list. */
@Serializable
data class Entry(val username: String, val userId: String? = null)

@Serializable
data class Lock(
    val lockedAtMs: Long,
    val postId: String,
    /** The rules exactly as they were when the list was locked (verify.py recomputes eligibility with them). */
    val settings: Settings,
    /** Hash of the last audit-log event before LIST_LOCKED. Its first 16 characters are in the commitment post. */
    val logHeadAtLock: String,
    val entries: List<Entry>,
    val listSha256: String,
    val algorithm: String,
    val picks: Int,
    val winners: Int,
    val drandChainHash: String,
    val drandPublicKey: String,
    val drandScheme: String,
    val drandGenesis: Long,
    val drandPeriod: Long,
    val round: Long,
    val roundTimeSec: Long,
    val rules: String,
    val commitmentText: String,
)

@Serializable
data class Pick(
    val rank: Int,
    val isAlternate: Boolean,
    /** 0-based index into the sorted entries still in the draw for this pick (0 when everyone is picked). */
    val index: Int,
    val poolSize: Int,
    val username: String,
    val userId: String? = null,
)

@Serializable
data class DrawResult(
    val drawnAtMs: Long,
    val round: Long,
    val randomness: String,
    val signature: String,
    val previousSignature: String? = null,
    val relaysAgreeing: List<String>,
    val relaysFailed: List<String>,
    val picks: List<Pick>,
)

@Serializable
data class AuditEvent(
    val seq: Int,
    val atMs: Long,
    val type: String,
    val details: Map<String, String>,
    val prevHash: String,
    val hash: String,
)

/** The host's public commitment post on X, recorded after posting it. */
@Serializable
data class CommitmentPost(val url: String, val postId: String, val postedAtMs: Long, val recordedAtMs: Long)

/** What's left of an earlier giveaway on this device after "Start a new giveaway". */
@Serializable
data class PastGiveaway(
    val endedAtMs: Long,
    val postId: String?,
    val logHead: String,
    val listSha256: String?,
    val round: Long?,
    val roundPublicAtEnd: Boolean,
    val drawn: Boolean,
    val winners: String,
)

@Serializable
data class Project(
    val post: PostInfo? = null,
    val sources: Map<Criterion, SourceList> = emptyMap(),
    val exclusions: List<Exclusion> = emptyList(),
    val manualMarks: List<ManualMark> = emptyList(),
    /** Lower-case usernames whose own timeline was searched for a repost of the post. */
    val repostTimelineChecked: List<String> = emptyList(),
    val lock: Lock? = null,
    val commitment: CommitmentPost? = null,
    val draw: DrawResult? = null,
    val log: List<AuditEvent> = emptyList(),
)
