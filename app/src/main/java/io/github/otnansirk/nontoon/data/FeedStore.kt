package io.github.otnansirk.nontoon.data

import android.content.Context
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject

/** A feed shortcut on Home: search results for [query] ([live] = only live streams). "Home" itself is built in. */
data class Feed(val id: String, val title: String, val query: String, val live: Boolean = false) {
    /** Music / Live / Podcast: their keyword gets the user's country added quietly (Extractor.localize). */
    val builtIn: Boolean get() = FeedStore.DEFAULTS.any { it.id == id }
}

/** The feed shortcuts after "Home", kept in SharedPreferences. Defaults can be removed like custom ones. */
class FeedStore(context: Context) {
    private val prefs = context.getSharedPreferences("feeds", Context.MODE_PRIVATE)
    private val _feeds = MutableStateFlow(load())
    val feeds: StateFlow<List<Feed>> = _feeds.asStateFlow()

    fun add(title: String, query: String, live: Boolean): Feed? {
        val q = query.trim().ifEmpty { return null }
        val existing = _feeds.value.firstOrNull { it.query.equals(q, true) && it.live == live }
        if (existing != null) return existing
        val feed = Feed("c" + System.currentTimeMillis(), title.trim().ifEmpty { q }.replaceFirstChar { it.uppercase() }, q, live)
        save(_feeds.value + feed)
        return feed
    }

    fun remove(id: String) = save(_feeds.value.filterNot { it.id == id })

    /** Feed shortcuts for a backup file. */
    fun exportJson(): JSONArray = JSONArray().apply {
        _feeds.value.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("query", it.query).put("live", it.live)) }
    }

    /** Adds the backup's feeds that aren't here yet (same search + live = same feed). Returns how many were added. */
    fun importJson(arr: JSONArray): Int {
        var list = _feeds.value
        var added = 0
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            val q = o.optString("query").trim().ifEmpty { continue }
            val live = o.optBoolean("live")
            if (list.any { it.query.equals(q, true) && it.live == live }) continue
            val id = o.optString("id").takeIf { id -> id.isNotEmpty() && list.none { it.id == id } } ?: ("c" + System.currentTimeMillis() + i)
            list = list + Feed(id, o.optString("title").ifBlank { q }, q, live)
            added++
        }
        if (added > 0) save(list)
        return added
    }

    private fun save(list: List<Feed>) {
        _feeds.value = list
        prefs.edit().putString(KEY, JSONArray().apply {
            list.forEach { put(JSONObject().put("id", it.id).put("title", it.title).put("query", it.query).put("live", it.live)) }
        }.toString()).apply()
    }

    private fun load(): List<Feed> {
        val raw = prefs.getString(KEY, null) ?: return DEFAULTS
        return runCatching {
            val arr = JSONArray(raw)
            (0 until arr.length()).map { i ->
                arr.getJSONObject(i).let { Feed(it.getString("id"), it.getString("title"), it.getString("query"), it.optBoolean("live")) }
            }
        }.getOrDefault(DEFAULTS)
    }

    companion object {
        private const val KEY = "feeds"
        val DEFAULTS = listOf(
            Feed("music", "Music", "music"),
            Feed("live", "Live", "live", live = true),
            Feed("podcast", "Podcast", "podcast"),
        )
    }
}
