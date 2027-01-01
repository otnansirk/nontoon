package io.github.otnansirk.nontoon.ui.components

import androidx.compose.animation.core.Animatable
import androidx.compose.animation.core.FastOutSlowInEasing
import androidx.compose.animation.core.tween
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.size
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.animation.core.animateFloat
import androidx.compose.runtime.remember
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.geometry.CornerRadius
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.geometry.Rect
import androidx.compose.ui.geometry.Size
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.PathMeasure
import androidx.compose.ui.graphics.StrokeJoin
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.graphics.drawscope.scale
import androidx.compose.ui.graphics.drawscope.translate
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import io.github.otnansirk.nontoon.ui.AppIcon
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlin.math.asin
import kotlin.math.atan2
import kotlin.math.cos
import kotlin.math.sin
import kotlin.math.sqrt

/**
 * Loading screen after the system splash (which shows the chosen icon's logo): the white Nontoon mark without its
 * box, centred, whose infinity ring fills up like a progress bar (red for the red icons, white for the black ones)
 * while pause/play stay put; then a fade out. Once per process start.
 */
@Composable
fun Splash(onDone: () -> Unit) {
    val context = LocalContext.current
    val icon = remember { AppIcon.current(context) }
    val fill = if (icon == AppIcon.RED || icon == AppIcon.RED_OBSIDIAN) Color(0xFFFF1E1E) else Color.White
    val progress = remember { Animatable(0f) }
    val fade = remember { Animatable(1f) }
    LaunchedEffect(Unit) {
        progress.animateTo(1f, tween(1000, easing = FastOutSlowInEasing))
        fade.animateTo(0f, tween(220))
        onDone()
    }
    val ring = remember { infinityPath() }
    val measure = remember { PathMeasure().apply { setPath(ring, false) } }
    val part = remember { Path() }
    Box(Modifier.fillMaxSize().alpha(fade.value).background(Obsidian.Background), contentAlignment = Alignment.Center) {
        Canvas(Modifier.size(width = 120.dp, height = 60.dp)) {
            val k = size.width / W
            scale(k, k, pivot = Offset.Zero) {
                translate(W / 2, H / 2) {
                    drawPath(ring, Color.White.copy(alpha = 0.16f), style = Stroke(STROKE, join = StrokeJoin.Round))
                    part.reset()
                    measure.getSegment(0f, measure.length * progress.value, part, true)
                    drawPath(part, fill, style = Stroke(STROKE, join = StrokeJoin.Round))
                }
                // Pause (left loop) and play (right loop), always white
                drawRoundRect(Color.White, Offset(112f, 106f), Size(27f, 87f), CornerRadius(7f))
                drawRoundRect(Color.White, Offset(160f, 106f), Size(27f, 87f), CornerRadius(7f))
                val play = Path().apply {
                    moveTo(416f, 106f); lineTo(493f, 149.5f); lineTo(416f, 193f); close()
                }
                drawPath(play, Color.White, style = Stroke(10f, join = StrokeJoin.Round))
                drawPath(play, Color.White)
            }
        }
    }
}

/** The loading indicator everywhere in the app: the infinity mark with a piece running round it, endlessly. */
@Composable
fun InfinitySpinner(modifier: Modifier = Modifier, color: Color? = null) {
    val run = androidx.compose.animation.core.rememberInfiniteTransition(label = "spinner")
    val head by run.animateFloat(
        0f, 1f,
        androidx.compose.animation.core.infiniteRepeatable(tween(1100, easing = androidx.compose.animation.core.LinearEasing)),
        label = "head"
    )
    InfinityLoader(progress = 1f, head = head, modifier = modifier, color = color)
}

/**
 * The same mark as a small loader (pull to refresh): [progress] fills the ring while pulling; with [head] (0..1, one
 * lap) a piece of the ring runs round the infinity instead. The caller drives the lap, so it can finish whole laps.
 */
@Composable
fun InfinityLoader(progress: Float, head: Float?, modifier: Modifier = Modifier, color: Color? = null) {
    val context = LocalContext.current
    val icon = remember { AppIcon.current(context) }
    val fill = color ?: if (icon == AppIcon.RED || icon == AppIcon.RED_OBSIDIAN) Color(0xFFFF1E1E) else Color.White
    val ring = remember { infinityPath() }
    val measure = remember { PathMeasure().apply { setPath(ring, false) } }
    val part = remember { Path() }
    val play = remember { Path().apply { moveTo(416f, 106f); lineTo(493f, 149.5f); lineTo(416f, 193f); close() } }
    Canvas(modifier.size(width = 56.dp, height = 28.dp)) {
        val k = size.width / W
        scale(k, k, pivot = Offset.Zero) {
            translate(W / 2, H / 2) {
                drawPath(ring, Color.White.copy(alpha = 0.16f), style = Stroke(STROKE, join = StrokeJoin.Round))
                val len = measure.length
                part.reset()
                if (head != null) {
                    // a third of the ring, wrapping round the end of the path
                    val start = head * len
                    val end = start + len / 3
                    measure.getSegment(start, minOf(end, len), part, true)
                    if (end > len) measure.getSegment(0f, end - len, part, true)
                } else measure.getSegment(0f, len * progress.coerceIn(0f, 1f), part, true)
                drawPath(part, fill, style = Stroke(STROKE, join = StrokeJoin.Round))
            }
            drawRoundRect(Color.White, Offset(112f, 106f), Size(27f, 87f), CornerRadius(7f))
            drawRoundRect(Color.White, Offset(160f, 106f), Size(27f, 87f), CornerRadius(7f))
            drawPath(play, Color.White, style = Stroke(10f, join = StrokeJoin.Round))
            drawPath(play, Color.White)
        }
    }
}

// The mark in its own units (measured from the icon artwork): 597 x 299, loops at x = ±149 from the middle,
// ring centre-line radius 124.5, ring 50 thick.
private const val W = 597f
private const val H = 299f
private const val STROKE = 50f

/**
 * The mark's ring as one stroke, as in the artwork (only one diagonal in the middle): from the top of the crossing
 * anticlockwise round the left loop, along the diagonal up into the right loop, clockwise round it, ending at the
 * bottom of the crossing. So the fill runs left to right.
 */
private fun infinityPath(): Path {
    val c = 149f; val r = 124.5f
    val th = asin(r / c)
    val l = sqrt(c * c - r * r)
    val px = l * cos(th); val py = l * sin(th)
    fun deg(y: Float, x: Float) = Math.toDegrees(atan2(y, x).toDouble()).toFloat()
    val a1 = deg(-py, px - c)   // right loop, upper tangent point (start of its arc)
    val b1 = deg(-py, -px + c)  // left loop, upper tangent point (start of the stroke)
    return Path().apply {
        moveTo(-px, -py)
        arcTo(Rect(Offset(-c, 0f), r), b1, -(360f + 2 * b1), false) // anticlockwise round the left loop
        lineTo(px, -py)                                             // the diagonal
        arcTo(Rect(Offset(c, 0f), r), a1, -2 * a1, false)           // clockwise round the right loop
    }
}
