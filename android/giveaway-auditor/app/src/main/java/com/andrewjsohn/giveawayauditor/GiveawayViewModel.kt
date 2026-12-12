package com.andrewjsohn.giveawayauditor

import android.app.Application
import android.net.Uri
import androidx.lifecycle.AndroidViewModel
import androidx.lifecycle.viewModelScope
import com.andrewjsohn.giveawayauditor.core.AuditExport
import com.andrewjsohn.giveawayauditor.core.AuditLog
import com.andrewjsohn.giveawayauditor.core.Candidate
import com.andrewjsohn.giveawayauditor.core.Canonical
import com.andrewjsohn.giveawayauditor.core.CommitmentPost
import com.andrewjsohn.giveawayauditor.core.Criterion
import com.andrewjsohn.giveawayauditor.core.Drand
import com.andrewjsohn.giveawayauditor.core.Draw
import com.andrewjsohn.giveawayauditor.core.DrawResult
import com.andrewjsohn.giveawayauditor.core.Eligibility
import com.andrewjsohn.giveawayauditor.core.EligibilityReport
import com.andrewjsohn.giveawayauditor.core.Entry
import com.andrewjsohn.giveawayauditor.core.Exclusion
import com.andrewjsohn.giveawayauditor.core.Lock
import com.andrewjsohn.giveawayauditor.core.ManualMark
import com.andrewjsohn.giveawayauditor.core.PastGiveaway
import com.andrewjsohn.giveawayauditor.core.PostInfo
import com.andrewjsohn.giveawayauditor.core.Project
import com.andrewjsohn.giveawayauditor.core.Settings
import com.andrewjsohn.giveawayauditor.core.Sha256
import com.andrewjsohn.giveawayauditor.core.Steps
import com.andrewjsohn.giveawayauditor.core.SourceEntry
import com.andrewjsohn.giveawayauditor.core.SourceList
import com.andrewjsohn.giveawayauditor.net.Beacon
import com.andrewjsohn.giveawayauditor.net.ChainInfo
import com.andrewjsohn.giveawayauditor.net.DrandClient
import com.andrewjsohn.giveawayauditor.net.DrandException
import com.andrewjsohn.giveawayauditor.net.FetchResult
import com.andrewjsohn.giveawayauditor.net.PostId
import com.andrewjsohn.giveawayauditor.net.XApi
import com.andrewjsohn.giveawayauditor.net.XApiException
import com.andrewjsohn.giveawayauditor.net.XAuth
import com.andrewjsohn.giveawayauditor.net.XOAuth
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.flow.update
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Mutex
import kotlinx.coroutines.sync.withLock
import kotlinx.coroutines.withContext
import java.time.Instant
import java.time.ZoneOffset
import java.time.format.DateTimeFormatter

data class UiState(
    val settings: Settings,
    val project: Project,
    val report: EligibilityReport,
    val busy: Boolean = false,
    val status: String = "",
    val error: String? = null,
    val signedInAs: String? = null,
    val hasBearer: Boolean = false,
)

class GiveawayViewModel(app: Application) : AndroidViewModel(app) {
    private val store = Store(app)
    private val drand = DrandClient()
    private val tokenMutex = Mutex()
    private var job: Job? = null

    private val _state: MutableStateFlow<UiState>
    val state: StateFlow<UiState>

    init {
        val s = store.loadSettings()
        val p = store.loadProject()
        _state = MutableStateFlow(UiState(s, p, Eligibility.compute(p, s), signedInAs = store.tokens?.username, hasBearer = store.manualBearer != null))
        state = _state.asStateFlow()
    }

    private val settings get() = _state.value.settings
    private val project get() = _state.value.project
    private val busy get() = job?.isActive == true
    private fun now() = System.currentTimeMillis()

    // ---- state helpers -------------------------------------------------------------------

    private fun setProject(p: Project) {
        store.saveProject(p)
        _state.update { it.copy(project = p, report = Eligibility.compute(p, it.settings)) }
    }

    private fun log(p: Project, type: String, details: Map<String, String>): Project =
        p.copy(log = AuditLog.append(p.log, now(), type, details))

    private fun status(s: String) = _state.update { it.copy(status = s) }
    private fun fail(msg: String) = _state.update { it.copy(error = msg) }
    fun clearError() = _state.update { it.copy(error = null) }

    /** Runs one network task at a time, with busy/status/error handling. */
    private fun run(label: String, block: suspend () -> Unit) {
        if (busy) { fail("Another task is still running. Wait for it or tap Stop."); return }
        job = viewModelScope.launch {
            _state.update { it.copy(busy = true, status = label, error = null) }
            try {
                block()
            } catch (e: CancellationException) {
                _state.update { it.copy(status = "Stopped.") }
                throw e
            } catch (e: Exception) {
                fail(e.message ?: e.toString())
            } finally {
                _state.update { it.copy(busy = false) }
            }
        }
    }

    fun cancel() { job?.cancel() }

    /** Entry lists may change only while unlocked and while no task (fetch, lock) is running. */
    private fun canEdit(): Boolean {
        if (project.lock != null) { fail("The entry list is locked. Discard the lock (Draw tab) to change entries."); return false }
        if (busy) { fail("Wait for the current task to finish (or tap Stop) before changing entries."); return false }
        return true
    }

    // ---- settings & sign-in --------------------------------------------------------------

    fun saveSettings(requested: Settings) {
        val old = settings
        // While locked, the rules are frozen; only connection details may change.
        val s = if (project.lock != null) old.copy(oauthClientId = requested.oauthClientId, apiBaseUrl = requested.apiBaseUrl, drandRelays = requested.drandRelays) else requested
        store.saveSettings(s)
        _state.update { it.copy(settings = s, report = Eligibility.compute(it.project, s)) }
        val rulesChanged = Eligibility.rulesSummary(old, project.post) != Eligibility.rulesSummary(s, project.post) ||
            old.postUrl != s.postUrl || old.replyCutoffUtc != s.replyCutoffUtc || old.fullArchiveSearch != s.fullArchiveSearch
        if (rulesChanged) setProject(log(project, "RULES_CHANGED", mapOf("rules" to Eligibility.rulesSummary(s, project.post), "post_url" to s.postUrl)))
    }

    fun setBearer(token: String?) {
        store.manualBearer = token
        _state.update { it.copy(hasBearer = store.manualBearer != null) }
    }

    /** Returns the X authorization URL to open in the browser, or null with an error shown. */
    fun beginSignIn(): String? {
        val clientId = settings.oauthClientId.trim()
        if (clientId.isEmpty()) { fail("Enter your X app's OAuth 2.0 Client ID in Settings first."); return null }
        val verifier = XOAuth.randomToken(48)
        val st = XOAuth.randomToken(24)
        store.pendingAuth = verifier to st
        return XOAuth.authorizeUrl(clientId, st, verifier)
    }

    fun handleRedirect(uri: Uri) {
        val pending = store.pendingAuth ?: return // not ours, or already handled
        uri.getQueryParameter("error")?.let { store.pendingAuth = null; fail("X sign-in was not completed: $it"); return }
        if (uri.getQueryParameter("state") != pending.second) { fail("Sign-in reply didn't match this app's request. Try signing in again."); return }
        val code = uri.getQueryParameter("code") ?: return
        if (busy) { fail("Finish or stop the current task, then sign in again."); return }
        store.pendingAuth = null
        run("Signing in to X…") {
            var t = XOAuth.exchangeCode(settings.apiBaseUrl, settings.oauthClientId.trim(), code, pending.first, nowMs = now())
            store.tokens = t
            val name = runCatching { api().me() }.getOrDefault("")
            t = t.copy(username = name)
            store.tokens = t
            _state.update { it.copy(signedInAs = name.ifEmpty { "(signed in)" }, status = if (name.isEmpty()) "Signed in." else "Signed in as @$name") }
        }
    }

    fun signOut() {
        store.tokens = null
        _state.update { it.copy(signedInAs = null, status = "Signed out.") }
    }

    private val auth = object : XAuth {
        override suspend fun token(forceRefresh: Boolean): String? = tokenMutex.withLock {
            val t = store.tokens ?: return@withLock if (forceRefresh) null else store.manualBearer
            val expired = now() > t.expiresAtMs - 60_000
            if ((forceRefresh || expired) && t.refreshToken != null) {
                try {
                    val n = XOAuth.refresh(settings.apiBaseUrl, settings.oauthClientId.trim(), t.refreshToken, nowMs = now()).copy(username = t.username)
                    store.tokens = n
                    return@withLock n.accessToken
                } catch (e: Exception) {
                    return@withLock if (forceRefresh) null else t.accessToken
                }
            }
            if (forceRefresh) null else t.accessToken
        }
    }

    /** Tests replace the network with a fake X. */
    internal var httpForTests: com.andrewjsohn.giveawayauditor.net.Http? = null

    private fun api() = XApi(settings.apiBaseUrl, auth, httpForTests ?: com.andrewjsohn.giveawayauditor.net.UrlHttp).also { it.progress = ::status }

    // ---- collecting ----------------------------------------------------------------------

    /** Drops data that belongs to a different post than [postId]. */
    private fun forPost(p: Project, post: PostInfo): Project {
        val samePost = p.post?.postId == post.postId
        val hasData = p.sources.isNotEmpty() || p.manualMarks.isNotEmpty() || p.exclusions.isNotEmpty()
        return if (samePost || !hasData) p.copy(post = post)
        else log(p.copy(post = post, sources = emptyMap(), manualMarks = emptyList(), exclusions = emptyList(), repostTimelineChecked = emptyList()),
            "DATA_CLEARED", mapOf("reason" to "Switched to post ${post.postId}; lists collected for ${p.post?.postId ?: "an unknown post"} were cleared"))
    }

    private suspend fun ensurePost(reload: Boolean = false): PostInfo {
        val wanted = PostId.parse(settings.postUrl) ?: throw IllegalStateException("Can't find a post id in \"${settings.postUrl}\". Check Settings.")
        if (!reload) project.post?.takeIf { it.postId == wanted }?.let { return it }
        status("Loading post $wanted…")
        val post = api().getPost(wanted) // fetch first; nothing changes if this fails
        setProject(log(forPost(project, post), "POST_LOADED", mapOf(
            "post_id" to post.postId, "author" to "@${post.authorUsername} (${post.authorId})", "created_at" to (post.createdAt ?: ""),
            "likes" to "${post.likeCount}", "reposts" to "${post.retweetCount}", "replies" to "${post.replyCount}",
        )))
        return post
    }

    fun loadPost() {
        if (!canEdit()) return
        run("Loading post…") {
            val post = ensurePost(reload = true)
            status("Loaded post by @${post.authorUsername}.")
        }
    }

    fun fetch(c: Criterion) {
        if (!canEdit()) return
        run("Fetching ${c.label.lowercase()}…") { fetchOne(c) }
    }

    fun fetchAll() {
        if (!canEdit()) return
        run("Fetching everything…") {
            ensurePost(reload = true)
            for (c in settings.required()) fetchOne(c)
            status("Done. Check the Entrants tab.")
        }
    }

    /**
     * Checks X only for entries newer than what's already collected and adds them to the existing lists
     * (never replaces them). Rules with no X data yet get a full fetch.
     */
    fun updateAll() {
        if (!canEdit()) return
        run("Checking X for new entries…") {
            ensurePost(reload = true)
            val added = mutableListOf<String>()
            for (c in settings.required()) {
                val hasApi = project.sources[c]?.entries.orEmpty().any { it.origin == SourceEntry.ORIGIN_API }
                val n = fetchOne(c, incremental = hasApi)
                added += "${c.label.lowercase()} +$n"
            }
            status("Update done: ${added.joinToString(", ")}. Check the Entrants tab.")
        }
    }

    /** @return how many accounts the source gained (incremental) or how many entries X returned (full fetch). */
    private suspend fun fetchOne(c: Criterion, incremental: Boolean = false): Int {
        val post = ensurePost()
        val x = api()
        val old = project.sources[c]
        val oldEntries = old?.entries.orEmpty()
        val oldHasApi = oldEntries.any { it.origin == SourceEntry.ORIGIN_API }
        val fetchedAt = now()
        val created = post.createdAt?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
        val windowStart = fetchedAt - 7 * 86_400_000L
        // Recent search no longer reaches the post's first replies: a fresh fetch would silently drop them.
        val searchMissesStart = c == Criterion.COMMENT && !settings.fullArchiveSearch && created != null && created < windowStart
        val known = if (incremental) oldEntries.mapNotNull { it.userId }.toSet() else null
        val searchPath = if (settings.fullArchiveSearch) "GET /2/tweets/search/all" else "GET /2/tweets/search/recent"
        var commentHow = ""
        // For comments: the earliest time the new search covers, when it doesn't continue seamlessly from the old list.
        var newCoverageFrom: Long? = null
        val (method, r: FetchResult) = when (c) {
            Criterion.LIKE -> "X API GET /2/tweets/${post.postId}/liking_users" to x.likingUsers(post.postId, known)
            Criterion.RETWEET -> "X API GET /2/tweets/${post.postId}/retweeted_by" to x.retweetedBy(post.postId, known)
            Criterion.FOLLOW -> "X API GET /2/users/${post.authorId}/followers" to x.followers(post.authorId, known)
            Criterion.COMMENT -> {
                val newestApi = if (incremental) oldEntries.filter { it.origin == SourceEntry.ORIGIN_API }
                    .maxByOrNull { it.evidenceId?.toBigIntegerOrNull() ?: java.math.BigInteger.ZERO } else null
                val newest = newestApi?.evidenceId?.takeIf { it.toBigIntegerOrNull() != null }
                val res = if (newest == null) {
                    if (searchMissesStart) newCoverageFrom = windowStart
                    x.replies(post, settings.fullArchiveSearch)
                } else try {
                    commentHow = " since_id:$newest"
                    x.replies(post, settings.fullArchiveSearch, sinceId = newest)
                } catch (e: XApiException) {
                    if (e.httpCode != 400) throw e
                    // X refused since_id (e.g. older than the search window): search by time instead.
                    val newestTime = newestApi.evidenceTime?.let { runCatching { Instant.parse(it).toEpochMilli() }.getOrNull() }
                    val from = if (settings.fullArchiveSearch) (newestTime ?: created ?: windowStart)
                        else maxOf(created ?: 0L, windowStart + 30_000L)
                    newCoverageFrom = from
                    commentHow = " start_time:${Instant.ofEpochMilli(from)}"
                    x.replies(post, settings.fullArchiveSearch, startTime = Instant.ofEpochMilli(from).toString())
                }
                "X API $searchPath conversation_id:${post.postId}$commentHow" to res
            }
        }
        // Incremental updates, and comment fetches that can't see the start any more, add to what's there.
        val keepAll = incremental || (searchMissesStart && oldHasApi)
        val kept = if (keepAll) oldEntries else oldEntries.filter { it.origin != SourceEntry.ORIGIN_API }
        val merged = mergeEntries(kept, r.entries)

        // Notes: keep only the lasting ones from before (coverage gaps, "cumulative"); recompute the rest.
        val notes = mutableListOf<String>()
        if (keepAll && old != null) notes += old.note.split("; ").filter { it.startsWith(GAP_NOTE) || it.startsWith(CUMULATIVE_NOTE) }
        if (r.note.isNotEmpty()) notes += r.note
        var complete = r.complete
        // A comment search that starts after the old list ends leaves replies nobody checked.
        val coverageFrom = newCoverageFrom
        if (keepAll && c == Criterion.COMMENT && coverageFrom != null && old != null && old.fetchedAtMs < coverageFrom) {
            notes += "$GAP_NOTE replies posted between ${Instant.ofEpochMilli(old.fetchedAtMs)} and ${Instant.ofEpochMilli(coverageFrom)} " +
                "could not be checked (outside X's search window)"
        }
        if (notes.any { it.startsWith(GAP_NOTE) }) complete = false
        if (incremental && c != Criterion.COMMENT && notes.none { it.startsWith(CUMULATIVE_NOTE) }) {
            notes += "$CUMULATIVE_NOTE first fetched ${Instant.ofEpochMilli(old?.fetchedAtMs ?: fetchedAt)}, later Updates add new accounts only; " +
                "un-likes, un-reposts and unfollows after that are not detected"
        }
        val apiCount = merged.filter { it.origin == SourceEntry.ORIGIN_API }.map { it.userId ?: it.username }.distinct().size
        val expected = when (c) { Criterion.LIKE -> post.likeCount; Criterion.RETWEET -> post.retweetCount; else -> null }
        if (expected != null && apiCount < expected) {
            complete = false
            notes += "X returned $apiCount of $expected (X leaves out deleted, suspended and protected accounts)"
        }
        if (searchMissesStart) {
            if (keepAll) notes += "earlier replies kept from the previous fetch (recent search no longer reaches the start of the post)"
            else {
                complete = false
                notes += "post is older than 7 days, so replies before ${Instant.ofEpochMilli(windowStart)} were not visible"
            }
        }
        val extraTags = old?.method.orEmpty().split(" + ").filter { it.isNotEmpty() && !it.startsWith("X API GET /2/tweets/") && !it.startsWith("X API GET /2/users/${post.authorId}") }
        val baseMethod = if (c == Criterion.COMMENT) "X API $searchPath conversation_id:${post.postId}" else method
        val src = SourceList(c, (listOf(baseMethod) + extraTags).distinct().joinToString(" + "), fetchedAt, merged, complete, notes.joinToString("; "),
            Sha256.hex(Canonical.sourceCsv(merged)))
        // New accounts (not rows): an extra reply from someone already counted doesn't count.
        fun keys(e: List<SourceEntry>) = e.map { it.userId?.let { id -> "id:$id" } ?: ("u:" + Canonical.key(it.username)) }.toSet()
        val oldKeys = keys(oldEntries) + oldEntries.map { "u:" + Canonical.key(it.username) }
        val gained = merged.filter { e -> (e.userId?.let { "id:$it" } ?: ("u:" + Canonical.key(e.username))) !in oldKeys &&
            ("u:" + Canonical.key(e.username)) !in oldKeys }.map { it.userId ?: Canonical.key(it.username) }.distinct().size
        setProject(log(project.copy(sources = project.sources + (c to src)), if (incremental) "SOURCE_UPDATED" else "SOURCE_FETCHED", mapOf(
            "criterion" to c.name, "method" to method + if (incremental) " (only entries newer than those already collected)" else "",
            "api_count" to "${r.entries.size}", (if (keepAll) "kept_previous" else "kept_non_api") to "${kept.size}",
            "new_accounts" to "$gained",
            "pages" to "${r.pages}", "complete" to "$complete", "note" to src.note, "sha256" to src.sha256,
        )))
        status("${c.label}: ${merged.size} entries${if (incremental) " ($gained new accounts)" else ""}.")
        return if (incremental) gained else r.entries.size
    }

    private fun mergeEntries(a: List<SourceEntry>, b: List<SourceEntry>): List<SourceEntry> {
        val seen = HashSet<String>()
        return (a + b).filter { seen.add((it.userId ?: Canonical.key(it.username)) + "|" + (it.evidenceId ?: "") + "|" + it.origin) }
    }

    /** Entrants who did everything except a (visible) repost and haven't had their timeline checked yet. */
    fun repostCandidates(): List<Candidate> {
        val checked = project.repostTimelineChecked.toSet()
        return _state.value.report.candidates.filter {
            Criterion.RETWEET in it.missing && it.missing.size == 1 && it.excludedReason == null &&
                it.userId != null && Canonical.key(it.username) !in checked
        }
    }

    fun checkRepostsPerEntrant() {
        if (!canEdit()) return
        val todo = repostCandidates()
        run("Checking reposts one by one…") {
            val post = ensurePost()
            val x = api()
            var found = 0
            val checked = mutableListOf<String>()
            val unknown = mutableListOf<String>()
            try {
                todo.forEachIndexed { i, c ->
                    status("Repost check ${i + 1}/${todo.size}: @${c.username}")
                    when (val r = x.hasReposted(c.userId!!, post)) {
                        is XApi.RepostCheck.Found -> {
                            found++
                            val src = project.sources[Criterion.RETWEET]
                            val entries = mergeEntries(src?.entries.orEmpty(), listOf(SourceEntry(c.username, c.userId, r.repostId, origin = SourceEntry.ORIGIN_TIMELINE)))
                            val tag = "X API GET /2/users/{id}/tweets (per-entrant check)"
                            val method = listOfNotNull(src?.method, tag).distinct().joinToString(" + ")
                            val newSrc = SourceList(Criterion.RETWEET, method, src?.fetchedAtMs ?: now(), entries, src?.complete ?: false,
                                src?.note ?: "", Sha256.hex(Canonical.sourceCsv(entries)))
                            setProject(log(project.copy(sources = project.sources + (Criterion.RETWEET to newSrc),
                                repostTimelineChecked = project.repostTimelineChecked + Canonical.key(c.username)),
                                "REPOST_FOUND", mapOf("username" to c.username, "user_id" to c.userId, "repost_id" to r.repostId, "sha256" to newSrc.sha256)))
                        }
                        XApi.RepostCheck.NotFound -> checked += Canonical.key(c.username)
                        is XApi.RepostCheck.Unknown -> unknown += "@${c.username} (${r.why})"
                    }
                }
            } finally {
                // Always record what was done, even if stopped or interrupted by an error.
                setProject(log(project.copy(repostTimelineChecked = (project.repostTimelineChecked + checked).distinct()), "REPOSTS_CHECKED_PER_ENTRANT", mapOf(
                    "planned" to "${todo.size}", "reposts_found" to "$found", "no_repost" to "${checked.size}",
                    "not_visible" to unknown.joinToString(" "), "sha256" to (project.sources[Criterion.RETWEET]?.sha256 ?: ""),
                )))
                status("Checked ${found + checked.size + unknown.size} of ${todo.size}: $found reposts found" +
                    if (unknown.isNotEmpty()) ", ${unknown.size} couldn't be checked (protected or suspended)." else ".")
            }
        }
    }

    /** Adds usernames from a pasted or opened list to a criterion's source. */
    fun importList(c: Criterion, text: String, label: String) {
        if (!canEdit()) return
        val names = LinkedHashSet<String>()
        var bad = 0
        for (raw in text.split('\n', '\r', ',', ';', '\t', ' ')) {
            if (raw.isBlank()) continue
            val n = Canonical.normalizeUsername(raw)
            if (n == null) bad++ else names += n
        }
        if (names.isEmpty()) { fail("No usernames found in that list."); return }
        val old = project.sources[c]
        val entries = mergeEntries(old?.entries.orEmpty(), names.map { SourceEntry(it, origin = SourceEntry.ORIGIN_IMPORT) })
        val method = listOfNotNull(old?.method, "Imported list(s) from host").distinct().joinToString(" + ")
        val src = SourceList(c, method, old?.fetchedAtMs ?: now(), entries, old?.complete ?: true, old?.note ?: "", Sha256.hex(Canonical.sourceCsv(entries)))
        setProject(log(project.copy(sources = project.sources + (c to src)), "LIST_IMPORTED", mapOf(
            "criterion" to c.name, "source" to label, "usernames" to names.joinToString(" "), "skipped_lines" to "$bad",
            "raw_sha256" to Sha256.hex(text), "sha256" to src.sha256,
        )))
        status("Imported ${names.size} usernames for ${c.label}${if (bad > 0) " ($bad lines skipped)" else ""}.")
    }

    fun clearSource(c: Criterion) {
        if (!canEdit()) return
        var p = project.copy(sources = project.sources - c)
        if (c == Criterion.RETWEET) p = p.copy(repostTimelineChecked = emptyList())
        setProject(log(p, "SOURCE_CLEARED", mapOf("criterion" to c.name)))
    }

    fun toggleManualMark(username: String, c: Criterion, note: String = "Confirmed by host in the X app") {
        if (!canEdit()) return
        val k = Canonical.key(username)
        val existing = project.manualMarks.firstOrNull { Canonical.key(it.username) == k && it.criterion == c }
        val p = if (existing != null) {
            log(project.copy(manualMarks = project.manualMarks - existing), "MANUAL_MARK_REMOVED", mapOf("username" to username, "criterion" to c.name))
        } else {
            log(project.copy(manualMarks = project.manualMarks + ManualMark(username, c, now(), note)), "MANUAL_MARK_ADDED",
                mapOf("username" to username, "criterion" to c.name, "note" to note))
        }
        setProject(p)
    }

    fun isManual(username: String, c: Criterion) = project.manualMarks.any { Canonical.key(it.username) == Canonical.key(username) && it.criterion == c }

    fun exclude(username: String, reason: String) {
        if (!canEdit()) return
        val r = reason.trim().ifEmpty { "No reason given" }
        setProject(log(project.copy(exclusions = project.exclusions.filterNot { Canonical.key(it.username) == Canonical.key(username) } +
            Exclusion(username, r, now())), "ENTRANT_EXCLUDED", mapOf("username" to username, "reason" to r)))
    }

    fun unexclude(username: String) {
        if (!canEdit()) return
        setProject(log(project.copy(exclusions = project.exclusions.filterNot { Canonical.key(it.username) == Canonical.key(username) }),
            "EXCLUSION_REMOVED", mapOf("username" to username)))
    }

    // ---- lock & draw ---------------------------------------------------------------------

    private suspend fun chainInfo(): Pair<String, ChainInfo> {
        var last: Exception? = null
        for (relay in settings.relayList()) {
            try { return relay to drand.info(relay, settings.drandChainHash.trim().lowercase()) } catch (e: Exception) { last = e }
        }
        throw IllegalStateException("Couldn't reach any drand relay: ${last?.message}")
    }

    fun lockList() {
        if (project.lock != null) return
        if (!canEdit()) return
        val wanted = PostId.parse(settings.postUrl)
        if (project.post == null || project.post!!.postId != wanted) { fail("The lists were collected for a different post than the one in Settings. Reload the post and collect again."); return }
        val before = _state.value.report
        if (!before.ready) {
            fail(if (before.missingSources.isNotEmpty()) "Collect these first: ${before.missingSources.joinToString { c -> c.label }}." else "Nobody is eligible yet.")
            return
        }
        run("Locking the entry list…") {
            val (relay, info) = chainInfo()
            // Steps.lock recomputes eligibility now: this is the list that gets locked, whatever the screen showed.
            val locked = Steps.lock(project, settings, Steps.Chain(info.hash, info.publicKey, info.scheme, info.genesis, info.period), relay, now())
            setProject(locked)
            status("Locked. Post the commitment on X before ${fmt(locked.lock!!.roundTimeSec)}.")
        }
    }

    /** Allowed only before the round is public; afterwards the result has to stand. */
    fun discardLock(reason: String) {
        val l = project.lock ?: return
        if (busy) { fail("Wait for the current task to finish."); return }
        if (project.draw != null || now() / 1000 >= l.roundTimeSec) {
            fail("drand round ${l.round} is already public, so this lock can't be discarded: that would allow a re-roll. Draw the winner instead.")
            return
        }
        setProject(log(project.copy(lock = null, commitment = null), "LOCK_DISCARDED", mapOf(
            "reason" to reason.trim().ifEmpty { "No reason given" }, "list_sha256" to l.listSha256, "drand_round" to "${l.round}",
            "round_time_sec" to "${l.roundTimeSec}",
        )))
    }

    /** Records the link to the host's public commitment post; its time comes from the post id itself. */
    fun recordCommitment(url: String) {
        val l = project.lock ?: return
        val id = PostId.parse(url) ?: run { fail("That doesn't look like a link to a post on X."); return }
        val postedAt = snowflakeTimeMs(id) ?: run { fail("That post id is too old to carry a timestamp."); return }
        val c = CommitmentPost(url.trim(), id, postedAt, now())
        setProject(log(project.copy(commitment = c), "COMMITMENT_RECORDED", mapOf(
            "url" to c.url, "post_id" to id, "posted_at" to Instant.ofEpochMilli(postedAt).toString(),
            "before_round" to "${postedAt < l.roundTimeSec * 1000}",
        )))
        if (postedAt >= l.roundTimeSec * 1000) fail("That post was made at ${Instant.ofEpochMilli(postedAt)}, after drand round ${l.round} (${fmt(l.roundTimeSec)}). Reviewers will see the commitment came too late.")
    }

    fun drawWinners() {
        val l = project.lock ?: return
        if (project.draw != null) return
        val wait = l.roundTimeSec - now() / 1000
        if (wait > 0) { fail("drand round ${l.round} is produced at ${fmt(l.roundTimeSec)}. Wait ${wait}s."); return }
        run("Fetching drand round ${l.round}…") {
            val ok = mutableListOf<Pair<String, Beacon>>()
            val failed = mutableListOf<String>()
            var tooEarly = false
            for (relay in settings.relayList()) {
                try { ok += relay to drand.round(relay, l.drandChainHash, l.round) } catch (e: Exception) {
                    if (e is DrandException && e.tooEarly) tooEarly = true
                    failed += "$relay (${e.message})"
                }
            }
            if (ok.isEmpty()) throw IllegalStateException(if (tooEarly) "Round ${l.round} isn't out yet. Try again in a few seconds." else "No drand relay answered: ${failed.joinToString()}")
            val b = ok.first().second
            if (ok.any { it.second.randomness != b.randomness || it.second.signature != b.signature }) {
                throw IllegalStateException("drand relays disagree about round ${l.round}. Not drawing. Relays: ${ok.joinToString { it.first }}")
            }
            val drawn = Steps.draw(project, Steps.Beacon(b.round, b.randomness, b.signature, b.previousSignature), ok.map { it.first }, failed, now())
            setProject(drawn)
            val picks = drawn.draw!!.picks
            status("Winner: @${picks.firstOrNull()?.username ?: "?"}")
        }
    }

    /** Starts over, but keeps a summary of this giveaway and chains the new log to it. */
    fun newGiveaway() {
        job?.cancel()
        val p = project
        var log = emptyList<com.andrewjsohn.giveawayauditor.core.AuditEvent>()
        if (p.log.isNotEmpty()) {
            val past = PastGiveaway(now(), p.post?.postId, p.log.last().hash, p.lock?.listSha256, p.lock?.round,
                p.lock != null && now() / 1000 >= p.lock.roundTimeSec, p.draw != null,
                p.draw?.picks?.filter { !it.isAlternate }?.joinToString(" ") { "@${it.username}" } ?: "")
            store.saveHistory(store.loadHistory() + past)
            log = AuditLog.append(log, now(), "NEW_GIVEAWAY", mapOf(
                "previous_post_id" to (past.postId ?: ""), "previous_log_head" to past.logHead,
                "previous_list_sha256" to (past.listSha256 ?: ""), "previous_round" to (past.round?.toString() ?: ""),
                "previous_round_public" to "${past.roundPublicAtEnd}", "previous_drawn" to "${past.drawn}", "previous_winners" to past.winners,
            ))
        }
        setProject(Project(log = log))
        status("Started a new giveaway.")
    }

    // ---- export & texts ------------------------------------------------------------------

    /** Built off the main thread; kept here so it survives the activity being recreated. */
    var pendingZip: ByteArray? = null

    fun buildAuditZip(onReady: (ByteArray) -> Unit) {
        if (busy) { fail("Wait for the current task to finish."); return }
        val p = project
        val s = settings
        val history = store.loadHistory()
        viewModelScope.launch {
            try {
                val verify = withContext(Dispatchers.IO) { getApplication<Application>().assets.open("verify.py").use { it.readBytes().toString(Charsets.UTF_8) } }
                val bytes = withContext(Dispatchers.Default) { AuditExport.zip(AuditExport.files(p, s, BuildConfigVersion.NAME, now(), verify, history)) }
                pendingZip = bytes
                onReady(bytes)
            } catch (e: Exception) {
                fail("Export failed: ${e.message}")
            }
        }
    }

    fun auditFileName(): String {
        val id = project.post?.postId ?: "giveaway"
        return "giveaway-audit-$id-${DateTimeFormatter.ofPattern("yyyyMMdd-HHmm").withZone(ZoneOffset.UTC).format(Instant.now())}.zip"
    }

    fun resultText(): String {
        val d = project.draw ?: return ""
        val l = project.lock ?: return ""
        val w = d.picks.filter { !it.isAlternate }.joinToString(", ") { "@${it.username}" }
        return "🎉 Winner: $w!\nDrawn from ${l.entries.size} eligible entries (list SHA-256 ${l.listSha256.take(16)}…) " +
            "with drand round ${d.round}. Anyone can re-check it: npx dchoose -c ${l.picks} -r ${d.randomness} on the published entry list."
    }

    companion object {
        /** Lasting source notes: a stretch of time nobody checked, and lists that only ever grow. */
        const val GAP_NOTE = "GAP:"
        const val CUMULATIVE_NOTE = "cumulative:"

        fun fmt(sec: Long): String = Steps.fmt(sec)

        /** X post ids encode their creation time (ms) in the top bits. */
        fun snowflakeTimeMs(id: String): Long? = id.toLongOrNull()?.let { (it shr 22) + 1288834974657L }?.takeIf { it > 1_300_000_000_000L }

        fun commitmentText(n: Int, hash: String, round: Long, roundTime: Long, winners: Int, picks: Int, logHead: String, chain: String = Drand.QUICKNET_CHAIN_HASH) =
            Steps.commitmentText(n, hash, round, roundTime, winners, picks, logHead, chain)
    }
}

object BuildConfigVersion { const val NAME = "1.1.0" }
