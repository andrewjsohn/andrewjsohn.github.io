package com.andrewjsohn.hitstay

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.andrewjsohn.hitstay.ui.HitStayApp
import com.andrewjsohn.hitstay.ui.HitStayViewModel
import com.andrewjsohn.hitstay.ui.theme.HitStayTheme

class MainActivity : ComponentActivity() {
    private val vm: HitStayViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent { HitStayTheme { HitStayApp(vm) } }
    }
}
