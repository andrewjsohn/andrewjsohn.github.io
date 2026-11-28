package com.andrewjsohn.memorypoker

import android.graphics.Color
import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import com.andrewjsohn.memorypoker.ui.GameViewModel
import com.andrewjsohn.memorypoker.ui.MemoryPokerApp
import com.andrewjsohn.memorypoker.ui.theme.MemoryPokerTheme

class MainActivity : ComponentActivity() {
    private val vm: GameViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(Color.TRANSPARENT),
        )
        setContent {
            MemoryPokerTheme {
                MemoryPokerApp(vm)
            }
        }
    }
}
