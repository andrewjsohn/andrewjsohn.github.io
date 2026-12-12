package com.andrewjsohn.malpan

import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import com.andrewjsohn.malpan.data.AppData
import com.andrewjsohn.malpan.data.KeyPreview
import com.andrewjsohn.malpan.data.ScreenOrientation
import com.andrewjsohn.malpan.data.Store
import com.andrewjsohn.malpan.ui.components.Key
import com.andrewjsohn.malpan.ui.components.hitTest
import com.andrewjsohn.malpan.ui.components.keyBounds
import com.andrewjsohn.malpan.ui.components.placeBubble
import com.andrewjsohn.malpan.ui.components.spokenLabel
import com.andrewjsohn.malpan.ui.screens.arrange
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test
import java.io.File

/** The sideways layout, the big key preview and the new settings. */
class LayoutTest {
    private fun keys(vararg ids: String) = ids.map { Key(it, it) {} }
    private fun ids(rows: List<List<Key>>) = rows.map { r -> r.map { it.id } }
    private fun widths(rows: List<List<Key>>) = rows.map { r -> r.sumOf { it.weight.toDouble() } }

    @Test fun uprightActionsAreABottomRow() {
        val rows = arrange(listOf(keys("a", "b"), keys("c", "d")), keys("x", "y"), wide = false)
        assertEquals(listOf(listOf("a", "b"), listOf("c", "d"), listOf("x", "y")), ids(rows))
    }

    @Test fun sidewaysActionsBecomeAColumn() {
        // Big-letter consonants: four rows of four, four actions → one action at the end of each row.
        val letters = listOf(keys("ㄱ", "ㄴ", "ㄷ", "ㄹ"), keys("ㅁ", "ㅂ", "ㅅ", "ㅇ"), keys("ㅈ", "ㅊ", "ㅋ", "ㅌ"), keys("ㅍ", "ㅎ", "ㄲㅆ", "ㅏ▶"))
        val rows = arrange(letters, keys("⌫", "space", "123", "speak"), wide = true)
        assertEquals(4, rows.size)
        assertEquals(listOf("ㄱ", "ㄴ", "ㄷ", "ㄹ", "⌫"), ids(rows)[0])
        assertEquals(listOf("ㅍ", "ㅎ", "ㄲㅆ", "ㅏ▶", "speak"), ids(rows)[3])
        widths(rows).forEach { assertEquals(5.0, it, 1e-4) }
    }

    @Test fun sidewaysFewerActionsGoToTheLastRows() {
        // 천지인: the stroke row keeps its three keys (stretched), the other rows get ⌫, 123, speak.
        val letters = listOf(keys("ㅣ", "ㆍ", "ㅡ"), keys("c0", "c1", "c2"), keys("c3", "c4", "c5"), keys(".?", "c6", "space"))
        val rows = arrange(letters, keys("⌫", "123", "speak"), wide = true)
        assertEquals(listOf("ㅣ", "ㆍ", "ㅡ"), ids(rows)[0])
        assertEquals("⌫", rows[1].last().id)
        assertEquals("speak", rows[3].last().id)
        widths(rows).forEach { assertEquals(4.0, it, 1e-4) }
    }

    @Test fun sidewaysMoreActionsThanRowsShareThemOut() {
        val two = arrange(listOf(keys("a", "b", "c"), keys("d", "e", "f")), keys("w", "x", "y", "z"), wide = true)
        assertEquals(listOf(listOf("a", "b", "c", "w", "x"), listOf("d", "e", "f", "y", "z")), ids(two))
        val three = arrange(listOf(keys("a", "b", "c"), keys("d", "e", "f"), keys("g", "h", "i")), keys("w", "x", "y", "z"), wide = true)
        assertEquals(listOf(4, 4, 5), three.map { it.size })
        widths(three).forEach { assertEquals(5.0, it, 1e-4) }
        // Every action appears exactly once.
        assertEquals(listOf("w", "x", "y", "z"), three.flatten().map { it.id }.filter { it in "wxyz" })
    }

    @Test fun keyBoundsAgreeWithTheHitTest() {
        val rows = listOf(keys("a", "b", "c"), listOf(Key("w", "w", weight = 2f) {}, Key("n", "n") {}))
        val weights = listOf(1f, 0.75f)
        for (r in rows.indices) for (k in rows[r].indices) {
            val b = keyBounds(rows, weights, 900f, 600f, 12f, r, k)
            assertEquals(r to k, hitTest(rows, weights, 900f, 600f, 12f, b.center))
            assertEquals(r to k, hitTest(rows, weights, 900f, 600f, 12f, Offset(b.left + 1, b.top + 1)))
            assertEquals(r to k, hitTest(rows, weights, 900f, 600f, 12f, Offset(b.right - 1, b.bottom - 1)))
        }
        assertEquals(900f, keyBounds(rows, weights, 900f, 600f, 12f, 1, 1).right, 0.01f)
        assertEquals(600f, keyBounds(rows, weights, 900f, 600f, 12f, 1, 0).bottom, 0.01f)
    }

    @Test fun bubbleGoesAboveTheKey() {
        val key = Rect(400f, 600f, 500f, 700f)
        val at = placeBubble(key, Size(200f, 200f), Size(1000f, 1000f), 10f)
        assertEquals(Offset(350f, 390f), at)
        assertFalse(Rect(at, Size(200f, 200f)).overlaps(key))
    }

    @Test fun bubbleNearTheTopGoesBesideTheKey() {
        val key = Rect(100f, 20f, 200f, 120f) // more room on the right
        val at = placeBubble(key, Size(300f, 300f), Size(1600f, 700f), 10f)
        assertEquals(210f, at.x)
        assertEquals(0f, at.y)
        assertFalse(Rect(at, Size(300f, 300f)).overlaps(key))
        val right = Rect(1400f, 20f, 1500f, 120f)
        val atRight = placeBubble(right, Size(300f, 300f), Size(1600f, 700f), 10f)
        assertEquals(1090f, atRight.x)
    }

    @Test fun bubbleAlwaysStaysOnScreen() {
        val area = Size(800f, 400f)
        val bubble = Size(250f, 250f)
        for (x in listOf(0f, 100f, 400f, 700f)) for (y in listOf(0f, 150f, 300f)) {
            val at = placeBubble(Rect(x, y, x + 100f, y + 100f), bubble, area, 10f)
            assertTrue("$x,$y → $at", at.x >= 0f && at.y >= 0f && at.x + bubble.width <= area.width && at.y + bubble.height <= area.height)
        }
    }

    @Test fun sidewaysBubbleGoesOverTheMessagePanel() {
        // Panel on the left (x 70–280), keys to the right; a key in the top row has no room above it.
        val panel = Rect(70f, 0f, 280f, 400f)
        val bubble = Size(230f, 230f)
        for (left in listOf(300f, 500f, 750f)) {
            val key = Rect(left, 10f, left + 110f, 110f)
            val at = placeBubble(key, bubble, Size(900f, 400f), 10f, panel)
            assertEquals("always the same spot, whichever key", Offset(60f, 0f), at)
            assertFalse(Rect(at, bubble).overlaps(key))
        }
        // Lower rows: level with the key.
        val low = Rect(300f, 150f, 410f, 250f)
        assertEquals(Offset(60f, 85f), placeBubble(low, bubble, Size(900f, 400f), 10f, panel))
    }

    @Test fun helperModeAndBackToNormal() {
        val mine = com.andrewjsohn.malpan.data.Settings(
            keyboard = com.andrewjsohn.malpan.data.KeyboardKind.CHEONJIIN, selectOn = com.andrewjsohn.malpan.data.SelectOn.PRESS,
            holdMs = 600, scan = com.andrewjsohn.malpan.data.ScanMode.AUTO,
        )
        val on = mine.withHelperMode()
        assertTrue(on.helperModeOn)
        assertEquals(0, on.holdMs)
        assertEquals(ScreenOrientation.LANDSCAPE, on.orientation)
        // Pressing Try it again keeps the first backup.
        assertEquals(on, on.withHelperMode())
        val back = on.copy(speakPointed = true).withoutHelperMode()
        assertEquals(mine, back)
        // Without a backup, Back to normal just turns the helper settings off.
        val manual = com.andrewjsohn.malpan.data.Settings(orientation = ScreenOrientation.LANDSCAPE, keyPreview = KeyPreview.MESSAGE_AREA, speakPointed = true)
        assertEquals(com.andrewjsohn.malpan.data.Settings(), manual.withoutHelperMode())
    }

    @Test fun spokenLabels() {
        assertEquals("ㄱ", spokenLabel(Key("j", "ㄱ") {}))
        assertEquals("지우기", spokenLabel(Key("back", "⌫", "지우기") {}))
        assertEquals("말하기", spokenLabel(Key("speak", "말하기", "Speak") {}))
        assertEquals("123", spokenLabel(Key("num", "123", "숫자") {}))
        assertEquals("ㅏ", spokenLabel(Key("toVowel", "ㅏ▶", "모음") {}))
        assertNull(spokenLabel(Key("punct", ". ?", "! ,") {}))
    }

    @Test fun oldSaveFilesGetTheNewSettingsDefaults() {
        val dir = File.createTempFile("malpan", "").also { it.delete(); it.mkdirs() }
        try {
            val file = File(dir, "d.json")
            file.writeText("""{"settings":{"keyboard":"BIG_JAMO","holdMs":600}}""")
            val s = Store(file).loadBlocking().settings
            assertEquals(600, s.holdMs)
            assertEquals(ScreenOrientation.PORTRAIT, s.orientation)
            assertEquals(KeyPreview.OFF, s.keyPreview)
            assertFalse(s.speakPointed)
            assertEquals(AppData().categories.size, Store(file).loadBlocking().categories.size)
        } finally {
            dir.deleteRecursively()
        }
    }
}
