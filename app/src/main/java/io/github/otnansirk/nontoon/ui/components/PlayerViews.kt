package io.github.otnansirk.nontoon.ui.components

import androidx.annotation.OptIn
import androidx.compose.foundation.background
import androidx.compose.foundation.clickable
import androidx.compose.foundation.interaction.MutableInteractionSource
import androidx.compose.foundation.layout.Arrangement
import androidx.compose.foundation.layout.Box
import androidx.compose.runtime.mutableIntStateOf
import androidx.compose.foundation.layout.fillMaxHeight
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.Row
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.fillMaxWidth
import androidx.compose.foundation.layout.height
import androidx.compose.foundation.layout.padding
import androidx.compose.foundation.layout.size
import androidx.compose.foundation.layout.width
import androidx.compose.foundation.shape.RoundedCornerShape
import androidx.compose.material3.CircularProgressIndicator
import androidx.compose.material3.Icon
import androidx.compose.material3.Text
import androidx.compose.runtime.Composable
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableLongStateOf
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.setValue
import androidx.compose.ui.Alignment
import androidx.compose.ui.Modifier
import androidx.compose.ui.draw.clip
import androidx.compose.foundation.Canvas
import androidx.compose.foundation.gestures.detectHorizontalDragGestures
import androidx.compose.foundation.gestures.detectTapGestures
import androidx.compose.foundation.layout.aspectRatio
import androidx.compose.foundation.layout.PaddingValues
import androidx.compose.foundation.lazy.items
import androidx.compose.foundation.gestures.detectVerticalDragGestures
import androidx.compose.ui.geometry.Offset
import androidx.compose.ui.graphics.Brush
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.graphics.StrokeCap
import androidx.compose.ui.input.pointer.pointerInput
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.platform.LocalView
import androidx.compose.ui.text.font.FontWeight
import androidx.compose.ui.text.style.TextOverflow
import androidx.compose.ui.unit.dp
import androidx.compose.ui.unit.sp
import androidx.compose.ui.viewinterop.AndroidView
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.ui.AspectRatioFrameLayout
import androidx.media3.ui.PlayerView
import coil3.compose.AsyncImage
import io.github.otnansirk.nontoon.player.NowPlaying
import io.github.otnansirk.nontoon.player.PlayerHolder
import io.github.otnansirk.nontoon.player.PlayerPrefs
import androidx.compose.runtime.collectAsState
import io.github.otnansirk.nontoon.ui.Format
import io.github.otnansirk.nontoon.data.Tracks
import androidx.compose.foundation.layout.heightIn
import androidx.compose.foundation.layout.widthIn
import androidx.compose.foundation.layout.offset
import androidx.compose.foundation.rememberScrollState
import androidx.compose.foundation.verticalScroll
import io.github.otnansirk.nontoon.ui.Icons
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.delay

/** Live view of the player state the controls need. */
class PlayerUiState {
    var isPlaying by mutableStateOf(false)
    var buffering by mutableStateOf(false)
    var error by mutableStateOf<String?>(null)
    var position by mutableLongStateOf(0L)
    var duration by mutableLongStateOf(0L)
    /** A video frame is on screen (until then the thumbnail stays visible instead of a black box). */
    var hasFrame by mutableStateOf(false)
    var videoHeight by mutableStateOf(0)
}

@Composable
fun rememberPlayerUiState(player: Player): PlayerUiState {
    val state = remember(player) { PlayerUiState() }
    DisposableEffect(player) {
        fun sync() {
            state.isPlaying = player.isPlaying
            state.buffering = player.playbackState == Player.STATE_BUFFERING
            state.duration = player.duration.coerceAtLeast(0)
            state.position = player.currentPosition
            state.error = player.playerError?.let { "Playback failed. Try again." }
            state.videoHeight = player.videoSize.height
        }
        val l = object : Player.Listener {
            override fun onEvents(player: Player, events: Player.Events) = sync()
            override fun onRenderedFirstFrame() { state.hasFrame = true }
            override fun onMediaItemTransition(mediaItem: androidx.media3.common.MediaItem?, reason: Int) { state.hasFrame = false }
        }
        state.hasFrame = player.playbackState == Player.STATE_READY && player.videoSize.width > 0
        sync()
        player.addListener(l)
        onDispose { player.removeListener(l) }
    }
    // Position ticks only while playing (no idle redraws)
    LaunchedEffect(player, state.isPlaying) {
        while (state.isPlaying) {
            state.position = player.currentPosition
            state.duration = player.duration.coerceAtLeast(0)
            delay(500)
        }
    }
    return state
}

/** The video surface (letterboxed). In audio-only it shows the thumbnail instead. */
@OptIn(UnstableApi::class)
@Composable
fun VideoSurface(player: Player, now: NowPlaying, modifier: Modifier = Modifier, showAudioIcon: Boolean = true, hasFrame: Boolean = true, captionsAside: Int = 0) {
    Box(modifier.background(Color.Black), contentAlignment = Alignment.Center) {
        if (now.audioOnly) {
            AsyncImage(
                model = now.detail.item.thumbnailUrl, contentDescription = null,
                modifier = Modifier.fillMaxSize(), alpha = 0.55f,
                contentScale = androidx.compose.ui.layout.ContentScale.Fit
            )
            if (showAudioIcon) Icon(Icons.Headphones, null, tint = Obsidian.Text, modifier = Modifier.size(48.dp))
        } else {
            AndroidView(
                factory = { ctx ->
                    PlayerView(ctx).apply {
                        useController = false
                        resizeMode = AspectRatioFrameLayout.RESIZE_MODE_FIT
                        setShutterBackgroundColor(android.graphics.Color.BLACK)
                        setKeepContentOnPlayerReset(true)
                        // Captions in the plain system style (the site's caption colours are hard to read)
                        subtitleView?.setApplyEmbeddedStyles(false)
                    }
                },
                update = {
                    it.player = player
                    // While the controls show: tall players move the caption layer above the bottom bar (the site's
                    // captions carry their own position, so bottom padding has no effect); short players hide it for
                    // those few seconds so it never covers play / pause.
                    it.subtitleView?.translationY = if (captionsAside == 1) -64f * it.resources.displayMetrics.density else 0f
                    it.subtitleView?.alpha = if (captionsAside == 2) 0f else 1f
                },
                onRelease = { it.player = null },
                modifier = Modifier.fillMaxSize()
            )
            if (!hasFrame) AsyncImage(
                model = now.detail.item.thumbnailUrl, contentDescription = null,
                modifier = Modifier.fillMaxSize(),
                contentScale = androidx.compose.ui.layout.ContentScale.Fit
            )
        }
    }
}

/**
 * Player with tap-to-show controls: center play/pause and ±10 s, bottom seek bar, time, quality, video/audio switch,
 * fullscreen toggle. Controls hide after 3 s of playback.
 */
@Composable
fun PlayerBox(
    now: NowPlaying,
    fullscreen: Boolean,
    onFullscreen: (Boolean) -> Unit,
    modifier: Modifier = Modifier,
    onMore: (() -> Unit)? = null,
    hideControls: Boolean = false,
    onBack: (() -> Unit)? = null,
) {
    val context = LocalContext.current
    val player = remember { PlayerHolder.player(context) }
    val ui = rememberPlayerUiState(player)
    var controls by remember { mutableStateOf(true) }
    var touchedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    /** Open menu on the player: "quality", "audio" (language track) or "cc" (captions). */
    var menu by remember { mutableStateOf<String?>(null) }
    val qualityOpen = menu != null
    val audioChoices = remember(now.detail) { Tracks.audioChoices(now.detail.audio) }
    val captions = remember(now.detail) { PlayerHolder.subtitleOptions(now.detail) }
    val hasQuality = !now.audioOnly && !now.detail.item.isLive
    val hasAudioTracks = audioChoices.isNotEmpty() && !now.offline

    // Keep the screen on while a video plays (not needed for audio-only)
    val view = LocalView.current
    DisposableEffect(ui.isPlaying, now.audioOnly) {
        view.keepScreenOn = ui.isPlaying && !now.audioOnly
        onDispose { view.keepScreenOn = false }
    }

    LaunchedEffect(controls, ui.isPlaying, touchedAt, qualityOpen) {
        if (controls && ui.isPlaying && !qualityOpen) { delay(3_000); controls = false }
    }
    fun touch() { touchedAt = System.currentTimeMillis(); controls = true }
    LaunchedEffect(controls) { if (!controls) menu = null }
    LaunchedEffect(hideControls) { if (hideControls) controls = false }

    // Double tap on the left / right third: back / forward 10 s. Taps on the same side right after keep adding 10 s.
    val canSeek = !now.detail.item.isLive
    var seekSide by remember { mutableIntStateOf(0) }
    var seekSeconds by remember { mutableIntStateOf(0) }
    var seekAt by remember { mutableLongStateOf(0L) }
    LaunchedEffect(seekAt) { if (seekAt > 0) { delay(800); seekSide = 0; seekSeconds = 0 } }
    fun seekTap(side: Int) {
        if (side != seekSide) seekSeconds = 0
        seekSide = side; seekSeconds += 10; seekAt = System.currentTimeMillis()
        if (side < 0) player.seekBack() else player.seekForward()
    }

    BoxWithConstraints(
        modifier
            .background(Color.Black)
            .pointerInput(canSeek) {
                fun sideOf(x: Float) = when {
                    x < size.width / 3f -> -1
                    x > size.width * 2f / 3f -> 1
                    else -> 0
                }
                detectTapGestures(
                    onTap = { o ->
                        val side = sideOf(o.x)
                        if (canSeek && side != 0 && side == seekSide) seekTap(side)
                        else if (controls) controls = false else touch()
                    },
                    onDoubleTap = { o ->
                        val side = sideOf(o.x)
                        if (canSeek && side != 0) seekTap(side)
                        else if (controls) controls = false else touch()
                    }
                )
            }
    ) {
        VideoSurface(player, now, Modifier.fillMaxSize(), showAudioIcon = !controls, hasFrame = ui.hasFrame, captionsAside = if (!controls) 0 else if (maxHeight >= 260.dp) 1 else 2)

        if (ui.buffering && !controls) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Obsidian.Progress, strokeWidth = 3.dp)
        }
        val skipNotice by PlayerHolder.skipNotice.collectAsState()
        skipNotice?.let { msg ->
            Text(
                msg, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text,
                modifier = Modifier.align(Alignment.TopCenter).padding(10.dp)
                    .clip(RoundedCornerShape(8.dp)).background(Obsidian.Background.copy(alpha = 0.8f))
                    .padding(horizontal = 10.dp, vertical = 6.dp)
            )
        }

        ui.error?.let { msg ->
            Column(Modifier.align(Alignment.Center), horizontalAlignment = Alignment.CenterHorizontally) {
                Text(msg, color = Obsidian.Text, fontSize = 14.sp)
                ObsidianTextAction("Retry", { player.prepare(); player.play() })
            }
        }

        if (controls && ui.error == null) {
            // Light dim + soft gradients behind the top and bottom rows (the picture stays visible)
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.32f)))
            Box(
                Modifier.align(Alignment.TopCenter).fillMaxWidth().height(72.dp)
                    .background(Brush.verticalGradient(listOf(Color.Black.copy(alpha = 0.55f), Color.Transparent)))
            )
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(88.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.65f))))
            )

            // Breathing room from the edges (like the site's player): wider in fullscreen
            val edge = if (fullscreen) 20.dp else 8.dp
            // Top left: chevron down back to where the video was opened from (inline only, like the site's app)
            if (onBack != null && !fullscreen) {
                IconAction(Icons.ChevronDown, "Back", { onBack() },
                    Modifier.align(Alignment.TopStart).padding(top = edge * 0.6f + 4.dp, start = edge))
            }
            // Top right: captions, audio only, settings
            Row(
                Modifier.align(Alignment.TopEnd).padding(top = edge * 0.6f + 4.dp, end = edge),
                horizontalArrangement = Arrangement.spacedBy(if (fullscreen) 12.dp else 4.dp),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (captions.isNotEmpty() && !now.audioOnly) {
                    IconAction(
                        Icons.Captions, if (now.subtitleKey != null) "Captions on" else "Captions",
                        { touch(); menu = if (menu == "cc") null else "cc" },
                        tint = if (now.subtitleKey != null) Obsidian.Text else Obsidian.TextMuted
                    )
                }
                if (!now.detail.item.isLive) {
                    IconAction(
                        if (now.audioOnly) Icons.Video else Icons.Headphones,
                        if (now.audioOnly) "Play video" else "Audio only",
                        { touch(); PlayerHolder.setAudioOnly(!now.audioOnly) }
                    )
                }
                // One gear for quality + audio language track
                if (hasQuality || hasAudioTracks) {
                    IconAction(Icons.Gear, "Player settings", { touch(); menu = if (menu == null) "settings" else null })
                }
            }

            // Center: -10 s · play / pause · +10 s, sized by the player height, in the true center of the video
            val playSize = (maxHeight * 0.30f).coerceIn(52.dp, 80.dp)
            val sideSize = (playSize * 0.72f).coerceIn(48.dp, 60.dp)
            Row(
                Modifier.align(Alignment.Center),
                horizontalArrangement = Arrangement.spacedBy(playSize * 0.55f),
                verticalAlignment = Alignment.CenterVertically
            ) {
                if (!now.detail.item.isLive) SeekTenAction(forward = false, size = sideSize) { touch(); player.seekBack() }
                Box(
                    Modifier.size(playSize).clip(RoundedCornerShape(50)).background(Obsidian.Background.copy(alpha = 0.45f))
                        .clickable { touch(); if (player.isPlaying) player.pause() else { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() } },
                    contentAlignment = Alignment.Center
                ) {
                    if (ui.buffering) CircularProgressIndicator(Modifier.size(playSize * 0.5f), color = Obsidian.Text, strokeWidth = 3.dp)
                    else Icon(
                        if (ui.isPlaying) Icons.Pause else Icons.Play, if (ui.isPlaying) "Pause" else "Play",
                        tint = Obsidian.Text, modifier = Modifier.size(playSize * 0.56f)
                    )
                }
                if (!now.detail.item.isLive) SeekTenAction(forward = true, size = sideSize) { touch(); player.seekForward() }
            }

            // Bottom: time left, fullscreen right, thin seek bar on the bottom edge
            Column(Modifier.align(Alignment.BottomCenter).fillMaxWidth().padding(bottom = if (fullscreen) 14.dp else 4.dp)) {
                Row(Modifier.fillMaxWidth().padding(start = edge + 8.dp, end = edge), verticalAlignment = Alignment.CenterVertically) {
                    if (now.detail.item.isLive) {
                        Text("LIVE", color = Obsidian.Error, fontSize = 12.sp, fontWeight = FontWeight.Medium, modifier = Modifier.weight(1f))
                    } else {
                        Row(Modifier.weight(1f)) {
                            Text(Format.clock(ui.position), color = Obsidian.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium)
                            Text(" / ${Format.clock(ui.duration)}", color = Obsidian.TextMuted, fontSize = 13.sp)
                        }
                    }
                    if (onMore != null && now.detail.related.isNotEmpty()) {
                        Row(
                            Modifier.heightIn(min = 48.dp).clip(RoundedCornerShape(24.dp)).clickable { onMore() }
                                .padding(horizontal = 12.dp),
                            verticalAlignment = Alignment.CenterVertically
                        ) {
                            Icon(Icons.ChevronUp, null, tint = Obsidian.Text, modifier = Modifier.size(18.dp))
                            Text("More videos", color = Obsidian.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium,
                                modifier = Modifier.padding(start = 6.dp))
                        }
                    }
                    IconAction(
                        if (fullscreen) Icons.FullscreenExit else Icons.Fullscreen,
                        if (fullscreen) "Exit fullscreen" else "Fullscreen",
                        { touch(); onFullscreen(!fullscreen) }
                    )
                }
                if (!now.detail.item.isLive && ui.duration > 0) {
                    SeekBar(
                        fraction = ui.position.toFloat() / ui.duration,
                        onSeeking = { touch() },
                        onSeek = { f -> player.seekTo((f * ui.duration).toLong()) },
                        modifier = Modifier.fillMaxWidth().padding(horizontal = edge + 8.dp)
                    )
                }
            }
        }
        // Menus slide up from the bottom of the screen (works the same inline, fullscreen and on a HU)
        menu?.let { m ->
            val quality = now.quality ?: ui.videoHeight.takeIf { it > 0 }?.let { "${it}p" } ?: "Auto"
            val track = audioChoices.firstOrNull { it.id == now.audioTrackId }?.label.orEmpty()
            val caption = if (now.subtitleKey == null) "Off" else captions.firstOrNull { it.key == now.subtitleKey }?.let { Tracks.subtitleLabel(it) } ?: "Off"
            PlayerSheet(onDismiss = { menu = null }) {
                when (m) {
                    "settings" -> {
                        if (hasQuality) SheetRow(Icons.Video, "Quality", quality) { menu = "quality" }
                        if (hasAudioTracks) SheetRow(Icons.Headphones, "Audio track", track) { menu = "audio" }
                        if (captions.isNotEmpty() && !now.audioOnly) SheetRow(Icons.Captions, "Captions", caption) { menu = "cc" }
                    }
                    "quality" -> {
                        SheetTitle("Max quality") { menu = "settings" }
                        val cap = PlayerPrefs.qualityCap(context)
                        PlayerPrefs.CAPS.forEach { c ->
                            SheetOption("${c}p", c == cap) {
                                PlayerPrefs.setQualityCap(context, c); menu = null; touch()
                                PlayerHolder.reloadForQuality()
                            }
                        }
                    }
                    "audio" -> {
                        SheetTitle("Audio track") { menu = "settings" }
                        audioChoices.forEach { a ->
                            SheetOption(a.label, a.id == now.audioTrackId) { menu = null; touch(); PlayerHolder.setAudioTrack(a.id) }
                        }
                    }
                    "cc" -> {
                        SheetTitle("Captions") { menu = "settings" }
                        SheetOption("Off", now.subtitleKey == null) { menu = null; touch(); PlayerHolder.setSubtitle(null) }
                        captions.forEach { c ->
                            SheetOption(Tracks.subtitleLabel(c), c.key == now.subtitleKey) { menu = null; touch(); PlayerHolder.setSubtitle(c.key) }
                        }
                    }
                }
            }
        }
        // Double-tap seek feedback on the tapped side
        if (seekSide != 0) {
            val left = seekSide < 0
            Box(
                Modifier.align(if (left) Alignment.CenterStart else Alignment.CenterEnd)
                    .fillMaxHeight().fillMaxWidth(0.36f)
                    .clip(if (left) RoundedCornerShape(topEndPercent = 50, bottomEndPercent = 50) else RoundedCornerShape(topStartPercent = 50, bottomStartPercent = 50))
                    .background(Color.White.copy(alpha = 0.10f)),
                contentAlignment = Alignment.Center
            ) {
                Column(horizontalAlignment = Alignment.CenterHorizontally) {
                    Icon(if (left) Icons.Replay10 else Icons.Forward10, null, tint = Obsidian.Text, modifier = Modifier.size(32.dp))
                    Text("$seekSeconds seconds", color = Obsidian.Text, fontSize = 12.sp, fontWeight = FontWeight.Medium)
                }
            }
        }
    }
}

/**
 * Fullscreen player. Swipe up (or "More videos") shows a row of related videos along the bottom that scrolls
 * sideways; swipe down or Back hides it (swipe down again leaves fullscreen). The video keeps playing.
 */
@Composable
fun FullscreenPlayer(now: NowPlaying, onFullscreen: (Boolean) -> Unit, onOpen: (io.github.otnansirk.nontoon.data.VideoItem) -> Unit) {
    var more by remember { mutableStateOf(false) }
    val related = now.detail.related
    if (related.isEmpty()) more = false
    androidx.activity.compose.BackHandler(enabled = more) { more = false }
    Box(
        Modifier.fillMaxSize().background(Color.Black)
            .pointerInput(related.isNotEmpty()) {
                var dy = 0f
                detectVerticalDragGestures(
                    onDragStart = { dy = 0f },
                    onVerticalDrag = { _, d -> dy += d },
                    onDragEnd = {
                        when {
                            dy < -60f && related.isNotEmpty() -> more = true
                            dy > 60f && more -> more = false
                            dy > 60f -> onFullscreen(false) // swipe down with nothing open leaves fullscreen
                        }
                    },
                )
            }
    ) {
        PlayerBox(now, fullscreen = true, onFullscreen = onFullscreen, modifier = Modifier.fillMaxSize(), onMore = { more = true }, hideControls = more)
        // While the row is open, a tap on the video closes it (instead of showing the controls)
        if (more) Box(Modifier.fillMaxSize().pointerInput(Unit) { detectTapGestures { more = false } })
        androidx.compose.animation.AnimatedVisibility(
            visible = more,
            modifier = Modifier.align(Alignment.BottomCenter),
            enter = androidx.compose.animation.slideInVertically { it } + androidx.compose.animation.fadeIn(),
            exit = androidx.compose.animation.slideOutVertically { it } + androidx.compose.animation.fadeOut(),
        ) {
            Column(
                Modifier.fillMaxWidth()
                    .background(Brush.verticalGradient(0f to Color.Transparent, 0.35f to Obsidian.Background.copy(alpha = 0.94f), 1f to Obsidian.Background))
                    .padding(top = 28.dp, bottom = 16.dp)
            ) {
                Row(Modifier.fillMaxWidth().padding(horizontal = 24.dp), verticalAlignment = Alignment.CenterVertically) {
                    Text("More videos", color = Obsidian.Text, fontSize = 15.sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.weight(1f))
                    IconAction(Icons.ChevronDown, "Hide more videos", { more = false })
                }
                androidx.compose.foundation.lazy.LazyRow(
                    contentPadding = PaddingValues(horizontal = 24.dp),
                    horizontalArrangement = Arrangement.spacedBy(12.dp),
                ) {
                    items(related, key = { it.url }) { v ->
                        Column(
                            Modifier.width(176.dp).clip(RoundedCornerShape(10.dp)).clickable { more = false; onOpen(v) }
                        ) {
                            Thumbnail(v, Modifier.fillMaxWidth().aspectRatio(16f / 9f).clip(RoundedCornerShape(10.dp)))
                            Text(v.title, color = Obsidian.Text, fontSize = 13.sp, fontWeight = FontWeight.Medium, maxLines = 2,
                                overflow = TextOverflow.Ellipsis, lineHeight = 17.sp, modifier = Modifier.padding(top = 8.dp, end = 4.dp))
                            Text(v.channel, color = Obsidian.TextMuted, fontSize = 12.sp, maxLines = 1, overflow = TextOverflow.Ellipsis,
                                modifier = Modifier.padding(top = 2.dp))
                        }
                    }
                }
            }
        }
    }
}

/** −10 / +10 s button: circular arrow with the number inside (≥48 dp touch target). */
@Composable
private fun SeekTenAction(forward: Boolean, size: androidx.compose.ui.unit.Dp, onClick: () -> Unit) {
    Box(
        Modifier.size(size).clip(RoundedCornerShape(50)).clickable(onClick = onClick),
        contentAlignment = Alignment.Center
    ) {
        Icon(
            if (forward) Icons.Forward10 else Icons.Replay10, if (forward) "Forward 10 seconds" else "Back 10 seconds",
            tint = Obsidian.Text, modifier = Modifier.size(size * 0.62f)
        )
        Text("10", color = Obsidian.Text, fontSize = (size.value * 0.19f).sp, fontWeight = FontWeight.SemiBold, modifier = Modifier.offset(y = size * 0.02f))
    }
}

/** Bottom sheet for the player menus, in the Obsidian colours (no drag handle, no borders). */
@kotlin.OptIn(androidx.compose.material3.ExperimentalMaterial3Api::class)
@Composable
private fun PlayerSheet(onDismiss: () -> Unit, content: @Composable () -> Unit) {
    androidx.compose.material3.ModalBottomSheet(
        onDismissRequest = onDismiss,
        sheetState = androidx.compose.material3.rememberModalBottomSheetState(skipPartiallyExpanded = true),
        containerColor = Obsidian.Panel,
        contentColor = Obsidian.Text,
        scrimColor = Color.Black.copy(alpha = 0.45f),
        dragHandle = null,
        sheetMaxWidth = 640.dp,
        shape = RoundedCornerShape(topStart = 16.dp, topEnd = 16.dp),
    ) {
        Column(
            Modifier.fillMaxWidth().heightIn(max = 480.dp).verticalScroll(rememberScrollState())
                .padding(top = 10.dp, bottom = 16.dp)
        ) { content() }
    }
}

/** Settings row: icon, name, current value, chevron. */
@Composable
private fun SheetRow(icon: androidx.compose.ui.graphics.vector.ImageVector, label: String, value: String, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 52.dp).clickable(onClick = onClick).padding(horizontal = 20.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(icon, null, tint = Obsidian.Text, modifier = Modifier.size(22.dp))
        Text(label, fontSize = 15.sp, color = Obsidian.Text, modifier = Modifier.padding(start = 18.dp).weight(1f))
        Text(value, fontSize = 13.sp, color = Obsidian.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis,
            modifier = Modifier.padding(start = 12.dp).widthIn(max = 220.dp))
        Icon(Icons.ChevronRight, null, tint = Obsidian.TextMuted, modifier = Modifier.padding(start = 6.dp).size(18.dp))
    }
}

/** Sub-menu title with a back arrow to the settings list. */
@Composable
private fun SheetTitle(title: String, onBack: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onBack).padding(horizontal = 12.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Icon(Icons.Back, "Back", tint = Obsidian.Text, modifier = Modifier.size(22.dp))
        Text(title, fontSize = 15.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text, modifier = Modifier.padding(start = 14.dp))
    }
}

/** Choice row: a check mark in front of the selected one. */
@Composable
private fun SheetOption(label: String, selected: Boolean, onClick: () -> Unit) {
    Row(
        Modifier.fillMaxWidth().heightIn(min = 48.dp).clickable(onClick = onClick).padding(horizontal = 20.dp, vertical = 6.dp),
        verticalAlignment = Alignment.CenterVertically
    ) {
        Box(Modifier.size(22.dp)) { if (selected) Icon(Icons.Check, "Selected", tint = Obsidian.Text, modifier = Modifier.size(22.dp)) }
        Text(label, fontSize = 15.sp, color = if (selected) Obsidian.Text else Obsidian.TextMuted,
            fontWeight = if (selected) FontWeight.Medium else FontWeight.Normal, modifier = Modifier.padding(start = 18.dp))
    }
}

/** Thin seek bar (4 dp track, 32 dp touch height): tap or drag to seek; seeks on release. */
@Composable
fun SeekBar(fraction: Float, onSeeking: () -> Unit, onSeek: (Float) -> Unit, modifier: Modifier = Modifier) {
    var drag by remember { mutableStateOf<Float?>(null) }
    val shown = (drag ?: fraction).coerceIn(0f, 1f)
    Canvas(
        modifier
            .height(32.dp)
            .pointerInput(Unit) {
                detectTapGestures { o -> onSeek((o.x / size.width).coerceIn(0f, 1f)) }
            }
            .pointerInput(Unit) {
                detectHorizontalDragGestures(
                    onDragStart = { o -> drag = (o.x / size.width).coerceIn(0f, 1f); onSeeking() },
                    onDragEnd = { drag?.let(onSeek); drag = null },
                    onDragCancel = { drag = null },
                    onHorizontalDrag = { change, _ -> drag = (change.position.x / size.width).coerceIn(0f, 1f); onSeeking() }
                )
            }
    ) {
        val y = size.height / 2
        val track = 4.dp.toPx()
        drawLine(Obsidian.Track, Offset(0f, y), Offset(size.width, y), strokeWidth = track, cap = StrokeCap.Round)
        drawLine(Obsidian.Selected, Offset(0f, y), Offset(size.width * shown, y), strokeWidth = track, cap = StrokeCap.Round)
        drawCircle(Obsidian.Text, radius = (if (drag != null) 9.dp else 7.dp).toPx(), center = Offset(size.width * shown, y))
    }
}

/** Bottom bar while something plays and its page is not on screen. */
@Composable
fun MiniPlayer(now: NowPlaying, onOpen: () -> Unit, modifier: Modifier = Modifier, showPicture: Boolean = true) {
    val context = LocalContext.current
    val player = remember { PlayerHolder.player(context) }
    val ui = rememberPlayerUiState(player)
    Row(
        modifier
            .fillMaxWidth()
            .height(64.dp)
            .background(Obsidian.Panel)
            .clickable(onClick = onOpen)
            .padding(horizontal = 10.dp),
        verticalAlignment = Alignment.CenterVertically,
        horizontalArrangement = Arrangement.spacedBy(10.dp)
    ) {
        // The playing video itself (small), or the thumbnail in audio-only mode. showPicture = false shows only the
        // thumbnail (the video page's player is moving into / out of this spot).
        val pic = Modifier.width(80.dp).height(45.dp).clip(RoundedCornerShape(6.dp)).background(Obsidian.SubPanel)
        when {
            // Stand-in while the video page's player moves into / out of this spot: the thumbnail, never a black box
            !showPicture -> AsyncImage(
                model = now.detail.item.thumbnailUrl, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop, modifier = pic
            )
            !now.audioOnly -> {
                // A new surface shows nothing until the player draws into it: keep the thumbnail over it until then
                // (or 600 ms at most) so the hand-over from the big player doesn't flash black
                var drawn by remember { mutableStateOf(false) }
                DisposableEffect(player) {
                    val l = object : Player.Listener { override fun onRenderedFirstFrame() { drawn = true } }
                    player.addListener(l)
                    onDispose { player.removeListener(l) }
                }
                LaunchedEffect(Unit) { delay(600); drawn = true }
                VideoSurface(player, now, pic, showAudioIcon = false, hasFrame = drawn, captionsAside = 2)
            }
            else -> AsyncImage(
                model = now.detail.item.thumbnailUrl, contentDescription = null,
                contentScale = androidx.compose.ui.layout.ContentScale.Crop,
                modifier = pic
            )
        }
        Column(Modifier.weight(1f)) {
            Text(now.detail.item.title, fontSize = 13.sp, color = Obsidian.Text, maxLines = 1, overflow = TextOverflow.Ellipsis, fontWeight = FontWeight.Medium)
            Text(
                (if (now.audioOnly) "Audio only · " else "") + now.detail.item.channel,
                fontSize = 12.sp, color = Obsidian.TextMuted, maxLines = 1, overflow = TextOverflow.Ellipsis
            )
        }
        IconAction(if (ui.isPlaying) Icons.Pause else Icons.Play, if (ui.isPlaying) "Pause" else "Play", {
            if (player.isPlaying) player.pause() else player.play()
        })
        IconAction(Icons.Close, "Stop", { PlayerHolder.stop() }, tint = Obsidian.TextMuted)
    }
}
