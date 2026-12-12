package com.andrewjsohn.giveawayauditor

import com.andrewjsohn.giveawayauditor.core.PostInfo
import com.andrewjsohn.giveawayauditor.net.DrandClient
import com.andrewjsohn.giveawayauditor.net.DrandException
import com.andrewjsohn.giveawayauditor.net.Http
import com.andrewjsohn.giveawayauditor.net.HttpResponse
import com.andrewjsohn.giveawayauditor.net.PostId
import com.andrewjsohn.giveawayauditor.net.XApi
import com.andrewjsohn.giveawayauditor.net.XApiException
import com.andrewjsohn.giveawayauditor.net.XAuth
import com.andrewjsohn.giveawayauditor.core.Hex
import com.andrewjsohn.giveawayauditor.core.Sha256
import kotlinx.coroutines.test.runTest
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Assert.fail
import org.junit.Test

class XApiTest {
    private class FakeHttp(val handler: (String) -> HttpResponse) : Http {
        val urls = mutableListOf<String>()
        val auths = mutableListOf<String?>()
        override fun request(method: String, url: String, headers: Map<String, String>, body: String?): HttpResponse {
            urls += url; auths += headers["Authorization"]
            return handler(url)
        }
    }

    private class FakeAuth : XAuth {
        var refreshes = 0
        override suspend fun token(forceRefresh: Boolean): String? {
            if (forceRefresh) refreshes++
            return if (refreshes > 0) "fresh" else "old"
        }
    }

    private fun ok(body: String) = HttpResponse(200, emptyMap(), body)
    private val post = PostInfo("2129336305997762783", "42", "Glowy_Jelly", "2026-12-05T22:05:11.000Z", fetchedAtMs = 0)

    @Test
    fun postIdParsing() {
        assertEquals("2129336305997762783", PostId.parse("https://x.com/Glowy_Jelly/status/2129336305997762783"))
        assertEquals("2129336305997762783", PostId.parse("https://twitter.com/a/status/2129336305997762783?s=20"))
        assertEquals("123", PostId.parse(" 123 "))
        assertNull(PostId.parse("https://x.com/Glowy_Jelly"))
    }

    @Test
    fun getPostParsesAuthorAndMetrics() = runTest {
        val http = FakeHttp {
            ok("""{"data":{"id":"2129336305997762783","text":"hi","author_id":"42","created_at":"2026-12-05T22:05:11.000Z",
                "public_metrics":{"like_count":512,"retweet_count":300,"reply_count":200,"quote_count":3}},
                "includes":{"users":[{"id":"42","name":"GJ","username":"Glowy_Jelly","public_metrics":{"followers_count":9000}}]}}""")
        }
        val p = XApi("https://api.x.com/", FakeAuth(), http, sleep = {}).getPost("2129336305997762783")
        assertEquals("Glowy_Jelly", p.authorUsername)
        assertEquals(512L, p.likeCount)
        assertEquals(9000L, p.authorFollowers)
        assertTrue(http.urls[0].startsWith("https://api.x.com/2/tweets/2129336305997762783?"))
    }

    @Test
    fun pagesFollowersAndWaitsOutRateLimit() = runTest {
        var calls = 0
        val slept = mutableListOf<Long>()
        val http = FakeHttp { url ->
            calls++
            when {
                calls == 2 -> HttpResponse(429, mapOf("x-rate-limit-reset" to "1010"), """{"title":"Too Many Requests"}""")
                !url.contains("pagination_token") -> ok("""{"data":[{"id":"1","username":"a"},{"id":"2","username":"b"}],"meta":{"result_count":2,"next_token":"T1"}}""")
                else -> ok("""{"data":[{"id":"3","username":"c"}],"meta":{"result_count":1}}""")
            }
        }
        val r = XApi("https://api.x.com", FakeAuth(), http, sleep = { slept += it }, nowMs = { 1_000_000 }).followers("42")
        assertEquals(listOf("a", "b", "c"), r.entries.map { it.username })
        assertTrue(r.complete)
        assertEquals(listOf(11_000L), slept) // waited until reset (10 s) + 1 s
        assertTrue(http.urls.last().contains("/2/users/42/followers?max_results=1000") && http.urls.last().endsWith("pagination_token=T1"))
    }

    @Test
    fun refreshesOnceOn401() = runTest {
        val http = FakeHttp { _ -> HttpResponse(401, emptyMap(), """{"title":"Unauthorized"}""") }
        val auth = FakeAuth()
        try {
            XApi("https://api.x.com", auth, http, sleep = {}).likingUsers("1")
            fail()
        } catch (e: XApiException) {
            assertEquals(401, e.httpCode)
        }
        assertEquals(1, auth.refreshes)
        assertEquals(listOf("Bearer old", "Bearer fresh"), http.auths)
    }

    @Test
    fun repliesKeepReplyTargetAndUsernames() = runTest {
        val http = FakeHttp {
            ok("""{"data":[
                {"id":"9","author_id":"7","created_at":"2026-12-06T00:00:00.000Z","conversation_id":"2129336305997762783",
                 "referenced_tweets":[{"type":"replied_to","id":"2129336305997762783"}]},
                {"id":"10","author_id":"8","created_at":"2026-12-06T00:00:00.000Z","referenced_tweets":[{"type":"replied_to","id":"9"}]}],
                "includes":{"users":[{"id":"7","username":"seven"},{"id":"8","username":"eight"}]},"meta":{"result_count":2}}""")
        }
        val r = XApi("https://api.x.com", FakeAuth(), http, sleep = {}).replies(post, fullArchive = false)
        assertEquals(listOf("seven", "eight"), r.entries.map { it.username })
        assertEquals(listOf("2129336305997762783", "9"), r.entries.map { it.inReplyToId })
        assertTrue(http.urls[0].contains("/2/tweets/search/recent?query=conversation_id%3A2129336305997762783"))
        XApi("https://api.x.com", FakeAuth(), http, sleep = {}).replies(post, fullArchive = true)
        assertTrue(http.urls.last().contains("/2/tweets/search/all?") && http.urls.last().contains("start_time=2026-12-05T22%3A05%3A11.000Z"))
    }

    @Test
    fun repostTimelineCheck() = runTest {
        val found = FakeHttp { ok("""{"data":[{"id":"5","referenced_tweets":[{"type":"retweeted","id":"2129336305997762783"}]}],"meta":{"result_count":1}}""") }
        assertEquals(XApi.RepostCheck.Found("5"), XApi("https://api.x.com", FakeAuth(), found, sleep = {}).hasReposted("7", post))
        val quoteOnly = FakeHttp { ok("""{"data":[{"id":"5","referenced_tweets":[{"type":"quoted","id":"2129336305997762783"}]}],"meta":{"result_count":1}}""") }
        assertEquals(XApi.RepostCheck.NotFound, XApi("https://api.x.com", FakeAuth(), quoteOnly, sleep = {}).hasReposted("7", post))
        val empty = FakeHttp { ok("""{"meta":{"result_count":0}}""") }
        assertEquals(XApi.RepostCheck.NotFound, XApi("https://api.x.com", FakeAuth(), empty, sleep = {}).hasReposted("7", post))
        val hidden = FakeHttp { HttpResponse(403, emptyMap(), """{"title":"Forbidden"}""") }
        assertTrue(XApi("https://api.x.com", FakeAuth(), hidden, sleep = {}).hasReposted("7", post) is XApi.RepostCheck.Unknown)
        // Our own auth failing must stop the run, not be blamed on the entrant.
        val unauthorized = FakeHttp { HttpResponse(401, emptyMap(), """{"title":"Unauthorized"}""") }
        try { XApi("https://api.x.com", FakeAuth(), unauthorized, sleep = {}).hasReposted("7", post); fail() } catch (e: XApiException) { assertEquals(401, e.httpCode) }
    }

    @Test
    fun drandRoundChecksRandomness() = runTest {
        val sig = "ab".repeat(48)
        val rnd = Hex.encode(Sha256.bytes(Hex.decode(sig)))
        val good = DrandClient { _, _, _, _ -> ok("""{"round":5,"randomness":"$rnd","signature":"$sig"}""") }
        assertEquals(rnd, good.round("https://r", "c", 5).randomness)
        val bad = DrandClient { _, _, _, _ -> ok("""{"round":5,"randomness":"${"00".repeat(32)}","signature":"$sig"}""") }
        try { bad.round("https://r", "c", 5); fail() } catch (e: DrandException) { assertFalse(e.tooEarly) }
        val early = DrandClient { _, _, _, _ -> HttpResponse(425, emptyMap(), "") }
        try { early.round("https://r", "c", 5); fail() } catch (e: DrandException) { assertTrue(e.tooEarly) }
    }

    @Test
    fun incrementalUsersStopAtFirstAllKnownPage() = runTest {
        // Newest first: page 1 has two new likers and one known, page 2 is all known, page 3 must not be requested.
        val http = FakeHttp { url ->
            when {
                !url.contains("pagination_token") -> ok("""{"data":[{"id":"9","username":"new9"},{"id":"8","username":"new8"},{"id":"1","username":"a"}],"meta":{"next_token":"P2"}}""")
                url.contains("pagination_token=P2") -> ok("""{"data":[{"id":"2","username":"b"},{"id":"3","username":"c"}],"meta":{"next_token":"P3"}}""")
                else -> ok("""{"data":[{"id":"4","username":"d"}],"meta":{}}""")
            }
        }
        val r = XApi("https://api.x.com", FakeAuth(), http, sleep = {}).likingUsers("5", known = setOf("1", "2", "3", "4"))
        assertEquals(listOf("new9", "new8"), r.entries.map { it.username })
        assertTrue(r.complete)
        assertEquals(2, http.urls.size)
        assertTrue(http.urls[0].contains("max_results=${XApi.INCREMENTAL_PAGE}&"))
    }

    @Test
    fun fullFetchStillUsesLargePages() = runTest {
        val http = FakeHttp { ok("""{"data":[{"id":"1","username":"a"}],"meta":{}}""") }
        XApi("https://api.x.com", FakeAuth(), http, sleep = {}).followers("42")
        assertTrue(http.urls[0].contains("max_results=1000&"))
    }

    @Test
    fun repliesSinceIdAsksOnlyForNewer() = runTest {
        val http = FakeHttp { ok("""{"data":[{"id":"700","author_id":"7","created_at":"2026-12-12T20:00:00.000Z",
            "referenced_tweets":[{"type":"replied_to","id":"2129336305997762783"}]}],
            "includes":{"users":[{"id":"7","username":"late"}]},"meta":{}}""") }
        val r = XApi("https://api.x.com", FakeAuth(), http, sleep = {}).replies(post, fullArchive = false, sinceId = "650")
        assertEquals(listOf("late"), r.entries.map { it.username })
        assertTrue(http.urls[0].contains("/2/tweets/search/recent?"))
        assertTrue(http.urls[0].contains("&since_id=650"))
        assertFalse(http.urls[0].contains("start_time"))
    }

    @Test
    fun incrementalStopsAfterRunOfKnownAccounts() = runTest {
        val http = FakeHttp { ok("""{"data":[{"id":"9","username":"n"},{"id":"1","username":"a"},{"id":"2","username":"b"},{"id":"3","username":"c"},{"id":"4","username":"d"},{"id":"5","username":"e"}],"meta":{"next_token":"P2"}}""") }
        val r = XApi("https://api.x.com", FakeAuth(), http, sleep = {}).followers("42", known = setOf("1", "2", "3", "4", "5"))
        assertEquals(listOf("n"), r.entries.map { it.username })
        assertEquals(1, http.urls.size)
    }
}
