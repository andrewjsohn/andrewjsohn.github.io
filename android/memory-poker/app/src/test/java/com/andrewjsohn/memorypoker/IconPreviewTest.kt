package com.andrewjsohn.memorypoker

import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.test.junit4.createComposeRule
import androidx.compose.ui.test.onRoot
import androidx.compose.ui.unit.dp
import androidx.test.ext.junit.runners.AndroidJUnit4
import com.github.takahirom.roborazzi.captureRoboImage
import org.junit.Rule
import org.junit.Test
import org.junit.runner.RunWith
import org.robolectric.annotation.Config
import org.robolectric.annotation.GraphicsMode

/** Renders the adaptive launcher icon under circle and squircle masks. */
@RunWith(AndroidJUnit4::class)
@GraphicsMode(GraphicsMode.Mode.NATIVE)
@Config(sdk = [35], qualifiers = "w411dp-h300dp-xxhdpi")
class IconPreviewTest {
    @get:Rule val rule = createComposeRule()

    @Test fun icon() {
        rule.setContent {
            Row(Modifier.background(Color(0xFF2A2A30)).padding(24.dp), horizontalArrangement = Arrangement.spacedBy(24.dp)) {
                listOf(CircleShape, RoundedCornerShape(36.dp)).forEach { shape ->
                    Box(Modifier.size(144.dp).clip(shape)) {
                        Image(painterResource(R.drawable.ic_launcher_background), null, Modifier.size(144.dp))
                        Image(painterResource(R.drawable.ic_launcher_foreground), null, Modifier.size(144.dp))
                    }
                }
                Box(Modifier.size(96.dp).clip(CircleShape).background(Color(0xFFD9E3F0))) {
                    Image(painterResource(R.drawable.ic_launcher_monochrome), null, Modifier.size(96.dp))
                }
            }
        }
        rule.onRoot().captureRoboImage("build/shots/00_icon.png")
    }
}
