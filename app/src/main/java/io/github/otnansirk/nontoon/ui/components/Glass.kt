package io.github.otnansirk.nontoon.ui.components

import androidx.compose.foundation.ExperimentalFoundationApi
import androidx.compose.foundation.background
import androidx.compose.foundation.border
import androidx.compose.foundation.combinedClickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/**
 * Frosted "glass" pill (owner's choice for the Home feed shortcuts): translucent white fill with a light top
 * highlight and a faint specular rim, fully rounded. Selected = bright frosted fill with dark text.
 * No real backdrop blur (not available without an extra library); the translucency over the scrolling grid
 * gives the effect.
 */
@OptIn(ExperimentalFoundationApi::class)
@Composable
fun GlassPill(
    label: String?,
    selected: Boolean,
    onClick: () -> Unit,
    modifier: Modifier = Modifier,
    icon: ImageVector? = null,
    onLongClick: (() -> Unit)? = null,
    trailing: ImageVector? = null,
) {
    val fill = if (selected) Brush.verticalGradient(listOf(Color(0xF2ECEFF4), Color(0xD9B8C0CC)))
    else Brush.verticalGradient(listOf(Color(0x33FFFFFF), Color(0x14FFFFFF)))
    val rim = Brush.verticalGradient(listOf(Color(if (selected) 0x99FFFFFF else 0x52FFFFFF), Color(0x0AFFFFFF)))
    val fg = if (selected) Obsidian.Background else Obsidian.Text
    Row(
        modifier
            .height(44.dp)
            .widthIn(min = 44.dp)
            .clip(CircleShape)
            .background(Color(0x99121620)) // dark base so the pill stays readable over bright thumbnails
            .background(fill)
            .border(0.8.dp, rim, CircleShape)
            .combinedClickable(onClick = onClick, onLongClick = onLongClick)
            .padding(horizontal = if (label == null) 0.dp else 18.dp),
        horizontalArrangement = Arrangement.spacedBy(6.dp, Alignment.CenterHorizontally),
        verticalAlignment = Alignment.CenterVertically
    ) {
        if (icon != null) Box(Modifier.size(if (label == null) 44.dp else 20.dp), contentAlignment = Alignment.Center) {
            Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        }
        if (label != null) Text(label, fontSize = 14.sp, fontWeight = if (selected) FontWeight.SemiBold else FontWeight.Medium, color = fg)
        if (trailing != null) Icon(trailing, null, tint = fg, modifier = Modifier.size(16.dp))
    }
}
