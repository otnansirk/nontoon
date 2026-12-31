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
    onSearch: () -> Unit,
    onOpen: (VideoItem) -> Unit,
    onPlay: (VideoDetail, audioOnly: Boolean) -> Unit,
    now: NowPlaying?,
    onFullscreen: (Boolean) -> Unit,
) {
    var detail by remember(item.url) { mutableStateOf<VideoDetail?>(null) }
    var error by remember(item.url) { mutableStateOf<NontoonError?>(null) }
    var attempt by remember(item.url) { mutableStateOf(0) }

    val audioFirst = PlayerPrefs.audioFirst(LocalContext.current)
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
            .onFailure { if (dl == null) error = it.asNontoon() }
    }
    val play: (VideoDetail) -> Unit = { d -> onPlay(d, startAudio(d)) }

    val shown = detail?.item ?: item
    val related = detail?.related.orEmpty()

    BoxWithConstraints(Modifier.fillMaxSize()) {
        val wide = maxWidth >= 720.dp
        if (wide) {
            Row(Modifier.fillMaxSize()) {
                Column(
                    Modifier.weight(0.6f).fillMaxHeight().verticalScroll(rememberScrollState()).padding(12.dp),
                    verticalArrangement = Arrangement.spacedBy(10.dp)
                ) {
                    TopRow(onBack, onSearch)
                    Main(shown, detail, error, play, onRetry = { attempt++ }, now = now?.takeIf { it.detail.item.url == item.url }, onFullscreen = onFullscreen)
                }
                LazyColumn(
                    Modifier.weight(0.4f).fillMaxHeight(),
                    contentPadding = PaddingValues(top = 12.dp, end = 8.dp, bottom = 16.dp)
                ) { relatedItems(related, detail == null && error == null, onOpen) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                item { TopRow(onBack, onSearch) }
                item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Main(shown, detail, error, play, onRetry = { attempt++ }, now = now?.takeIf { it.detail.item.url == item.url }, onFullscreen = onFullscreen) } }
                relatedItems(related, detail == null && error == null, onOpen)
            }
        }
    }
}

@Composable
private fun Main(
    item: VideoItem,
    detail: VideoDetail?,
    error: NontoonError?,
    onPlay: (VideoDetail) -> Unit,
    onRetry: () -> Unit,
    now: NowPlaying?,
    onFullscreen: (Boolean) -> Unit,
) {
    if (now != null) {
        PlayerBox(now, fullscreen = false, onFullscreen = onFullscreen,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
    } else {
        // Before playback starts: thumbnail with a spinner while loading, or a play mark if it didn't start
        Box(
            Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp))
                .clickable(enabled = detail != null) { detail?.let(onPlay) },
            contentAlignment = Alignment.Center
        ) {
            Thumbnail(item, Modifier.fillMaxSize())
            if (error == null) Box(
                Modifier.size(64.dp).clip(CircleShape).background(Obsidian.Background.copy(alpha = 0.6f)),
                contentAlignment = Alignment.Center
            ) {
                if (detail == null) CircularProgressIndicator(Modifier.size(30.dp), color = Obsidian.Text, strokeWidth = 3.dp)
                else Icon(Icons.Play, "Play", tint = Obsidian.Text, modifier = Modifier.size(30.dp))
            }
        }
    }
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

@Composable
private fun TopRow(onBack: () -> Unit, onSearch: () -> Unit) {
    Row(Modifier.fillMaxWidth(), verticalAlignment = Alignment.CenterVertically) {
        IconAction(Icons.Back, "Back", onBack)
        Box(Modifier.weight(1f))
        IconAction(Icons.Search, "Search", onSearch)
    }
}

private fun LazyListScope.relatedItems(related: List<VideoItem>, loading: Boolean, onOpen: (VideoItem) -> Unit) {
    if (related.isNotEmpty()) item {
        Text("Up next", fontSize = 14.sp, color = Obsidian.Text, modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp))
    }
    items(related, key = { it.url }) { v -> VideoRow(v, { onOpen(v) }) }
}
