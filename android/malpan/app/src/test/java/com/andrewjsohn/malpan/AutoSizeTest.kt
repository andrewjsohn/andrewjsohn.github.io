package com.andrewjsohn.malpan

import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.semantics.SemanticsActions
import androidx.compose.ui.semantics.getOrNull
import androidx.compose.ui.test.junit4.createAndroidComposeRule
import com.github.takahirom.roborazzi.captureRoboImage
import androidx.compose.ui.test.onNodeWithTag
import org.robolectric.annotation.GraphicsMode
import androidx.compose.ui.text.TextLayoutResult
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.ui.components.Access
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.KeyGrid
import com.andrewjsohn.malpan.ui.theme.MalpanTheme
import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config

/** Key letters must grow back to full size after the screen was laid out smaller for a moment (leaving and coming back to the app). */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h891dp-xxxhdpi")
class AutoSizeTest {
    @get:Rule val rule = createAndroidComposeRule<androidx.activity.ComponentActivity>()
    private var shots = 0

    /** Height in px of the dark ink (the letter) drawn in key [id]: follows the font size the auto-sizing chose. */
    private fun inkHeightOf(id: String): Int {
        val file = java.io.File("build/autosize/key-$id-${shots++}.png")
        rule.onNodeWithTag("key:$id").captureRoboImage(file.path)
        val img = android.graphics.BitmapFactory.decodeFile(file.absolutePath)
        var top = -1
        var bottom = -1
        for (y in 0 until img.height) {
            val dark = (0 until img.width).any { x -> val c = img.getPixel(x, y); (android.graphics.Color.red(c) + android.graphics.Color.green(c) + android.graphics.Color.blue(c)) < 150 }
            if (dark) { if (top < 0) top = y; bottom = y }
        }
        return if (top < 0) 0 else bottom - top + 1
    }

    @Test fun lettersGrowBackAfterTheGridWasSmall() {
        var big by mutableStateOf(false)
        rule.setContent {
            MalpanTheme(false) {
                Row {
                    // Drawn at full size from the start…
                    KeyGrid(listOf(listOf(Key("a", "ㄴ") {})), Access(), Modifier.size(180.dp))
                    // …and one that was small for a moment (as while the app is coming back), then full size.
                    KeyGrid(listOf(listOf(Key("b", "ㄱ") {})), Access(), Modifier.size(if (big) 180.dp else 40.dp))
                }
            }
        }
        rule.waitForIdle()
        val small = inkHeightOf("b")
        big = true
        rule.waitForIdle()
        val fresh = inkHeightOf("a")
        val after = inkHeightOf("b")
        assertTrue("small key should have small letters ($small vs $fresh)", small < fresh * 0.6f)
        assertEquals("letters after growing back (were $small px when small)", fresh.toFloat(), after.toFloat(), fresh * 0.05f)
    }

    @Test fun lettersKeepTheirSizeAfterLeavingAndComingBack() {
        rule.setContent {
            MalpanTheme(false) {
                Row {
                    KeyGrid(listOf(listOf(Key("a", "ㄱ") {}, Key("b", "가") {})), Access(), Modifier.size(360.dp, 180.dp))
                }
            }
        }
        rule.waitForIdle()
        val before = inkHeightOf("a") to inkHeightOf("b")
        // Leave the app (home / app switcher) and come back.
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.CREATED)
        rule.waitForIdle()
        rule.activityRule.scenario.moveToState(androidx.lifecycle.Lifecycle.State.RESUMED)
        rule.waitForIdle()
        val after = inkHeightOf("a") to inkHeightOf("b")
        assertEquals("ㄱ (was ${before.first} px, now ${after.first})", before.first.toFloat(), after.first.toFloat(), 2f)
        assertEquals("가 (was ${before.second} px, now ${after.second})", before.second.toFloat(), after.second.toFloat(), 2f)
    }
}
