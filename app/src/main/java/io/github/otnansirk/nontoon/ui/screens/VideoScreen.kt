package io.github.otnansirk.nontoon.ui.screens

import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.layout.Arrangement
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
import io.github.otnansirk.nontoon.ui.components.MessageState
import io.github.otnansirk.nontoon.ui.components.PlayerBox
import io.github.otnansirk.nontoon.ui.components.Thumbnail
import io.github.otnansirk.nontoon.ui.components.VideoRow
import io.github.otnansirk.nontoon.ui.components.asNontoon
import io.github.otnansirk.nontoon.ui.components.userText
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/**
 * Video page: big thumbnail with Play / Audio only, title and meta, related videos beside (wide) or below (narrow).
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
) {
    var detail by remember(item.url) { mutableStateOf<VideoDetail?>(null) }
    var error by remember(item.url) { mutableStateOf<NontoonError?>(null) }
    var attempt by remember(item.url) { mutableStateOf(0) }

    LaunchedEffect(item.url, attempt) {
        error = null
        runCatching { VideoRepository.detail(item.url) }
            .onSuccess { detail = it }
            .onFailure { error = it.asNontoon() }
    }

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
                    IconAction(Icons.Back, "Back", onBack)
                    Main(shown, detail, error, onPlay, onRetry = { attempt++ }, now = now?.takeIf { it.detail.item.url == item.url }, onFullscreen = onFullscreen)
                }
                LazyColumn(
                    Modifier.weight(0.4f).fillMaxHeight(),
                    contentPadding = PaddingValues(top = 12.dp, end = 8.dp, bottom = 16.dp)
                ) { relatedItems(related, detail == null && error == null, onOpen) }
            }
        } else {
            LazyColumn(Modifier.fillMaxSize(), contentPadding = PaddingValues(12.dp)) {
                item { IconAction(Icons.Back, "Back", onBack) }
                item { Column(verticalArrangement = Arrangement.spacedBy(10.dp)) { Main(shown, detail, error, onPlay, onRetry = { attempt++ }, now = now?.takeIf { it.detail.item.url == item.url }, onFullscreen = onFullscreen) } }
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
    onPlay: (VideoDetail, Boolean) -> Unit,
    onRetry: () -> Unit,
    now: NowPlaying?,
    onFullscreen: (Boolean) -> Unit,
) {
    if (now != null) {
        PlayerBox(now, fullscreen = false, onFullscreen = onFullscreen,
            modifier = Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
    } else {
        Thumbnail(item, Modifier.fillMaxWidth())
    }
    Text(item.title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text, lineHeight = 22.sp)
    Text(Format.meta(item), fontSize = 12.sp, color = Obsidian.TextMuted)
    when {
        error != null -> {
            val (t, b) = error.userText()
            Column(Modifier.fillMaxWidth().height(160.dp)) { MessageState(t, b, "Try again", onRetry) }
        }
        now != null -> Unit // playing: controls live on the player
        detail == null -> Row(Modifier.fillMaxWidth().height(56.dp), verticalAlignment = Alignment.CenterVertically) {
            CircularProgressIndicator(Modifier.size(24.dp), color = Obsidian.Progress, strokeWidth = 2.dp)
        }
        else -> {
            val canVideo = detail.video.isNotEmpty() || detail.hlsUrl != null
            val canAudio = detail.audio.isNotEmpty() || detail.hlsUrl != null
            val audioFirst = io.github.otnansirk.nontoon.player.PlayerPrefs.audioFirst(androidx.compose.ui.platform.LocalContext.current)
            Row(horizontalArrangement = Arrangement.spacedBy(10.dp)) {
                if (audioFirst && canAudio) PlayButton(Icons.Headphones, "Audio only", primary = true, Modifier.weight(1f)) { onPlay(detail, true) }
                if (canVideo) PlayButton(Icons.Play, "Play", primary = !audioFirst || !canAudio, Modifier.weight(1f)) { onPlay(detail, false) }
                if (!audioFirst && canAudio) PlayButton(Icons.Headphones, "Audio only", primary = false, Modifier.weight(1f)) { onPlay(detail, true) }
            }
            if (detail.description.isNotBlank()) {
                Text(
                    detail.description.replace(Regex("<[^>]+>"), " ").replace(Regex("\\s+"), " ").trim(),
                    fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 4, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp
                )
            }
        }
    }
}

@Composable
private fun PlayButton(icon: ImageVector, label: String, primary: Boolean, modifier: Modifier, onClick: () -> Unit) {
    val fg = if (primary) Obsidian.Background else Obsidian.Text
    Row(
        modifier
            .height(52.dp)
            .clip(RoundedCornerShape(12.dp))
            .background(if (primary) Obsidian.Selected else Obsidian.Track)
            .clickable(onClick = onClick),
        horizontalArrangement = Arrangement.Center,
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = fg, modifier = Modifier.size(20.dp))
        Text(label, fontSize = 14.sp, fontWeight = FontWeight.SemiBold, color = fg, modifier = Modifier.padding(start = 8.dp))
    }
}

private fun LazyListScope.relatedItems(related: List<VideoItem>, loading: Boolean, onOpen: (VideoItem) -> Unit) {
    if (related.isNotEmpty()) item {
        Text("Up next", fontSize = 14.sp, color = Obsidian.Text, modifier = Modifier.padding(start = 6.dp, top = 4.dp, bottom = 4.dp))
    }
    items(related, key = { it.url }) { v -> VideoRow(v, { onOpen(v) }) }
}
