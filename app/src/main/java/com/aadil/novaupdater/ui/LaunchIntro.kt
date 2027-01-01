package com.aadil.novaupdater.ui

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.padding
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.unit.dp
import kotlinx.coroutines.delay

/** Reuse the same artwork on launch and Home. A tap skips the intro. */
@Composable
fun LaunchIntro(onDone: () -> Unit) {
    val arrival = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        arrival.animateTo(1f, tween(430, easing = FastOutSlowInEasing))
        delay(440)
        fade.animateTo(0f, tween(210))
        onDone()
    }
    Box(
        Modifier.fillMaxSize().alpha(fade.value).background(Nova.BgTop)
            .clickable(interactionSource = remember { MutableInteractionSource() }, indication = null) { onDone() }
            .padding(28.dp),
        contentAlignment = Alignment.Center,
    ) {
        Box(Modifier.graphicsLayer {
            translationY = (1f - arrival.value) * 12.dp.toPx()
            alpha = arrival.value
        }) { Wordmark(48) }
    }
}
