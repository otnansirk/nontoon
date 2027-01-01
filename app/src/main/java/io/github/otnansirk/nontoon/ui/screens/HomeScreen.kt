package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.lazy.LazyRow
import androidx.compose.foundation.lazy.grid.GridCells
import androidx.compose.foundation.lazy.grid.GridItemSpan
import androidx.compose.foundation.lazy.grid.LazyVerticalGrid
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.text.BasicTextField
import androidx.compose.foundation.text.KeyboardActions
import androidx.compose.foundation.text.KeyboardOptions
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.saveable.rememberSaveable
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.ui.focus.FocusRequester
import androidx.compose.ui.focus.focusRequester
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.nestedscroll.nestedScroll
import androidx.compose.ui.graphics.SolidColor
import androidx.compose.ui.text.TextStyle
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.input.ImeAction
import androidx.compose.ui.unit.Dp
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.window.Dialog
import io.github.otnansirk.nontoon.data.Feed
import io.github.otnansirk.nontoon.data.FeedRepository
import io.github.otnansirk.nontoon.data.FeedStore
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.data.NontoonError
import io.github.otnansirk.nontoon.data.PageToken
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.data.VideoRepository
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.GlassPill
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.NontoonLogo
import io.github.otnansirk.nontoon.ui.components.ObsidianTextAction
import io.github.otnansirk.nontoon.ui.components.ObsidianToggle
import io.github.otnansirk.nontoon.ui.components.VideoCard
import io.github.otnansirk.nontoon.ui.components.asNontoon
import io.github.otnansirk.nontoon.ui.components.userText
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import androidx.compose.ui.platform.LocalContext
import androidx.compose.foundation.layout.navigationBarsPadding
import io.github.otnansirk.nontoon.update.UpdateChecker
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch

private const val HOME = "home"
private val TOP_BAR = 56.dp
private val PILL_ROW = 60.dp
private val HEADER = TOP_BAR + PILL_ROW
private val OFFLINE_STRIP = 52.dp

/** Shown only while there is no connection; goes away by itself. */
@Composable
private fun OfflineStrip(onDownloads: () -> Unit) {
    // "downloaded" is the link to the Downloads screen (underlined, brighter); the whole strip is the touch target
    val text = androidx.compose.ui.text.buildAnnotatedString {
        pushStyle(androidx.compose.ui.text.SpanStyle(fontWeight = FontWeight.Bold, color = Obsidian.Text)); append("Offline"); pop()
        append("  only ")
        pushStyle(androidx.compose.ui.text.SpanStyle(
            color = Obsidian.Text, fontWeight = FontWeight.Medium,
            textDecoration = androidx.compose.ui.text.style.TextDecoration.Underline
        )); append("downloaded"); pop()
        append(" videos can play")
    }
    Row(
        Modifier.fillMaxWidth().height(OFFLINE_STRIP).padding(horizontal = 16.dp, vertical = 4.dp)
            .clip(RoundedCornerShape(12.dp)).background(Obsidian.Panel)
            .clickable(onClick = onDownloads).padding(horizontal = 14.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Text(
            text, fontSize = 13.sp, color = Obsidian.TextMuted,
            maxLines = 1, overflow = androidx.compose.ui.text.style.TextOverflow.Ellipsis
        )
    }
}

/** Offline and the feed couldn't load: the downloaded videos instead. */
@Composable
private fun OfflineDownloads(top: Dp, onOpen: (VideoItem) -> Unit) {
    val all by io.github.otnansirk.nontoon.download.Downloads.list.collectAsState()
    val done = all.filter { it.state == io.github.otnansirk.nontoon.download.DlState.DONE }.map { it.item }
    if (done.isEmpty()) Box(Modifier.fillMaxSize().padding(top = top)) {
        MessageState("You're offline", "Downloaded videos play without a connection. Download a video when you're back online.")
    } else VideoGrid(done, onOpen, top = top, header = {
        Text(
            "DOWNLOADED", fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.TextMuted,
            modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp)
        )
    })
}

/**
 * Home: logo + actions on top, a row of glass feed shortcuts ("+", Home, Music, Live, Podcast, custom feeds)
 * floating over the video grid. Home = "For you" (built on the device); other feeds are saved searches.
 */
@Composable
fun HomeScreen(
    history: HistoryStore,
    feed: FeedRepository,
    feeds: FeedStore,
    onSearch: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onDownloads: () -> Unit,
    onYou: () -> Unit,
) {
    val list by feeds.feeds.collectAsState()
    var selected by rememberSaveable { mutableStateOf(HOME) }
    var adding by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf<String?>(null) } // feed showing its remove mark after a long press
    LaunchedEffect(armed) { if (armed != null) { delay(4_000); armed = null } }
    if (selected != HOME && list.none { it.id == selected }) selected = HOME
    val online by io.github.otnansirk.nontoon.data.Network.online.collectAsState()
    val top = if (online) HEADER else HEADER + OFFLINE_STRIP

    Box(Modifier.fillMaxSize()) {
        val current = list.firstOrNull { it.id == selected }
        if (current == null) ForYou(history, feed, onOpen, onSearch, top)
        else QueryFeed(current, onOpen, top)

        Column(
            Modifier.fillMaxWidth().background(
                Brush.verticalGradient(
                    0f to Obsidian.Background, 0.55f to Obsidian.Background.copy(alpha = 0.9f),
                    1f to Obsidian.Background.copy(alpha = 0f)
                )
            )
        ) {
            Row(
                Modifier.fillMaxWidth().height(TOP_BAR).padding(start = 16.dp, end = 6.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                NontoonLogo()
                Box(Modifier.weight(1f))
                IconAction(Icons.Search, "Search", onSearch)
                IconAction(Icons.Settings, "You", onYou)
            }
            LazyRow(
                Modifier.fillMaxWidth().height(PILL_ROW),
                contentPadding = PaddingValues(horizontal = 16.dp),
                horizontalArrangement = Arrangement.spacedBy(8.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                item(key = "+") { GlassPill(null, false, { adding = true }, icon = Icons.Plus) }
                item(key = HOME) { GlassPill("Home", selected == HOME, { selected = HOME; armed = null }) }
                items(list, key = { it.id }) { f ->
                    val isArmed = armed == f.id
                    GlassPill(
                        label = f.title,
                        selected = selected == f.id && !isArmed,
                        onClick = {
                            if (isArmed) { feeds.remove(f.id); armed = null } else { selected = f.id; armed = null }
                        },
                        onLongClick = { armed = f.id },
                        trailing = if (isArmed) Icons.Close else null,
                    )
                }
            }
            if (!online) OfflineStrip(onDownloads)
        }

        UpdateBanner(
            Modifier.align(Alignment.BottomCenter).navigationBarsPadding().padding(horizontal = 12.dp, vertical = 12.dp)
        )
    }

    if (adding) AddFeedDialog(
        onDismiss = { adding = false },
        onAdd = { query, live ->
            adding = false
            feeds.add(query, query, live)?.let { selected = it.id }
        }
    )
}

/**
 * Bottom banner when a newer release exists: "Update" downloads it and opens the installer, "Later" hides it for
 * this version (Settings → Updates still offers it). Never a dialog.
 */
@Composable
private fun UpdateBanner(modifier: Modifier) {
    val context = LocalContext.current
    val release by UpdateChecker.available.collectAsState()
    val dismissed by UpdateChecker.dismissed.collectAsState()
    val download by UpdateChecker.download.collectAsState()
    val r = release ?: return
    if (r.version == dismissed) return
    Row(
        modifier.widthIn(max = 560.dp).fillMaxWidth()
            .clip(RoundedCornerShape(14.dp)).background(Obsidian.Panel)
            .padding(start = 16.dp, end = 6.dp, top = 6.dp, bottom = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Column(Modifier.weight(1f)) {
            Text("Nontoon ${r.version} is available", fontSize = 14.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text)
            val sub = when (val d = download) {
                is UpdateChecker.Download.Running -> "Downloading" + (d.percent?.let { " $it%" } ?: "…")
                UpdateChecker.Download.Failed -> "Download failed. Try again."
                else -> "Includes the latest fixes"
            }
            Text(sub, fontSize = 12.sp, color = Obsidian.TextMuted)
        }
        if (download !is UpdateChecker.Download.Running) {
            ObsidianTextAction("Later", { UpdateChecker.dismiss(context, r.version) })
            ObsidianTextAction("Update", { UpdateChecker.download(context, r) })
        }
    }
}

@Composable
private fun ForYou(history: HistoryStore, feed: FeedRepository, onOpen: (VideoItem) -> Unit, onSearch: () -> Unit, top: Dp) {
    val online by io.github.otnansirk.nontoon.data.Network.online.collectAsState()
    val watched by history.watched.collectAsState()
    var items by remember { mutableStateOf<List<VideoItem>>(emptyList()) }
    var loading by remember { mutableStateOf(false) }
    var error by remember { mutableStateOf<NontoonError?>(null) }
    val scope = rememberCoroutineScope()
    val hasHistory = watched.isNotEmpty()
    val newestWatched = watched.firstOrNull()?.item?.url

    // The end of the feed asks for more (searches related to what was watched) until one brings nothing new
    var round by remember { mutableIntStateOf(0) }
    // After a reload the list starts at the top again (otherwise it stays on the item that was first before)
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var reloaded by remember { mutableIntStateOf(0) }
    LaunchedEffect(reloaded) { if (reloaded > 0) grid.scrollToItem(0) }
    var loadingMore by remember { mutableStateOf(false) }
    var ended by remember { mutableStateOf(false) }

    fun refresh() = scope.launch {
        loading = true; error = null
        runCatching { feed.refresh() }
            .onSuccess { items = it; round = 0; ended = false; reloaded++ }
            .onFailure { error = it.asNontoon() }
        loading = false
    }

    fun loadMore() {
        if (loadingMore || loading || ended || items.isEmpty()) return
        if (round >= FeedRepository.MORE_ROUNDS) { ended = true; return }
        loadingMore = true
        scope.launch {
            val shown = items.map { it.url }.toHashSet()
            runCatching { feed.more(round, shown) }
                .onSuccess { more ->
                    android.util.Log.i("Nontoon", "feed more: round $round, ${more.size} new")
                    round++; if (more.isEmpty()) ended = true else items = items + more
                }
                .onFailure { android.util.Log.w("Nontoon", "feed more failed: ${it.message}"); ended = true }
            loadingMore = false
        }
    }

    LaunchedEffect(Unit) { if (items.isEmpty()) items = feed.cached() }
    LaunchedEffect(newestWatched) { if (hasHistory) refresh() else items = emptyList() }

    // Back online after an offline start: load the feed
    LaunchedEffect(online) { if (online && hasHistory && error != null) refresh() }

    when {
        !online && items.isEmpty() -> OfflineDownloads(top, onOpen)
        !hasHistory -> Padded(top) {
            MessageState("Try searching to get started", "Start watching videos to help us build a feed of videos that you'll love.")
        }
        items.isEmpty() && loading -> Padded(top) { Loading() }
        items.isEmpty() && error != null -> Padded(top) {
            val (t, b) = error!!.userText()
            MessageState(t, b, "Try again", { refresh() })
        }
        else -> PullToReload(loading, { refresh() }, top) {
            VideoGrid(items, onOpen, top = top, state = grid, onNearEnd = { loadMore() }, footer = {
                Box(Modifier.fillMaxWidth().height(56.dp), contentAlignment = Alignment.Center) {
                    if (ended) SearchAction(onSearch)
                    // quiet: small, white and dimmed (more videos are just coming in)
                    else io.github.otnansirk.nontoon.ui.components.InfinitySpinner(
                        Modifier.size(38.dp, 19.dp).graphicsLayer { alpha = 0.4f }, color = androidx.compose.ui.graphics.Color.White
                    )
                }
            })
        }
    }
}

/** The end of the feed: a plain search icon + "Search" that opens search with the keyboard up. */
@Composable
private fun SearchAction(onClick: () -> Unit) {
    Row(
        Modifier.heightIn(min = 44.dp).clip(RoundedCornerShape(8.dp)).clickable(onClick = onClick).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically, horizontalArrangement = Arrangement.spacedBy(8.dp)
    ) {
        androidx.compose.material3.Icon(Icons.Search, null, tint = Obsidian.Selected, modifier = Modifier.size(18.dp))
        Text("Search", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Selected)
    }
}

/** Results of a saved search, kept in memory for a while so switching feeds is instant. */
private object FeedResults {
    class Entry(val items: List<VideoItem>, val next: PageToken?, val at: Long)
    val map = HashMap<String, Entry>()
    const val TTL_MS = 30 * 60 * 1000L
}

@Composable
private fun QueryFeed(feed: Feed, onOpen: (VideoItem) -> Unit, top: Dp) {
    val online by io.github.otnansirk.nontoon.data.Network.online.collectAsState()
    val key = "${feed.query}|${feed.live}|${io.github.otnansirk.nontoon.data.Extractor.country}"
    var items by remember(key) { mutableStateOf(FeedResults.map[key]?.items.orEmpty()) }
    var next by remember(key) { mutableStateOf(FeedResults.map[key]?.next) }
    var error by remember(key) { mutableStateOf<NontoonError?>(null) }
    var loadingMore by remember(key) { mutableStateOf(false) }
    var attempt by remember(key) { mutableIntStateOf(0) }
    var reloading by remember(key) { mutableStateOf(false) }
    val grid = androidx.compose.foundation.lazy.grid.rememberLazyGridState()
    var reloaded by remember(key) { mutableIntStateOf(0) }
    LaunchedEffect(reloaded) { if (reloaded > 0) grid.scrollToItem(0) }
    val scope = rememberCoroutineScope()
    LaunchedEffect(online) { if (online && error != null) attempt++ }

    LaunchedEffect(key, attempt) {
        val cached = FeedResults.map[key]
        if (cached != null && System.currentTimeMillis() - cached.at < FeedResults.TTL_MS && attempt == 0) return@LaunchedEffect
        error = null
        runCatching {
            VideoRepository.search(if (feed.builtIn) io.github.otnansirk.nontoon.data.Extractor.localize(feed.query) else feed.query, feed.live)
        }
            .onSuccess {
                items = it.items; next = it.next
                FeedResults.map[key] = FeedResults.Entry(it.items, it.next, System.currentTimeMillis())
                if (attempt > 0) reloaded++
            }
            .onFailure { if (items.isEmpty()) error = it.asNontoon() }
        reloading = false
    }

    when {
        !online && items.isEmpty() -> OfflineDownloads(top, onOpen)
        error != null -> Padded(top) {
            val (t, b) = error!!.userText()
            MessageState(t, b, "Try again", { attempt++ })
        }
        items.isEmpty() -> Padded(top) { Loading() }
        else -> PullToReload(reloading, { reloading = true; attempt++ }, top) { VideoGrid(items, onOpen, top = top, state = grid, onNearEnd = {
            val token = next ?: return@VideoGrid
            if (loadingMore) return@VideoGrid
            loadingMore = true
            scope.launch {
                runCatching { VideoRepository.searchMore(token) }.onSuccess { page ->
                    items = (items + page.items).distinctBy { it.url }; next = page.next
                    FeedResults.map[key] = FeedResults.Entry(items, next, FeedResults.map[key]?.at ?: System.currentTimeMillis())
                }
                loadingMore = false
            }
        }) }
    }
}

/**
 * Pull down to reload. The list itself follows the finger (with growing resistance) and the Nontoon infinity mark
 * behind it fills up with the pull; at a full pull the phone ticks once. Released past that point, the list settles
 * a little lower, the mark runs round the infinity at least once (longer while loading still goes on), then the list
 * springs back up and covers it. Released early, the list just springs back.
 */
@Composable
private fun PullToReload(refreshing: Boolean, onRefresh: () -> Unit, top: Dp, content: @Composable () -> Unit) {
    val density = androidx.compose.ui.platform.LocalDensity.current
    val haptic = androidx.compose.ui.platform.LocalHapticFeedback.current
    val threshold = with(density) { 76.dp.toPx() }
    val hold = with(density) { 64.dp.toPx() }
    val maxPull = threshold * 1.8f
    var drag by remember { androidx.compose.runtime.mutableFloatStateOf(0f) }
    var running by remember { mutableStateOf(false) }
    var armed by remember { mutableStateOf(false) }
    var settle by remember { mutableStateOf<kotlinx.coroutines.Job?>(null) }
    val head = remember { androidx.compose.animation.core.Animatable(0f) }
    val scope = rememberCoroutineScope()
    val stillRefreshing by androidx.compose.runtime.rememberUpdatedState(refreshing)
    val reload by androidx.compose.runtime.rememberUpdatedState(onRefresh)

    fun springTo(target: Float, stiffness: Float, damping: Float) {
        settle?.cancel()
        settle = scope.launch {
            androidx.compose.animation.core.animate(
                drag, target, animationSpec = androidx.compose.animation.core.spring(damping, stiffness)
            ) { v, _ -> drag = v }
        }
    }

    fun startReload() {
        running = true
        reload()
        springTo(hold, stiffness = 380f, damping = 0.62f) // drops into place with a little bounce
        scope.launch {
            var loops = 0
            while (loops < 1 || stillRefreshing) {
                head.snapTo(0f)
                head.animateTo(1f, androidx.compose.animation.core.tween(1100, easing = androidx.compose.animation.core.LinearEasing))
                loops++
            }
            settle?.join()
            springTo(0f, stiffness = 260f, damping = 0.8f)
            settle?.join()
            running = false; armed = false; head.snapTo(0f)
        }
    }

    val connection = remember {
        object : androidx.compose.ui.input.nestedscroll.NestedScrollConnection {
            override fun onPreScroll(available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                // Pushing back up while pulled: shrink the pull before the list scrolls
                if (running || available.y >= 0f || drag <= 0f) return androidx.compose.ui.geometry.Offset.Zero
                settle?.cancel()
                val next = (drag + available.y).coerceAtLeast(0f)
                val used = next - drag
                drag = next
                if (armed && drag < threshold) armed = false
                return androidx.compose.ui.geometry.Offset(0f, used)
            }

            override fun onPostScroll(consumed: androidx.compose.ui.geometry.Offset, available: androidx.compose.ui.geometry.Offset, source: androidx.compose.ui.input.nestedscroll.NestedScrollSource): androidx.compose.ui.geometry.Offset {
                // At the top and still pulling down: the list follows, harder the further it goes
                if (running || available.y <= 0f || source != androidx.compose.ui.input.nestedscroll.NestedScrollSource.UserInput) return androidx.compose.ui.geometry.Offset.Zero
                settle?.cancel()
                val resistance = 0.55f * (1f - drag / maxPull).coerceIn(0.12f, 1f)
                drag = (drag + available.y * resistance).coerceAtMost(maxPull)
                if (!armed && drag >= threshold) {
                    armed = true
                    haptic.performHapticFeedback(androidx.compose.ui.hapticfeedback.HapticFeedbackType.LongPress)
                }
                return androidx.compose.ui.geometry.Offset(0f, available.y)
            }

            override suspend fun onPreFling(available: androidx.compose.ui.unit.Velocity): androidx.compose.ui.unit.Velocity {
                if (running || drag <= 0f) return androidx.compose.ui.unit.Velocity.Zero
                if (drag >= threshold) startReload() else springTo(0f, stiffness = 420f, damping = 0.78f)
                return available
            }
        }
    }

    Box(Modifier.fillMaxSize().nestedScroll(connection)) {
        // Behind the list: the mark, centred in the gap the pull opens
        if (drag > 0.5f) {
            val gap = with(density) { drag.toDp() }
            val shown = (drag / (threshold * 0.6f)).coerceIn(0f, 1f)
            Box(
                Modifier.align(Alignment.TopCenter).padding(top = top).height(gap).fillMaxWidth(),
                contentAlignment = Alignment.Center
            ) {
                io.github.otnansirk.nontoon.ui.components.InfinityLoader(
                    progress = (drag / threshold).coerceIn(0f, 1f),
                    head = if (running) head.value else null,
                    modifier = Modifier.graphicsLayer {
                        alpha = shown
                        val sc = 0.75f + 0.25f * shown
                        scaleX = sc; scaleY = sc
                    }
                )
            }
        }
        Box(Modifier.fillMaxSize().graphicsLayer { translationY = drag }) { content() }
    }
}

@Composable
private fun Padded(top: Dp, content: @Composable () -> Unit) {
    Box(Modifier.fillMaxSize().padding(top = top)) { content() }
}

@Composable
private fun AddFeedDialog(onDismiss: () -> Unit, onAdd: (String, Boolean) -> Unit) {
    var text by remember { mutableStateOf("") }
    var live by remember { mutableStateOf(false) }
    val focus = remember { FocusRequester() }
    LaunchedEffect(Unit) { focus.requestFocus() }
    Dialog(onDismissRequest = onDismiss) {
        Column(
            Modifier.widthIn(max = 420.dp).fillMaxWidth().clip(RoundedCornerShape(16.dp)).background(Obsidian.Panel).padding(18.dp),
            verticalArrangement = Arrangement.spacedBy(12.dp)
        ) {
            Text("New feed", fontSize = 16.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text)
            Box(
                Modifier.fillMaxWidth().height(48.dp).clip(RoundedCornerShape(12.dp)).background(Obsidian.Track).padding(horizontal = 14.dp),
                contentAlignment = Alignment.CenterStart
            ) {
                if (text.isEmpty()) Text("Keyword, e.g. jazz, F1, cooking", fontSize = 14.sp, color = Obsidian.TextDim)
                BasicTextField(
                    value = text, onValueChange = { text = it.take(40) }, singleLine = true,
                    textStyle = TextStyle(fontSize = 15.sp, color = Obsidian.Text),
                    cursorBrush = SolidColor(Obsidian.Selected),
                    keyboardOptions = KeyboardOptions(imeAction = ImeAction.Done),
                    keyboardActions = KeyboardActions(onDone = { if (text.isNotBlank()) onAdd(text, live) }),
                    modifier = Modifier.fillMaxWidth().focusRequester(focus)
                )
            }
            Row(verticalAlignment = Alignment.CenterVertically) {
                Column(Modifier.weight(1f)) {
                    Text("Live only", fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text)
                    Text("Show streams that are live now", fontSize = 12.sp, color = Obsidian.TextMuted)
                }
                ObsidianToggle(live, { live = it })
            }
            Text("Long-press a feed to remove it.", fontSize = 12.sp, color = Obsidian.TextDim)
            Row(Modifier.fillMaxWidth(), horizontalArrangement = Arrangement.End) {
                ObsidianTextAction("Cancel", onDismiss)
                ObsidianTextAction("Add", { if (text.isNotBlank()) onAdd(text, live) })
            }
        }
    }
}

@Composable
fun VideoGrid(
    items: List<VideoItem>,
    onOpen: (VideoItem) -> Unit,
    progress: Map<String, Float> = emptyMap(),
    top: Dp = 0.dp,
    header: (@Composable () -> Unit)? = null,
    footer: (@Composable () -> Unit)? = null,
    onNearEnd: (() -> Unit)? = null,
    state: androidx.compose.foundation.lazy.grid.LazyGridState = androidx.compose.foundation.lazy.grid.rememberLazyGridState(),
) {
    LazyVerticalGrid(
        state = state,
        columns = GridCells.Adaptive(minSize = 240.dp),
        contentPadding = PaddingValues(start = 10.dp, end = 10.dp, top = top, bottom = 16.dp),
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
        io.github.otnansirk.nontoon.ui.components.InfinitySpinner(Modifier.size(72.dp, 36.dp))
    }
}
