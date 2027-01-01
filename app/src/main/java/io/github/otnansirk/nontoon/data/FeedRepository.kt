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

    /**
     * More for the end of the feed: one search per call, with keywords taken from the watched videos (title words,
     * then the channel; newest first). [round] picks the query; empty = nothing new (the UI stops asking).
     */
    suspend fun more(round: Int, shown: Collection<String>): List<VideoItem> {
        val query = moreQueries().getOrNull(round) ?: return emptyList()
        val watched = history.watched.value.map { it.item.url }.toHashSet()
        return VideoRepository.search(query).items.filter { !it.isLive && it.url !in watched && it.url !in shown }
    }

    private fun moreQueries(): List<String> =
        history.watched.value.take(MORE_ROUNDS).flatMap { w -> listOfNotNull(keywords(w.item.title), w.item.channel.takeIf { it.isNotBlank() }) }
            .distinctBy { it.lowercase() }.take(MORE_ROUNDS)

    /** The first few real words of a title ("Lagu Pop Indonesia Terbaru 2026 🎵 ... | ..." → "Lagu Pop Indonesia Terbaru"). */
    private fun keywords(title: String): String? {
        val first = title.replace(Regex("[\\[(【{].*?[\\])】}]"), " ").split('|', '–', '—', '-', ':', '•', '#').firstOrNull { it.isNotBlank() } ?: return null
        val words = Regex("[\\p{L}\\p{N}']+").findAll(first).map { it.value }.toList()
        return words.take(4).joinToString(" ").takeIf { words.isNotEmpty() }
    }

    private suspend fun save(items: List<VideoItem>) = withContext(Dispatchers.IO) {
        runCatching { cache.writeText(JSONArray().apply { items.forEach { put(it.toJson()) } }.toString()) }
    }

    companion object {
        private const val SEEDS = 4
        private const val MAX_ITEMS = 60
        /** Searches added at the end of the feed at most (stops earlier when one brings nothing new). */
        const val MORE_ROUNDS = 5
    }
}
