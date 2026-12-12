package com.andrewjsohn.giveawayauditor

import android.app.Application
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.material3.Surface
import androidx.compose.ui.Modifier
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.giveawayauditor.core.AuditLog
import com.andrewjsohn.giveawayauditor.core.Canonical
import com.andrewjsohn.giveawayauditor.core.Criterion
import com.andrewjsohn.giveawayauditor.core.Drand
import com.andrewjsohn.giveawayauditor.core.Draw
import com.andrewjsohn.giveawayauditor.core.DrawResult
import com.andrewjsohn.giveawayauditor.core.Eligibility
import com.andrewjsohn.giveawayauditor.core.Entry
import com.andrewjsohn.giveawayauditor.core.Hex
import com.andrewjsohn.giveawayauditor.core.Lock
import com.andrewjsohn.giveawayauditor.core.ManualMark
import com.andrewjsohn.giveawayauditor.core.PostInfo
import com.andrewjsohn.giveawayauditor.core.Project
import com.andrewjsohn.giveawayauditor.core.Settings
import com.andrewjsohn.giveawayauditor.core.Sha256
import com.andrewjsohn.giveawayauditor.core.Steps
import com.andrewjsohn.giveawayauditor.core.SourceEntry
import com.andrewjsohn.giveawayauditor.core.SourceList
import com.andrewjsohn.giveawayauditor.ui.AppTheme
import com.andrewjsohn.giveawayauditor.ui.CollectScreen
import com.andrewjsohn.giveawayauditor.ui.DrawScreen
import com.andrewjsohn.giveawayauditor.ui.EntrantsScreen
import com.andrewjsohn.giveawayauditor.ui.MainScreen
import com.andrewjsohn.giveawayauditor.ui.SettingsScreen
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders each screen with realistic data so the layout can be looked at (written to build/shots). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxhdpi")
class ScreensScreenshotTest {
    @get:Rule val rule = createComposeRule()

    private object NoPlatform : Platform {
        override fun openUrl(url: String) {}
        override fun copy(label: String, text: String) {}
        override fun shareText(text: String) {}
        override fun saveAuditZip() {}
        override fun shareAuditZip() {}
        override fun pickImportFile(onText: (name: String, text: String) -> Unit) {}
    }

    private val post = PostInfo("2129336305997762783", "42", "Glowy_Jelly", "2026-12-05T22:05:11.000Z",
        "💎Chibi Exalted Ionic Spark Gwen Giveaway💎", 512, 301, 287, 4, 18_400, 0)

    private fun sample(locked: Boolean, drawn: Boolean): Project {
        val names = listOf("ArcaneAhri", "bao_bun", "ChibiFan99", "Dango_TFT", "emberlily", "FrostVex", "gwen_main", "HexCore_K",
            "ionic_spark", "Jinxed4ever", "kaisa_q", "LuxLight", "MochiMage", "neeko_n", "OrnnSmith")
        val src = { c: Criterion, skip: Set<Int> ->
            val e = names.filterIndexed { i, _ -> i !in skip }.mapIndexed { i, n -> SourceEntry(n, "${9000 + i}", if (c == Criterion.COMMENT) "77$i" else null,
                if (c == Criterion.COMMENT) "2026-12-06T10:00:00.000Z" else null, if (c == Criterion.COMMENT) post.postId else null) }
            SourceList(c, "X API (sample)", 1_765_500_000_000, e, c != Criterion.LIKE, if (c == Criterion.LIKE) "X returned 100 of 512 (X caps this list at 100)" else "",
                Sha256.hex(Canonical.sourceCsv(e)))
        }
        var p = Project(post = post, sources = mapOf(
            Criterion.LIKE to src(Criterion.LIKE, setOf(2, 9, 13)), Criterion.RETWEET to src(Criterion.RETWEET, setOf(4)),
            Criterion.FOLLOW to src(Criterion.FOLLOW, setOf(11)), Criterion.COMMENT to src(Criterion.COMMENT, emptySet()),
        ), manualMarks = listOf(ManualMark("ChibiFan99", Criterion.LIKE, 0)))
        p = p.copy(log = AuditLog.append(emptyList(), 1_765_500_000_000, "POST_LOADED", mapOf("post_id" to post.postId)))
        if (locked) {
            p = Steps.lock(p, Settings(), Steps.Chain(Drand.QUICKNET_CHAIN_HASH, "pk", "bls-unchained-g1-rfc9380", 1692803367, 3), "https://api.drand.sh",
                System.currentTimeMillis())
            if (drawn) {
                val sig = "b7".repeat(48)
                val rnd = Hex.encode(Sha256.bytes(Hex.decode(sig)))
                p = Steps.draw(p, Steps.Beacon(p.lock!!.round, rnd, sig, null), Drand.DEFAULT_RELAYS.take(3), emptyList(), System.currentTimeMillis())
            }
        }
        return p
    }

    private fun vmWith(p: Project, s: Settings = Settings(oauthClientId = "abc123")): GiveawayViewModel {
        val app = ApplicationProvider.getApplicationContext<Application>()
        Store(app).apply { saveProject(p); saveSettings(s); flush() }
        return GiveawayViewModel(app)
    }

    private fun shot(name: String, content: @androidx.compose.runtime.Composable () -> Unit) {
        rule.setContent { AppTheme { Surface(Modifier.fillMaxSize()) { content() } } }
        rule.waitForIdle()
        rule.onRoot().captureRoboImage("build/shots/$name.png")
    }

    @Test fun collect() { val vm = vmWith(sample(false, false)); shot("1_collect") { CollectScreen(vm, vm.state.value, NoPlatform) } }
    @Test fun entrants() { val vm = vmWith(sample(false, false)); shot("2_entrants") { EntrantsScreen(vm, vm.state.value, NoPlatform) } }
    @Test fun locked() { val vm = vmWith(sample(true, false)); shot("3_locked") { DrawScreen(vm, vm.state.value, NoPlatform) } }
    @Test fun drawn() { val vm = vmWith(sample(true, true)); shot("4_drawn") { DrawScreen(vm, vm.state.value, NoPlatform) } }
    @Test fun settings() { val vm = vmWith(Project(), Settings()); shot("5_settings") { SettingsScreen(vm, vm.state.value, NoPlatform) } }
    @Test fun main() { val vm = vmWith(sample(false, false)); shot("0_main") { MainScreen(vm, NoPlatform) } }
}
