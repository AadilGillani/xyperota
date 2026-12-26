package com.aadil.novaupdater.ui

import androidx.compose.animation.animateColorAsState
import androidx.compose.animation.core.animateDpAsState
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.selection.toggleable
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.SwitchColors
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.shadow
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.semantics.Role
import androidx.compose.ui.unit.dp

/**
 * A HyperOS-style switch: a white circle that is always visible, on a grey track when off and a
 * blue track when on. Takes the same arguments as Material's Switch; [colors] is ignored.
 */
@Composable
fun NovaSwitch(
    checked: Boolean,
    onCheckedChange: ((Boolean) -> Unit)?,
    modifier: Modifier = Modifier,
    enabled: Boolean = true,
    @Suppress("UNUSED_PARAMETER") colors: SwitchColors? = null,
) {
    val offTrack = if (Nova.Light) Color(0xFFE2E2E2) else Color(0xFF3F3F3F)
    val track by animateColorAsState(if (checked) Nova.Accent else offTrack, label = "track")
    val x by animateDpAsState(if (checked) 22.dp else 0.dp, label = "thumb")
    var m = modifier.size(width = 52.dp, height = 30.dp).clip(CircleShape).background(track)
    if (onCheckedChange != null) m = m.toggleable(value = checked, enabled = enabled, role = Role.Switch, onValueChange = onCheckedChange)
    Box(m.alpha(if (enabled) 1f else 0.45f).padding(4.dp), contentAlignment = Alignment.CenterStart) {
        Box(Modifier.offset(x = x).size(22.dp).shadow(2.dp, CircleShape).clip(CircleShape).background(Color.White))
    }
}
