package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.grid.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.data.FeedRepository
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.data.NontoonError
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.ObsidianSegment
import io.github.otnansirk.nontoon.ui.components.ObsidianSegmentedRow
import io.github.otnansirk.nontoon.ui.components.ObsidianTextAction
import io.github.otnansirk.nontoon.ui.components.VideoCard
import io.github.otnansirk.nontoon.ui.components.asNontoon
import io.github.otnansirk.nontoon.ui.components.userText
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.launch

private enum class HomeTab { FOR_YOU, HISTORY }

@Composable
fun HomeScreen(
    history: HistoryStore,
    feed: FeedRepository,
    onSearch: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onSettings: () -> Unit,
) {
    var tab by rememberSaveable { mutableStateOf(HomeTab.FOR_YOU) }
    Column(Modifier.fillMaxSize()) {
        BoxWithConstraints(Modifier.fillMaxWidth().padding(horizontal = 16.dp, vertical = 10.dp)) {
            val wide = maxWidth >= 600.dp
            val tabs = @Composable { m: Modifier ->
                ObsidianSegmentedRow(m) {
                    ObsidianSegment("For you", tab == HomeTab.FOR_YOU) { tab = HomeTab.FOR_YOU }
                    ObsidianSegment("History", tab == HomeTab.HISTORY) { tab = HomeTab.HISTORY }
                }
            }
            if (wide) {
                Row(horizontalArrangement = Arrangement.spacedBy(12.dp), verticalAlignment = Alignment.CenterVertically) {
                    SearchBox(onSearch, Modifier.weight(1f))
                    tabs(Modifier.width(260.dp))
                    UpdateHint(onSettings)
                    IconAction(Icons.Settings, "Settings", onSettings, tint = Obsidian.TextMuted)
                }
            } else {
                Column(verticalArrangement = Arrangement.spacedBy(10.dp)) {
                    Row(verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(6.dp)) {
                        SearchBox(onSearch, Modifier.weight(1f))
                        UpdateHint(onSettings)
                        IconAction(Icons.Settings, "Settings", onSettings, tint = Obsidian.TextMuted)
                    }
                    tabs(Modifier.fillMaxWidth())
                }
            }
        }
        when (tab) {
            HomeTab.FOR_YOU -> ForYou(history, feed, onOpen)
            HomeTab.HISTORY -> HistoryTab(history, onOpen)
        }
    }
}

/** Quiet "Update" text next to the settings button, only when a newer release exists. */
@Composable
private fun UpdateHint(onSettings: () -> Unit) {
    val update by io.github.otnansirk.nontoon.update.UpdateChecker.available.collectAsState()
    if (update != null) ObsidianTextAction("Update", onSettings)
}

/** Looks like a search field; opens the search screen. */
@Composable
private fun SearchBox(onClick: () -> Unit, modifier: Modifier = Modifier) {
    Row(
        modifier
            .height(48.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(Obsidian.Panel)
            .clickable(onClick = onClick)
            .padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Icon(Icons.Search, null, tint = Obsidian.TextMuted, modifier = Modifier.size(20.dp))
        Text("Search", fontSize = 14.sp, color = Obsidian.TextDim)
    }
}

@Composable
private fun ForYou(history: HistoryStore, feed: FeedRepository, onOpen: (VideoItem) -> Unit) {
    val watched by history.watched.collectAsState()
    var items by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<NontoonError?>(null) }
    val scope = rememberCoroutineScope()
    val hasHistory = watched.isNotEmpty()
    val newestWatched = watched.firstOrNull()?.item?.url

    fun refresh() = scope.launch {
        loading = true; error = null
        runCatching { feed.refresh() }
            .onSuccess { items = it }
            .onFailure { error = it.asNontoon() }
        loading = false
    }

    LaunchedEffect(Unit) { if (items.isEmpty()) items = feed.cached() }
    // Rebuild when something new was watched (and on first open)
    LaunchedEffect(newestWatched) { if (hasHistory) refresh() else items = emptyList() }

    when {
        !hasHistory -> MessageState(
            "Try searching to get started",
            "Start watching videos to help us build a feed of videos that you'll love."
        )
        items.isEmpty() && loading -> Loading()
        items.isEmpty() && error != null -> {
            val (t, b) = error!!.userText()
            MessageState(t, b, "Try again", { refresh() })
        }
        else -> VideoGrid(items, onOpen, header = {
            Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
                Box(Modifier.weight(1f))
                if (loading) CircularProgressIndicator(Modifier.size(20.dp), color = Obsidian.Progress, strokeWidth = 2.dp)
                else IconAction(Icons.Refresh, "Refresh", { refresh() }, tint = Obsidian.TextMuted)
            }
        })
    }
}

@Composable
private fun HistoryTab(history: HistoryStore, onOpen: (VideoItem) -> Unit) {
    val watched by history.watched.collectAsState()
    val scope = rememberCoroutineScope()
    if (watched.isEmpty()) {
        MessageState("No history yet", "Videos you watch appear here. History stays on this device.")
        return
    }
    val progress = watched.associate { e ->
        e.item.url to if (e.item.durationSec > 0) e.positionMs / 1000f / e.item.durationSec else 0f
    }
    VideoGrid(watched.map { it.item }, onOpen, progress = progress, header = {
        Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
            Box(Modifier.weight(1f))
            ObsidianTextAction("Clear all", { scope.launch { history.clearWatched() } })
        }
    })
}

@Composable
fun VideoGrid(
    items: List<VideoItem>,
    onOpen: (VideoItem) -> Unit,
    progress: Map<String, Float> = emptyMap(),
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onNearEnd: (() -> Unit)? = null,
) {
    LazyVerticalGrid(
        columns = GridCells.Adaptive(minSize = 240.dp),
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, bottom = 16.dp),
        modifier = Modifier.fillMaxSize()
    ) {
        if (header != null) item(span = { GridItemSpan(maxLineSpan) }) { header() }
        items(items.size, key = { items[it].url }) { i ->
            if (onNearEnd != null && i >= items.size - 6) LaunchedEffect(items.size) { onNearEnd() }
            val v = items[i]
            VideoCard(v, { onOpen(v) }, progress = progress[v.url] ?: 0f)
        }
        if (footer != null) item(span = { GridItemSpan(maxLineSpan) }) { footer() }
    }
}

@Composable
fun Loading(modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize(), contentAlignment = Alignment.Center) {
        CircularProgressIndicator(Modifier.size(36.dp), color = Obsidian.Progress, strokeWidth = 3.dp)
    }
}
