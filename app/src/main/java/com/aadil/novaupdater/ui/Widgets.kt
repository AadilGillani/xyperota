package com.aadil.novaupdater.ui

import android.annotation.SuppressLint
import android.graphics.BitmapFactory
import android.webkit.WebResourceRequest
import android.webkit.WebView
import android.webkit.WebViewClient
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.wrapContentWidth
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.navigationBarsPadding
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.statusBarsPadding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.automirrored.rounded.ArrowBack
import androidx.compose.material.icons.rounded.OpenInBrowser
import androidx.compose.material3.Icon
import androidx.compose.material3.IconButton
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

/** A ring that fills to [fraction] with text in the middle. */
@Composable
fun ProgressRing(fraction: Float, size: Dp, color: Color, stroke: Dp = 10.dp, content: @Composable () -> Unit = {}) {
    val track = Nova.CardHigh
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(Modifier.fillMaxSize()) {
            val w = stroke.toPx()
            val d = this.size.minDimension - w
            val tl = Offset((this.size.width - d) / 2, (this.size.height - d) / 2)
            drawArc(track, 0f, 360f, false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
            drawArc(color, -90f, 360f * fraction.coerceIn(0f, 1f), false, tl, Size(d, d), style = Stroke(w, cap = StrokeCap.Round))
        }
        content()
    }
}

/** A thin horizontal bar, 0..1. */
@Composable
fun MiniBar(fraction: Float, color: Color, modifier: Modifier = Modifier) {
    Box(modifier.height(8.dp).clip(RoundedCornerShape(50)).background(Nova.CardHigh)) {
        Box(Modifier.fillMaxWidth(fraction.coerceIn(0.02f, 1f)).height(8.dp).clip(RoundedCornerShape(50)).background(color))
    }
}

/** Full-screen page with a back arrow, used for Tools and detail pages. */
@Composable
fun FullPage(title: String, onBack: () -> Unit, actions: @Composable () -> Unit = {}, content: @Composable ColumnScope.() -> Unit) {
    Dialog(onDismissRequest = onBack, properties = DialogProperties(usePlatformDefaultWidth = false, decorFitsSystemWindows = false)) {
        // Dark status bar icons on light themes, inside this page's own window too.
        val view = androidx.compose.ui.platform.LocalView.current
        val light = Nova.Light
        androidx.compose.runtime.SideEffect {
            (view.parent as? androidx.compose.ui.window.DialogWindowProvider)?.window?.let { w ->
                // Fill the whole screen, behind the status and navigation bars, with no grey dimming.
                w.setLayout(android.view.ViewGroup.LayoutParams.MATCH_PARENT, android.view.ViewGroup.LayoutParams.MATCH_PARENT)
                w.setDimAmount(0f)
                androidx.core.view.WindowCompat.setDecorFitsSystemWindows(w, false)
                if (android.os.Build.VERSION.SDK_INT >= 30) w.attributes = w.attributes.apply { fitInsetsTypes = 0 }
                if (android.os.Build.VERSION.SDK_INT >= 28) w.attributes = w.attributes.apply {
                    layoutInDisplayCutoutMode = android.view.WindowManager.LayoutParams.LAYOUT_IN_DISPLAY_CUTOUT_MODE_SHORT_EDGES
                }
                androidx.core.view.WindowCompat.getInsetsController(w, view).apply {
                    isAppearanceLightStatusBars = light
                    isAppearanceLightNavigationBars = light
                }
            }
        }
        val wide = androidx.compose.ui.platform.LocalConfiguration.current.screenWidthDp >= 600
        Column(
            Modifier
                .fillMaxSize()
                .background(Nova.BgTop)
                .statusBarsPadding()
                .navigationBarsPadding(),
        ) {
            Row(Modifier.fillMaxWidth().padding(horizontal = 6.dp, vertical = 6.dp), verticalAlignment = Alignment.CenterVertically) {
                IconButton(onClick = onBack) { Icon(Icons.AutoMirrored.Rounded.ArrowBack, "Back", tint = Nova.Text) }
                Text(title, color = Nova.Text, fontSize = 20.sp, fontWeight = if (Nova.Hyper) FontWeight.SemiBold else FontWeight.Bold, maxLines = if (roomyText()) 3 else 2,
                    overflow = TextOverflow.Ellipsis, modifier = Modifier.weight(1f))
                actions()
            }
            // On tablets and unfolded foldables the page stays a readable width, centred.
            Column(
                Modifier.fillMaxWidth().weight(1f).wrapContentWidth(Alignment.CenterHorizontally)
                    .then(if (wide) Modifier.widthIn(max = 840.dp) else Modifier),
                content = content,
            )
        }
    }
}

/**
 * A page of a site shown inside the app (for example a build's changelog). Only the allowed site
 * opens inside; any other link opens in your browser.
 */
@SuppressLint("SetJavaScriptEnabled")
@Composable
fun InAppPage(title: String, url: String, allowedHost: String, onClose: () -> Unit) {
    val context = LocalContext.current
    FullPage(title, onClose, actions = {
        IconButton(onClick = { openUrl(context, url) }) { Icon(Icons.Rounded.OpenInBrowser, "Open in browser", tint = Nova.Text) }
    }) {
        AndroidView(
            modifier = Modifier.fillMaxSize(),
            factory = { ctx ->
                WebView(ctx).apply {
                    settings.javaScriptEnabled = true
                    settings.domStorageEnabled = true
                    webViewClient = object : WebViewClient() {
                        override fun shouldOverrideUrlLoading(view: WebView, request: WebResourceRequest): Boolean {
                            val host = request.url.host ?: return true
                            if (host == allowedHost || host.endsWith(".$allowedHost")) return false
                            if (request.isForMainFrame && request.hasGesture()) openUrl(context, request.url.toString())
                            return true
                        }
                    }
                    setDownloadListener { u, _, _, _, _ -> openUrl(context, u) }
                    loadUrl(url)
                }
            },
        )
    }
}

/** An image loaded through the app's cache (screenshots, phone photo). */
@Composable
fun RemoteImage(url: String, load: suspend (String) -> ByteArray?, modifier: Modifier, contentScale: ContentScale = ContentScale.Crop) {
    val bmp by produceState<ImageBitmap?>(null, url) {
        value = load(url)?.let { b -> runCatching { BitmapFactory.decodeByteArray(b, 0, b.size)?.asImageBitmap() }.getOrNull() }
    }
    Box(modifier.background(Nova.CardHigh), contentAlignment = Alignment.Center) {
        bmp?.let { Image(it, null, Modifier.fillMaxSize(), contentScale = contentScale) }
    }
}

/** Two-line fact used in grids. */
@Composable
fun Fact(label: String, value: String, modifier: Modifier = Modifier, color: Color = Nova.Text) {
    Column(modifier) {
        Text(label, color = Nova.TextDim, fontSize = 12.sp, maxLines = 1)
        Spacer(Modifier.height(2.dp))
        Text(value, color = color, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, maxLines = 2)
    }
}

@Composable
fun SpacerW(w: Dp) = Spacer(Modifier.width(w))

/** A short checklist shown before opening Xiaomi's system updater. */
@Composable
fun BackupChecklist(onClose: () -> Unit, onContinue: () -> Unit) {
    val context = LocalContext.current
    androidx.compose.material3.AlertDialog(
        onDismissRequest = onClose,
        containerColor = Nova.BgBottom,
        title = { Text("Before you update", color = Nova.Text) },
        text = {
            Column {
                listOf(
                    "Charge to at least 50%, or keep it plugged in.",
                    "Use Wi-Fi: system updates are large.",
                    "Back up photos and chats (Google Photos, WhatsApp backup).",
                    "Back up the phone with Xiaomi's Backup or Google One.",
                    "Keep 5 GB or more free space.",
                ).forEachIndexed { i, t ->
                    Row(Modifier.padding(vertical = 4.dp)) {
                        Text("${i + 1}.", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(22.dp))
                        Text(t, color = Nova.TextDim)
                    }
                }
                Spacer(Modifier.height(6.dp))
                Text(
                    "Open Xiaomi Backup", color = Nova.Accent, fontWeight = FontWeight.SemiBold,
                    modifier = Modifier.clickable {
                        val i = context.packageManager.getLaunchIntentForPackage("com.miui.backup")
                            ?: android.content.Intent(android.provider.Settings.ACTION_SETTINGS)
                        runCatching { context.startActivity(i.addFlags(android.content.Intent.FLAG_ACTIVITY_NEW_TASK)) }
                    },
                )
            }
        },
        confirmButton = { androidx.compose.material3.TextButton(onClick = onContinue) { Text("Open system updater", fontWeight = FontWeight.Bold) } },
        dismissButton = { androidx.compose.material3.TextButton(onClick = onClose) { Text("Not now") } },
    )
}
