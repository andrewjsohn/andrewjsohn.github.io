package com.andrewjsohn.giveawayauditor

import android.app.Application
import android.os.Looper
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.giveawayauditor.core.AuditLog
import com.andrewjsohn.giveawayauditor.core.Criterion
import com.andrewjsohn.giveawayauditor.core.Project
import com.andrewjsohn.giveawayauditor.net.Http
import com.andrewjsohn.giveawayauditor.net.HttpResponse
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.Shadows.shadowOf
import org.robolectric.annotation.Config
import java.io.File

/** Runs "Update: new entries only" over the giveaway saved by 1.0.0 (upgrade_v1_0_0/), against a fake X. */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class UpdateFlowTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()
    private val urls = mutableListOf<String>()

    private fun ok(b: String) = HttpResponse(200, emptyMap(), b)
    private fun users(ids: List<Int>) = ids.joinToString(",", "[", "]") { """{"id":"$it","username":"${if (it >= 5000) "new_$it" else "fan_${it - 1000}"}"}""" }

    private fun fakeX(sinceIdRefused: Boolean) = Http { _, url, _, _ ->
        synchronized(urls) { urls += url }
        when {
            url.contains("/2/tweets/2129336305997762783?") -> ok("""{"data":{"id":"2129336305997762783","text":"Giveaway","author_id":"1902051301325991937",
                "created_at":"2026-12-05T22:05:11.000Z","public_metrics":{"like_count":880,"retweet_count":790,"reply_count":770,"quote_count":3}},
                "includes":{"users":[{"id":"1902051301325991937","username":"Glowy_Jelly","public_metrics":{"followers_count":900}}]}}""")
            // Newest first: two new likers, then a run of already-collected ones; there would be more pages.
            url.contains("/liking_users") -> ok("""{"data":${users(listOf(5001, 5002) + (1000..1009).toList())},"meta":{"next_token":"MORE"}}""")
            url.contains("/retweeted_by") -> ok("""{"data":${users((1020..1039).toList())},"meta":{"next_token":"MORE"}}""")
            url.contains("/followers") -> ok("""{"data":${users(listOf(5003) + (1005..1014).toList())},"meta":{"next_token":"MORE"}}""")
            url.contains("/search/recent") && url.contains("since_id") && sinceIdRefused ->
                HttpResponse(400, emptyMap(), """{"errors":[{"message":"since_id is too old"}],"title":"Invalid Request"}""")
            url.contains("/search/recent") -> ok("""{"data":[
                {"id":"2129336305997900001","author_id":"5001","created_at":"2026-12-12T20:00:00.000Z","referenced_tweets":[{"type":"replied_to","id":"2129336305997762783"}]},
                {"id":"2129336305997900002","author_id":"1000","created_at":"2026-12-12T20:01:00.000Z","referenced_tweets":[{"type":"replied_to","id":"2129336305997762783"}]}],
                "includes":{"users":[{"id":"5001","username":"new_5001"},{"id":"1000","username":"fan_0"}]},"meta":{}}""")
            else -> HttpResponse(404, emptyMap(), "{}")
        }
    }

    private fun vmFrom100(sinceIdRefused: Boolean = false): Pair<GiveawayViewModel, Project> {
        for (n in listOf("project.json", "settings.json"))
            File(app.filesDir, n).writeBytes(javaClass.classLoader!!.getResource("upgrade_v1_0_0/$n")!!.readBytes())
        Store(app).manualBearer = "test-token"
        val vm = GiveawayViewModel(app)
        vm.httpForTests = fakeX(sinceIdRefused)
        return vm to vm.state.value.project
    }

    private fun runUpdate(vm: GiveawayViewModel) {
        vm.updateAll()
        val until = System.currentTimeMillis() + 20_000
        do { shadowOf(Looper.getMainLooper()).idle(); Thread.sleep(10) } while (vm.state.value.busy && System.currentTimeMillis() < until)
        assertFalse("update didn't finish: ${vm.state.value.status}", vm.state.value.busy)
        assertNull(vm.state.value.error)
    }

    @Test
    fun updateAddsOnlyNewAndKeepsEverything() {
        val (vm, before) = vmFrom100()
        runUpdate(vm)
        val after = vm.state.value.project
        for (c in Criterion.entries) {
            val old = before.sources[c]!!.entries.toSet()
            assertTrue("$c lost entries", after.sources[c]!!.entries.containsAll(old))
        }
        assertEquals(829, after.sources[Criterion.LIKE]!!.entries.size)
        assertEquals(762, after.sources[Criterion.RETWEET]!!.entries.size)
        assertEquals(897, after.sources[Criterion.FOLLOW]!!.entries.size)
        assertEquals(743, after.sources[Criterion.COMMENT]!!.entries.size)
        // One page per list (stopped at the run of known accounts), small pages, comments since the newest reply.
        assertEquals(1, urls.count { it.contains("/liking_users") })
        assertEquals(1, urls.count { it.contains("/followers") })
        assertTrue(urls.first { it.contains("/liking_users") }.contains("max_results=20&"))
        assertTrue(urls.first { it.contains("/search/recent") }.contains("since_id=2129336305997800740"))
        // Status counts new accounts: likes +2, reposts +0, follows +1, comments +1 (fan_0's 2nd reply isn't new).
        assertTrue(vm.state.value.status, vm.state.value.status.contains("like +2, repost +0, follow +1, comment +1"))
        val likeNote = after.sources[Criterion.LIKE]!!.note
        assertFalse(likeNote, likeNote.contains("caps"))
        assertTrue(likeNote, likeNote.contains("cumulative:"))
        assertTrue(after.sources[Criterion.COMMENT]!!.complete)
        assertNull(AuditLog.firstBroken(after.log))
        assertEquals(4, after.log.count { it.type == "SOURCE_UPDATED" })
    }

    @Test
    fun refusedSinceIdFallsBackAndFlagsTheGap() {
        val (vm, before) = vmFrom100(sinceIdRefused = true)
        runUpdate(vm)
        val after = vm.state.value.project.sources[Criterion.COMMENT]!!
        assertTrue(after.entries.containsAll(before.sources[Criterion.COMMENT]!!.entries))
        assertTrue(urls.any { it.contains("/search/recent") && it.contains("start_time=") })
        assertFalse(after.complete)
        assertTrue(after.note, after.note.contains("GAP:"))
    }
}
