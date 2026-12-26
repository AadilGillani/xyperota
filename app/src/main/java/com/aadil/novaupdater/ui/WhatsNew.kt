package com.aadil.novaupdater.ui

import android.content.Context
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.remember
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp

/** The app's own release notes, from assets/changelog.md (the same file the GitHub release uses). */
object WhatsNew {
    data class Release(val version: String, val items: List<String>)

    fun load(context: Context): List<Release> = runCatching {
        val out = ArrayList<Release>()
        context.assets.open("changelog.md").bufferedReader().readLines().forEach { line ->
            when {
                line.startsWith("## ") -> out += Release(line.removePrefix("## ").trim(), emptyList())
                line.startsWith("- ") && out.isNotEmpty() -> out[out.lastIndex] = out.last().copy(items = out.last().items + line.removePrefix("- ").trim())
            }
        }
        out
    }.getOrDefault(emptyList())

    /** True once after the app is updated to a version with notes. */
    fun shouldShow(context: Context, version: String): Boolean {
        val p = context.getSharedPreferences("whats_new", Context.MODE_PRIVATE)
        val seen = p.getString("seen", null)
        p.edit().putString("seen", version).apply()
        return seen != null && seen != version
    }
}

@Composable
fun WhatsNewContent() {
    val context = LocalContext.current
    val releases = remember { WhatsNew.load(context) }
    Column(Modifier.verticalScroll(rememberScrollState()).padding(horizontal = 18.dp)) {
        releases.forEachIndexed { i, r ->
            SectionHeader(if (i == 0) "Version ${r.version} (this one)" else "Version ${r.version}", color = if (i == 0) Nova.Accent else Nova.TextDim)
            GlassCard(padding = PaddingValues(14.dp)) {
                r.items.forEach { t ->
                    Row(Modifier.padding(vertical = 3.dp)) {
                        Text("•", color = Nova.Accent, fontWeight = FontWeight.Bold, modifier = Modifier.width(14.dp))
                        Text(t, color = Nova.Text, fontSize = 14.sp)
                    }
                }
            }
        }
        Spacer(Modifier.height(24.dp))
    }
}
