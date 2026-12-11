package com.andrewjsohn.malpan

import android.content.res.Configuration
import androidx.lifecycle.ViewModelProvider
import androidx.test.core.app.ActivityScenario
import androidx.test.core.app.ApplicationProvider
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.andrewjsohn.malpan.data.KeyboardKind
import com.andrewjsohn.malpan.data.ScreenOrientation
import com.andrewjsohn.malpan.data.KeyPreview
import com.andrewjsohn.malpan.ui.MainViewModel
import com.andrewjsohn.malpan.ui.Tab
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.RuntimeEnvironment
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode
import org.robolectric.shadows.ShadowLooper

@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w1280dp-h800dp-land-xhdpi")
/**
 * Turning the tablet with auto-rotate on used to crash: the tab's content is moved between the sideways and upright
 * layouts, and Compose crashed moving it inside a BoxWithConstraints. Runs the real activity through several turns on
 * every tab.
 */
class RotationTest {
    fun go(panel: Boolean, preview: KeyPreview) {
        com.google.mlkit.common.sdkinternal.MlKitContext.initializeIfNeeded(ApplicationProvider.getApplicationContext())
        val s = ActivityScenario.launch(MainActivity::class.java)
        ShadowLooper.idleMainLooper()
        lateinit var vm: MainViewModel
        s.onActivity { vm = ViewModelProvider(it)[MainViewModel::class.java] }
        vm.updateSettings { it.copy(keyboard = KeyboardKind.GROUPS).withHelperMode().copy(orientation = ScreenOrientation.AUTO, groupPanelBox = panel, keyPreview = preview) }
        ShadowLooper.idleMainLooper()
        for (t in Tab.entries) {
            vm.setTab(t)
            ShadowLooper.idleMainLooper()
            for (q in listOf("w800dp-h1280dp-port", "w1280dp-h800dp-land", "w800dp-h1280dp-port", "w1280dp-h800dp-land")) {
                RuntimeEnvironment.setQualifiers(q)
                s.onActivity { a ->
                    val cfg = Configuration(a.applicationContext.resources.configuration)
                    a.resources.updateConfiguration(cfg, a.resources.displayMetrics)
                    a.window.decorView.dispatchConfigurationChanged(cfg)
                    a.onConfigurationChanged(cfg)
                    a.window.decorView.requestLayout()
                }
                ShadowLooper.idleMainLooper()
            }
        }
        s.close()
    }
    @Test fun helperWithPanelBox() = go(true, KeyPreview.OFF)
    @Test fun helperWithBigPreview() = go(false, KeyPreview.MESSAGE_AREA)
}
