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
fun VideoSurface(player: Player, now: NowPlaying, modifier: Modifier = Modifier, showAudioIcon: Boolean = true, hasFrame: Boolean = true) {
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
                    }
                },
                update = { it.player = player },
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
) {
    val context = LocalContext.current
    val player = remember { PlayerHolder.player(context) }
    val ui = rememberPlayerUiState(player)
    var controls by remember { mutableStateOf(true) }
    var touchedAt by remember { mutableLongStateOf(System.currentTimeMillis()) }
    var qualityOpen by remember { mutableStateOf(false) }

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
        // Small players (mini sizes) keep the center controls above the bottom bar so they never overlap
        val roomy = maxHeight >= 200.dp
        VideoSurface(player, now, Modifier.fillMaxSize(), showAudioIcon = !controls, hasFrame = ui.hasFrame)

        if (ui.buffering && !controls) {
            CircularProgressIndicator(Modifier.align(Alignment.Center).size(40.dp), color = Obsidian.Progress, strokeWidth = 3.dp)
        }
        val skipNotice by PlayerHolder.skipNotice.collectAsState()
        skipNotice?.let { msg ->
            Text(
                msg, fontSize = 12.sp, fontWeight = FontWeight.Medium, color = Obsidian.Text,
                modifier = Modifier.align(Alignment.TopStart).padding(10.dp)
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
            Box(Modifier.fillMaxSize().background(Color.Black.copy(alpha = 0.55f)))
            Box(
                Modifier.align(Alignment.BottomCenter).fillMaxWidth().height(96.dp)
                    .background(Brush.verticalGradient(listOf(Color.Transparent, Color.Black.copy(alpha = 0.7f))))
            )
            val centerControls: @Composable () -> Unit = {
                    Row(
                        Modifier,
                        horizontalArrangement = Arrangement.spacedBy(28.dp),
                        verticalAlignment = Alignment.CenterVertically
                    ) {
                        if (!now.detail.item.isLive) IconAction(Icons.Replay10, "Back 10 seconds", { touch(); player.seekBack() })
                        Box(
                            Modifier.size(64.dp).clip(RoundedCornerShape(32.dp)).background(Obsidian.Text.copy(alpha = 0.16f))
                                .clickable { touch(); if (player.isPlaying) player.pause() else { if (player.playbackState == Player.STATE_ENDED) player.seekTo(0); player.play() } },
                            contentAlignment = Alignment.Center
                        ) {
                            if (ui.buffering) CircularProgressIndicator(Modifier.size(30.dp), color = Obsidian.Text, strokeWidth = 3.dp)
                            else Icon(if (ui.isPlaying) Icons.Pause else Icons.Play, if (ui.isPlaying) "Pause" else "Play", tint = Obsidian.Text, modifier = Modifier.size(30.dp))
                        }
                        if (!now.detail.item.isLive) IconAction(Icons.Forward10, "Forward 10 seconds", { touch(); player.seekForward() })
                    }
            }
            // Play / pause sits in the true center of the player (like the buffering spinner)
            if (roomy) Box(Modifier.align(Alignment.Center)) { centerControls() }
            Column(Modifier.fillMaxSize()) {
                Box(Modifier.weight(1f).fillMaxWidth(), contentAlignment = Alignment.Center) {
                    if (!roomy) centerControls()
                }
                // bottom bar
                Column(Modifier.fillMaxWidth().padding(horizontal = 10.dp, vertical = 4.dp)) {
                    if (!now.detail.item.isLive && ui.duration > 0) {
                        SeekBar(
                            fraction = ui.position.toFloat() / ui.duration,
                            onSeeking = { touch() },
                            onSeek = { f -> player.seekTo((f * ui.duration).toLong()) },
                            modifier = Modifier.fillMaxWidth().padding(horizontal = 8.dp)
                        )
                    }
                    Row(verticalAlignment = Alignment.CenterVertically) {
                        Text(
                            if (now.detail.item.isLive) "LIVE" else "${Format.clock(ui.position)} / ${Format.clock(ui.duration)}",
                            color = if (now.detail.item.isLive) Obsidian.Error else Obsidian.Text, fontSize = 12.sp,
                            modifier = Modifier.padding(start = 6.dp).weight(1f)
                        )
                        if (!now.audioOnly && !now.detail.item.isLive) {
                            ObsidianTextAction(now.quality ?: ui.videoHeight.takeIf { it > 0 }?.let { "${it}p" } ?: "Auto", { touch(); qualityOpen = !qualityOpen })
                        }
                        if (!now.detail.item.isLive) {
                            IconAction(
                                if (now.audioOnly) Icons.Video else Icons.Headphones,
                                if (now.audioOnly) "Play video" else "Audio only",
                                { touch(); PlayerHolder.setAudioOnly(!now.audioOnly) }
                            )
                        }
                        IconAction(
                            if (fullscreen) Icons.FullscreenExit else Icons.Fullscreen,
                            if (fullscreen) "Exit fullscreen" else "Fullscreen",
                            { touch(); onFullscreen(!fullscreen) }
                        )
                    }
                }
            }
            if (qualityOpen) {
                val cap = PlayerPrefs.qualityCap(context)
                Column(
                    Modifier.align(Alignment.BottomEnd).padding(end = 60.dp, bottom = 52.dp)
                        .clip(RoundedCornerShape(12.dp)).background(Obsidian.Panel).padding(6.dp).width(140.dp)
                ) {
                    Text("Max quality", fontSize = 12.sp, color = Obsidian.TextMuted, modifier = Modifier.padding(8.dp))
                    PlayerPrefs.CAPS.forEach { c ->
                        Box(
                            Modifier.fillMaxWidth().height(44.dp).clip(RoundedCornerShape(8.dp))
                                .background(if (c == cap) Obsidian.Selected else Color.Transparent)
                                .clickable {
                                    PlayerPrefs.setQualityCap(context, c); qualityOpen = false; touch()
                                    PlayerHolder.reloadForQuality()
                                },
                            contentAlignment = Alignment.CenterStart
                        ) {
                            Text("${c}p", fontSize = 14.sp, modifier = Modifier.padding(start = 12.dp),
                                color = if (c == cap) Obsidian.Background else Obsidian.Text, fontWeight = FontWeight.Medium)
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
fun MiniPlayer(now: NowPlaying, onOpen: () -> Unit, modifier: Modifier = Modifier) {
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
        AsyncImage(
            model = now.detail.item.thumbnailUrl, contentDescription = null,
            contentScale = androidx.compose.ui.layout.ContentScale.Crop,
            modifier = Modifier.width(80.dp).height(45.dp).clip(RoundedCornerShape(6.dp)).background(Obsidian.SubPanel)
        )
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
