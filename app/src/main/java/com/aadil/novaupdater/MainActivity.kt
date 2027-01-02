package com.aadil.novaupdater

import android.content.Intent
import android.os.Bundle
import androidx.appcompat.app.AppCompatActivity
import androidx.activity.SystemBarStyle
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.activity.viewModels
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.lifecycleScope
import androidx.lifecycle.repeatOnLifecycle
import com.aadil.novaupdater.core.ApkInstaller
import com.aadil.novaupdater.community.BrowserSignIn
import com.aadil.novaupdater.community.CommunityViewModel
import kotlinx.coroutines.launch
import com.aadil.novaupdater.data.MainViewModel
import com.aadil.novaupdater.ui.NovaApp
import com.aadil.novaupdater.ui.NovaTheme

class MainActivity : AppCompatActivity() {

    private val vm: MainViewModel by viewModels()
    private val communityVm: CommunityViewModel by viewModels()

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
        if (BuildConfig.INSTALL_ENABLED) {
            lifecycleScope.launch {
                repeatOnLifecycle(Lifecycle.State.RESUMED) {
                    ApkInstaller.callbacks.confirmations.collect { prompt ->
                        if (prompt != null) ApkInstaller.present(this@MainActivity, prompt)
                    }
                }
            }
        }
        handleCommunitySignIn(intent)
    }

    override fun onNewIntent(intent: Intent) {
        super.onNewIntent(intent)
        handleCommunitySignIn(intent)
    }

    /** Finishes a browser sign-in (Apple) for Communities when the browser sends us back. */
    private fun handleCommunitySignIn(intent: Intent?) {
        val data = intent?.data ?: return
        lifecycleScope.launch {
            runCatching { if (BrowserSignIn.handleRedirect(data)) communityVm.afterSignIn() }
                .onFailure { communityVm.say(it.message) }
        }
    }
}
