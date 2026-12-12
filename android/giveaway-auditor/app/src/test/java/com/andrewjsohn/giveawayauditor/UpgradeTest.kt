package com.andrewjsohn.giveawayauditor

import android.app.Application
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.giveawayauditor.core.AuditLog
import com.andrewjsohn.giveawayauditor.core.Criterion
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import java.io.File

/**
 * Installing a new APK over the old one keeps the app's files, so the only risk is the new version
 * failing to read them. upgrade_v1_0_0/ was saved by the 1.0.0 app's own Store (827 likers,
 * 762 reposters, 896 followers, 741 replies, a hand mark, an exclusion, a log).
 */
@RunWith(AndroidJUnit4::class)
@Config(sdk = [35])
class UpgradeTest {
    private val app = ApplicationProvider.getApplicationContext<Application>()

    private fun install(name: String) {
        val src = javaClass.classLoader!!.getResource("upgrade_v1_0_0/$name")!!.readBytes()
        File(app.filesDir, name).writeBytes(src)
    }

    @Test
    fun dataSavedBy100LoadsIntact() {
        install("project.json"); install("settings.json")
        val before = File(app.filesDir, "project.json").readBytes()
        val vm = GiveawayViewModel(app)
        val p = vm.state.value.project
        assertEquals(827, p.sources[Criterion.LIKE]!!.entries.size)
        assertEquals(762, p.sources[Criterion.RETWEET]!!.entries.size)
        assertEquals(896, p.sources[Criterion.FOLLOW]!!.entries.size)
        assertEquals(741, p.sources[Criterion.COMMENT]!!.entries.size)
        assertEquals(1, p.manualMarks.size)
        assertEquals(1, p.exclusions.size)
        assertEquals(5, p.log.size)
        assertNull(AuditLog.firstBroken(p.log))
        assertEquals("2129336305997762783", p.post!!.postId)
        assertEquals("abc", vm.state.value.settings.oauthClientId)
        assertTrue(vm.state.value.report.candidates.count { it.missing.isEmpty() && it.excludedReason == null } > 0)
        // Opening the app must not rewrite the saved giveaway with anything different.
        Store(app).flush()
        assertEquals(String(before), File(app.filesDir, "project.json").readText())
    }

    @Test
    fun unreadableSaveIsKeptNotOverwritten() {
        File(app.filesDir, "project.json").writeText("{not json")
        val vm = GiveawayViewModel(app)
        assertTrue(vm.state.value.project.sources.isEmpty())
        val copies = app.filesDir.listFiles()!!.filter { it.name.startsWith("project.json.unreadable-") }
        assertEquals(1, copies.size)
        assertEquals("{not json", copies[0].readText())
    }
}
