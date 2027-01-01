package com.aadil.novaupdater.ui

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.*
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.rounded.Menu
import androidx.compose.material3.*
import androidx.compose.runtime.*
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.platform.LocalConfiguration
import androidx.compose.ui.platform.LocalDensity
import androidx.compose.ui.res.stringResource
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.*
import androidx.compose.ui.window.Dialog
import androidx.compose.ui.window.DialogProperties

internal val LocalEasyReading = staticCompositionLocalOf { false }

@Composable
internal fun ReadingLayout(easy: Boolean, content: @Composable () -> Unit) {
    val current = LocalDensity.current
    val density = if (easy && current.fontScale < 1.25f) Density(current.density, 1.25f) else current
    CompositionLocalProvider(LocalDensity provides density, LocalEasyReading provides easy, content = content)
}

@Composable
internal fun roomyText() = LocalEasyReading.current || LocalDensity.current.fontScale >= 1.15f ||
    LocalConfiguration.current.screenWidthDp < 360

@Composable
internal fun ReadableNav(selected: Tab, badge: Int, onSelect: (Tab) -> Unit) {
    var open by remember { mutableStateOf(false) }
    Row(Modifier.fillMaxWidth().background(Nova.Card).navigationBarsPadding()
        .clickable(role = Role.Button) { open = true }.heightIn(min = 64.dp)
        .padding(horizontal = 16.dp, vertical = 10.dp), verticalAlignment = Alignment.CenterVertically) {
        Icon(selected.selectedIcon, null, tint = Nova.Accent)
        Spacer(Modifier.width(10.dp))
        Text(stringResource(selected.labelRes), Modifier.weight(1f), color = Nova.Text, fontWeight = FontWeight.Bold)
        Spacer(Modifier.width(8.dp))
        Icon(Icons.Rounded.Menu, null, tint = Nova.Text)
        Text("Menu", Modifier.padding(start = 6.dp), color = Nova.Text, fontSize = 14.sp)
    }
    if (open) Dialog(onDismissRequest = { open = false }, properties = DialogProperties(usePlatformDefaultWidth = false)) {
        Surface(modifier = Modifier.padding(16.dp).widthIn(max = 440.dp), color = Nova.Card,
            shape = androidx.compose.foundation.shape.RoundedCornerShape(24.dp)) {
            Column(Modifier.verticalScroll(rememberScrollState()).padding(10.dp)) {
                visibleTabs().forEach { tab ->
                    Row(Modifier.fillMaxWidth().clickable(role = Role.Button) { open = false; onSelect(tab) }
                        .heightIn(min = 60.dp).padding(12.dp), verticalAlignment = Alignment.CenterVertically) {
                        Icon(if (tab == selected) tab.selectedIcon else tab.icon, null, tint = Nova.Accent)
                        Spacer(Modifier.width(12.dp))
                        Text(stringResource(tab.labelRes), Modifier.weight(1f), color = Nova.Text,
                            fontWeight = if (tab == selected) FontWeight.Bold else FontWeight.Normal)
                        if (tab == Tab.SYSTEM && badge > 0) Text("$badge", color = Nova.TextDim)
                    }
                }
                TextButton({ open = false }, Modifier.fillMaxWidth()) { Text("Close menu", color = Nova.Text) }
            }
        }
    }
}

@Composable
internal fun ReadingPair(label: String, value: String, modifier: Modifier = Modifier,
                         valueColor: androidx.compose.ui.graphics.Color = Nova.Text) {
    BoxWithConstraints(modifier.fillMaxWidth()) {
        val stacked = roomyText() || maxWidth < 285.dp || label.length + value.length > 34 ||
            (maxWidth < 380.dp && value.length > 16)
        if (stacked) {
            Column(verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(label, color = Nova.TextDim, fontSize = 13.sp)
                Text(value, color = valueColor, fontSize = 15.sp, fontWeight = FontWeight.SemiBold)
            }
        } else {
            Row(verticalAlignment = Alignment.CenterVertically) {
                Text(label, Modifier.weight(0.43f).padding(end = 10.dp), color = Nova.TextDim, fontSize = 14.sp)
                Text(value, Modifier.weight(0.57f), color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
                    textAlign = androidx.compose.ui.text.style.TextAlign.End)
            }
        }
    }
}
