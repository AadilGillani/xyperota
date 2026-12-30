package com.aadil.novaupdater.ui

import android.content.ContentResolver
import android.graphics.ImageDecoder
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.ImageCodes
import kotlinx.coroutines.*

private suspend fun readImageCode(resolver: ContentResolver, uri: Uri): ImageCodes.Reading? {
    require(uri.scheme == ContentResolver.SCHEME_CONTENT)
    val job = currentCoroutineContext()
    val (width, height, pixels) = withContext(Dispatchers.IO) {
        val bitmap = ImageDecoder.decodeBitmap(ImageDecoder.createSource(resolver, uri)) { decoder, info, _ ->
            require(!info.isAnimated)
            val (w, h) = ImageCodes.target(info.size.width, info.size.height)
            decoder.allocator = ImageDecoder.ALLOCATOR_SOFTWARE
            decoder.setTargetSize(w, h)
        }
        try {
            job.ensureActive()
            val w = bitmap.width
            val h = bitmap.height
            val data = IntArray(w * h)
            bitmap.getPixels(data, 0, w, 0, 0, w, h)
            Triple(w, h, data)
        } finally {
            bitmap.recycle()
        }
    }
    return try {
        withContext(Dispatchers.Default) { ImageCodes.read(width, height, pixels) { job.ensureActive() } }
    } finally {
        pixels.fill(0)
    }
}

@Composable
internal fun ImageCodesPage() {
    val scope = rememberCoroutineScope()
    val resolver = LocalContext.current.contentResolver
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    // Opt-in session history. Never persist picker URIs or results, including across recreation.
    var keep by remember { mutableStateOf(false) }
    var history by remember { mutableStateOf(emptyList<ImageCodes.Reading>()) }
    var selected by remember { mutableStateOf<ImageCodes.Reading?>(null) }
    var message by remember { mutableStateOf<Int?>(null) }
    var task by remember { mutableStateOf<Job?>(null) }

    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE) {
                selected = null
                task?.cancel()
            }
        }
        lifecycle?.addObserver(observer)
        onDispose {
            lifecycle?.removeObserver(observer)
            task?.cancel()
        }
    }
    val choose = rememberLauncherForActivityResult(ActivityResultContracts.OpenDocument()) { uri ->
        if (uri == null || task != null) return@rememberLauncherForActivityResult
        message = null
        selected = null
        val next = scope.launch(start = CoroutineStart.LAZY) {
            try {
                val result = readImageCode(resolver, uri)
                ensureActive()
                if (result == null) message = R.string.scan_missing
                else {
                    history = ImageCodes.recent(history, result, keep)
                    selected = result
                }
            } catch (cancel: CancellationException) {
                throw cancel
            } catch (_: Exception) {
                ensureActive()
                message = R.string.scan_failed
            } catch (_: OutOfMemoryError) {
                message = R.string.scan_failed
            } finally {
                task = null
            }
        }
        task = next
        next.start()
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.scan_help), color = Nova.Text)
        Button(enabled = task == null, onClick = {
            try {
                choose.launch(arrayOf("image/png", "image/jpeg", "image/webp"))
            } catch (_: android.content.ActivityNotFoundException) {
                message = R.string.scan_failed
            }
        }) { Text(stringResource(R.string.scan_choose)) }
        if (task != null) {
            LinearProgressIndicator(Modifier.fillMaxWidth())
            TextButton(onClick = { task?.cancel() }) { Text(stringResource(android.R.string.cancel)) }
        }
        message?.let { Text(stringResource(it), color = Nova.Text) }
        Row(Modifier.fillMaxWidth().toggleable(value = keep, role = Role.Switch, onValueChange = {
            keep = it
            if (!it) history = emptyList()
        }).heightIn(min = 48.dp), verticalAlignment = Alignment.CenterVertically) {
            NovaSwitch(checked = keep, onCheckedChange = null)
            Spacer(Modifier.width(12.dp))
            Text(stringResource(R.string.scan_keep, ImageCodes.HISTORY_LIMIT), color = Nova.Text,
                modifier = Modifier.weight(1f))
        }
        if (history.isNotEmpty()) {
            TextButton(onClick = { history = emptyList() }) { Text(stringResource(R.string.scan_clear)) }
            history.forEachIndexed { index, reading ->
                OutlinedButton(modifier = Modifier.fillMaxWidth(), enabled = task == null,
                    onClick = { selected = reading }) { Text("${index + 1} · ${reading.format}") }
            }
        }
    }
    selected?.let { result ->
        AlertDialog(
            onDismissRequest = { selected = null },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn),
            title = { Text(result.format) },
            text = {
                Column(Modifier.verticalScroll(rememberScrollState())) {
                    Text(stringResource(R.string.scan_warning), style = MaterialTheme.typography.bodySmall)
                    Spacer(Modifier.height(12.dp))
                    Text(result.text, fontFamily = FontFamily.Monospace)
                }
            },
            confirmButton = { TextButton(onClick = { selected = null }) { Text(stringResource(android.R.string.ok)) } },
        )
    }
}
