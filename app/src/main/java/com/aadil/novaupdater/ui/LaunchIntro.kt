package com.aadil.novaupdater.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.offset
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.scale
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.delay

/**
 * XyperOTA's own launch intro: the letters rise into place one after another, "OTA" in a blue gradient,
 * then the screen fades into the app. About 1.3 seconds; a tap skips it. Turned off in Settings › Appearance.
 */
@Composable
fun LaunchIntro(onDone: () -> Unit) {
    val word = "XyperOTA"
    val letters = remember { word.map { Animatable(0f) } }
    val fade = remember { Animatable(1f) }
    val glow = remember { Animatable(0.6f) }
    LaunchedEffect(Unit) {
        coroutineScope {
            val g = async { glow.animateTo(1f, tween(900, easing = FastOutSlowInEasing)) }
            letters.mapIndexed { i, a -> async { delay(45L * i); a.animateTo(1f, tween(420, easing = FastOutSlowInEasing)) } }.awaitAll()
            g.await()
        }
        delay(260)
        fade.animateTo(0f, tween(240))
        onDone()
    }
    val accent = Nova.Accent
    Box(
        Modifier.fillMaxSize().alpha(fade.value).background(Nova.BgTop)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() },
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.fillMaxSize().scale(glow.value).alpha(0.9f).background(
            Brush.radialGradient(listOf(accent.copy(alpha = if (Nova.Light) 0.18f else 0.30f), Color.Transparent)),
        ))
        Row {
            word.forEachIndexed { i, c ->
                val t = letters[i].value
                val blue = i >= 5
                Text(
                    "$c",
                    style = if (blue) TextStyle(
                        brush = Brush.linearGradient(listOf(accent, Color(0xFF7FB2FF))),
                        fontSize = 46.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp,
                    ) else TextStyle(color = Nova.Text, fontSize = 46.sp, fontWeight = FontWeight.SemiBold, letterSpacing = (-0.5).sp),
                    modifier = Modifier.offset(y = (28 * (1 - t)).dp).alpha(t),
                )
            }
        }
    }
}
