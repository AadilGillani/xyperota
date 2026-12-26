package com.aadil.novaupdater.ui

import android.content.Context
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ExperimentalLayoutApi
import androidx.compose.foundation.layout.FlowRow
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import com.aadil.novaupdater.core.RomBuild
import com.aadil.novaupdater.tools.DeviceCodes
import org.json.JSONObject

/** One part of a build number, shown as a pill. [sure] is false when the meaning isn't confirmed by two sources. */
data class BuildPill(val text: String, val label: String, val tip: String, val kind: Int, val sure: Boolean = true)

/** The decoder tables shared with the website (assets/decoder.json). */
private object DecoderData {
    @Volatile private var root: JSONObject? = null
    fun get(context: Context): JSONObject = root ?: runCatching {
        JSONObject(context.assets.open("decoder.json").bufferedReader().use { it.readText() })
    }.getOrDefault(JSONObject()).also { root = it }
}

/** Splits a build number such as OS3.0.304.0.WNNMIXM.C07 into pills. Returns null when it isn't a build number. */
fun buildPills(context: Context, input: String): List<BuildPill>? {
    val clean = input.trim().uppercase()
    val sota = Regex("""\.([CD]\d{2})$""").find(clean)?.groupValues?.get(1)
    val b = RomBuild(clean.removeSuffix(sota?.let { ".$it" } ?: "").substringBefore(".PRE"))
    if (!b.isValid) return null
    val d = DecoderData.get(context)
    val regions = d.optJSONObject("regions")
    val channels = d.optJSONObject("channels")
    val s = b.suffix
    val pills = ArrayList<BuildPill>()
    pills += BuildPill(if (b.isHyperOs) "OS${b.numbers.firstOrNull() ?: ""}" else "V${b.numbers.firstOrNull() ?: ""}",
        b.osLabel, if (b.isHyperOs) "HyperOS, Xiaomi's system since late 2023. The first number is the HyperOS version." else "MIUI, Xiaomi's older system. The first number is the MIUI version.", 0)
    pills += BuildPill(b.numbers.drop(1).joinToString("."), "Build ${b.numbers.joinToString(".")}",
        "The build's own number. A higher number is a newer build of the same version.", 0)
    s.getOrNull(0)?.let { l ->
        val a = d.optJSONObject("android_letters")?.optString("$l")?.ifEmpty { null } ?: b.androidVersion?.let { "Android $it" } ?: "Unknown Android letter"
        pills += BuildPill("$l", a, "The first letter after the dot is the Android version this build is based on.", 1)
    }
    b.deviceCode.takeIf { it.isNotEmpty() }?.let { code ->
        val phones = DeviceCodes.load(context)[code]?.phones.orEmpty()
        val who = phones.joinToString("; ") { p -> listOf(p.name, p.codename).filter { it.isNotEmpty() }.joinToString(", ") }
        pills += BuildPill(code, if (who.isNotEmpty()) phones.first().name.substringBefore(" / ") else "Device code",
            "Two letters that name the phone. Every build for one phone has the same pair." + (if (who.isNotEmpty()) " $code is: $who." else " This pair isn't in our list yet."), 2)
    }
    b.regionCode.takeIf { it.isNotEmpty() }?.let { rc ->
        val r = regions?.optJSONArray(rc)
        val name = r?.optString(0) ?: RomBuild.REGION_NAMES[rc] ?: "Unknown region"
        val note = r?.optString(1).orEmpty()
        pills += BuildPill(rc, name, "Which market the build is for. ${note.ifEmpty { "" }}".trim() +
            " ${d.optString("cross_flash")}".trimEnd(), 3)
    }
    s.drop(5).takeIf { it.isNotEmpty() }?.let { ch ->
        val c = channels?.optJSONArray(ch)
        val label = c?.optString(0) ?: when (ch) { "DC", "DX" -> "Beta or development build"; else -> "Special or carrier build" }
        pills += BuildPill(ch, label, c?.optString(1)?.ifEmpty { null } ?: "The last two letters say what kind of build it is.", 4,
            sure = !label.contains("unconfirmed", true))
    }
    sota?.let { e ->
        if (e.startsWith("C")) pills += BuildPill(e, "Background update (reported)", d.optString("sota").ifEmpty { "An extra ending on newer HyperOS builds." } +
            " Not confirmed by Xiaomi.", 5, sure = false)
        else pills += BuildPill(e, "Unknown ending", "We haven't confirmed what endings starting with D mean yet, so we don't guess.", 5, sure = false)
    }
    return pills
}

@OptIn(ExperimentalLayoutApi::class)
@Composable
fun BuildPillsCard(input: String) {
    val context = LocalContext.current
    val pills = remember(input) { buildPills(context, input) } ?: return
    var open by remember(input) { mutableStateOf<Int?>(null) }
    val colors = listOf(Nova.Accent, Nova.Green, Nova.Cyan, Nova.Amber, Nova.Accent2, Nova.Red)
    GlassCard {
        Text("Tap a part to see what it means", color = Nova.TextDim, fontSize = 12.sp)
        Spacer(Modifier.height(8.dp))
        FlowRow(horizontalArrangement = Arrangement.spacedBy(6.dp), verticalArrangement = Arrangement.spacedBy(6.dp)) {
            pills.forEachIndexed { i, p ->
                val c = colors[p.kind % colors.size]
                val on = open == i
                Column(
                    Modifier.clip(RoundedCornerShape(14.dp)).background(if (on) c else c.copy(alpha = 0.16f))
                        .border(1.dp, c, RoundedCornerShape(14.dp)).clickable { open = if (on) null else i }
                        .padding(horizontal = 10.dp, vertical = 6.dp),
                ) {
                    Row {
                        Text(p.text, color = if (on) Color.White else Nova.Text, fontFamily = FontFamily.Monospace, fontWeight = FontWeight.Bold, fontSize = 15.sp)
                        Text(" ?", color = if (on) Color.White else c, fontWeight = FontWeight.Bold, fontSize = 13.sp)
                    }
                    Text(p.label, color = if (on) Color.White else Nova.TextDim, fontSize = 11.sp, maxLines = 1)
                }
            }
        }
        open?.let { i ->
            val p = pills[i]
            Spacer(Modifier.height(10.dp))
            Column(Modifier.fillMaxWidth().clip(RoundedCornerShape(14.dp)).background(Nova.CardHigh).padding(12.dp)) {
                Text("${p.text}: ${p.label}", color = Nova.Text, fontWeight = FontWeight.Bold)
                Text(p.tip, color = Nova.TextDim, fontSize = 13.sp)
                if (!p.sure) Text("Not confirmed by two sources yet.", color = Nova.Amber, fontSize = 12.sp, modifier = Modifier.padding(top = 4.dp))
            }
        }
    }
}
