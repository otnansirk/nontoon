package io.github.otnansirk.nontoon

import android.os.Bundle
import androidx.activity.ComponentActivity
import androidx.activity.compose.BackHandler
import androidx.activity.compose.setContent
import androidx.activity.enableEdgeToEdge
import androidx.compose.foundation.background
import androidx.compose.foundation.layout.Box
import androidx.compose.foundation.layout.Column
import androidx.compose.foundation.layout.fillMaxSize
import androidx.compose.foundation.layout.safeDrawingPadding
import androidx.compose.foundation.layout.BoxWithConstraints
import androidx.compose.runtime.Composable
import androidx.compose.runtime.LaunchedEffect
import androidx.compose.runtime.DisposableEffect
import androidx.compose.runtime.collectAsState
import androidx.compose.runtime.getValue
import androidx.compose.runtime.mutableStateOf
import androidx.compose.runtime.remember
import androidx.compose.runtime.rememberCoroutineScope
import androidx.compose.runtime.setValue
import androidx.compose.ui.Modifier
import androidx.compose.ui.graphics.Color
import androidx.compose.ui.platform.LocalContext
import androidx.compose.ui.unit.dp
import androidx.core.view.WindowCompat
import androidx.core.view.WindowInsetsCompat
import androidx.core.view.WindowInsetsControllerCompat
import io.github.otnansirk.nontoon.player.PlayerHolder
import io.github.otnansirk.nontoon.ui.Navigator
import io.github.otnansirk.nontoon.ui.Screen
import io.github.otnansirk.nontoon.ui.components.MiniPlayer
import io.github.otnansirk.nontoon.ui.components.PlayerBox
import io.github.otnansirk.nontoon.ui.screens.HomeScreen
import io.github.otnansirk.nontoon.ui.screens.HistoryScreen
import io.github.otnansirk.nontoon.ui.screens.SearchScreen
import io.github.otnansirk.nontoon.ui.screens.SettingsScreen
import io.github.otnansirk.nontoon.ui.screens.VideoScreen
import io.github.otnansirk.nontoon.ui.theme.NontoonTheme
import io.github.otnansirk.nontoon.ui.theme.Obsidian
import kotlinx.coroutines.launch

class MainActivity : ComponentActivity() {
    override fun onCreate(savedInstanceState: Bundle?) {
        super.onCreate(savedInstanceState)
        enableEdgeToEdge()
        // Continue downloads that were waiting when the app was closed
        io.github.otnansirk.nontoon.download.Downloads.start(this)
        val app = application as NontoonApp
        if (savedInstanceState == null) takeBackupFile(intent)
        setContent {
            NontoonTheme {
                Box(Modifier.fillMaxSize()) {
                    // Once per process start (not on rotation or when returning from the background)
                    var splash by remember { mutableStateOf(!splashShown) }
                    // First frame = splash only (fast hand-over from the system splash); Home starts one frame later
                    var rootReady by remember { mutableStateOf(!splash) }
                    LaunchedEffect(Unit) { androidx.compose.runtime.withFrameNanos { }; rootReady = true }
                    if (rootReady) NontoonRoot(app)
                    if (splash) io.github.otnansirk.nontoon.ui.components.Splash(onDone = { splash = false; splashShown = true })
                }
            }
        }
    }

    override fun onNewIntent(intent: android.content.Intent) {
        super.onNewIntent(intent)
        takeBackupFile(intent)
    }

    /** "Open with Nontoon" on a backup file: Settings → Personalize asks before importing it. */
    private fun takeBackupFile(intent: android.content.Intent?) {
        intent ?: return
        val uri = when (intent.action) {
            android.content.Intent.ACTION_VIEW -> intent.data
            android.content.Intent.ACTION_SEND -> androidx.core.content.IntentCompat.getParcelableExtra(intent, android.content.Intent.EXTRA_STREAM, android.net.Uri::class.java)
            else -> null
        } ?: return
        io.github.otnansirk.nontoon.data.Backup.pending.value = uri
    }

    companion object {
        /** The cold-start splash already ran in this process. */
        private var splashShown = false
    }

    // Leaving the app (e.g. to the map) while a video plays: keep only the sound, no hidden video decoding.
    override fun onStop() {
        super.onStop()
        val now = PlayerHolder.now.value
        if (now != null && !now.audioOnly && PlayerHolder.player?.playWhenReady == true && !isChangingConfigurations) {
            PlayerHolder.setAudioOnly(true, auto = true)
        }
        // Apply a changed app icon (or the dark/light "Auto" icon) only once the app is out of sight
        if (!isChangingConfigurations) io.github.otnansirk.nontoon.ui.AppIcon.apply(this)
    }

    override fun onStart() {
        super.onStart()
        if (PlayerHolder.now.value?.autoAudio == true) PlayerHolder.setAudioOnly(false)
    }
}

@Composable
private fun NontoonRoot(app: NontoonApp) {
    val nav = remember { Navigator() }
    val scope = rememberCoroutineScope()
    val context = LocalContext.current
    val now by PlayerHolder.now.collectAsState()
    var fullscreen by remember { mutableStateOf(false) }
    if (now == null || now?.audioOnly == true) fullscreen = false

    // A backup file opened from another app: go to Settings (Personalize asks before importing)
    LaunchedEffect(Unit) {
        io.github.otnansirk.nontoon.data.Backup.pending.collect { uri ->
            if (uri != null && nav.current != Screen.Settings) nav.open(Screen.Settings)
        }
    }
    // Play all moved to the next video: the open video page follows it
    LaunchedEffect(Unit) {
        io.github.otnansirk.nontoon.player.PlayQueue.advanced.collect { item ->
            if (nav.current is Screen.Video) nav.open(Screen.Video(item))
        }
    }
    BackHandler(enabled = fullscreen) { fullscreen = false }
    BackHandler(enabled = !fullscreen && nav.canGoBack) { nav.back() }
    SystemBars(hidden = fullscreen)

    BoxWithConstraints(Modifier.fillMaxSize().background(Obsidian.Background)) {
        val playing = now
        if (fullscreen && playing != null) {
            PlayerBox(playing, fullscreen = true, onFullscreen = { fullscreen = it }, modifier = Modifier.fillMaxSize().background(Color.Black))
            return@BoxWithConstraints
        }
        Column(Modifier.fillMaxSize().safeDrawingPadding()) {
            Box(Modifier.weight(1f)) {
                when (val s = nav.current) {
                    Screen.Home -> HomeScreen(
                        history = app.history,
                        feed = app.feed,
                        feeds = app.feeds,
                        onSearch = { nav.open(Screen.Search()) },
                        onOpen = { nav.open(Screen.Video(it)) },
                        onDownloads = { nav.open(Screen.Downloads) },
                        onYou = { nav.open(Screen.You) },
                    )
                    Screen.You -> io.github.otnansirk.nontoon.ui.screens.YouScreen(
                        history = app.history,
                        onBack = nav::back,
                        onSearch = { nav.open(Screen.Search()) },
                        onSettings = { nav.open(Screen.Settings) },
                        onHistory = { nav.open(Screen.History) },
                        onDownloads = { nav.open(Screen.Downloads) },
                        onOpen = { nav.open(Screen.Video(it)) },
                        onOpenPlaylist = { nav.open(Screen.Playlist(it.id)) },
                    )
                    Screen.History -> HistoryScreen(app.history, onBack = nav::back, onOpen = { nav.open(Screen.Video(it)) })
                    is Screen.Playlist -> io.github.otnansirk.nontoon.ui.screens.PlaylistScreen(
                        s.id, onBack = nav::back, onOpen = { nav.open(Screen.Video(it)) },
                    )
                    Screen.Downloads -> io.github.otnansirk.nontoon.ui.screens.DownloadsScreen(onBack = nav::back, onOpen = { nav.open(Screen.Video(it)) })
                    Screen.Settings -> SettingsScreen(history = app.history, feeds = app.feeds, onBack = nav::back)
                    is Screen.Search -> SearchScreen(
                        initialQuery = s.query,
                        history = app.history,
                        onBack = nav::back,
                        onOpen = { nav.open(Screen.Video(it)) },
                        // keep the query in the back stack so returning from a video shows the same results
                        onQueryChanged = { q -> nav.stack[nav.stack.lastIndex] = Screen.Search(q) },
                    )
                    is Screen.Video -> VideoScreen(
                        item = s.item,
                        onBack = nav::back,
                        onSearch = { nav.open(Screen.Search()) },
                        onOpen = { nav.open(Screen.Video(it)) },
                        onPlay = { detail, audioOnly ->
                            val saved = app.history.positionOf(detail.item.url)
                            val durMs = detail.item.durationSec * 1000
                            val start = if (saved > 10_000 && (durMs <= 0 || saved < durMs - 30_000)) saved else 0L
                            PlayerHolder.play(context, detail, audioOnly, start)
                            scope.launch { app.history.addWatched(detail.item) }
                        },
                        now = now,
                        onFullscreen = { fullscreen = it },
                    )
                }
            }
            val onItsPage = (nav.current as? Screen.Video)?.item?.url == playing?.detail?.item?.url
            if (playing != null && !onItsPage) {
                MiniPlayer(playing, onOpen = { nav.open(Screen.Video(playing.detail.item)) })
            }
        }
    }
}

@Composable
private fun SystemBars(hidden: Boolean) {
    val activity = LocalContext.current as? ComponentActivity ?: return
    DisposableEffect(hidden) {
        val c = WindowCompat.getInsetsController(activity.window, activity.window.decorView)
        if (hidden) {
            c.systemBarsBehavior = WindowInsetsControllerCompat.BEHAVIOR_SHOW_TRANSIENT_BARS_BY_SWIPE
            c.hide(WindowInsetsCompat.Type.systemBars())
            // Fullscreen on a phone turns to landscape (either way round), except for portrait videos
            val size = io.github.otnansirk.nontoon.player.PlayerHolder.player(activity).videoSize
            val portraitVideo = size.width > 0 && size.height > size.width
            if (!portraitVideo) activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_SENSOR_LANDSCAPE
        } else {
            c.show(WindowInsetsCompat.Type.systemBars())
            activity.requestedOrientation = android.content.pm.ActivityInfo.SCREEN_ORIENTATION_UNSPECIFIED
        }
        onDispose { }
    }
}
