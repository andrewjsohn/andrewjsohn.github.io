package com.andrewjsohn.malpan.ui.components

import androidx.compose.animation.AnimatedVisibility
import androidx.compose.animation.fadeIn
import androidx.compose.animation.fadeOut
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxScope
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.runtime.staticCompositionLocalOf
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.input.pointer.PointerEvent
import androidx.compose.ui.input.pointer.PointerEventPass
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.testTag
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.delay

/**
 * Counts the fingers (and knuckles) touching the whole screen, so a key can refuse a press while two places touch at
 * once ([Settings.multiTouchGuard][com.andrewjsohn.malpan.data.Settings.multiTouchGuard]). Fed by [observeTouches] on
 * the app's root, which sees every touch first (before any key) and consumes nothing.
 */
class TouchGuard {
    /** How many places touch the screen now. */
    var down = 0
        private set

    /**
     * A second touch has come down since the screen was last clear of touches. Stays set until every touch has lifted
     * and a new one starts, so a press that began (or went on) while two places touched is never chosen.
     */
    var crowded = false
        private set

    /** Bumped each time a press is refused; the notice shows while it changes. */
    var notices by mutableIntStateOf(0)
        private set
    private var lastNotice = Long.MIN_VALUE / 4

    fun observe(ev: PointerEvent) {
        val now = ev.changes.count { it.pressed }
        if (down == 0 && now > 0) crowded = false // a fresh start
        if (now > 1) crowded = true
        down = now
    }

    /** A press was refused because of a second touch: show the notice (at most once every few seconds). */
    fun refused(at: Long) {
        if (at - lastNotice < NOTICE_GAP_MS) return
        lastNotice = at
        notices++
    }

    companion object {
        const val NOTICE_MS = 1500L
        const val NOTICE_GAP_MS = 4000L
    }
}

/** The screen's [TouchGuard] (null outside the app, e.g. a lone key grid in a test: then each grid counts its own touches). */
val LocalTouchGuard = staticCompositionLocalOf<TouchGuard?> { null }

/** Feeds [guard] every touch on this element and everything inside it, before they reach anything; consumes nothing. */
fun Modifier.observeTouches(guard: TouchGuard): Modifier = pointerInput(guard) {
    awaitPointerEventScope {
        while (true) guard.observe(awaitPointerEvent(PointerEventPass.Initial))
    }
}

/**
 * The gentle note shown when a press is refused because two places touched: small, at the top, for about 1.5 s. It
 * doesn't take touches, so the keys under it still work.
 */
@Composable
fun BoxScope.TwoTouchesNotice(guard: TouchGuard) {
    var shown by remember { mutableStateOf(false) }
    val n = guard.notices
    LaunchedEffect(n) {
        if (n == 0) return@LaunchedEffect
        shown = true
        delay(TouchGuard.NOTICE_MS)
        shown = false
    }
    AnimatedVisibility(shown, Modifier.align(Alignment.TopCenter).padding(top = 10.dp), enter = fadeIn(), exit = fadeOut()) {
        Box(
            Modifier
                .widthIn(max = 520.dp)
                .background(Color(0xE6303030), RoundedCornerShape(14.dp))
                .padding(horizontal = 18.dp, vertical = 10.dp)
                .testTag("two-touches"),
        ) {
            Text(
                "두 군데가 닿았어요 · Two touches — try with one finger",
                color = Color.White, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, textAlign = TextAlign.Center,
            )
        }
    }
}
