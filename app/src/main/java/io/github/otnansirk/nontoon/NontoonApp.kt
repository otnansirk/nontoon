package io.github.otnansirk.nontoon

import android.app.Application
import coil3.ImageLoader
import coil3.PlatformContext
import coil3.SingletonImageLoader
import coil3.disk.DiskCache
import coil3.disk.directory
import coil3.memory.MemoryCache
import coil3.network.okhttp.OkHttpNetworkFetcherFactory
import io.github.otnansirk.nontoon.data.Extractor
import io.github.otnansirk.nontoon.data.FeedRepository
import io.github.otnansirk.nontoon.data.FeedStore
import io.github.otnansirk.nontoon.data.HistoryStore
import io.github.otnansirk.nontoon.player.PlayerHolder
import io.github.otnansirk.nontoon.update.UpdateChecker
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.launch

class NontoonApp : Application(), SingletonImageLoader.Factory {
    val appScope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    lateinit var history: HistoryStore private set
    lateinit var feed: FeedRepository private set
    lateinit var feeds: FeedStore private set

    override fun onCreate() {
        super.onCreate()
        Extractor.init(this)
        io.github.otnansirk.nontoon.data.Network.init(this)
        io.github.otnansirk.nontoon.download.Downloads.init(this)
        io.github.otnansirk.nontoon.data.Playlists.init(this)
        // A USB drive / SD card filled on another device: its videos count as downloaded, offline too
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { io.github.otnansirk.nontoon.download.Downloads.relink(this@NontoonApp) } }
        history = HistoryStore(this)
        feed = FeedRepository(this, history)
        feeds = FeedStore(this)
        appScope.launch { history.load() }
        // open the video cache off the main thread (reads its index)
        appScope.launch(kotlinx.coroutines.Dispatchers.IO) { runCatching { io.github.otnansirk.nontoon.player.MediaCache.get(this@NontoonApp) } }
        appScope.launch { runCatching { UpdateChecker.checkDaily(this@NontoonApp) } }
        PlayerHolder.onPosition = { url, pos -> appScope.launch { history.setPosition(url, pos) } }
        // Play all: each next video resumes where it was left and goes into the history like a tapped one
        io.github.otnansirk.nontoon.player.PlayQueue.onStart = { d ->
            appScope.launch { history.addWatched(d.item) }
            val saved = history.positionOf(d.item.url)
            val durMs = d.item.durationSec * 1000
            if (saved > 10_000 && (durMs <= 0 || saved < durMs - 30_000)) saved else 0L
        }
    }

    // Small caches: HUs often have 2-4 GB RAM
    override fun newImageLoader(context: PlatformContext): ImageLoader =
        ImageLoader.Builder(context)
            .components { add(OkHttpNetworkFetcherFactory()) }
            .memoryCache { MemoryCache.Builder().maxSizePercent(context, 0.12).build() }
            .diskCache { DiskCache.Builder().directory(cacheDir.resolve("thumbs")).maxSizeBytes(60L * 1024 * 1024).build() }
            .build()
}
