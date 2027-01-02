package com.aadil.novaupdater.ui

import android.content.ContentResolver
import android.graphics.Bitmap
import android.graphics.Canvas
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.Image
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.ScreenshotLayout
import com.aadil.novaupdater.core.ScreenshotOutput
import com.aadil.novaupdater.core.ScreenshotLayout.Size
import kotlinx.coroutines.*

private class Shot(val uri: Uri, val size: Size, val thumb: Bitmap)
private class Joined(val full: Bitmap, val preview: Bitmap)

private fun decodeShot(resolver: ContentResolver, uri: Uri, target: (Size) -> Size): Bitmap {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    return ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
        val original = Size(info.size.width, info.size.height)
        require(original.readable && !info.isAnimated)
        val size = target(original)
        decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
        decoder.setTargetSize(size.width, size.height)
    }
}

private suspend fun joinShots(resolver: ContentResolver, items: List<Shot>, plan: ScreenshotLayout.Plan): Joined {
    val result = Bitmap.createBitmap(plan.width, plan.height, Bitmap.Config.ARGB_8888)
    try {
        val canvas = Canvas(result)
        items.forEachIndexed { i, item ->
            currentCoroutineContext().ensureActive()
            val strip = plan.strips[i]
            val image = decodeShot(resolver, item.uri) {
                require(it == item.size)
                Size(plan.width, strip.height)
            }
            try {
                check(image.width == plan.width && image.height == strip.height)
                image.density = result.density
                canvas.drawBitmap(image, 0f, strip.top.toFloat(), null)
            } finally {
                image.recycle()
            }
        }
        val scale = minOf(1.0, 600.0 / plan.width, 1800.0 / plan.height)
        val preview = Bitmap.createScaledBitmap(result, (plan.width * scale).toInt().coerceAtLeast(1),
            (plan.height * scale).toInt().coerceAtLeast(1), true)
        return Joined(result, preview)
    } catch (t: Throwable) {
        result.recycle()
        throw t
    }
}

/** Selection and rendered pixels live only in this tool. No persistent URI grant or upload. */
@Composable
internal fun ScreenshotJoinPage() {
    val resolver = LocalContext.current.contentResolver
    val scope = rememberCoroutineScope()
    var items by remember { mutableStateOf<List<Shot>>(emptyList()) }
    var joined by remember { mutableStateOf<Joined?>(null) }
    var busy by remember { mutableStateOf(false) }
    var message by remember { mutableStateOf<Int?>(null) }
    val layout = remember(items) { ScreenshotLayout.plan(items.map { it.size }) }

    fun work(action: suspend () -> Unit) {
        if (busy) return
        message = null
        busy = true
        scope.launch {
            try {
                action()
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                message = R.string.join_error
            } catch (_: OutOfMemoryError) {
                message = R.string.join_limit
            } finally {
                busy = false
            }
        }
    }

    // Devices with a disabled document provider may reject either launch.
    fun pickDocument(launch: () -> Unit) {
        message = null
        try {
            launch()
        } catch (_: android.content.ActivityNotFoundException) {
            message = R.string.join_error
        } catch (_: SecurityException) {
            message = R.string.join_error
        }
    }

    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenMultipleDocuments()) { uris ->
        if (uris.isEmpty()) return@rememberLauncherForActivityResult
        if (uris.size !in 2..ScreenshotLayout.MAX_COUNT || uris.distinct().size != uris.size) {
            message = R.string.join_limit
            return@rememberLauncherForActivityResult
        }
        work {
            val selected = withContext(Dispatchers.IO) {
                uris.map { uri ->
                    ensureActive()
                    lateinit var original: Size
                    val mini = decodeShot(resolver, uri) { original = it; it.thumbnail() }
                    Shot(uri, original, mini)
                }
            }
            joined = null
            items = selected
        }
    }
    val create = rememberLauncherForActivityResult(ActivityResultContracts.CreateDocument("image/png")) { uri ->
        val output = joined ?: return@rememberLauncherForActivityResult
        if (uri == null) return@rememberLauncherForActivityResult
        work {
            require(uri.scheme == ContentResolver.SCHEME_CONTENT && items.none { it.uri == uri })
            withContext(Dispatchers.IO) {
                ScreenshotOutput.write({ resolver.openOutputStream(uri, "wt") }) {
                    output.full.compress(Bitmap.CompressFormat.PNG, 100, it)
                }
            }
            message = R.string.join_saved
        }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Text(stringResource(R.string.join_instructions))
        OutlinedButton(enabled = !busy, onClick = {
            pickDocument { choose.launch(arrayOf("image/png", "image/jpeg", "image/webp")) }
        }) { Text(stringResource(R.string.join_choose)) }
        val output = joined
        if (output == null) {
            items.forEachIndexed { index, item ->
                Row(verticalAlignment = Alignment.CenterVertically) {
                    Image(item.thumb.asImageBitmap(), stringResource(R.string.join_number, index + 1),
                        Modifier.size(76.dp))
                    Text((index + 1).toString(), Modifier.padding(6.dp))
                    for (step in listOf(-1, 1)) {
                        TextButton(enabled = !busy && index + step in items.indices, onClick = {
                            items = ScreenshotLayout.move(items, index, step)
                            message = null
                        }) { Text(stringResource(if (step < 0) R.string.join_up else R.string.join_down)) }
                    }
                }
            }
            if (layout != null) {
                Button(enabled = !busy, onClick = {
                    val source = items
                    work { joined = withContext(Dispatchers.IO) { joinShots(resolver, source, layout) } }
                }) { Text(stringResource(R.string.join_preview, layout.width, layout.height)) }
            } else if (items.isNotEmpty()) Text(stringResource(R.string.join_limit))
        } else {
            val image = output.preview
            Image(image.asImageBitmap(), stringResource(R.string.join_title),
                Modifier.fillMaxWidth().heightIn(max = 680.dp))
            Button(enabled = !busy, onClick = { pickDocument { create.launch("XyperOTA-screenshots.png") } }) {
                Text(stringResource(R.string.join_export))
            }
            TextButton(enabled = !busy, onClick = { joined = null; message = null }) {
                Text(stringResource(R.string.join_edit))
            }
        }
        if (busy) LinearProgressIndicator(Modifier.fillMaxWidth())
        message?.let { Text(stringResource(it)) }
        if (items.isNotEmpty()) TextButton(enabled = !busy, onClick = {
            joined = null
            items = emptyList()
            message = null
        }) { Text(stringResource(R.string.join_clear)) }
    }
}
