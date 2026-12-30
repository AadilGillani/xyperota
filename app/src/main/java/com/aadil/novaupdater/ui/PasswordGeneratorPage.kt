package com.aadil.novaupdater.ui

import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.style.TextDirection
import androidx.compose.ui.unit.dp
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties
import androidx.compose.ui.window.SecureFlagPolicy
import androidx.lifecycle.Lifecycle
import androidx.lifecycle.LifecycleEventObserver
import androidx.lifecycle.findViewTreeLifecycleOwner
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.PasswordGenerator
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.delay
import kotlinx.coroutines.withContext

@OptIn(ExperimentalLayoutApi::class)
@Composable
internal fun PasswordGeneratorPage() {
    var length by remember { mutableIntStateOf(20) }
    var symbols by remember { mutableStateOf(true) }
    var show by remember { mutableStateOf(false) }
    val lifecycle = LocalView.current.findViewTreeLifecycleOwner()?.lifecycle
    DisposableEffect(lifecycle) {
        val observer = LifecycleEventObserver { _, event ->
            if (event == Lifecycle.Event.ON_PAUSE || event == Lifecycle.Event.ON_STOP) show = false
        }
        lifecycle?.addObserver(observer)
        onDispose { lifecycle?.removeObserver(observer) }
    }
    Column(Modifier.fillMaxWidth().verticalScroll(rememberScrollState()).padding(16.dp),
        verticalArrangement = Arrangement.spacedBy(12.dp)) {
        Text(stringResource(R.string.pw_details))
        Text(stringResource(R.string.pw_length), style = MaterialTheme.typography.titleSmall)
        FlowRow(horizontalArrangement = Arrangement.spacedBy(8.dp)) {
            PasswordGenerator.lengths.forEach { size ->
                FilterChip(selected = size == length, onClick = { length = size }, label = { Text(size.toString()) })
            }
        }
        Row(Modifier.fillMaxWidth().toggleable(value = symbols, role = Role.Checkbox,
            onValueChange = { symbols = it }).heightIn(min = 48.dp),
            verticalAlignment = Alignment.CenterVertically) {
            Checkbox(checked = symbols, onCheckedChange = null)
            Spacer(Modifier.width(10.dp))
            Text(stringResource(R.string.pw_symbols))
        }
        Text(stringResource(R.string.pw_notice), style = MaterialTheme.typography.bodyMedium)
        Button(enabled = lifecycle != null, onClick = {
            if (lifecycle?.currentState == Lifecycle.State.RESUMED) show = true
        }) { Text(stringResource(R.string.pw_generate)) }
        if (lifecycle == null) Text(stringResource(R.string.pw_error))
    }

    if (show && lifecycle != null) {
        Dialog(onDismissRequest = { show = false },
            properties = DialogProperties(securePolicy = SecureFlagPolicy.SecureOn)) {
            // Keep the result inside this dialog only. Nothing enters saved state or the clipboard.
            var value by remember { mutableStateOf<String?>(null) }
            var failed by remember { mutableStateOf(false) }
            LaunchedEffect(Unit) {
                val result = try {
                    withContext(Dispatchers.Default) { PasswordGenerator.generate(length, symbols) }
                } catch (cancelled: CancellationException) {
                    throw cancelled
                } catch (_: Exception) {
                    failed = true
                    return@LaunchedEffect
                }
                if (lifecycle.currentState != Lifecycle.State.RESUMED) {
                    show = false
                    return@LaunchedEffect
                }
                value = result
                delay(60_000L)
                value = null
                show = false
            }
            Surface(shape = MaterialTheme.shapes.large) {
                Column(Modifier.verticalScroll(rememberScrollState()).padding(24.dp),
                    verticalArrangement = Arrangement.spacedBy(16.dp)) {
                    Text(stringResource(R.string.pw_title), style = MaterialTheme.typography.titleMedium)
                    val displayed = value
                    when {
                        failed -> Text(stringResource(R.string.pw_error))
                        displayed == null -> LinearProgressIndicator()
                        else -> Text(displayed, style = MaterialTheme.typography.titleLarge.copy(
                            fontFamily = FontFamily.Monospace, textDirection = TextDirection.Ltr))
                    }
                    Text(stringResource(R.string.pw_notice), style = MaterialTheme.typography.bodySmall)
                    TextButton(onClick = { value = null; show = false }) {
                        Text(stringResource(R.string.pw_close))
                    }
                }
            }
        }
    }
}
