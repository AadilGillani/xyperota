package com.aadil.novaupdater.ui

import android.content.Intent
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.AppListExport
import com.aadil.novaupdater.core.AppScanner

/** Tools → Export app list. Builds JSON on this phone and hands it to the share sheet. */
@Composable
fun AppListExportPage() {
    val context = LocalContext.current
    var count by remember { mutableStateOf<Int?>(null) }
    Column(Modifier.padding(horizontal = 16.dp)) {
        Text(
            "Makes a JSON list of the apps XyperOTA can see: package, version, version code and whether " +
                "each one is a system app. Everything stays on this phone until you share it.",
            color = Nova.TextDim, fontSize = 13.sp,
        )
        Spacer(Modifier.height(12.dp))
        GradientButton("Export app list", Modifier.fillMaxWidth()) {
            val apps = AppScanner.allApps(context.packageManager, includeSystem = true, selfPackage = context.packageName)
            count = apps.size
            val send = Intent(Intent.ACTION_SEND).setType("application/json")
                .putExtra(Intent.EXTRA_SUBJECT, "XyperOTA app list")
                .putExtra(Intent.EXTRA_TEXT, AppListExport.toJson(apps))
            context.startActivity(Intent.createChooser(send, "Share app list").addFlags(Intent.FLAG_ACTIVITY_NEW_TASK))
        }
        count?.let {
            Spacer(Modifier.height(10.dp))
            Text("Exported $it apps.", color = Nova.TextDim, fontSize = 13.sp)
        }
    }
}
