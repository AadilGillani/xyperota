package com.aadil.novaupdater.ui

import android.annotation.SuppressLint
import android.net.Uri
import android.webkit.CookieManager
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Close
import androidx.compose.material.icons.rounded.Download
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import com.aadil.novaupdater.data.DownloadUiState

/**
 * Shows the exact version's page on MobileOS Updates inside the app. When you tap the site's own
 * Download button, Turbo Enhancer receives the file, checks it and installs it. Links to other
 * sites (ads) open in your browser instead of inside the app.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun DownloadPage(
    state: DownloadUiState,
    onDownload: (url: String, userAgent: String?, cookies: String?) -> Unit,
    onSkip: () -> Unit,
    onClose: () -> Unit,
    onUnsupported: () -> Unit = {},
) {
    val context = LocalContext.current
    Dialog(
        onDismissRequest = onClose,
        properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false),
    ) {
        Column(
            Modifier
                .fillMaxSize()
                .background(Nova.BgTop)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(
                Modifier
                    .fillMaxWidth()
                    .padding(horizontal = 8.dp, vertical = 6.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                IconButton(onClick = onClose) { Icon(Icons.Rounded.Close, "Close", tint = Nova.Text) }
                AppIcon(state.app.packageName, 34.dp)
                Spacer(Modifier.width(10.dp))
                Column(Modifier.weight(1f)) {
                    Text(state.app.label, color = Nova.Text, fontWeight = FontWeight.Bold, maxLines = 1, overflow = TextOverflow.Ellipsis)
                    Text(
                        state.versionName + if (state.queueSize > 0) "  ·  ${state.queuePosition} of ${state.queueSize}" else "",
                        color = Nova.TextDim, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                    )
                }
                if (state.queueSize > 0) TextButton(onClick = onSkip) { Text("Skip") }
            }
            // Calm one-line guide, then the page.
            Row(
                Modifier
                    .fillMaxWidth()
                    .background(Nova.Card)
                    .padding(horizontal = 16.dp, vertical = 10.dp),
                verticalAlignment = Alignment.CenterVertically,
            ) {
                Icon(Icons.Rounded.Download, null, tint = Nova.Accent, modifier = Modifier.size(18.dp))
                Spacer(Modifier.width(10.dp))
                Text(
                    when {
                        state.downloading -> "Downloading… ${(state.progress * 100).toInt()}%"
                        state.error != null -> state.error
                        else -> "Tap the site's Download button. Turbo Enhancer checks the file and installs it for you."
                    },
                    color = if (state.error != null) Nova.Amber else Nova.Text, fontSize = 13.sp,
                )
            }
            if (state.downloading) {
                LinearProgressIndicator(
                    progress = { state.progress },
                    modifier = Modifier.fillMaxWidth().height(3.dp),
                    color = Nova.Accent, trackColor = Nova.CardHigh,
                )
            }
            Box(Modifier.weight(1f)) {
                AndroidView(
                    modifier = Modifier.fillMaxSize(),
                    factory = { ctx ->
                        WebView(ctx).apply {
                            settings.javaScriptEnabled = true
                            settings.domStorageEnabled = true
                            settings.setSupportMultipleWindows(false)
                            CookieManager.getInstance().setAcceptCookie(true)
                            webViewClient = object : WebViewClient() {
                                override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                                    val host = request.url.host ?: return true
                                    if (host == "mobileosupdates.com" || host.endsWith(".mobileosupdates.com")) return false
                                    // Anything else (ads, other sites) opens outside the app.
                                    if (request.isForMainFrame && request.hasGesture()) openUrl(context, request.url.toString())
                                    return true
                                }
                            }
                            // Any file the page hands over after you tap its Download button is fetched by the app,
                            // so you always see progress. Before, files from the site's download server were ignored silently.
                            setDownloadListener { url, userAgent, _, _, _ ->
                                val scheme = Uri.parse(url).scheme ?: ""
                                if (scheme == "https" || scheme == "http") onDownload(url, userAgent, CookieManager.getInstance().getCookie(url))
                                else onUnsupported()
                            }
                            loadUrl(state.pageUrl)
                        }
                    },
                )
            }
        }
    }
}
