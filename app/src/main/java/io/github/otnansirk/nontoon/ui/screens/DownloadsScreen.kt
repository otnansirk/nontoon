package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.LinearProgressIndicator
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.download.DlState
import io.github.otnansirk.nontoon.download.Download
import io.github.otnansirk.nontoon.download.Downloads
import io.github.otnansirk.nontoon.ui.Format
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.ObsidianTextAction
import io.github.otnansirk.nontoon.ui.components.Thumbnail
import io.github.otnansirk.nontoon.ui.components.statusText
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.delay

/** Downloaded and downloading videos. Tap a finished one to play it (offline); pause/resume; delete with two taps. */
@Composable
fun DownloadsScreen(onBack: () -> Unit, onOpen: (VideoItem) -> Unit) {
    val context = LocalContext.current
    val all by Downloads.list.collectAsState()
    val list = all.filter { it.state != DlState.BACKUP }
    val backup = all.filter { it.state == DlState.BACKUP }
    // Files already in the download folder (e.g. a USB drive filled on another device) are picked up here
    LaunchedEffect(Unit) { kotlinx.coroutines.withContext(kotlinx.coroutines.Dispatchers.IO) { runCatching { Downloads.relink(context) } } }
    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onBack)
            Column(Modifier.padding(start = 4.dp).weight(1f)) {
                Text("Downloads", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
                // "1.2 GB/67.0 GB free": what the downloads take vs. what is left (the first can exceed the second)
                val free = Downloads.freeBytes(context)
                val used = list.filter { it.state == DlState.DONE }.sumOf { it.totalBytes.coerceAtLeast(0) }
                val usedText = if (used > 0) Format.size(used) else "0 MB"
                Text(
                    if (free > 0) "$usedText/${Format.size(free)} free" else "$usedText downloaded",
                    fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
                )
            }
        }
        if (all.isEmpty()) {
            Box(Modifier.weight(1f)) {
                MessageState("No downloads yet", "Tap Download under a video to watch it later without a connection.")
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(horizontal = 12.dp, vertical = 4.dp)) {
                items(list, key = { it.id }) { d -> DownloadRow(d, onOpen) }
                if (backup.isNotEmpty()) {
                    item(key = "backup-header") { BackupHeader(backup) }
                    items(backup, key = { it.id }) { d -> BackupRow(d) }
                }
            }
        }
    }
}

/** "From backup · 12 videos · ±3.4 GB" with Download all and Clear (two taps). */
@Composable
private fun BackupHeader(backup: List<Download>) {
    val context = LocalContext.current
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(3_000); armed = false } }
    val size = backup.sumOf { it.totalBytes.coerceAtLeast(0) }
    Row(Modifier.fillMaxWidth().padding(top = 16.dp, bottom = 4.dp), verticalAlignment = Alignment.CenterVertically) {
        Column(Modifier.weight(1f)) {
            Text("From backup", fontSize = 15.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
            Text(
                listOfNotNull(if (backup.size == 1) "1 video" else "${backup.size} videos", if (size > 0) "±${Format.size(size)}" else null).joinToString(" · "),
                fontSize = 12.sp, color = Obsidian.TextMuted
            )
        }
        ObsidianTextAction(if (armed) "Tap again" else "Clear", { if (armed) { armed = false; Downloads.clearBackup() } else armed = true })
        ObsidianTextAction("Download all", { Downloads.downloadAllBackup(context) })
    }
}

/** A video listed by an imported backup, not on this device yet: download it, or drop it from the list. */
@Composable
private fun BackupRow(d: Download) {
    val context = LocalContext.current
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(3_000); armed = false } }
    Row(
        Modifier.fillMaxWidth().padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Thumbnail(d.item, Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(d.item.title, fontSize = 14.sp, color = Obsidian.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
            Text(listOfNotNull(d.label.ifBlank { null }, if (d.totalBytes > 0) "±${Format.size(d.totalBytes)}" else null).joinToString(" · "),
                fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1)
        }
        Column(horizontalAlignment = Alignment.End) {
            IconAction(Icons.Download, "Download", { Downloads.resume(context, d.id) })
            ObsidianTextAction(if (armed) "Tap again" else "Remove", { if (armed) { armed = false; Downloads.remove(d.id) } else armed = true })
        }
    }
}

@Composable
private fun DownloadRow(d: Download, onOpen: (VideoItem) -> Unit) {
    val context = LocalContext.current
    var armed by remember { mutableStateOf(false) }
    LaunchedEffect(armed) { if (armed) { delay(3_000); armed = false } }
    val missing = d.state == DlState.DONE && remember(d.file) { !Downloads.exists(d) }
    Row(
        Modifier.fillMaxWidth().clip(RoundedCornerShape(10.dp))
            .clickable(enabled = d.state == DlState.DONE && !missing) { onOpen(d.item) }
            .padding(vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(12.dp)
    ) {
        Thumbnail(d.item, Modifier.width(150.dp).aspectRatio(16f / 9f).clip(RoundedCornerShape(8.dp)))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(d.item.title, fontSize = 14.sp, color = Obsidian.Text, maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 18.sp)
            Text(
                if (missing) "File not found (storage removed?)" else d.statusText(),
                fontSize = 12.sp, color = if (d.state == DlState.FAILED || missing) Obsidian.Error else Obsidian.TextMuted,
                maxLines = 1, overflow = TextOverflow.Ellipsis
            )
            if (d.state == DlState.SAVING) LinearProgressIndicator(
                modifier = Modifier.fillMaxWidth(), color = Obsidian.Progress, trackColor = Obsidian.Track,
            ) else if (d.state == DlState.RUNNING || d.state == DlState.PAUSED) LinearProgressIndicator(
                progress = { d.progress }, modifier = Modifier.fillMaxWidth(),
                color = Obsidian.Progress, trackColor = Obsidian.Track,
            )
        }
        Column(horizontalAlignment = Alignment.End) {
            when (d.state) {
                DlState.RUNNING, DlState.QUEUED, DlState.WAITING_WIFI -> ObsidianTextAction("Pause", { Downloads.pause(d.id) })
                DlState.PAUSED, DlState.FAILED -> ObsidianTextAction("Resume", { Downloads.resume(context, d.id) })
                DlState.DONE, DlState.SAVING, DlState.BACKUP -> Unit
            }
            ObsidianTextAction(if (armed) "Tap again" else "Delete", {
                if (armed) { armed = false; Downloads.remove(d.id) } else armed = true
            })
        }
    }
}
