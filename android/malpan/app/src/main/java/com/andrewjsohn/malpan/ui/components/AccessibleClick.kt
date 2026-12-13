package com.andrewjsohn.malpan.ui.components

import android.os.SystemClock
import android.view.HapticFeedbackConstants
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.runtime.getValue
import androidx.compose.runtime.rememberUpdatedState
import androidx.compose.ui.Modifier
import androidx.compose.ui.composed
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.semantics.contentDescription
import androidx.compose.ui.semantics.disabled
import androidx.compose.ui.semantics.onClick
import androidx.compose.ui.semantics.role
import androidx.compose.ui.semantics.semantics

/** Time of the last accepted tap anywhere, so the tremor filter also spans different buttons. */
private var lastAccepted = Long.MIN_VALUE / 4

/**
 * A tap for buttons outside the key grids (message panel, tabs) that follows the same touch settings:
 * it counts when the finger lifts inside the button, only if it was held at least the hold time, not while two places
 * touch the screen (if [Access.multiTouchGuard]), and not again within the repeat-guard time. The caregiver's buttons
 * are given [Access.forCaregiver], which (by default) drops the hold time but keeps the two-touch guard.
 */
fun Modifier.accessibleClick(
    access: Access,
    enabled: Boolean = true,
    label: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
    val guard = LocalTouchGuard.current
    val action by rememberUpdatedState(onClick)
    val on by rememberUpdatedState(enabled)
    this
        .semantics {
            role = Role.Button
            if (label != null) contentDescription = label
            if (!enabled) disabled()
            onClick { if (on) action(); on }
        }
        .pointerInput(access) {
            awaitEachGesture {
                val down = awaitFirstDown()
                // Two places touching at once (with the guard on for these buttons): not a press.
                fun crowded(ev: androidx.compose.ui.input.pointer.PointerEvent) = access.multiTouchGuard &&
                    (guard?.crowded == true || ev.changes.count { it.pressed } > 1)
                var spoiled = crowded(currentEvent)
                var inside = true
                var held = 0L
                var at = down.uptimeMillis
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    if (crowded(ev)) spoiled = true
                    val p = ch.position
                    inside = p.x >= 0 && p.y >= 0 && p.x <= size.width && p.y <= size.height
                    at = ch.uptimeMillis
                    held = at - down.uptimeMillis
                    if (!ch.pressed) break
                }
                val now = SystemClock.uptimeMillis()
                if (spoiled) { if (on && inside) guard?.refused(at); return@awaitEachGesture }
                // (A clock behind the last tap, as between tests, is not a repeat.)
                val repeat = now >= lastAccepted && now - lastAccepted < access.repeatGuardMs
                if (on && inside && held >= access.holdMs && !repeat) {
                    lastAccepted = now
                    if (access.haptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    action()
                }
            }
        }
}
