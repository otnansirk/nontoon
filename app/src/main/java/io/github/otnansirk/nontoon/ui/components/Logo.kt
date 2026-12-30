package io.github.otnansirk.nontoon.ui.components

import androidx.compose.foundation.Canvas
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.size
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Path
import androidx.compose.ui.graphics.drawscope.Stroke
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/** Nontoon wordmark: a silver ring with a play mark, then the name. */
@Composable
fun NontoonLogo(modifier: Modifier = Modifier) {
    Row(modifier, verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)) {
        // A ring with a play mark (deliberately not a rounded-rectangle play logo)
        Canvas(Modifier.size(26.dp)) {
            val r = size.minDimension / 2
            drawCircle(Obsidian.Selected, radius = r - 1.25.dp.toPx(), style = Stroke(2.5.dp.toPx()))
            val w = size.width; val h = size.height
            drawPath(Path().apply {
                moveTo(w * 0.41f, h * 0.31f); lineTo(w * 0.71f, h * 0.5f); lineTo(w * 0.41f, h * 0.69f); close()
            }, Obsidian.Text)
        }
        Text("Nontoon", fontSize = 19.sp, fontWeight = FontWeight.Bold, color = Obsidian.Text, letterSpacing = (-0.3).sp)
    }
}
