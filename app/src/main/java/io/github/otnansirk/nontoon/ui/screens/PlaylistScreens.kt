package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.itemsIndexed
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.otnansirk.nontoon.data.Playlist
import io.github.otnansirk.nontoon.data.Playlists
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.ConfirmDialog
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.LibraryVideoRow
import io.github.otnansirk.nontoon.ui.components.MenuAction
import io.github.otnansirk.nontoon.ui.components.NameDialog
import io.github.otnansirk.nontoon.ui.components.SaveDialog
import io.github.otnansirk.nontoon.ui.components.videoCount
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/**
 * One playlist: cover, name, count, Rename / Delete, then its videos in order. Phone = one column; wide screens (HU)
 * keep the header on the left and the videos on the right.
 */
@Composable
fun PlaylistScreen(id: String, onBack: () -> Unit, onOpen: (VideoItem) -> Unit) {
    val lists by Playlists.list.collectAsState()
    val p = lists.firstOrNull { it.id == id }
    LaunchedEffect(p == null) { if (p == null) onBack() }
    if (p == null) return
    var renaming by remember { mutableStateOf(false) }
    var deleting by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf<VideoItem?>(null) }
    LaunchedEffect(id) { if (p.entries.any { it.item.title.isEmpty() }) Playlists.fillDetails() }
    if (renaming) NameDialog("Rename playlist", p.name, "Save", onDismiss = { renaming = false }) { renaming = false; Playlists.rename(id, it) }
    if (deleting) ConfirmDialog("Delete playlist?", "\"${p.name}\" will be removed from this device. The videos stay on the site.", "Delete",
        onDismiss = { deleting = false }) { deleting = false; Playlists.delete(id) }
    saving?.let { SaveDialog(it) { saving = null } }

    val context = androidx.compose.ui.platform.LocalContext.current
    // Tapping a video (or Play all / Shuffle) plays the playlist from there, like the site
    val playFrom: (Int, Boolean) -> Unit = { i, shuffle ->
        io.github.otnansirk.nontoon.player.PlayQueue.start(context, p, i, shuffle)?.let(onOpen)
    }
    val listState = rememberLazyListState()
    val videos: LazyListScope.() -> Unit = {
        if (p.entries.isEmpty()) item(key = "empty") {
            Text("No videos yet. Tap Save under a video to add it here.", fontSize = 13.sp, color = Obsidian.TextMuted, modifier = Modifier.padding(16.dp))
        }
        itemsIndexed(p.entries, key = { _, e -> e.item.url }) { i, e ->
            LibraryVideoRow(e.item, { playFrom(i, false) }, listOf(
                MenuAction("Save to another playlist") { saving = e.item },
                MenuAction("Remove from playlist", danger = true) { Playlists.remove(id, e.item.url) },
            ))
        }
    }

    BoxWithConstraints(Modifier.fillMaxSize()) {
        if (maxWidth >= 720.dp) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.width(360.dp).fillMaxHeight().padding(12.dp).clip(RoundedCornerShape(16.dp)).background(backdrop())
                        .verticalScroll(rememberScrollState())
                ) {
                    IconAction(Icons.Back, "Back", onBack, Modifier.padding(4.dp))
                    Header(p, playFrom, { renaming = true }, { deleting = true })
                }
                LazyColumn(Modifier.weight(1f).fillMaxHeight(), state = listState, contentPadding = PaddingValues(top = 12.dp, bottom = 24.dp, end = 8.dp), content = videos)
            }
        } else {
            val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }
            Column(Modifier.fillMaxSize()) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
                    IconAction(Icons.Back, "Back", onBack)
                    Text(if (scrolled) p.name else "", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text,
                        maxLines = 1, overflow = TextOverflow.Ellipsis, modifier = Modifier.padding(start = 4.dp).weight(1f))
                }
                LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
                    item(key = "header") {
                        Box(Modifier.padding(horizontal = 12.dp).clip(RoundedCornerShape(16.dp)).background(backdrop())) {
                            Header(p, playFrom, { renaming = true }, { deleting = true })
                        }
                    }
                    item(key = "gap") { Box(Modifier.padding(top = 8.dp)) }
                    videos()
                }
            }
        }
    }
}

/** Obsidian panel fading into the background (instead of a blurred, coloured backdrop). */
private fun backdrop() = Brush.verticalGradient(listOf(Obsidian.Track, Obsidian.Panel, Obsidian.Background))

@Composable
private fun Header(p: Playlist, onPlay: (Int, Boolean) -> Unit, onRename: () -> Unit, onDelete: () -> Unit) {
    Column(Modifier.padding(16.dp), verticalArrangement = Arrangement.spacedBy(10.dp)) {
        Box(
            Modifier.fillMaxWidth().widthIn(max = 520.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(12.dp)).background(Obsidian.SubPanel),
            contentAlignment = Alignment.Center
        ) {
            val cover = p.cover
            if (cover != null) AsyncImage(cover, null, contentScale = ContentScale.Crop, modifier = Modifier.fillMaxSize())
            else Icon(Icons.SavePlaylist, null, tint = Obsidian.TextMuted, modifier = Modifier.size(36.dp))
        }
        Text(p.name, fontSize = 24.sp, fontWeight = FontWeight.Bold, color = Obsidian.Text, lineHeight = 28.sp, maxLines = 3, overflow = TextOverflow.Ellipsis)
        Text("Playlist · ${videoCount(p.entries.size)}", fontSize = 12.sp, color = Obsidian.TextMuted)
        Row(horizontalArrangement = Arrangement.spacedBy(10.dp), verticalAlignment = Alignment.CenterVertically) {
            if (p.entries.isNotEmpty()) {
                Row(
                    Modifier.height(48.dp).clip(RoundedCornerShape(24.dp)).background(Obsidian.Selected)
                        .clickable { onPlay(0, false) }.padding(start = 18.dp, end = 22.dp),
                    verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
                ) {
                    Icon(Icons.Play, null, tint = Obsidian.Background, modifier = Modifier.size(20.dp))
                    Text("Play all", fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Background)
                }
                if (p.entries.size > 1) RoundAction(Icons.Shuffle, "Shuffle", { onPlay(0, true) })
            }
            RoundAction(Icons.Pencil, "Rename", onRename)
            RoundAction(Icons.Trash, "Delete playlist", onDelete)
        }
    }
}

/** 48 dp round button on a track-coloured disc. */
@Composable
private fun RoundAction(icon: ImageVector, description: String, onClick: () -> Unit) {
    Box(
        Modifier.size(48.dp).clip(RoundedCornerShape(24.dp)).background(Obsidian.Track.copy(alpha = 0.9f)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) { Icon(icon, description, tint = Obsidian.Text, modifier = Modifier.size(20.dp)) }
}
