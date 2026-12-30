package io.github.otnansirk.nontoon.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.withContext
import okhttp3.HttpUrl.Companion.toHttpUrl
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import java.security.MessageDigest
import java.util.concurrent.TimeUnit

/** A part of a video to skip, in milliseconds. */
data class SkipSegment(val startMs: Long, val endMs: Long, val category: String)

/**
 * SponsorBlock (public community API, sponsor.ajay.app). Privacy: only the first 4 hex characters of the SHA-256
 * of the video id are sent (k-anonymity endpoint); the matching video is picked locally from the answer.
 */
object SponsorBlock {
    /** Skipped categories: paid promotion, self-promotion, subscribe/like reminders, non-music parts of music videos. */
    private val CATEGORIES = listOf("sponsor", "selfpromo", "interaction", "music_offtopic")
    private val http by lazy { OkHttpClient.Builder().callTimeout(6, TimeUnit.SECONDS).build() }

    suspend fun segments(videoUrl: String): List<SkipSegment> = withContext(Dispatchers.IO) {
        val id = videoId(videoUrl) ?: return@withContext emptyList()
        val url = "https://sponsor.ajay.app/api/skipSegments/${sha256(id).take(4)}".toHttpUrl().newBuilder()
            .addQueryParameter("categories", JSONArray(CATEGORIES).toString())
            .build()
        runCatching {
            http.newCall(Request.Builder().url(url).header("User-Agent", "Nontoon").build()).execute().use { resp ->
                if (!resp.isSuccessful) return@use emptyList() // 404 = no segments for this hash prefix
                parse(resp.body.string(), id)
            }
        }.getOrDefault(emptyList())
    }

    internal fun parse(json: String, id: String): List<SkipSegment> {
        val arr = JSONArray(json)
        for (i in 0 until arr.length()) {
            val v = arr.getJSONObject(i)
            if (v.optString("videoID") != id) continue
            val segs = v.optJSONArray("segments") ?: return emptyList()
            return (0 until segs.length()).map { segs.getJSONObject(it) }
                .filter { it.optString("actionType", "skip") == "skip" }
                .mapNotNull { s ->
                    val r = s.optJSONArray("segment") ?: return@mapNotNull null
                    val start = (r.optDouble(0) * 1000).toLong(); val end = (r.optDouble(1) * 1000).toLong()
                    if (end - start < 1000) null else SkipSegment(start, end, s.optString("category"))
                }
                .sortedBy { it.startMs }
        }
        return emptyList()
    }

    internal fun videoId(url: String): String? =
        Regex("[?&]v=([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)
            ?: Regex("(?:youtu\\.be/|/shorts/|/live/)([A-Za-z0-9_-]{11})").find(url)?.groupValues?.get(1)

    private fun sha256(s: String) =
        MessageDigest.getInstance("SHA-256").digest(s.toByteArray()).joinToString("") { "%02x".format(it) }

    fun label(category: String) = when (category) {
        "sponsor" -> "sponsor"
        "selfpromo" -> "self-promotion"
        "interaction" -> "reminder"
        "music_offtopic" -> "non-music part"
        else -> "segment"
    }
}
