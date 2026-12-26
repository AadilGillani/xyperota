package com.aadil.novaupdater

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.ui.NovaApp
import com.aadil.novaupdater.ui.NovaTheme

class MainActivity : ComponentActivity() {

    private val vm: MainViewModel by viewModels()

    override fun onCreate(savedInstanceState: Bundle?) {
        enableEdgeToEdge(
            statusBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
            navigationBarStyle = SystemBarStyle.dark(android.graphics.Color.TRANSPARENT),
        )
        super.onCreate(savedInstanceState)
        com.aadil.novaupdater.core.CrashLog.install(this)
        setContent {
            val theme by vm.theme.collectAsState()
            val accent by vm.accent.collectAsState()
            val style by vm.style.collectAsState()
            val light = com.aadil.novaupdater.ui.isLightTheme(theme)
            androidx.compose.runtime.LaunchedEffect(light) {
                val t = android.graphics.Color.TRANSPARENT
                enableEdgeToEdge(
                    statusBarStyle = if (light) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t),
                    navigationBarStyle = if (light) SystemBarStyle.light(t, t) else SystemBarStyle.dark(t),
                )
            }
            NovaTheme(style, theme, accent) { NovaApp(vm) }
        }
    }
}
