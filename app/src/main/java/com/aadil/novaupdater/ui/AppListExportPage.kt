package com.aadil.novaupdater.ui

import android.content.ClipData
import android.content.Intent
import android.net.Uri
import androidx.activity.compose.rememberLauncherForActivityResult
import androidx.activity.result.contract.ActivityResultContracts
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.*
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.R
import com.aadil.novaupdater.core.AppListExport
import com.aadil.novaupdater.core.AppScanner
import kotlinx.coroutines.CancellationException
import kotlinx.coroutines.launch

/** Tools → Export app list. Keep the inventory out of intents, logs and saved UI state. */
@Composable
fun AppListExportPage() {
    val context = LocalContext.current
    val app = context.applicationContext
    val scope = rememberCoroutineScope()
    var writing by remember { mutableStateOf(false) }
    var saved by remember { mutableStateOf<Pair<Uri, Int>?>(null) }
    var error by remember { mutableStateOf<Int?>(null) }
    val create = rememberLauncherForActivityResult(
        ActivityResultContracts.CreateDocument("application/json")
    ) { uri ->
        if (uri == null) return@rememberLauncherForActivityResult
        if (uri.scheme != android.content.ContentResolver.SCHEME_CONTENT) {
            error = R.string.export_picker_error
            return@rememberLauncherForActivityResult
        }
        writing = true
        scope.launch {
            try {
                val count = AppListExport.save(
                    load = { AppScanner.allApps(app.packageManager, includeSystem = true, selfPackage = app.packageName) },
                    open = { app.contentResolver.openOutputStream(uri, "wt") },
                )
                saved = uri to count
            } catch (cancelled: CancellationException) {
                throw cancelled
            } catch (_: Exception) {
                error = R.string.export_write_error
            } finally {
                writing = false
            }
        }
    }

    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 16.dp)) {
        Text(stringResource(R.string.export_privacy), color = Nova.TextDim, fontSize = 14.sp)
        Spacer(Modifier.height(12.dp))
        GradientButton(
            stringResource(if (writing) R.string.export_writing else R.string.export_save),
            Modifier.fillMaxWidth(), enabled = !writing,
        ) {
            saved = null
            error = null
            try {
                create.launch("XyperOTA-apps.json")
            } catch (_: RuntimeException) {
                error = R.string.export_picker_error
            }
        }
        saved?.let { (uri, count) ->
            Spacer(Modifier.height(12.dp))
            Text(stringResource(R.string.export_saved, count), color = Nova.TextDim, fontSize = 13.sp)
            Spacer(Modifier.height(10.dp))
            val title = stringResource(R.string.export_share)
            GradientButton(title, Modifier.fillMaxWidth()) {
                error = null
                val send = Intent(Intent.ACTION_SEND).apply {
                    type = "application/json"
                    putExtra(Intent.EXTRA_STREAM, uri)
                    clipData = ClipData.newRawUri("XyperOTA-apps.json", uri)
                    addFlags(Intent.FLAG_GRANT_READ_URI_PERMISSION)
                }
                try {
                    context.startActivity(Intent.createChooser(send, title))
                } catch (_: RuntimeException) {
                    error = R.string.export_share_error
                }
            }
        }
        error?.let {
            Spacer(Modifier.height(10.dp))
            Text(stringResource(it), color = Nova.Amber, fontSize = 14.sp)
        }
    }
}
