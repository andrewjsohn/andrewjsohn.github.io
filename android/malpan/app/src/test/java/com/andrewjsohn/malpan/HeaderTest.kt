package com.andrewjsohn.malpan

import android.app.Application
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onNodeWithText
import androidx.compose.ui.test.onRoot
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.github.takahirom.roborazzi.captureRoboImage
import kotlinx.coroutines.Dispatchers
import org.junit.After
import org.junit.Assert.assertTrue
import org.junit.Before
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import java.io.File

/**
 * The full-screen pages (settings, edit, phrase manager) keep their title readable next to the close/done button,
 * sideways and upright. (A button that sized its label to the space once took the whole row.)
 */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w891dp-h411dp-land-xxxhdpi")
class HeaderTest {
    @get:Rule val rule = createComposeRule()
    private lateinit var dir: File
    private lateinit var vm: MainViewModel

    @Before fun setUp() {
        dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        vm = MainViewModel(ApplicationProvider.getApplicationContext<Application>(), Store(File(dir, "d.json"), Dispatchers.Unconfined), FakeVoice(), FakeMachine(), FakeInk()).apply { setTab(com.andrewjsohn.malpan.ui.Tab.LETTERS) }
    }

    @After fun tearDown() { dir.deleteRecursively() }

    private fun check(name: String) {
        rule.setContent { MalpanApp(vm) }
        for ((overlay, title) in listOf(
            Overlay.SETTINGS to "설정 · Settings",
            Overlay.EDIT to "고치기 · Edit",
            Overlay.PHRASES_MANAGER to "문장 관리 · Phrases",
        )) {
            vm.open(overlay)
            rule.waitForIdle()
            val node = rule.onNodeWithText(title).fetchSemanticsNode()
            val widthDp = node.size.width / rule.density.density
            val heightDp = node.size.height / rule.density.density
            // On one line, and wide enough to read.
            assertTrue("$title is ${widthDp}dp wide, ${heightDp}dp tall", widthDp > 150 && heightDp < 60)
            if (overlay == Overlay.SETTINGS) rule.onRoot().captureRoboImage("build/shots/$name.png")
        }
    }

    @Test fun sideways() = check("30-land-settings")

    @Config(qualifiers = "w411dp-h891dp-port-xxxhdpi")
    @Test fun upright() = check("14-settings-header")
}
