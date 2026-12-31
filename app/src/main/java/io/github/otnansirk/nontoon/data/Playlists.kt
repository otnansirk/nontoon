package io.github.otnansirk.nontoon.data

import android.content.Context
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import kotlinx.coroutines.sync.Semaphore
import kotlinx.coroutines.sync.withPermit
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.util.UUID
import java.util.concurrent.TimeUnit

data class PlaylistEntry(val item: VideoItem, val addedAt: Long)

data class Playlist(val id: String, val name: String, val entries: List<PlaylistEntry>, val createdAt: Long) {
    val cover: String? get() = entries.firstOrNull()?.item?.thumbnailUrl
}

/**
 * Local playlists, stored on the device as one small JSON file. Videos keep the order they were added (new ones go
 * to the end, like the site). Imported playlists (Google Takeout) only carry video ids: titles and channels are
 * filled in afterwards from the site's public oEmbed endpoint.
 */
object Playlists {
    private lateinit var app: Context
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private val _list = MutableStateFlow<List<Playlist>>(emptyList())
    val list: StateFlow<List<Playlist>> = _list.asStateFlow()

    fun init(context: Context) {
        app = context.applicationContext
        _list.value = load()
        if (_list.value.any { pl -> pl.entries.any { it.item.title.isEmpty() } }) fillDetails()
    }

    fun get(id: String): Playlist? = _list.value.firstOrNull { it.id == id }

    fun create(name: String): Playlist {
        val p = Playlist(UUID.randomUUID().toString(), name.trim().ifEmpty { "Playlist" }, emptyList(), System.currentTimeMillis())
        set(listOf(p) + _list.value)
        return p
    }

    fun rename(id: String, name: String) = change(id) { it.copy(name = name.trim().ifEmpty { it.name }) }

    fun delete(id: String) = set(_list.value.filter { it.id != id })

    fun add(id: String, item: VideoItem) = change(id) { p ->
        if (p.entries.any { it.item.url == item.url }) p else p.copy(entries = p.entries + PlaylistEntry(item, System.currentTimeMillis()))
    }

    fun remove(id: String, url: String) = change(id) { p -> p.copy(entries = p.entries.filter { it.item.url != url }) }

    fun contains(id: String, url: String) = get(id)?.entries?.any { it.item.url == url } == true

    /**
     * Adds imported playlists: one with the same name gets the videos it doesn't have yet (nothing is removed), the
     * rest become new playlists. Returns (playlists touched, videos added).
     */
    fun importAll(imported: List<TakeoutImport.ImportedPlaylist>): Pair<Int, Int> {
        var lists = _list.value
        var touched = 0
        var added = 0
        for (ip in imported) {
            if (ip.videos.isEmpty()) continue
            val existing = lists.firstOrNull { it.name.equals(ip.name, ignoreCase = true) }
            val have = existing?.entries?.map { it.item.url }?.toHashSet() ?: hashSetOf()
            val fresh = ip.videos.filter { have.add(it.first.url) }.map { (item, at) -> PlaylistEntry(item, at) }
            if (fresh.isEmpty()) continue
            touched++; added += fresh.size
            lists = if (existing == null) lists + Playlist(UUID.randomUUID().toString(), ip.name, fresh, System.currentTimeMillis())
            else lists.map { if (it.id == existing.id) it.copy(entries = it.entries + fresh) else it }
        }
        set(lists)
        if (added > 0) fillDetails()
        return touched to added
    }

    /** All playlists for a backup file (local thumbnails swapped for the site's). */
    fun exportJson(): JSONArray = JSONArray().apply {
        _list.value.forEach { p ->
            put(JSONObject().put("id", p.id).put("name", p.name).put("createdAt", p.createdAt)
                .put("entries", JSONArray().apply { p.entries.forEach { put(it.item.portable().toJson().put("addedAt", it.addedAt)) } }))
        }
    }

    /**
     * Merges a backup's playlists: the same playlist (same id, or else same name) gets the videos it lacks at the
     * end; others are added. Nothing is removed. Returns (playlists touched, videos added).
     */
    fun importJson(arr: JSONArray): Pair<Int, Int> {
        var lists = _list.value
        var touched = 0
        var added = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val es = o.optJSONArray("entries") ?: JSONArray()
            val entries = (0 until es.length()).mapNotNull { j -> es.optJSONObject(j)?.let { e -> e.toVideoItem()?.let { PlaylistEntry(it, e.optLong("addedAt")) } } }
            val id = o.optString("id"); val name = o.optString("name").ifBlank { "Playlist" }
            val existing = lists.firstOrNull { it.id == id } ?: lists.firstOrNull { it.name.equals(name, true) }
            if (existing == null) {
                lists = lists + Playlist(id.ifBlank { UUID.randomUUID().toString() }, name, entries.distinctBy { it.item.url }, o.optLong("createdAt", System.currentTimeMillis()))
                touched++; added += entries.size
                continue
            }
            val have = existing.entries.map { it.item.url }.toHashSet()
            val fresh = entries.filter { have.add(it.item.url) }
            if (fresh.isEmpty()) continue
            touched++; added += fresh.size
            lists = lists.map { if (it.id == existing.id) it.copy(entries = it.entries + fresh) else it }
        }
        set(lists)
        return touched to added
    }

    // --- details for imported videos (title / channel) ---------------------------------------------------------

    private val http by lazy { OkHttpClient.Builder().callTimeout(15, TimeUnit.SECONDS).build() }
    @Volatile private var filling = false

    /** Fetches title + channel for entries that have none, 4 at a time; unavailable videos get a placeholder. */
    fun fillDetails() {
        if (filling) return
        filling = true
        scope.launch {
            try {
                val missing = _list.value.flatMap { p -> p.entries.filter { it.item.title.isEmpty() }.map { it.item.url } }.distinct()
                val gate = Semaphore(4)
                missing.chunked(20).forEach { batch ->
                    val found = batch.map { url -> async { gate.withPermit { url to oembed(url) } } }.awaitAll().toMap()
                    set(_list.value.map { p ->
                        p.copy(entries = p.entries.map { e -> found[e.item.url]?.let { e.copy(item = it(e.item)) } ?: e })
                    })
                }
            } finally { filling = false }
        }
    }

    /** null = try again later (no connection); otherwise how to update the item. */
    private fun oembed(url: String): ((VideoItem) -> VideoItem)? = runCatching {
        val u = "https://www.youtube.com/oembed".toHttpUrl().newBuilder()
            .addQueryParameter("url", url).addQueryParameter("format", "json").build()
        http.newCall(Request.Builder().url(u).header("User-Agent", OkHttpDownloader.USER_AGENT).build()).execute().use { r ->
            when {
                r.isSuccessful -> {
                    val o = JSONObject(r.body.string())
                    val title = o.optString("title"); val ch = o.optString("author_name"); val chUrl = o.optString("author_url")
                    val f: (VideoItem) -> VideoItem = { it.copy(title = title.ifEmpty { "Video" }, channel = ch, channelUrl = chUrl.ifEmpty { null }) }
                    f
                }
                r.code in 400..499 -> { { it: VideoItem -> it.copy(title = "Unavailable video") } }
                else -> null
            }
        }
    }.getOrNull()

    // --- storage ---------------------------------------------------------------------------------------------------

    private fun change(id: String, f: (Playlist) -> Playlist) = set(_list.value.map { if (it.id == id) f(it) else it })

    private val file get() = File(app.filesDir, "playlists.json")

    @Synchronized
    private fun set(list: List<Playlist>) {
        _list.value = list
        runCatching {
            val arr = JSONArray()
            list.forEach { p ->
                arr.put(JSONObject().put("id", p.id).put("name", p.name).put("createdAt", p.createdAt)
                    .put("entries", JSONArray().apply { p.entries.forEach { put(it.item.toJson().put("addedAt", it.addedAt)) } }))
            }
            val tmp = File(app.filesDir, "playlists.json.tmp")
            tmp.writeText(arr.toString())
            tmp.renameTo(file)
        }
    }

    private fun load(): List<Playlist> = runCatching {
        val arr = JSONArray(file.readText())
        (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val es = o.optJSONArray("entries") ?: JSONArray()
            Playlist(
                o.optString("id"), o.optString("name"),
                (0 until es.length()).mapNotNull { j ->
                    val e = es.optJSONObject(j) ?: return@mapNotNull null
                    e.toVideoItem()?.let { PlaylistEntry(it, e.optLong("addedAt")) }
                },
                o.optLong("createdAt"),
            )
        }
    }.getOrDefault(emptyList())
}
