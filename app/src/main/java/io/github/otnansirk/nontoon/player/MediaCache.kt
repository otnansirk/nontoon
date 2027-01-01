package io.github.otnansirk.nontoon.player

import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.util.UnstableApi
import androidx.media3.database.StandaloneDatabaseProvider
import androidx.media3.datasource.DataSource
import androidx.media3.datasource.DataSpec
import androidx.media3.datasource.PlaceholderDataSource
import androidx.media3.datasource.cache.Cache
import androidx.media3.datasource.cache.CacheDataSource
import androidx.media3.datasource.cache.CacheEvictor
import androidx.media3.datasource.cache.CacheSpan
import androidx.media3.datasource.cache.ContentMetadata
import androidx.media3.datasource.cache.SimpleCache
import io.github.otnansirk.nontoon.data.AudioTrack
import io.github.otnansirk.nontoon.data.SponsorBlock
import io.github.otnansirk.nontoon.data.VideoDetail
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.data.VideoTrack
import io.github.otnansirk.nontoon.data.toJson
import io.github.otnansirk.nontoon.data.toVideoItem
import org.json.JSONObject
import java.io.File
import java.io.OutputStream
import java.util.TreeSet

/**
 * Automatic cache of what is watched (like a music player's song cache; not a download). Progressive files go
 * through it under a stable key (video id + format + language track), since the stream URLs change on every visit.
 * Nothing is shown to the user: a watched video just keeps playing offline as far as it was cached (History /
 * Continue watching). Least recently used goes first when the size limit is reached; it lives in the app's cache
 * folder, so Android may clear it too. Downloads never go through it, and a finished download takes over the
 * matching cached data ([forget]).
 */
@OptIn(UnstableApi::class)
object MediaCache {
    private const val PREFS = "player"
    private const val KEY_GB = "cache_gb"
    val SIZES_GB = listOf(0, 1, 2, 4)
    const val DEFAULT_GB = 1
    const val SCHEME = "cache:"

    private lateinit var app: Context
    private var cache: SimpleCache? = null
    private val evictor = Evictor(DEFAULT_GB * GB)
    private val metaFile by lazy { File(app.filesDir, "media_cache.json") }
    private var meta: JSONObject? = null

    fun gb(context: Context): Int =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getInt(KEY_GB, DEFAULT_GB)

    fun enabled(context: Context) = gb(context) > 0

    /** New size: applies at once; Off empties the cache. */
    fun setGb(context: Context, gb: Int) {
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putInt(KEY_GB, gb).apply()
        val c = get(context)
        synchronized(this) {
            evictor.max = gb * GB
            if (gb == 0) {
                c.keys.toList().forEach { runCatching { c.removeResource(it) } }
                meta = JSONObject(); saveMeta()
            } else evictor.trim(c)
        }
    }

    @Synchronized
    fun get(context: Context): SimpleCache {
        cache?.let { return it }
        app = context.applicationContext
        evictor.max = gb(app).coerceAtLeast(0) * GB
        return SimpleCache(File(app.cacheDir, "media"), evictor, StandaloneDatabaseProvider(app)).also { cache = it }
    }

    /** [upstream] with the cache in front when it is on (only for progressive files with a stable key). */
    fun factory(context: Context, upstream: DataSource.Factory): DataSource.Factory =
        if (!enabled(context)) upstream
        else CacheDataSource.Factory().setCache(get(context)).setUpstreamDataSourceFactory(upstream)

    // --- keys ----------------------------------------------------------------------------------------------------

    private fun itagOf(url: String): String? = runCatching { Uri.parse(url).getQueryParameter("itag") }.getOrNull()

    /** Stable key of a video file; null when it can't have one (cached-offline tracks keep theirs). */
    fun videoKey(item: VideoItem, t: VideoTrack): String? {
        if (t.url.startsWith(SCHEME)) return t.url.removePrefix(SCHEME)
        val id = SponsorBlock.videoId(item.url) ?: return null
        return "$id|v|" + (itagOf(t.url) ?: return null)
    }

    fun audioKey(item: VideoItem, a: AudioTrack): String? {
        if (a.url.startsWith(SCHEME)) return a.url.removePrefix(SCHEME)
        val id = SponsorBlock.videoId(item.url) ?: return null
        return "$id|a|" + (itagOf(a.url) ?: return null) + "|" + (a.trackId ?: "")
    }

    // --- what is cached, so a video can be opened without a connection -------------------------------------------

    /** Remember the tracks being played for [d] (called when the source is built). */
    @Synchronized
    fun remember(context: Context, d: VideoDetail, video: VideoTrack?, audio: AudioTrack?) {
        if (!enabled(context) || d.item.isLive) return
        get(context)
        val m = loadMeta()
        val o = m.optJSONObject(d.item.url) ?: JSONObject()
        o.put("item", d.item.toJson())
        if (video != null) videoKey(d.item, video)?.let { k ->
            o.put("v", JSONObject().put("k", k).put("h", video.height).put("l", video.label)
                .put("m", video.mimeType ?: "").put("c", video.codec ?: "").put("o", video.videoOnly))
        }
        if (audio != null) audioKey(d.item, audio)?.let { k ->
            o.put("a", JSONObject().put("k", k).put("b", audio.bitrateKbps).put("m", audio.mimeType ?: "")
                .put("t", audio.trackId ?: "").put("n", audio.trackName ?: "").put("lc", audio.locale ?: ""))
        }
        m.put(d.item.url, o)
        saveMeta()
    }

    /** A page for [url] built from the cache (no connection); null when nothing playable is cached. */
    @Synchronized
    fun offlineDetail(context: Context, url: String): VideoDetail? {
        if (!enabled(context)) return null
        val c = get(context)
        val o = loadMeta().optJSONObject(url) ?: return null
        val item = o.optJSONObject("item")?.toVideoItem() ?: return null
        val a = o.optJSONObject("a")?.takeIf { c.has(it.optString("k")) } ?: return null
        val v = o.optJSONObject("v")?.takeIf { c.has(it.optString("k")) }
        val audio = AudioTrack(
            SCHEME + a.optString("k"), a.optInt("b"), a.optString("m").ifEmpty { null },
            trackId = a.optString("t").ifEmpty { null }, trackName = a.optString("n").ifEmpty { null },
            locale = a.optString("lc").ifEmpty { null },
        )
        val video = v?.let {
            VideoTrack(SCHEME + it.optString("k"), it.optInt("h"), it.optString("l"), it.optString("m").ifEmpty { null },
                it.optBoolean("o", true), it.optString("c").ifEmpty { null })
        }
        return VideoDetail(item, "", -1, listOfNotNull(video), listOf(audio), null, emptyList())
    }

    private fun Cache.has(key: String) = key.isNotEmpty() && getCachedBytes(key, 0, Long.MAX_VALUE) > 0

    /** The whole file of [key] is cached. */
    fun complete(context: Context, key: String): Boolean {
        if (!enabled(context)) return false
        val c = get(context)
        val len = ContentMetadata.getContentLength(c.getContentMetadata(key))
        return len > 0 && c.getCachedBytes(key, 0, len) >= len
    }

    /** Length of the file of [key] when known (-1 otherwise). */
    fun length(context: Context, key: String): Long =
        if (!enabled(context)) -1 else ContentMetadata.getContentLength(get(context).getContentMetadata(key))

    /** Cached bytes of [key] starting right at [pos] (0 = none). */
    fun cachedFrom(context: Context, key: String, pos: Long): Long {
        if (!enabled(context)) return 0
        return get(context).getCachedLength(key, pos, Long.MAX_VALUE).coerceAtLeast(0)
    }

    /** Copy [len] cached bytes of [key] from [pos] to [out] (no network). */
    fun copy(context: Context, key: String, pos: Long, len: Long, out: OutputStream, onBytes: (Int) -> Unit) {
        val src = CacheDataSource(get(context), PlaceholderDataSource.INSTANCE)
        try {
            src.open(DataSpec.Builder().setUri(Uri.parse(SCHEME + key)).setKey(key).setPosition(pos).setLength(len).build())
            val buf = ByteArray(64 * 1024)
            while (true) {
                val n = src.read(buf, 0, buf.size)
                if (n < 0) break
                out.write(buf, 0, n); onBytes(n)
            }
        } finally { src.close() }
    }

    /** A download of [url] is finished: drop the cached files it now holds (same format + language track). */
    @Synchronized
    fun forget(context: Context, url: String, keys: List<String>) {
        if (!::app.isInitialized && !enabled(context)) return
        val c = get(context)
        keys.forEach { runCatching { c.removeResource(it) } }
        val m = loadMeta()
        val o = m.optJSONObject(url) ?: return
        listOf("v", "a").forEach { f -> if (o.optJSONObject(f)?.optString("k") in keys) o.remove(f) }
        if (!o.has("v") && !o.has("a")) m.remove(url)
        saveMeta()
    }

    private fun loadMeta(): JSONObject {
        meta?.let { return it }
        val m = runCatching { JSONObject(metaFile.readText()) }.getOrElse { JSONObject() }
        // drop videos whose files were evicted (or cleared by Android)
        val c = cache
        if (c != null) {
            m.keys().asSequence().toList().forEach { u ->
                val o = m.optJSONObject(u)
                if (o == null || listOf("v", "a").none { o.optJSONObject(it)?.optString("k")?.let { k -> c.has(k) } == true }) m.remove(u)
            }
        }
        meta = m
        return m
    }

    private fun saveMeta() {
        val m = meta ?: return
        runCatching {
            val tmp = File(metaFile.path + ".tmp")
            tmp.writeText(m.toString())
            tmp.renameTo(metaFile)
        }
    }

    private const val GB = 1024L * 1024 * 1024

    /** Least recently used first, with a size limit that can change while the app runs. */
    private class Evictor(@Volatile var max: Long) : CacheEvictor {
        private val spans = TreeSet<CacheSpan> { a, b ->
            val t = a.lastTouchTimestamp.compareTo(b.lastTouchTimestamp)
            if (t != 0) t else a.compareTo(b)
        }
        private var size = 0L
        private var cacheRef: Cache? = null

        override fun requiresCacheSpanTouches() = true
        override fun onCacheInitialized() {}
        override fun onStartFile(cache: Cache, key: String, position: Long, length: Long) {
            cacheRef = cache
            if (length != C_LENGTH_UNSET) evict(cache, length)
        }
        override fun onSpanAdded(cache: Cache, span: CacheSpan) {
            cacheRef = cache
            spans.add(span); size += span.length
            evict(cache, 0)
        }
        override fun onSpanRemoved(cache: Cache, span: CacheSpan) {
            spans.remove(span); size -= span.length
        }
        override fun onSpanTouched(cache: Cache, oldSpan: CacheSpan, newSpan: CacheSpan) {
            onSpanRemoved(cache, oldSpan); onSpanAdded(cache, newSpan)
        }

        fun trim(cache: Cache) = evict(cache, 0)

        private fun evict(cache: Cache, required: Long) {
            while (size + required > max && spans.isNotEmpty()) cache.removeSpan(spans.first())
        }

        companion object { const val C_LENGTH_UNSET = -1L }
    }
}
