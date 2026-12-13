package com.andrewjsohn.malpan

import android.os.Bundle
import android.view.KeyEvent
import androidx.activity.ComponentActivity
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import android.content.pm.ActivityInfo
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.andrewjsohn.malpan.data.ScanMode
import com.andrewjsohn.malpan.data.ScreenOrientation
import android.content.res.Configuration
import androidx.compose.ui.platform.LocalConfiguration
import com.andrewjsohn.malpan.ui.LookSignal
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.MalpanApp
import com.andrewjsohn.malpan.ui.Overlay
import com.andrewjsohn.malpan.ui.Tab
import com.andrewjsohn.malpan.ui.screens.TABLET_DP

class MainActivity : ComponentActivity() {
    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Set before the first frame so the app doesn't open one way and then turn.
        requestedOrientation = vm.settings.orientation.forActivity()
        setContent {
            val data by vm.data.collectAsState()
            val orientation = data.settings.orientation
            val overlay by vm.overlay.collectAsState()
            val config = LocalConfiguration.current
            val landscape = config.orientation == Configuration.ORIENTATION_LANDSCAPE
            val tablet = config.smallestScreenWidthDp >= TABLET_DP
            LaunchedEffect(orientation, overlay, landscape, tablet) {
                requestedOrientation = when {
                    overlay != Overlay.LOOK -> orientation.forActivity()
                    // Look mode is sideways, and once sideways it stays that way round: the calibration belongs to
                    // how the camera sees him.
                    // (A tablet may not be turned by the app at all: it stays the way it is.)
                    landscape || tablet -> ActivityInfo.SCREEN_ORIENTATION_LOCKED
                    else -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
                }
            }
            MalpanApp(vm)
        }
    }

    private fun ScreenOrientation.forActivity(): Int = when (this) {
        ScreenOrientation.PORTRAIT -> ActivityInfo.SCREEN_ORIENTATION_PORTRAIT
        // Either way round, so the phone can be turned to face him whichever side of the bed it is on.
        ScreenOrientation.LANDSCAPE -> ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        // Follows the phone, but not while Android's own auto-rotate is off (a propped-up phone that gets nudged).
        ScreenOrientation.AUTO -> ActivityInfo.SCREEN_ORIENTATION_FULL_USER
    }

    /**
     * While scanning, a Bluetooth/USB switch (which pairs as a keyboard and sends Space or Enter) or, if turned on,
     * a volume button is the "pick" signal.
     */
    override fun dispatchKeyEvent(event: KeyEvent): Boolean {
        val s = vm.settings
        // Look mode: a switch, a Bluetooth camera-shutter remote (it sends volume up) or the volume buttons are the
        // helper's ✓; volume down steps back.
        if (vm.overlay.value == Overlay.LOOK) {
            val signal = when (event.keyCode) {
                in SWITCH_KEYS, KeyEvent.KEYCODE_VOLUME_UP, KeyEvent.KEYCODE_CAMERA -> LookSignal.CONFIRM
                KeyEvent.KEYCODE_VOLUME_DOWN -> LookSignal.BACK
                else -> null
            }
            if (signal != null) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) vm.lookSignal(signal)
                return true
            }
        }
        // Only where something is listening for the signal, so volume and Enter keep working elsewhere.
        if (s.scan != ScanMode.OFF && vm.overlay.value == Overlay.NONE && vm.tab.value != Tab.DRAW) {
            val switchKey = s.switchKeys && event.keyCode in SWITCH_KEYS
            val volumeKey = s.volumeKeys && (event.keyCode == KeyEvent.KEYCODE_VOLUME_UP || event.keyCode == KeyEvent.KEYCODE_VOLUME_DOWN)
            if (switchKey || volumeKey) {
                if (event.action == KeyEvent.ACTION_DOWN && event.repeatCount == 0) vm.signal()
                return true
            }
        }
        return super.dispatchKeyEvent(event)
    }

    private companion object {
        val SWITCH_KEYS = setOf(
            KeyEvent.KEYCODE_SPACE, KeyEvent.KEYCODE_ENTER, KeyEvent.KEYCODE_NUMPAD_ENTER, KeyEvent.KEYCODE_DPAD_CENTER,
            KeyEvent.KEYCODE_BUTTON_A, KeyEvent.KEYCODE_BUTTON_1, KeyEvent.KEYCODE_MEDIA_PLAY_PAUSE, KeyEvent.KEYCODE_HEADSETHOOK,
        )
    }
}
