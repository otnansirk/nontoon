package io.github.otnansirk.nontoon.data

import android.content.Context
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.awaitAll
import kotlinx.coroutines.coroutineScope
import kotlinx.coroutines.withContext
import org.json.JSONArray
import java.io.File

/**
 * "For you", built on the device: related videos of the last few watched videos, interleaved, without duplicates
 * and without already-watched ones. Empty history = empty feed (the UI shows a hint). The last feed is cached in a
 * file so Home shows something instantly while it refreshes.
 */
class FeedRepository(context: Context, private val history: HistoryStore) {
    private val cache = File(context.filesDir, "feed.json")

    suspend fun cached(): List<VideoItem> = withContext(Dispatchers.IO) {
        runCatching {
            val arr = JSONArray(cache.readText())
            (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toVideoItem() }
        }.getOrDefault(emptyList())
    }

    suspend fun refresh(): List<VideoItem> = coroutineScope {
        val seeds = history.watched.value.take(SEEDS).map { it.item.url }
        if (seeds.isEmpty()) return@coroutineScope emptyList<VideoItem>().also { save(it) }
        val watched = history.watched.value.map { it.item.url }.toHashSet()
        val lists = seeds.map { url ->
            async { runCatching { VideoRepository.detail(url).related }.getOrDefault(emptyList()) }
        }.awaitAll()
        if (lists.all { it.isEmpty() }) throw NontoonError.Offline(null)
        val seen = HashSet<String>()
        val feed = ArrayList<VideoItem>()
        val longest = lists.maxOf { it.size }
        for (i in 0 until longest) for (list in lists) {
            val v = list.getOrNull(i) ?: continue
            if (v.url !in watched && seen.add(v.url)) feed += v
        }
        feed.take(MAX_ITEMS).also { save(it) }
    }

    private suspend fun save(items: List<VideoItem>) = withContext(Dispatchers.IO) {
        runCatching { cache.writeText(JSONArray().apply { items.forEach { put(it.toJson()) } }.toString()) }
    }

    companion object {
        private const val SEEDS = 4
        private const val MAX_ITEMS = 60
    }
}
