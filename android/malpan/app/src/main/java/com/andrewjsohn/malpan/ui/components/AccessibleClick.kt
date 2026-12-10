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
 * it counts when the finger lifts inside the button, only after the hold time, and not again within the
 * repeat-guard time.
 */
fun Modifier.accessibleClick(
    access: Access,
    enabled: Boolean = true,
    label: String? = null,
    onClick: () -> Unit,
): Modifier = composed {
    val view = LocalView.current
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
                val start = SystemClock.uptimeMillis()
                var inside = true
                while (true) {
                    val ev = awaitPointerEvent()
                    val ch = ev.changes.firstOrNull { it.id == down.id } ?: return@awaitEachGesture
                    val p = ch.position
                    inside = p.x >= 0 && p.y >= 0 && p.x <= size.width && p.y <= size.height
                    if (!ch.pressed) break
                }
                val now = SystemClock.uptimeMillis()
                if (on && inside && now - start >= access.holdMs && now - lastAccepted >= access.repeatGuardMs) {
                    lastAccepted = now
                    if (access.haptics) view.performHapticFeedback(HapticFeedbackConstants.VIRTUAL_KEY)
                    action()
                }
            }
        }
}
