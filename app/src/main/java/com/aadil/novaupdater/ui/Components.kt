package com.aadil.novaupdater.ui

import androidx.compose.animation.core.LinearEasing
import androidx.compose.animation.core.RepeatMode
import androidx.compose.animation.core.animateFloat
import androidx.compose.animation.core.infiniteRepeatable
import androidx.compose.animation.core.rememberInfiniteTransition
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.ColumnScope
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.Spacer
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material.icons.Icons
import androidx.compose.material.icons.filled.Android
import androidx.compose.material3.Icon
import androidx.compose.material3.MaterialTheme
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.produceState
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.draw.rotate
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.ImageBitmap
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.graphics.asImageBitmap
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.core.graphics.drawable.toBitmap
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext

@Composable
fun GlassCard(
    modifier: Modifier = Modifier,
    brush: Brush? = null,
    padding: PaddingValues = PaddingValues(18.dp),
    onClick: (() -> Unit)? = null,
    content: @Composable ColumnScope.() -> Unit,
) {
    // HyperOS: white (or dark grey) rounded cards with no outline. Turbo: glassy cards with an outline.
    val hyper = Nova.Hyper
    val shape = RoundedCornerShape(if (hyper) 20.dp else 26.dp)
    var m = modifier
        .fillMaxWidth()
        .clip(shape)
    m = if (brush != null) m.background(brush) else m.background(Nova.Card)
    if (!hyper) m = m.border(1.dp, Nova.Stroke, shape)
    if (onClick != null) m = m.clickable(onClick = onClick)
    Column(m.padding(padding), content = content)
}

@Composable
fun SectionHeader(title: String, count: Int? = null, color: Color = Nova.Accent) {
    if (Nova.Hyper) {
        // HyperOS: a small grey group title above the card.
        Row(Modifier.fillMaxWidth().padding(top = 22.dp, bottom = 8.dp, start = 12.dp), verticalAlignment = Alignment.CenterVertically) {
            Text(title, color = Nova.TextDim, fontSize = 13.sp, fontWeight = FontWeight.Medium)
            if (count != null) Text("  $count", color = Nova.TextFaint, fontSize = 13.sp)
        }
        return
    }
    Row(
        Modifier
            .fillMaxWidth()
            .padding(top = 22.dp, bottom = 10.dp, start = 4.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        Box(
            Modifier
                .width(4.dp)
                .height(20.dp)
                .clip(RoundedCornerShape(2.dp))
                .background(color),
        )
        Spacer(Modifier.width(10.dp))
        Text(title, color = Nova.TextDim, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, letterSpacing = 0.8.sp)
        if (count != null) {
            Spacer(Modifier.width(10.dp))
            Box(
                Modifier
                    .clip(CircleShape)
                    .background(color.copy(alpha = 0.18f))
                    .padding(horizontal = 10.dp, vertical = 2.dp),
            ) { Text("$count", color = color, fontWeight = FontWeight.Bold, fontSize = 13.sp) }
        }
    }
}

@Composable
fun GradientButton(
    text: String,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    enabled: Boolean = true,
    brush: Brush = Nova.accentGradient,
    height: Dp = 56.dp,
    onClick: () -> Unit,
) {
    val shape = RoundedCornerShape(if (Nova.Hyper) 16.dp else height / 2)
    Row(
        modifier
            .height(if (Nova.Hyper) maxOf(height, 52.dp) else height)
            .clip(shape)
            .background(if (enabled) brush else Brush.horizontalGradient(listOf(Nova.CardHigh, Nova.CardHigh)))
            .clickable(enabled = enabled, onClick = onClick)
            .padding(horizontal = 22.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Color.White, modifier = Modifier.size(20.dp))
            Spacer(Modifier.width(10.dp))
        }
        Text(
            text, color = if (enabled) Color.White else Nova.TextFaint, fontWeight = FontWeight.Bold, fontSize = 16.sp,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
        )
    }
}

@Composable
fun OutlineButton(text: String, modifier: Modifier = Modifier, icon: ImageVector? = null, onClick: () -> Unit) {
    val shape = RoundedCornerShape(50)
    Row(
        modifier
            .height(48.dp)
            .clip(shape)
            .then(if (Nova.Hyper) Modifier else Modifier.border(1.dp, Nova.Stroke, shape))
            .background(Nova.CardHigh)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.Center,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = Nova.Accent, modifier = Modifier.size(18.dp))
            Spacer(Modifier.width(8.dp))
        }
        Text(text, color = Nova.Text, fontWeight = FontWeight.SemiBold, fontSize = 14.sp, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

@Composable
fun PillButton(text: String, onClick: () -> Unit) {
    Box(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(Nova.accentGradient)
            .clickable(onClick = onClick)
            .padding(horizontal = 18.dp, vertical = 9.dp),
    ) { Text(text, color = Color.White, fontWeight = FontWeight.Bold, fontSize = 14.sp) }
}

@Composable
fun StatusChip(text: String, color: Color, icon: ImageVector? = null) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(color.copy(alpha = if (Nova.Hyper) 0.12f else 0.16f))
            .then(if (Nova.Hyper) Modifier else Modifier.border(1.dp, color.copy(alpha = 0.35f), RoundedCornerShape(50)))
            .padding(horizontal = 12.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        if (icon != null) {
            Icon(icon, null, tint = color, modifier = Modifier.size(14.dp))
            Spacer(Modifier.width(6.dp))
        }
        Text(text, color = color, fontSize = 13.sp, fontWeight = FontWeight.SemiBold, maxLines = 1, softWrap = false)
    }
}

@Composable
fun <T> SegmentedToggle(options: List<T>, selected: T, label: (T) -> String, onSelect: (T) -> Unit) {
    Row(
        Modifier
            .clip(RoundedCornerShape(50))
            .background(if (Nova.Hyper) Nova.CardHigh else Nova.Card)
            .then(if (Nova.Hyper) Modifier else Modifier.border(1.dp, Nova.Stroke, RoundedCornerShape(50)))
            .padding(4.dp),
    ) {
        options.forEach { o ->
            val on = o == selected
            Box(
                Modifier
                    .clip(RoundedCornerShape(50))
                    .background(if (on) (if (Nova.Hyper) Nova.Card else Nova.CardHigh) else Color.Transparent)
                    .clickable { onSelect(o) }
                    .padding(horizontal = 16.dp, vertical = 8.dp),
            ) {
                Text(
                    label(o),
                    color = if (on) Nova.Text else Nova.TextDim,
                    fontWeight = if (on) FontWeight.Bold else FontWeight.Medium,
                    fontSize = 14.sp,
                )
            }
        }
    }
}

@Composable
fun InfoRow(label: String, value: String, valueColor: Color = Nova.Text) {
    Row(
        Modifier
            .fillMaxWidth()
            .padding(vertical = 7.dp),
        verticalAlignment = Alignment.CenterVertically,
    ) {
        // The label keeps its own width (up to 45% of the row) and the value takes the rest, so a long value
        // can never squeeze the label down to one letter per line.
        Text(label, color = Nova.TextDim, fontSize = 14.sp, modifier = Modifier.fillMaxWidth(0.45f).padding(end = 12.dp))
        Text(
            value, color = valueColor, fontSize = 14.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 2, overflow = TextOverflow.Ellipsis, textAlign = androidx.compose.ui.text.style.TextAlign.End,
            modifier = Modifier.weight(1f),
        )
    }
}

/** The installed app's own icon, loaded from the phone. */
@Composable
fun AppIcon(packageName: String, size: Dp = 52.dp) {
    val context = LocalContext.current
    val bitmap by produceState<ImageBitmap?>(null, packageName) {
        value = withContext(Dispatchers.IO) {
            runCatching {
                context.packageManager.getApplicationIcon(packageName).toBitmap(144, 144).asImageBitmap()
            }.getOrNull()
        }
    }
    Box(
        Modifier
            .size(size)
            .clip(RoundedCornerShape(size / 3.6f))
            .background(Nova.CardHigh),
        contentAlignment = Alignment.Center,
    ) {
        val b = bitmap
        if (b != null) {
            Image(b, null, Modifier.fillMaxSize())
        } else {
            Icon(Icons.Filled.Android, null, tint = Nova.TextFaint, modifier = Modifier.size(size / 2))
        }
    }
}

/** Rotating dual ring used as the "scanning" visual on the hero cards. */
@Composable
fun ScanRing(size: Dp, active: Boolean, color: Color = Nova.Accent, content: @Composable () -> Unit = {}) {
    val t = rememberInfiniteTransition(label = "ring")
    val angle by t.animateFloat(
        0f, 360f,
        infiniteRepeatable(tween(if (active) 1400 else 9000, easing = LinearEasing)),
        label = "angle",
    )
    val cyan = Nova.Cyan
    val pulse by t.animateFloat(
        0.55f, 1f,
        infiniteRepeatable(tween(1600), RepeatMode.Reverse),
        label = "pulse",
    )
    Box(Modifier.size(size), contentAlignment = Alignment.Center) {
        Canvas(
            Modifier
                .fillMaxSize()
                .rotate(angle),
        ) {
            val w = this.size.minDimension
            val stroke = w * 0.06f
            drawCircle(color.copy(alpha = 0.12f), radius = w / 2 - stroke, style = Stroke(stroke))
            drawArc(
                brush = Brush.sweepGradient(listOf(Color.Transparent, color, cyan)),
                startAngle = 0f, sweepAngle = 270f, useCenter = false,
                topLeft = Offset(stroke, stroke),
                size = androidx.compose.ui.geometry.Size(w - stroke * 2, w - stroke * 2),
                style = Stroke(stroke, cap = StrokeCap.Round),
            )
        }
        Box(
            Modifier
                .size(size * 0.62f)
                .clip(CircleShape)
                .background(color.copy(alpha = 0.14f * pulse)),
            contentAlignment = Alignment.Center,
        ) { content() }
    }
}

@Composable
fun VersionLine(old: String, new: String) {
    Row(verticalAlignment = Alignment.CenterVertically) {
        Text(
            old,
            color = Nova.TextFaint,
            fontSize = 13.sp,
            style = MaterialTheme.typography.bodyMedium.copy(
                textDecoration = androidx.compose.ui.text.style.TextDecoration.LineThrough,
            ),
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
        Text("  →  ", color = Nova.Accent, fontSize = 13.sp)
        Text(
            new, color = Nova.Accent, fontSize = 13.sp, fontWeight = FontWeight.SemiBold,
            maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.weight(1f, fill = false),
        )
    }
}
