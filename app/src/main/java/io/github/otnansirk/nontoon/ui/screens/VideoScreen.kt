package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.lazy.LazyColumn
import androidx.compose.foundation.lazy.LazyListScope
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.shape.CircleShape
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.foundation.verticalScroll
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.ui.draw.drawBehind
import io.github.otnansirk.nontoon.ui.components.MiniPlayer
import androidx.compose.ui.unit.toSize
import androidx.compose.ui.layout.onGloballyPositioned
import kotlinx.coroutines.launch
import androidx.compose.ui.graphics.graphicsLayer
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import io.github.otnansirk.nontoon.data.NontoonError
import io.github.otnansirk.nontoon.data.VideoDetail
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.data.VideoRepository
import io.github.otnansirk.nontoon.ui.Format
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.components.IconAction
import io.github.otnansirk.nontoon.player.NowPlaying
import io.github.otnansirk.nontoon.player.PlayerHolder
import io.github.otnansirk.nontoon.player.PlayerPrefs
import androidx.compose.ui.platform.LocalContext
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.PlayerBox
import io.github.otnansirk.nontoon.ui.components.Thumbnail
import io.github.otnansirk.nontoon.ui.components.VideoRow
import io.github.otnansirk.nontoon.ui.components.asNontoon
import io.github.otnansirk.nontoon.ui.components.userText
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import io.github.otnansirk.nontoon.download.Downloads
import io.github.otnansirk.nontoon.ui.components.DownloadAction

/**
 * Video page: starts playing as soon as the stream info is in; player on top, title and meta, related videos
 * beside (wide) or below (narrow).
 * When this video is the one loaded in the player, the thumbnail is replaced by the player.
 */
@Composable
fun VideoScreen(
    item: VideoItem,
    onBack: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onPlay: (VideoDetail, audioOnly: Boolean) -> Unit,
    now: NowPlaying?,
    onFullscreen: (Boolean) -> Unit,
    expandFromMini: Boolean = false,
    onExpanded: () -> Unit = {},
) {
    var detail by remember(item.url) { mutableStateOf<VideoDetail?>(null) }
    var error by remember(item.url) { mutableStateOf<NontoonError?>(null) }
    var attempt by remember(item.url) { mutableStateOf(0) }

    val context = LocalContext.current
    val audioFirst = PlayerPrefs.audioFirst(context)
    var autoplayed by remember(item.url) { mutableStateOf(false) }

    // Sound only when asked, or when there is no picture at all (an audio-only download and nothing to stream)
    fun startAudio(d: VideoDetail): Boolean {
        val dl = Downloads.done(item.url)
        return audioFirst || (d.video.isEmpty() && d.hlsUrl == null && (dl == null || dl.request.audioOnly))
    }

    LaunchedEffect(item.url, attempt) {
        error = null
        // Downloaded: play the file right away (works offline); the page info below still loads when online
        val dl = Downloads.done(item.url)
        if (dl != null && detail == null) {
            val offline = VideoDetail(dl.item, "", -1, emptyList(), emptyList(), null, emptyList())
            detail = offline
            if (!autoplayed && PlayerHolder.now.value?.detail?.item?.url != item.url) {
                autoplayed = true
                onPlay(offline, startAudio(offline))
            }
        }
        runCatching { VideoRepository.detail(item.url) }
            .onSuccess { d ->
                detail = d
                // Play right away (like the site), unless this video is already the one in the player
                if (!autoplayed && PlayerHolder.now.value?.detail?.item?.url != item.url) {
                    autoplayed = true
                    onPlay(d, startAudio(d))
                }
            }
            .onFailure { e ->
                if (dl != null) return@onFailure
                // Watched before: play what the cache holds (works offline as far as it was cached)
                val cached = io.github.otnansirk.nontoon.player.MediaCache.offlineDetail(context, item.url)
                if (cached == null) { error = e.asNontoon(); return@onFailure }
                if (detail == null) detail = cached
                if (!autoplayed && PlayerHolder.now.value?.detail?.item?.url != item.url) {
                    autoplayed = true
                    onPlay(cached, startAudio(cached))
                }
            }
    }
    val play: (VideoDetail) -> Unit = { d -> onPlay(d, startAudio(d)) }

    val shown = detail?.item ?: item
    val related = detail?.related.orEmpty()

    // Drag the player down: it shrinks and moves along with the finger into the mini player's box at the bottom,
    // the page fades and the mini player bar fades in around it. Let go past a quarter of the way and it finishes
    // the move, then the real mini player takes over in the same place; otherwise it springs back. Drag up goes
    // fullscreen. Like the site's app.
    val scope = androidx.compose.runtime.rememberCoroutineScope()
    val density = androidx.compose.ui.platform.LocalDensity.current
    val morph = remember { androidx.compose.animation.core.Animatable(if (expandFromMini) 1f else 0f) }  // 0 = page, 1 = mini player
    var upDrag by remember { mutableStateOf(0f) }
    var root by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    var playerCoords by remember { mutableStateOf<androidx.compose.ui.layout.LayoutCoordinates?>(null) }
    // The player's bounds inside the page, read fresh (layout callbacks may run before the page's own)
    fun playerRect(): androidx.compose.ui.geometry.Rect {
        val r = root; val c = playerCoords
        if (r == null || c == null || !r.isAttached || !c.isAttached) return androidx.compose.ui.geometry.Rect.Zero
        return androidx.compose.ui.geometry.Rect(r.localPositionOf(c, androidx.compose.ui.geometry.Offset.Zero), c.size.toSize())
    }
    val playingHere = now?.takeIf { it.detail.item.url == item.url }
    val playingNow by androidx.compose.runtime.rememberUpdatedState(playingHere)
    // The mini player's picture: 80 x 45 dp, 10 dp from the left, centred in the 64 dp bar at the bottom
    fun target(): androidx.compose.ui.geometry.Rect = with(density) {
        val h = root?.size?.height?.toFloat() ?: 0f
        val w = 80.dp.toPx(); val ht = 45.dp.toPx()
        val top = h - 64.dp.toPx() + (64.dp.toPx() - ht) / 2f
        androidx.compose.ui.geometry.Rect(10.dp.toPx(), top, 10.dp.toPx() + w, top + ht)
    }
    val pageDragModifier = Modifier
        .onGloballyPositioned { playerCoords = it }
        .pointerInput(Unit) { // not keyed on playback: a video starting mid-drag must not cancel the drag
            detectVerticalDragGestures(
                onDragStart = { upDrag = 0f },
                onVerticalDrag = { _, d ->
                    if (d < 0 && morph.value <= 0f) upDrag += d
                    val travel = (target().top - playerRect().top).coerceAtLeast(1f)
                    scope.launch { morph.snapTo((morph.value + d / travel).coerceIn(0f, 1f)) }
                },
                onDragEnd = {
                    scope.launch {
                        if (morph.value > 0.25f) {
                            morph.animateTo(1f, androidx.compose.animation.core.tween(220))
                            onBack()
                            morph.snapTo(0f) // the same screen may be reused for the previous video page
                        } else {
                            morph.animateTo(0f, androidx.compose.animation.core.spring())
                            if (upDrag < -80f && playingNow?.audioOnly == false) onFullscreen(true)
                        }
                    }
                },
                onDragCancel = { scope.launch { morph.animateTo(0f) } },
            )
        }
        .graphicsLayer {
            val p = morph.value
            if (p > 0f && playerRect().width <= 0f) alpha = 0f // not measured yet (first frame of the grow animation)
            if (p > 0f && playerRect().width > 0f) {
                val t = target()
                transformOrigin = androidx.compose.ui.graphics.TransformOrigin(0f, 0f)
                scaleX = 1f + (t.width / playerRect().width - 1f) * p
                scaleY = 1f + (t.height / playerRect().height - 1f) * p
                translationX = (t.left - playerRect().left) * p
                translationY = (t.top - playerRect().top) * p
            }
        }
    val pageAlpha = Modifier.graphicsLayer { alpha = (1f - morph.value * 5f).coerceIn(0f, 1f) } // gone before the page behind shows

    // Opened from the mini player: grow out of its picture (the drag-down move in reverse)
    LaunchedEffect(item.url) { // not keyed on expandFromMini: onExpanded() clears it and must not cancel the move
        if (expandFromMini) {
            morph.snapTo(1f) // starts small from the first frame (no flash of the full page)
            onExpanded()
            kotlinx.coroutines.delay(16) // one frame so the player is measured
            morph.animateTo(0f, androidx.compose.animation.core.tween(280, easing = androidx.compose.animation.core.FastOutSlowInEasing))
        }
    }

    BoxWithConstraints(
        Modifier.fillMaxSize().onGloballyPositioned { root = it }
            // Opaque page over the screen it came from; while the player is dragged down that screen shows through
            // under a soft dark gradient instead of a black page
            .drawBehind {
                val p = morph.value
                val solid = (1f - p * 3f).coerceIn(0f, 1f)
                val scrim = (1f - p) * 0.6f
                drawRect(androidx.compose.ui.graphics.Brush.verticalGradient(
                    0f to Obsidian.Background.copy(alpha = maxOf(solid, scrim)),
                    1f to Obsidian.Background.copy(alpha = maxOf(solid, scrim * 0.4f)),
                ))
            }
            // Touches never fall through to the screen underneath
            .pointerInput(Unit) { detectTapGestures { } }
    ) {
        // The mini player bar fading in under the shrinking player (its picture is the player itself)
        if (playingHere != null && morph.value > 0f) {
            MiniPlayer(playingHere, onOpen = {}, showPicture = false,
                modifier = Modifier.align(Alignment.BottomCenter).graphicsLayer { alpha = ((morph.value - 0.35f) / 0.65f).coerceIn(0f, 1f) })
        }
        // Side by side only on wide landscape screens (HU, tablet on its side); a tablet held upright stacks like a
        // phone so the player gets the full width
        val wide = maxWidth >= 720.dp && maxWidth > maxHeight
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                // The player stays put; only the text under it scrolls
                Column(Modifier.weight(0.6f).fillMaxHeight().padding(start = 12.dp, end = 12.dp, top = 12.dp)) {
                    PlayerArea(shown, detail, error, play, now = now?.takeIf { it.detail.item.url == item.url }, onFullscreen = onFullscreen,
                        onBack = onBack, shape = RoundedCornerShape(10.dp), dragModifier = pageDragModifier, dragging = morph.value > 0f, onRetry = { attempt++ })
                    Column(
                        Modifier.weight(1f).fillMaxWidth().then(pageAlpha).verticalScroll(rememberScrollState()).padding(top = 12.dp, bottom = 12.dp),
                        verticalArrangement = Arrangement.spacedBy(10.dp)
                    ) {
                        Info(shown, detail, error, onRetry = { attempt++ })
                    }
                }
                LazyColumn(
                    Modifier.weight(0.4f).fillMaxHeight().then(pageAlpha),
                    contentPadding = PaddingValues(top = 12.dp, end = 8.dp, bottom = 16.dp)
                ) { relatedItems(related, detail == null && error == null, onOpen) }
            }
        } else {
            // Phone / upright tablet: the player runs edge to edge at the very top and stays there (like the site's app);
            // Back is a chevron on the player, title, actions and Up next scroll under it
            Column(Modifier.fillMaxSize()) {
                PlayerArea(shown, detail, error, play, now = now?.takeIf { it.detail.item.url == item.url }, onFullscreen = onFullscreen,
                    onBack = onBack, shape = androidx.compose.ui.graphics.RectangleShape, dragModifier = pageDragModifier, dragging = morph.value > 0f, onRetry = { attempt++ })
                LazyColumn(Modifier.weight(1f).fillMaxWidth().then(pageAlpha), contentPadding = PaddingValues(start = 12.dp, end = 12.dp, top = 12.dp, bottom = 12.dp)) {
                    item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Info(shown, detail, error, onRetry = { attempt++ }) } }
                    relatedItems(related, detail == null && error == null, onOpen)
                }
            }
        }
    }
}

@Composable
private fun PlayerArea(
    item: VideoItem,
    detail: VideoDetail?,
    error: NontoonError?,
    onPlay: (VideoDetail) -> Unit,
    now: NowPlaying?,
    onFullscreen: (Boolean) -> Unit,
    onBack: () -> Unit,
    shape: androidx.compose.ui.graphics.Shape,
    dragModifier: Modifier,
    dragging: Boolean,
    onRetry: () -> Unit,
) {
    if (now != null) {
        PlayerBox(now, fullscreen = false, onFullscreen = onFullscreen, onBack = onBack, hideControls = dragging,
            modifier = dragModifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape))
    } else {
        // Before playback starts: thumbnail with a spinner while loading, or a play mark if it didn't start
        // The site gave no stream for it (it happens now and then): say so instead of a play mark that does nothing
        val noStream = detail != null && detail.video.isEmpty() && detail.audio.isEmpty() && detail.hlsUrl == null &&
            Downloads.done(item.url) == null
        Box(
            dragModifier.fillMaxWidth().aspectRatio(16f / 9f).clip(shape)
                .clickable(enabled = detail != null) { if (noStream) onRetry() else detail?.let(onPlay) },
            contentAlignment = Alignment.Center
        ) {
            Thumbnail(item, Modifier.fillMaxSize())
            if (noStream) Column(
                Modifier.clip(RoundedCornerShape(12.dp)).background(Obsidian.Background.copy(alpha = 0.78f))
                    .padding(horizontal = 18.dp, vertical = 12.dp),
                horizontalAlignment = Alignment.CenterHorizontally
            ) {
                Text("Can't play this video right now", color = Obsidian.Text, fontSize = 14.sp, fontWeight = FontWeight.Medium)
                Text("Tap to try again", color = Obsidian.TextMuted, fontSize = 12.sp, modifier = Modifier.padding(top = 2.dp))
            }
            else if (error == null) Box(
                Modifier.size(64.dp).clip(CircleShape).background(Obsidian.Background.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                if (detail == null) CircularProgressIndicator(Modifier.size(30.dp), color = Obsidian.Text, strokeWidth = 3.dp)
                else Icon(Icons.Play, "Play", tint = Obsidian.Text, modifier = Modifier.size(30.dp))
            }
            // Back stays reachable before the player is up
            IconAction(Icons.ChevronDown, "Back", onBack,
                Modifier.align(Alignment.TopStart).padding(8.dp).clip(CircleShape).background(Obsidian.Background.copy(alpha = 0.55f)))
        }
    }
}

@Composable
private fun Info(item: VideoItem, detail: VideoDetail?, error: NontoonError?, onRetry: () -> Unit) {
    // imported playlist entries may not have a title yet: the loaded page fills it in
    val shown = detail?.item?.takeIf { item.title.isEmpty() } ?: item
    Text(shown.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text, lineHeight = 22.sp)
    Text(Format.meta(shown), fontSize = 12.sp, color = Obsidian.TextMuted)
    androidx.compose.foundation.layout.Row(verticalAlignment = androidx.compose.ui.Alignment.CenterVertically) {
        io.github.otnansirk.nontoon.ui.components.SaveAction(detail?.item ?: item)
        androidx.compose.foundation.layout.Box(androidx.compose.ui.Modifier.weight(1f)) {
            DownloadAction(detail?.takeIf { it.audio.isNotEmpty() }, item.url)
        }
    }
    io.github.otnansirk.nontoon.ui.components.QueueBar(item.url)
    when {
        error != null -> {
            val (t, b) = error.userText()
            Column(Modifier.fillMaxWidth().height(160.dp)) { MessageState(t, b, "Try again", onRetry) }
        }
        else -> Unit
    }
}

private fun LazyListScope.relatedItems(related: List<VideoItem>, loading: Boolean, onOpen: (VideoItem) -> Unit) {
    if (related.isNotEmpty()) item {
        Text("Up next", fontSize = 14.sp, color = Obsidian.Text, modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp))
    }
    items(related, key = { it.url }) { v -> VideoRow(v, { onOpen(v) }) }
}
