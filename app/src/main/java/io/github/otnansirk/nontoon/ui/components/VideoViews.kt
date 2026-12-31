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
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.remember
import androidx.compose.ui.draw.alpha
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.foundation.gestures.awaitEachGesture
import androidx.compose.foundation.gestures.awaitFirstDown
import androidx.compose.ui.draw.clip
import androidx.compose.ui.graphics.vector.ImageVector
import androidx.compose.ui.layout.ContentScale
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextAlign
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import coil3.compose.AsyncImage
import io.github.otnansirk.nontoon.data.NontoonError
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.ui.Format
import io.github.otnansirk.nontoon.ui.theme.Obsidian

/** 16:9 thumbnail with a duration (or LIVE) badge. */
@Composable
fun Thumbnail(item: VideoItem, modifier: Modifier = Modifier, progress: Float = 0f) {
    val downloaded = rememberDownloaded(item.url)
    Box(
        modifier
            .aspectRatio(16f / 9f)
            .clip(RoundedCornerShape(10.dp))
            .background(Obsidian.SubPanel)
    ) {
        AsyncImage(
            model = downloaded?.item?.thumbnailUrl ?: item.thumbnailUrl, // saved copy works offline
            contentDescription = null,
            contentScale = ContentScale.Crop,
            modifier = Modifier.fillMaxSize()
        )
        val badge = if (item.isLive) "LIVE" else Format.duration(item.durationSec)
        if (badge != null) {
            Text(
                badge,
                fontSize = 12.sp,
                fontWeight = FontWeight.Medium,
                color = if (item.isLive) Obsidian.Error else Obsidian.Text,
                modifier = Modifier
                    .align(Alignment.BottomEnd)
                    .padding(6.dp)
                    .clip(RoundedCornerShape(6.dp))
                    .background(Obsidian.Background.copy(alpha = 0.82f))
                    .padding(horizontal = 6.dp, vertical = 2.dp)
            )
        }
        if (downloaded != null) {
            Icon(
                io.github.otnansirk.nontoon.ui.Icons.Download, "Downloaded", tint = Obsidian.Text,
                modifier = Modifier.align(Alignment.TopStart).padding(6.dp).clip(RoundedCornerShape(6.dp))
                    .background(Obsidian.Background.copy(alpha = 0.82f)).padding(3.dp).size(16.dp)
            )
        }
        if (progress > 0.01f) {
            Box(Modifier.align(Alignment.BottomStart).fillMaxWidth().heightIn(min = 3.dp).background(Obsidian.Track)) {
                Box(Modifier.fillMaxWidth(progress.coerceIn(0f, 1f)).heightIn(min = 3.dp).background(Obsidian.Selected))
            }
        }
    }
}

/** Grid card: thumbnail on top, two-line title, meta line. */
@Composable
fun VideoCard(item: VideoItem, onClick: () -> Unit, modifier: Modifier = Modifier, progress: Float = 0f) {
    val playable = rememberPlayable(item.url)
    val tap = offlineAwareClick(playable, onClick)
    Column(
        modifier
            .alpha(if (playable) 1f else 0.4f)
            .prefetchOnTouch(item.url)
            .clip(RoundedCornerShape(12.dp))
            .clickable(onClick = tap)
            .padding(6.dp),
        verticalArrangement = Arrangement.spacedBy(6.dp)
    ) {
        Thumbnail(item, Modifier.fillMaxWidth(), progress)
        Text(
            item.title,
            fontSize = 14.sp,
            fontWeight = FontWeight.Medium,
            color = Obsidian.Text,
            maxLines = 2,
            overflow = TextOverflow.Ellipsis,
            lineHeight = 18.sp
        )
        Text(if (playable) Format.meta(item) else "Not downloaded", fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis)
    }
}

/** Compact row: small thumbnail left, text right (related list, history on narrow screens). */
@Composable
fun VideoRow(item: VideoItem, onClick: () -> Unit, modifier: Modifier = Modifier) {
    val playable = rememberPlayable(item.url)
    val tap = offlineAwareClick(playable, onClick)
    Row(
        modifier
            .alpha(if (playable) 1f else 0.4f)
            .prefetchOnTouch(item.url)
            .fillMaxWidth()
            .clip(RoundedCornerShape(10.dp))
            .clickable(onClick = tap)
            .padding(6.dp),
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        Thumbnail(item, Modifier.width(160.dp))
        Column(Modifier.weight(1f), verticalArrangement = Arrangement.spacedBy(4.dp)) {
            Text(
                item.title, fontSize = 13.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text,
                maxLines = 2, overflow = TextOverflow.Ellipsis, lineHeight = 17.sp
            )
            Text(if (playable) Format.meta(item) else "Not downloaded", fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 2, overflow = TextOverflow.Ellipsis)
        }
    }
}

/** Finished download of [url] (file present), or null. Recomposes when the download list changes. */
@Composable
fun rememberDownloaded(url: String): io.github.otnansirk.nontoon.download.Download? {
    val list by io.github.otnansirk.nontoon.download.Downloads.list.collectAsState()
    return remember(list, url) {
        list.firstOrNull { it.item.url == url && it.state == io.github.otnansirk.nontoon.download.DlState.DONE }
    }
}

/** False only when the device is offline and this video isn't downloaded. */
@Composable
fun rememberPlayable(url: String): Boolean {
    val online by io.github.otnansirk.nontoon.data.Network.online.collectAsState()
    return online || rememberDownloaded(url) != null
}

/** Offline + not downloaded: a short note instead of opening a page that can't play. */
@Composable
fun offlineAwareClick(playable: Boolean, onClick: () -> Unit): () -> Unit {
    val context = androidx.compose.ui.platform.LocalContext.current
    return if (playable) onClick else {
        { android.widget.Toast.makeText(context, "You're offline. This video isn't downloaded.", android.widget.Toast.LENGTH_SHORT).show() }
    }
}

/** 48 dp round icon button, no border. */
@Composable
fun IconAction(icon: ImageVector, description: String, onClick: () -> Unit, modifier: Modifier = Modifier, tint: androidx.compose.ui.graphics.Color = Obsidian.Text) {
    Box(
        modifier
            .size(48.dp)
            .clip(RoundedCornerShape(24.dp))
            .clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(icon, contentDescription = description, tint = tint, modifier = Modifier.size(22.dp))
    }
}

/** Centered message block (empty / error states). */
@Composable
fun MessageState(title: String, body: String? = null, action: String? = null, onAction: (() -> Unit)? = null, modifier: Modifier = Modifier) {
    Box(modifier.fillMaxSize().padding(24.dp), contentAlignment = Alignment.Center) {
        Column(
            Modifier.widthIn(max = 420.dp),
            horizontalAlignment = Alignment.CenterHorizontally,
            verticalArrangement = Arrangement.spacedBy(8.dp)
        ) {
            Text(title, fontSize = 17.sp, fontWeight = FontWeight.SemiBold, color = Obsidian.Text, textAlign = TextAlign.Center)
            if (body != null) Text(body, fontSize = 13.sp, color = Obsidian.TextMuted, textAlign = TextAlign.Center, lineHeight = 18.sp)
            if (action != null && onAction != null) ObsidianTextAction(action, onAction)
        }
    }
}

fun NontoonError.userText(): Pair<String, String> = when (this) {
    is NontoonError.Offline -> "No connection" to "Check the internet connection and try again."
    is NontoonError.Blocked -> "Too many requests" to "The site is limiting requests for a while. Try again in a few minutes."
    is NontoonError.Broken -> "Couldn't load this" to "The site may have changed. An app update usually fixes this."
    is NontoonError.Unavailable -> "Video unavailable" to when (reason) {
        NontoonError.Reason.AGE_RESTRICTED -> "This video is age-restricted."
        NontoonError.Reason.GEO_BLOCKED -> "This video isn't available in your country."
        NontoonError.Reason.PRIVATE -> "This video is private."
        NontoonError.Reason.PAID -> "This video requires a purchase."
        NontoonError.Reason.LIVE_NOT_STARTED -> "This live stream hasn't started yet."
        NontoonError.Reason.OTHER -> "This video can't be played."
    }
}

fun Throwable.asNontoon(): NontoonError = this as? NontoonError ?: NontoonError.Broken(this)

/** Starts loading the video's stream info the moment a finger touches the card (saves ~0.1–0.3 s per open). */
internal fun Modifier.prefetchOnTouch(url: String): Modifier = pointerInput(url) {
    awaitEachGesture {
        awaitFirstDown(requireUnconsumed = false)
        io.github.otnansirk.nontoon.data.VideoRepository.prefetch(url)
    }
}
