package com.andrewjsohn.giveawayauditor.net

import com.andrewjsohn.giveawayauditor.core.PostInfo
import com.andrewjsohn.giveawayauditor.core.SourceEntry
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext
import kotlinx.coroutines.Dispatchers
import kotlinx.serialization.json.Json
import kotlinx.serialization.json.JsonArray
import kotlinx.serialization.json.JsonElement
import kotlinx.serialization.json.JsonObject
import kotlinx.serialization.json.contentOrNull
import kotlinx.serialization.json.jsonArray
import kotlinx.serialization.json.jsonObject
import kotlinx.serialization.json.longOrNull

class XApiException(message: String, val httpCode: Int = 0) : Exception(message)

/** Supplies the bearer token for X API calls (an OAuth user token, refreshed when needed). */
interface XAuth {
    /** @param forceRefresh true after a 401, to try a refreshed token once. */
    suspend fun token(forceRefresh: Boolean): String?
}

data class FetchResult(val entries: List<SourceEntry>, val complete: Boolean, val pages: Int, val note: String)

object PostId {
    private val STATUS = Regex("""/status(?:es)?/(\d{1,20})""")
    private val BARE = Regex("""^\d{1,20}$""")

    fun parse(input: String): String? {
        val s = input.trim()
        if (BARE.matches(s)) return s
        return STATUS.find(s)?.groupValues?.get(1)
    }
}

/**
 * Minimal X API v2 client for the four giveaway checks.
 * Every list endpoint is paged to the end; 429s wait for the rate-limit window to reset.
 */
class XApi(
    private val baseUrl: String,
    private val auth: XAuth,
    private val http: Http = UrlHttp,
    private val sleep: suspend (Long) -> Unit = { delay(it) },
    private val nowMs: () -> Long = { System.currentTimeMillis() },
) {
    private val json = Json { ignoreUnknownKeys = true }

    var progress: (String) -> Unit = {}

    suspend fun getPost(postId: String): PostInfo {
        val url = "${base()}/2/tweets/$postId?expansions=author_id" +
            "&tweet.fields=created_at,public_metrics,conversation_id,author_id" +
            "&user.fields=username,public_metrics"
        val o = get(url)
        val data = o["data"]?.jsonObject ?: throw XApiException("Post $postId not found: ${errorText(o)}")
        val authorId = data.str("author_id") ?: throw XApiException("Post has no author_id")
        val users = o["includes"]?.jsonObject?.get("users")?.jsonArray.orEmpty().map { it.jsonObject }
        val author = users.firstOrNull { it.str("id") == authorId }
        val pm = data["public_metrics"]?.jsonObject
        return PostInfo(
            postId = data.str("id") ?: postId,
            authorId = authorId,
            authorUsername = author?.str("username") ?: "",
            createdAt = data.str("created_at"),
            text = data.str("text") ?: "",
            likeCount = pm?.long("like_count"),
            retweetCount = pm?.long("retweet_count"),
            replyCount = pm?.long("reply_count"),
            quoteCount = pm?.long("quote_count"),
            authorFollowers = author?.get("public_metrics")?.jsonObject?.long("followers_count"),
            fetchedAtMs = nowMs(),
        )
    }

    /** The signed-in account's username. */
    suspend fun me(): String = get("${base()}/2/users/me")["data"]?.jsonObject?.str("username") ?: ""

    /**
     * @param known for an incremental update: account ids already collected. X lists newest first, so paging
     * stops after the first page made up only of known accounts, and small pages keep the overlap (which X
     * bills per account) low.
     */
    suspend fun likingUsers(postId: String, known: Set<String>? = null) =
        pagedUsers("${base()}/2/tweets/$postId/liking_users?max_results=${pageSize(100, known)}&user.fields=username", "pagination_token", "Likes", known)

    suspend fun retweetedBy(postId: String, known: Set<String>? = null) =
        pagedUsers("${base()}/2/tweets/$postId/retweeted_by?max_results=${pageSize(100, known)}&user.fields=username", "pagination_token", "Reposts", known)

    suspend fun followers(userId: String, known: Set<String>? = null) =
        pagedUsers("${base()}/2/users/$userId/followers?max_results=${pageSize(1000, known)}&user.fields=username", "pagination_token", "Followers", known)

    private fun pageSize(full: Int, known: Set<String>?) = if (known == null) full else INCREMENTAL_PAGE

    /**
     * Replies in the post's conversation (recent search: last 7 days; full archive if enabled).
     * @param sinceId for an incremental update: only replies newer than this reply id (X bills per post returned).
     * @param startTime used instead of [sinceId] when X refuses it: only replies from this time on.
     */
    suspend fun replies(post: PostInfo, fullArchive: Boolean, sinceId: String? = null, startTime: String? = null): FetchResult {
        val path = if (fullArchive) "/2/tweets/search/all" else "/2/tweets/search/recent"
        var url = "${base()}$path?query=${urlEncode("conversation_id:${post.postId}")}&max_results=100" +
            "&tweet.fields=author_id,created_at,conversation_id,in_reply_to_user_id,referenced_tweets" +
            "&expansions=author_id&user.fields=username"
        when {
            sinceId != null -> url += "&since_id=${urlEncode(sinceId)}"
            startTime != null -> url += "&start_time=${urlEncode(startTime)}"
            fullArchive && post.createdAt != null -> url += "&start_time=${urlEncode(post.createdAt)}"
        }
        val out = mutableListOf<SourceEntry>()
        var token: String? = null
        var pages = 0
        do {
            val o = get(if (token == null) url else "$url&next_token=${urlEncode(token)}")
            pages++
            val users = o["includes"]?.jsonObject?.get("users")?.jsonArray.orEmpty()
                .map { it.jsonObject }.associate { (it.str("id") ?: "") to (it.str("username") ?: "") }
            for (t in o["data"]?.jsonArray.orEmpty().map { it.jsonObject }) {
                val authorId = t.str("author_id") ?: continue
                val username = users[authorId]?.takeIf { it.isNotEmpty() } ?: continue
                val repliedTo = t["referenced_tweets"]?.jsonArray.orEmpty().map { it.jsonObject }
                    .firstOrNull { it.str("type") == "replied_to" }?.str("id")
                out += SourceEntry(username, authorId, t.str("id"), t.str("created_at"), repliedTo)
            }
            token = o["meta"]?.jsonObject?.str("next_token")
            progress("Comments: ${out.size} replies (page $pages)")
        } while (token != null && pages < MAX_PAGES)
        val note = if (fullArchive) "full-archive search" else "recent search (last 7 days only)"
        return FetchResult(out, token == null, pages, note)
    }

    sealed interface RepostCheck {
        data class Found(val repostId: String) : RepostCheck
        data object NotFound : RepostCheck
        /** X wouldn't show the account's posts (protected, suspended) or there were too many to page through. */
        data class Unknown(val why: String) : RepostCheck
    }

    /**
     * Looks through one account's own posts since the giveaway post for a repost of it.
     * Used because retweeted_by can leave reposters out.
     */
    suspend fun hasReposted(userId: String, post: PostInfo): RepostCheck {
        var url = "${base()}/2/users/$userId/tweets?max_results=100&exclude=replies&tweet.fields=referenced_tweets"
        if (post.createdAt != null) url += "&start_time=${urlEncode(post.createdAt)}"
        var token: String? = null
        var pages = 0
        do {
            val o = try {
                get(if (token == null) url else "$url&pagination_token=${urlEncode(token)}")
            } catch (e: XApiException) {
                // 401 means our own sign-in failed: stop the whole run instead of blaming the entrant.
                if (e.httpCode == 403 || e.httpCode == 404) return RepostCheck.Unknown("HTTP ${e.httpCode}") else throw e
            }
            if (o["data"] == null && o["errors"] != null) return RepostCheck.Unknown(errorText(o).take(120))
            pages++
            for (t in o["data"]?.jsonArray.orEmpty().map { it.jsonObject }) {
                val refs = t["referenced_tweets"]?.jsonArray.orEmpty().map { it.jsonObject }
                if (refs.any { it.str("type") == "retweeted" && it.str("id") == post.postId }) return RepostCheck.Found(t.str("id") ?: "")
            }
            token = o["meta"]?.jsonObject?.str("next_token")
        } while (token != null && pages < 30)
        return if (token == null) RepostCheck.NotFound else RepostCheck.Unknown("more than $pages pages of posts")
    }

    private suspend fun pagedUsers(url: String, tokenParam: String, label: String, known: Set<String>? = null): FetchResult {
        val out = LinkedHashMap<String, SourceEntry>()
        var token: String? = null
        var pages = 0
        var reachedKnown = false
        do {
            val o = get(if (token == null) url else "$url&$tokenParam=${urlEncode(token)}")
            pages++
            val page = o["data"]?.jsonArray.orEmpty().map { it.jsonObject }
            var fresh = 0
            var trailingKnown = 0
            for (u in page) {
                val id = u.str("id") ?: continue
                val name = u.str("username") ?: continue
                if (known == null || id !in known) { out[id] = SourceEntry(name, id); fresh++; trailingKnown = 0 } else trailingKnown++
            }
            token = o["meta"]?.jsonObject?.str("next_token")
            progress("$label: ${out.size} ${if (known == null) "accounts" else "new accounts"} (page $pages)")
            // Incremental (lists are newest first): a page with nothing new, or a run of already-collected
            // accounts after the last new one, means we've reached what was collected before.
            if (known != null && page.isNotEmpty() && (fresh == 0 || trailingKnown >= KNOWN_RUN_TO_STOP)) reachedKnown = true
        } while (token != null && !reachedKnown && pages < MAX_PAGES)
        val done = token == null || reachedKnown
        return FetchResult(out.values.toList(), done, pages, if (done) "" else "stopped after $pages pages")
    }

    private fun base() = baseUrl.trim().trimEnd('/')

    /** GET with auth, one token refresh on 401, waiting out 429s and retrying 5xx a few times. */
    private suspend fun get(url: String): JsonObject {
        var refreshed = false
        var serverRetries = 0
        var rateLimited = 0
        while (true) {
            val token = auth.token(forceRefresh = false) ?: throw XApiException("Not signed in to X. Open Settings and sign in.")
            val r = withContext(Dispatchers.IO) { http.request("GET", url, mapOf("Authorization" to "Bearer $token"), null) }
            when {
                r.code == 200 -> return parse(r.body)
                r.code == 401 && !refreshed -> {
                    refreshed = true
                    auth.token(forceRefresh = true) ?: throw XApiException("X sign-in expired. Sign in again in Settings.", 401)
                }
                r.code == 429 -> {
                    val reset = r.header("x-rate-limit-reset")?.toLongOrNull()
                    // No reset time (e.g. a usage or spending cap) or a long run of 429s: give up and show X's message.
                    if (reset == null || ++rateLimited > 8) {
                        throw XApiException("X API 429: ${errorText(runCatching { parse(r.body) }.getOrNull()).ifEmpty { "too many requests" }}", 429)
                    }
                    val waitMs = (reset * 1000 - nowMs()).coerceIn(1_000, 16 * 60_000) + 1_000
                    progress("Rate limited by X. Waiting ${waitMs / 1000}s, then continuing…")
                    sleep(waitMs)
                }
                r.code >= 500 && serverRetries < 3 -> {
                    serverRetries++
                    sleep(2_000L * serverRetries)
                }
                else -> throw XApiException("X API ${r.code}: ${errorText(runCatching { parse(r.body) }.getOrNull()) .ifEmpty { r.body.take(300) }}", r.code)
            }
        }
    }

    private fun parse(body: String): JsonObject = json.parseToJsonElement(body).jsonObject

    companion object {
        const val MAX_PAGES = 5_000

        /** Page size for incremental updates: a page of already-known accounts costs at most this many user reads. */
        const val INCREMENTAL_PAGE = 20

        /** Incremental: this many already-collected accounts in a row after the last new one ends the update. */
        const val KNOWN_RUN_TO_STOP = 5

        fun errorText(o: JsonObject?): String {
            if (o == null) return ""
            val parts = mutableListOf<String>()
            o.str("title")?.let(parts::add)
            o.str("detail")?.let(parts::add)
            o["errors"]?.jsonArray?.forEach { e ->
                val eo = e.jsonObject
                (eo.str("detail") ?: eo.str("message") ?: eo.str("title"))?.let(parts::add)
            }
            o.str("reason")?.let { parts += "reason: $it" }
            o.str("required_enrollment")?.let { parts += "needs: $it" }
            return parts.distinct().joinToString(" — ")
        }
    }
}

private fun JsonArray?.orEmpty(): List<JsonElement> = this ?: emptyList()
private fun JsonObject.str(k: String): String? = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.contentOrNull
private fun JsonObject.long(k: String): Long? = (this[k] as? kotlinx.serialization.json.JsonPrimitive)?.longOrNull
