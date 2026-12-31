package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.draw.clip
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.data.Playlist
import io.github.otnansirk.nontoon.data.Playlists
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.download.DlState
import io.github.otnansirk.nontoon.download.Downloads
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.ConfirmDialog
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.MenuAction
import io.github.otnansirk.nontoon.ui.components.NameDialog
import io.github.otnansirk.nontoon.ui.components.OverflowMenu
import io.github.otnansirk.nontoon.ui.components.SaveDialog
import io.github.otnansirk.nontoon.ui.components.StackedTile
import io.github.otnansirk.nontoon.ui.components.Thumbnail
import io.github.otnansirk.nontoon.ui.components.offlineAwareClick
import io.github.otnansirk.nontoon.ui.components.rememberPlayable
import io.github.otnansirk.nontoon.ui.components.videoCount
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.launch

/**
 * The "You" page (no account): History as a sideways row, Library (playlists), then Downloads. Search and the gear
 * (Settings) sit top-right.
 */
@Composable
fun YouScreen(
    history: HistoryStore,
    onBack: () -> Unit,
    onSearch: () -> Unit,
    onSettings: () -> Unit,
    onHistory: () -> Unit,
    onDownloads: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onOpenPlaylist: (Playlist) -> Unit,
) {
    val watched by history.watched.collectAsState()
    val lists by Playlists.list.collectAsState()
    val downloads by Downloads.list.collectAsState()
    val scope = rememberCoroutineScope()
    var naming by remember { mutableStateOf(false) }
    var renaming by remember { mutableStateOf<Playlist?>(null) }
    var deleting by remember { mutableStateOf<Playlist?>(null) }
    var saving by remember { mutableStateOf<VideoItem?>(null) }

    if (naming) NameDialog("New playlist", "", "Create", onDismiss = { naming = false }) { naming = false; Playlists.create(it) }
    renaming?.let { p -> NameDialog("Rename playlist", p.name, "Save", onDismiss = { renaming = null }) { renaming = null; Playlists.rename(p.id, it) } }
    deleting?.let { p ->
        ConfirmDialog("Delete playlist?", "\"${p.name}\" will be removed from this device. The videos stay on the site.", "Delete",
            onDismiss = { deleting = null }) { deleting = null; Playlists.delete(p.id) }
    }
    saving?.let { SaveDialog(it) { saving = null } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onBack)
            Box(Modifier.weight(1f))
            IconAction(Icons.Search, "Search", onSearch)
            IconAction(Icons.Gear, "Settings", onSettings)
        }
        LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "h") { SectionHeader("History", onClick = onHistory) }
            item(key = "hrow") {
                if (watched.isEmpty()) {
                    Text("Videos you watch appear here", fontSize = 13.sp, color = Obsidian.TextMuted, modifier = Modifier.padding(horizontal = 16.dp, vertical = 8.dp))
                } else LazyRow(contentPadding = PaddingValues(horizontal = 10.dp), horizontalArrangement = Arrangement.spacedBy(4.dp)) {
                    items(watched.take(20), key = { it.item.url }) { e ->
                        val progress = if (e.item.durationSec > 0) e.positionMs / 1000f / e.item.durationSec else 0f
                        HistoryCard(e.item, progress, { onOpen(e.item) }, listOf(
                            MenuAction("Save to playlist") { saving = e.item },
                            MenuAction("Remove from history") { scope.launch { history.removeWatched(e.item.url) } },
                        ))
                    }
                }
            }
            item(key = "l") {
                Row(Modifier.fillMaxWidth().padding(top = 18.dp, end = 8.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("Library", fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text,
                        modifier = Modifier.padding(start = 16.dp).weight(1f))
                    IconAction(Icons.Plus, "New playlist", { naming = true })
                }
            }
            items(lists, key = { it.id }) { p ->
                LibraryRow(p.cover, null, p.name, "Playlist · ${videoCount(p.entries.size)}", { onOpenPlaylist(p) }, listOf(
                    MenuAction("Rename") { renaming = p },
                    MenuAction("Delete playlist", danger = true) { deleting = p },
                ))
            }
            item(key = "d") {
                val done = downloads.count { it.state == DlState.DONE }
                val active = downloads.size - done
                val sub = listOfNotNull(videoCount(done), if (active > 0) "$active in progress" else null).joinToString(" · ")
                LibraryRow(null, Icons.Download, "Downloads", sub, onDownloads, null, light = true)
            }
        }
    }
}

@Composable
private fun SectionHeader(title: String, onClick: () -> Unit) {
    Row(
        Modifier.padding(start = 6.dp, top = 6.dp).heightIn(min = 48.dp).clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(title, fontSize = 20.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
        Icon(Icons.ChevronRight, null, tint = Obsidian.TextMuted, modifier = Modifier.padding(start = 2.dp).size(20.dp))
    }
}

/** Small card in the History row: thumbnail with watch progress, two title lines, channel, ⋮. */
@Composable
private fun HistoryCard(item: VideoItem, progress: Float, onClick: () -> Unit, menu: List<MenuAction>) {
    val playable = rememberPlayable(item.url)
    val tap = offlineAwareClick(playable, onClick)
    Column(
        Modifier.width(172.dp).alpha(if (playable) 1f else 0.4f).clip(RoundedCornerShape(10.dp)).clickable(onClick = tap).padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Thumbnail(item, Modifier.fillMaxWidth(), progress)
        Row {
            Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(2.dp)) {
                Text(item.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, maxLines = 2,
                    overflow = TextOverflow.Ellipsis, lineHeight = 17.sp)
                Text(if (playable) item.channel else "Not downloaded", fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
            }
            OverflowMenu(menu, Modifier.padding(start = 0.dp), iconSize = 18.dp)
        }
    }
}

/** Library row: stacked tile, title, subtitle, ⋮ (none for Downloads). */
@Composable
private fun LibraryRow(cover: String?, icon: androidx.compose.ui.graphics.vector.ImageVector?, title: String, sub: String,
                       onClick: () -> Unit, menu: List<MenuAction>?, light: Boolean = false) {
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp)).clickable(onClick = onClick).padding(start = 16.dp, end = 4.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(16.dp)
    ) {
        StackedTile(cover, icon = icon, light = light)
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(3.dp)) {
            Text(title, fontSize = 16.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, maxLines = 2, overflow = TextOverflow.Ellipsis)
            if (sub.isNotEmpty()) Text(sub, fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1)
        }
        if (menu != null) OverflowMenu(menu) else Box(Modifier.size(44.dp))
    }
}
