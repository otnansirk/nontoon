package io.github.otnansirk.nontoon.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.Image
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.res.painterResource
import androidx.compose.ui.unit.dp
import io.github.otnansirk.nontoon.ui.AppIcon
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.launch

/**
 * Cold-start splash: the chosen app icon's logo in the middle and a thin loading bar under it that fills, then the
 * whole thing fades out (~1.2 s). Shown once per app start, over the first screen (which loads meanwhile).
 */
@Composable
fun Splash(onDone: () -> Unit) {
    val context = LocalContext.current
    val icon = remember { AppIcon.current(context) }
    val bar = if (icon == AppIcon.RED || icon == AppIcon.RED_OBSIDIAN) Color(0xFFE53935) else Obsidian.Selected
    val progress = remember { Animatable(0f) }
    val logoIn = remember { Animatable(0.92f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        launch { logoIn.animateTo(1f, tween(450, easing = FastOutSlowInEasing)) }
        progress.animateTo(1f, tween(950, easing = FastOutSlowInEasing))
        fade.animateTo(0f, tween(220))
        onDone()
    }
    Box(Modifier.fillMaxSize().alpha(fade.value).background(Obsidian.Background), contentAlignment = Alignment.Center) {
        Column(horizontalAlignment = Alignment.CenterHorizontally, verticalArrangement = Arrangement.spacedBy(28.dp)) {
            Image(
                painterResource(icon.logo), contentDescription = "Nontoon",
                modifier = Modifier.width(120.dp * logoIn.value)
            )
            Canvas(Modifier.size(width = 120.dp, height = 3.dp)) {
                val r = CornerRadius(size.height / 2)
                drawRoundRect(Obsidian.Track, cornerRadius = r)
                drawRoundRect(bar, size = Size(size.width * progress.value, size.height), cornerRadius = r)
            }
        }
    }
}
