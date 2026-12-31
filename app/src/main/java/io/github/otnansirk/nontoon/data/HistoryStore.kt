package io.github.otnansirk.nontoon.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.withContext
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

data class WatchEntry(val item: VideoItem, val watchedAt: Long, val positionMs: Long = 0)

/**
 * Watch + search history, stored only on the device as a small JSON file (no database needed at this size).
 * Newest first; watch history capped at [MAX_WATCH], searches at [MAX_SEARCH].
 */
class HistoryStore(context: Context) {
    private val file = File(context.filesDir, "history.json")
    private val _watched = MutableStateFlow<List<WatchEntry>>(emptyList())
    private val _searches = MutableStateFlow<List<String>>(emptyList())
    val watched: StateFlow<List<WatchEntry>> = _watched.asStateFlow()
    val searches: StateFlow<List<String>> = _searches.asStateFlow()

    suspend fun load() = withContext(Dispatchers.IO) {
        if (!file.exists()) return@withContext
        runCatching {
            val root = JSONObject(file.readText())
            _watched.value = root.optJSONArray("watched")?.let { arr ->
                (0 until arr.length()).mapNotNull { i -> arr.optJSONObject(i)?.toEntry() }
            }.orEmpty()
            _searches.value = root.optJSONArray("searches")?.let { arr ->
                (0 until arr.length()).map { arr.optString(it) }.filter { it.isNotBlank() }
            }.orEmpty()
        }
    }

    suspend fun addWatched(item: VideoItem) {
        val old = _watched.value.firstOrNull { it.item.url == item.url }
        _watched.value = (listOf(WatchEntry(item, System.currentTimeMillis(), old?.positionMs ?: 0)) +
            _watched.value.filter { it.item.url != item.url }).take(MAX_WATCH)
        save()
    }

    suspend fun setPosition(url: String, positionMs: Long) {
        _watched.value = _watched.value.map { if (it.item.url == url) it.copy(positionMs = positionMs) else it }
        save()
    }

    fun positionOf(url: String): Long = _watched.value.firstOrNull { it.item.url == url }?.positionMs ?: 0

    suspend fun addSearch(query: String) {
        val q = query.trim()
        if (q.isEmpty()) return
        _searches.value = (listOf(q) + _searches.value.filter { !it.equals(q, ignoreCase = true) }).take(MAX_SEARCH)
        save()
    }

    suspend fun removeWatched(url: String) {
        _watched.value = _watched.value.filter { it.item.url != url }
        save()
    }

    /**
     * Merges imported watches (e.g. from Google Takeout) into the history without removing anything: a video already
     * here keeps its saved position and details and takes the later watch time. Returns how many were new.
     */
    suspend fun importWatched(list: List<TakeoutImport.Watched>): Int {
        val byUrl = _watched.value.associateBy { it.item.url }.toMutableMap()
        var added = 0
        for (w in list) {
            val old = byUrl[w.item.url]
            if (old == null) { byUrl[w.item.url] = WatchEntry(w.item, w.watchedAt); added++ }
            else if (w.watchedAt > old.watchedAt) byUrl[w.item.url] = old.copy(watchedAt = w.watchedAt)
        }
        _watched.value = byUrl.values.sortedByDescending { it.watchedAt }.take(MAX_WATCH)
        save()
        return added
    }

    /** History for a backup file (local thumbnails swapped for the site's, so they work on another device). */
    fun exportJson(): JSONObject = JSONObject()
        .put("watched", JSONArray().apply { _watched.value.forEach { put(it.copy(item = it.item.portable()).toJson()) } })
        .put("searches", JSONArray(_searches.value))

    /**
     * Merges a backup's history: nothing removed; for a video in both, the later watch wins (with its position).
     * Searches from the backup are added after ours. Returns how many videos were new.
     */
    suspend fun importJson(root: JSONObject): Int {
        val incoming = root.optJSONArray("watched")?.let { arr -> (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toEntry() } }.orEmpty()
        val byUrl = _watched.value.associateBy { it.item.url }.toMutableMap()
        var added = 0
        for (e in incoming) {
            val old = byUrl[e.item.url]
            if (old == null) { byUrl[e.item.url] = e; added++ }
            else if (e.watchedAt > old.watchedAt) byUrl[e.item.url] = old.copy(watchedAt = e.watchedAt, positionMs = e.positionMs)
        }
        _watched.value = byUrl.values.sortedByDescending { it.watchedAt }.take(MAX_WATCH)
        val searches = root.optJSONArray("searches")?.let { arr -> (0 until arr.length()).map { arr.optString(it) } }.orEmpty()
        _searches.value = (_searches.value + searches.filter { q -> q.isNotBlank() && _searches.value.none { it.equals(q, true) } })
            .distinctBy { it.lowercase() }.take(MAX_SEARCH)
        save()
        return added
    }

    suspend fun clearWatched() {
        _watched.value = emptyList()
        save()
    }

    suspend fun clearSearches() {
        _searches.value = emptyList()
        save()
    }

    private suspend fun save() = withContext(Dispatchers.IO) {
        val root = JSONObject()
            .put("watched", JSONArray().apply { _watched.value.forEach { put(it.toJson()) } })
            .put("searches", JSONArray(_searches.value))
        val tmp = File(file.parentFile, "history.json.tmp")
        tmp.writeText(root.toString())
        tmp.renameTo(file)
    }

    private fun WatchEntry.toJson() = item.toJson().put("watchedAt", watchedAt).put("positionMs", positionMs)

    private fun JSONObject.toEntry(): WatchEntry? {
        val item = toVideoItem() ?: return null
        return WatchEntry(item, optLong("watchedAt"), optLong("positionMs"))
    }

    companion object {
        const val MAX_WATCH = 2000 // room for an imported history; ~0.5 MB of JSON
        const val MAX_SEARCH = 30
    }
}

internal fun VideoItem.toJson(): JSONObject = JSONObject()
    .put("url", url).put("title", title).put("channel", channel).put("channelUrl", channelUrl)
    .put("duration", durationSec).put("thumb", thumbnailUrl).put("views", viewCount)
    .put("uploadedAt", uploadedAt ?: -1L).put("live", isLive)

internal fun JSONObject.toVideoItem(): VideoItem? {
    val url = optString("url").takeIf { it.isNotEmpty() } ?: return null
    return VideoItem(
        url = url,
        title = optString("title"),
        channel = optString("channel"),
        channelUrl = optString("channelUrl").takeIf { it.isNotEmpty() && it != "null" },
        durationSec = optLong("duration", -1),
        thumbnailUrl = optString("thumb").takeIf { it.isNotEmpty() && it != "null" },
        viewCount = optLong("views", -1),
        uploadedAt = optLong("uploadedAt", -1).takeIf { it > 0 },
        isLive = optBoolean("live"),
    )
}
