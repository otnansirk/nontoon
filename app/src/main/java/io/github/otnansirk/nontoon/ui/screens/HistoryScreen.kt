package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.lazy.rememberLazyListState
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.derivedStateOf
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.data.WatchEntry
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.ConfirmDialog
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.LibraryVideoRow
import io.github.otnansirk.nontoon.ui.components.MenuAction
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.OverflowMenu
import io.github.otnansirk.nontoon.ui.components.SaveDialog
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.launch
import java.time.Instant
import java.time.LocalDate
import java.time.ZoneId
import java.time.format.DateTimeFormatter
import java.time.temporal.ChronoUnit
import java.util.Locale

/** Watch history: big title, search, videos grouped by day (Today, Yesterday, weekday, date). */
@Composable
fun HistoryScreen(history: HistoryStore, onBack: () -> Unit, onOpen: (VideoItem) -> Unit) {
    val watched by history.watched.collectAsState()
    val scope = rememberCoroutineScope()
    var query by remember { mutableStateOf("") }
    var clearing by remember { mutableStateOf(false) }
    var saving by remember { mutableStateOf<VideoItem?>(null) }
    val listState = rememberLazyListState()
    val scrolled by remember { derivedStateOf { listState.firstVisibleItemIndex > 0 } }

    if (clearing) ConfirmDialog("Clear watch history?", "All videos are removed from your history on this device. The For you feed starts over.",
        "Clear", onDismiss = { clearing = false }) { clearing = false; scope.launch { history.clearWatched() } }
    saving?.let { SaveDialog(it) { saving = null } }

    val shown = remember(watched, query) {
        val q = query.trim()
        if (q.isEmpty()) watched else watched.filter { it.item.title.contains(q, true) || it.item.channel.contains(q, true) }
    }
    val groups = remember(shown) { shown.groupBy { dayLabel(it.watchedAt) } }

    Column(Modifier.fillMaxSize()) {
        Row(Modifier.fillMaxWidth().padding(horizontal = 8.dp, vertical = 4.dp), verticalAlignment = Alignment.CenterVertically) {
            IconAction(Icons.Back, "Back", onBack)
            Text(if (scrolled) "History" else "", fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text,
                modifier = Modifier.padding(start = 4.dp).weight(1f))
            if (watched.isNotEmpty()) OverflowMenu(listOf(MenuAction("Clear all watch history", danger = true) { clearing = true }))
        }
        LazyColumn(Modifier.fillMaxSize(), state = listState, contentPadding = PaddingValues(bottom = 24.dp)) {
            item(key = "title") {
                Text("History", fontSize = 28.sp, fontWeight = FontWeight.Bold, color = Obsidian.Text, modifier = Modifier.padding(start = 16.dp, top = 2.dp, bottom = 10.dp))
            }
            item(key = "search") { HistorySearch(query) { query = it } }
            if (watched.isEmpty()) item(key = "empty") {
                Box(Modifier.height(260.dp)) { MessageState("No history yet", "Videos you watch appear here. History stays on this device.") }
            } else if (shown.isEmpty()) item(key = "none") {
                Text("Nothing in your history matches \"${query.trim()}\"", fontSize = 13.sp, color = Obsidian.TextMuted, modifier = Modifier.padding(16.dp))
            }
            groups.forEach { (label, entries) ->
                item(key = "g-$label") {
                    Text(label, fontSize = 18.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text, modifier = Modifier.padding(start = 16.dp, top = 18.dp, bottom = 6.dp))
                }
                items(entries, key = { it.item.url }) { e -> Entry(e, onOpen, { saving = e.item }) { scope.launch { history.removeWatched(e.item.url) } } }
            }
        }
    }
}

@Composable
private fun Entry(e: WatchEntry, onOpen: (VideoItem) -> Unit, onSave: () -> Unit, onRemove: () -> Unit) {
    val progress = if (e.item.durationSec > 0) e.positionMs / 1000f / e.item.durationSec else 0f
    LibraryVideoRow(e.item, { onOpen(e.item) }, listOf(MenuAction("Save to playlist", onClick = onSave), MenuAction("Remove from history", onClick = onRemove)), progress)
}

@Composable
private fun HistorySearch(query: String, onChange: (String) -> Unit) {
    Row(
        Modifier.padding(horizontal = 16.dp).fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(Obsidian.Panel).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Search, null, tint = Obsidian.TextMuted, modifier = Modifier.size(20.dp))
        Box(Modifier.padding(start = 12.dp).weight(1f), contentAlignment = Alignment.CenterStart) {
            if (query.isEmpty()) Text("Search watch history", fontSize = 14.sp, color = Obsidian.TextDim)
            BasicTextField(query, onChange, singleLine = true, textStyle = TextStyle(fontSize = 14.sp, color = Obsidian.Text),
                cursorBrush = SolidColor(Obsidian.Selected), modifier = Modifier.fillMaxWidth())
        }
        if (query.isNotEmpty()) IconAction(Icons.Close, "Clear", { onChange("") })
    }
}

private val weekday = DateTimeFormatter.ofPattern("EEEE", Locale.US)
private val sameYear = DateTimeFormatter.ofPattern("d MMM", Locale.US)
private val otherYear = DateTimeFormatter.ofPattern("d MMM yyyy", Locale.US)

private fun dayLabel(epochMs: Long): String {
    val zone = ZoneId.systemDefault()
    val day = Instant.ofEpochMilli(epochMs).atZone(zone).toLocalDate()
    val today = LocalDate.now(zone)
    val days = ChronoUnit.DAYS.between(day, today)
    return when {
        days <= 0L -> "Today"
        days == 1L -> "Yesterday"
        days < 7 -> day.format(weekday)
        day.year == today.year -> day.format(sameYear)
        else -> day.format(otherYear)
    }
}
