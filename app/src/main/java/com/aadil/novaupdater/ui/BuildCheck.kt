package com.aadil.novaupdater.ui

import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.AlertDialog
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.OutlinedTextField
import androidx.compose.material3.OutlinedTextFieldDefaults
import androidx.compose.material3.Text
import androidx.compose.material3.TextButton
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontFamily
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.KeyboardType
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.res.stringResource
import com.aadil.novaupdater.R
import com.aadil.novaupdater.data.BuildLookup
import com.aadil.novaupdater.data.MainViewModel

/**
 * "Check this build": does a given HyperOS/MIUI build exist for a phone?
 * Looks only at the phone's published build list; it never asks Xiaomi's servers.
 */
@Composable
fun BuildCheckDialog(vm: MainViewModel, onDismiss: () -> Unit) {
    val d = vm.device
    var codename by remember { mutableStateOf(d.firmwareCodename) }
    var version by remember { mutableStateOf(d.romBuild.numbers.joinToString(".")) }
    // Filtering to the installed Android by default hides OS upgrades on the same branch.
    var android by remember { mutableStateOf("") }
    var region by remember { mutableStateOf(d.romBuild.regionCode) }
    val state by vm.buildCheck.collectAsState()
    val valid = BuildLookup.create(codename, version, android, region) != null
    val context = LocalContext.current

    AlertDialog(
        onDismissRequest = { vm.clearBuildCheck(); onDismiss() },
        containerColor = Nova.BgBottom,
        title = { Text("Check a build", color = Nova.Text) },
        text = {
            Column(
                Modifier
                    .heightIn(max = 560.dp)
                    .verticalScroll(rememberScrollState()),
            ) {
                Field("Device codename", codename) { vm.clearBuildCheck(); codename = it.take(80) }
                Field("System version (e.g. 3.0.305.0)", version) { vm.clearBuildCheck(); version = it.take(64) }
                Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                    Column(Modifier.weight(1f)) { Field(stringResource(R.string.fw_android_optional), android, KeyboardType.Number) { vm.clearBuildCheck(); android = it } }
                    Column(Modifier.weight(1f)) { Field("Region code", region) { vm.clearBuildCheck(); region = it.uppercase() } }
                }
                Text(
                    "Region codes: MI Global, EU EEA, IN India, CN China, RU Russia, ID Indonesia, TR Turkey, TW Taiwan, JP Japan.",
                    color = Nova.TextFaint, fontSize = 11.sp,
                )
                Spacer(Modifier.height(12.dp))
                val (loading, result) = state
                when {
                    loading -> Row(verticalAlignment = Alignment.CenterVertically) {
                        CircularProgressIndicator(Modifier.size(18.dp), color = Nova.Accent, strokeWidth = 2.dp)
                        Spacer(Modifier.width(10.dp))
                        Text("Checking the published build list…", color = Nova.TextDim)
                    }
                    !valid -> WarningBox(stringResource(R.string.fw_query_hint), Nova.Amber)
                    result == null -> {}
                    result.isFailure -> WarningBox(
                        "Couldn't read the build list for \"$codename\". Check the codename and your connection.",
                        Nova.Amber,
                    )
                    !result.getOrThrow().deviceScoped -> WarningBox(
                        stringResource(R.string.fw_device_missing, codename), Nova.Amber,
                    )
                    else -> {
                        val r = result.getOrThrow()
                        if (r.matches.isNotEmpty()) {
                            Text("Yes, this build is listed", color = Nova.Green, fontWeight = FontWeight.Bold)
                            r.matches.forEach {
                                Text(
                                    "${it.raw}  ·  ${it.regionName}" + (if (it.isStable) "" else "  ·  beta"),
                                    color = Nova.Text, fontFamily = Nova.Mono, fontSize = 13.sp,
                                )
                            }
                        } else {
                            Text(stringResource(R.string.fw_no_match), color = Nova.Amber, fontWeight = FontWeight.Bold)
                            Text(
                                "No published build matches that version, Android and region. It may not be out yet, " +
                                    "or it hasn't been added to the list.",
                                color = Nova.TextDim, fontSize = 13.sp,
                            )
                        }
                        Spacer(Modifier.height(8.dp))
                        r.newestInBranch?.let {
                            InfoRow("Newest stable in this branch", it.raw)
                        }
                        InfoRow("Builds listed for this phone", r.totalBuilds.toString())
                        Spacer(Modifier.height(8.dp))
                        r.matches.singleOrNull()?.let { match ->
                            OutlineButton("Open on xyperota.com", Modifier.fillMaxWidth()) {
                                openSite(context, vm, com.aadil.novaupdater.tools.Site.url(context, "build", "build" to match.raw))
                            }
                        }
                    }
                }
                Spacer(Modifier.height(8.dp))
                Text(
                    "Source: MobileOS Updates, a fan-made site. XyperOTA doesn't contact Xiaomi's servers.",
                    color = Nova.TextFaint, fontSize = 11.sp,
                )
            }
        },
        confirmButton = {
            TextButton(
                onClick = { vm.checkBuild(codename, version, android.trim().toIntOrNull(), region) },
                enabled = valid && !state.first,
            ) { Text("Check", fontWeight = FontWeight.Bold) }
        },
        dismissButton = { TextButton(onClick = { vm.clearBuildCheck(); onDismiss() }) { Text("Close") } },
    )
}

@Composable
private fun Field(label: String, value: String, type: KeyboardType = KeyboardType.Text, onChange: (String) -> Unit) {
    OutlinedTextField(
        value = value,
        onValueChange = onChange,
        label = { Text(label, fontSize = 12.sp) },
        singleLine = true,
        keyboardOptions = KeyboardOptions(keyboardType = type),
        modifier = Modifier
            .fillMaxWidth()
            .heightIn(min = 64.dp),
        colors = OutlinedTextFieldDefaults.colors(
            focusedTextColor = Nova.Text, unfocusedTextColor = Nova.Text,
            focusedBorderColor = Nova.Accent, unfocusedBorderColor = Nova.Stroke,
            focusedLabelColor = Nova.Accent, unfocusedLabelColor = Nova.TextDim,
        ),
    )
    Spacer(Modifier.height(6.dp))
}
