package io.github.otnansirk.nontoon.ui.components

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.DropdownMenu
import androidx.compose.material3.DropdownMenuItem
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import coil3.compose.AsyncImage
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.ui.Format
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/** One entry of a ⋮ menu. */
class MenuAction(val label: String, val danger: Boolean = false, val onClick: () -> Unit)

/** ⋮ button (48 dp target) with a small Obsidian dropdown. */
@Composable
fun OverflowMenu(actions: List<MenuAction>, modifier: Modifier = Modifier, iconSize: Dp = 20.dp) {
    var open by remember { mutableStateOf(false) }
    Box(modifier) {
        Box(
            Modifier.size(44.dp).clip(RoundedCornerShape(22.dp)).clickable { open = true },
            contentAlignment = Alignment.Center
        ) { Icon(Icons.More, "More", tint = Obsidian.Text, modifier = Modifier.size(iconSize)) }
        DropdownMenu(
            expanded = open, onDismissRequest = { open = false },
            shape = RoundedCornerShape(12.dp), containerColor = Obsidian.Track
        ) {
            actions.forEach { a ->
                DropdownMenuItem(
                    text = { Text(a.label, fontSize = 14.sp, color = if (a.danger) Obsidian.Error else Obsidian.Text) },
                    onClick = { open = false; a.onClick() },
                    modifier = Modifier.height(48.dp)
                )
            }
        }
    }
}

/** User-opened yes/no (deleting a playlist, clearing history). */
@Composable
fun ConfirmDialog(title: String, body: String, action: String, onDismiss: () -> Unit, danger: Boolean = true, onConfirm: () -> Unit) {
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Obsidian.Panel).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(10.dp)
        ) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
            Text(body, fontSize = 13.sp, color = Obsidian.TextMuted, lineHeight = 18.sp)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ObsidianTextAction("Cancel", onDismiss)
                Box(
                    Modifier.height(44.dp).clip(RoundedCornerShape(10.dp)).clickable { onConfirm() }.padding(horizontal = 12.dp),
                    contentAlignment = Alignment.Center
                ) { Text(action, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = if (danger) Obsidian.Error else Obsidian.Text) }
            }
        }
    }
}

/**
 * List row in the History and playlist pages: thumbnail left (≈45 %, capped for the HU), up to three title lines,
 * channel, views, and a ⋮ menu on the right.
 */
@Composable
fun LibraryVideoRow(item: VideoItem, onClick: () -> Unit, menu: List<MenuAction>, progress: Float = 0f) {
    val playable = rememberPlayable(item.url)
    val tap = offlineAwareClick(playable, onClick)
    Row(
        Modifier.fillMaxWidth().alpha(if (playable) 1f else 0.4f).prefetchOnTouch(item.url)
            .clip(RoundedCornerShape(10.dp)).clickable(onClick = tap).padding(start = 12.dp, top = 6.dp, bottom = 6.dp),
        horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Thumbnail(item, Modifier.fillMaxWidth(0.45f).widthIn(max = 220.dp), progress)
        Column(Modifier.weight(1f).padding(top = 2.dp), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(
                item.title.ifEmpty { "Loading title…" }, fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text,
                maxLines = 3, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp
            )
            if (item.channel.isNotBlank()) Text(item.channel, fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            val sub = if (!playable) "Not downloaded" else listOfNotNull(
                if (item.isLive) "LIVE" else Format.views(item.viewCount),
                item.uploadedAt?.takeIf { !item.isLive }?.let { Format.ago(it) },
            ).joinToString(" · ")
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1)
        }
        OverflowMenu(menu)
    }
}

/** Library tile: a 16:9 cover with a second "card" peeking above it, so it reads as a collection. */
@Composable
fun StackedTile(cover: String?, modifier: Modifier = Modifier, width: Dp = 150.dp, icon: ImageVector? = null, light: Boolean = false) {
    Box(modifier.width(width)) {
        Box(
            Modifier.padding(horizontal = 10.dp).fillMaxWidth().height(8.dp)
                .clip(RoundedCornerShape(topStart = 8.dp, topEnd = 8.dp)).background(Obsidian.Track)
        )
        Box(
            Modifier.padding(top = 5.dp).fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                .background(if (light) Obsidian.Selected else Obsidian.SubPanel),
            contentAlignment = Alignment.Center
        ) {
            if (cover != null) AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            if (icon != null) Icon(icon, null, tint = if (light) Obsidian.Background else Obsidian.Text, modifier = Modifier.size(26.dp))
        }
    }
}

/** "Playlist · 12 videos" */
fun videoCount(n: Int) = if (n == 1) "1 video" else "$n videos"
