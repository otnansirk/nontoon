package io.github.otnansirk.nontoon.data

import android.content.Context
import io.github.otnansirk.nontoon.download.Downloads
import io.github.otnansirk.nontoon.player.PlayerPrefs
import io.github.otnansirk.nontoon.ui.AppIcon
import io.github.otnansirk.nontoon.update.UpdateChecker
import org.json.JSONArray
import org.json.JSONObject
import java.io.BufferedInputStream
import java.io.IOException
import java.io.InputStream
import java.io.OutputStream
import java.util.zip.GZIPInputStream
import java.util.zip.GZIPOutputStream

/**
 * A Nontoon backup file (".nontoon", gzip'd JSON): history, searches, playlists, Home feeds, settings and the
 * download list (never the video files). Made to move everything between a phone and a head unit, or from the
 * debug to the release app. Importing merges: nothing on this device is removed. No server is involved.
 */
object Backup {
    private const val APP = "nontoon"
    private const val VERSION = 1

    /** A backup file handed over by another app ("Open with Nontoon"), waiting for the user's OK. */
    val pending = kotlinx.coroutines.flow.MutableStateFlow<android.net.Uri?>(null)

    class Result(
        val watched: Int, val newWatched: Int, val playlists: Int, val playlistVideos: Int,
        val feeds: Int, val downloads: Int, val linked: Int,
    ) {
        /** "Imported 120 watched videos (40 new), 3 playlists (25 videos added), 12 downloads to get again" */
        fun summary(): String {
            val parts = ArrayList<String>()
            if (watched > 0) parts += "$watched watched videos ($newWatched new)"
            if (playlistVideos > 0) parts += "$playlists playlists ($playlistVideos videos added)"
            if (feeds > 0) parts += if (feeds == 1) "1 Home feed" else "$feeds Home feeds"
            if (downloads > 0) parts += "$downloads downloads listed in Downloads"
            if (linked > 0) parts += "$linked videos found in the download folder"
            return if (parts.isEmpty()) "Settings restored. Everything else was already here." else "Imported " + parts.joinToString(", ")
        }
    }

    /** Suggested file name: "Nontoon backup 2026-12-31.nontoon". */
    fun fileName(): String = "Nontoon backup ${java.time.LocalDate.now()}.nontoon"

    fun export(context: Context, history: HistoryStore, feeds: FeedStore, out: OutputStream) {
        val root = JSONObject()
            .put("app", APP).put("version", VERSION).put("exportedAt", System.currentTimeMillis())
            .put("history", history.exportJson())
            .put("playlists", Playlists.exportJson())
            .put("feeds", feeds.exportJson())
            .put("downloads", Downloads.exportJson())
            .put("settings", settings(context))
        GZIPOutputStream(out).bufferedWriter().use { it.write(root.toString()) }
    }

    /** Reads and merges a backup. Throws [IOException] when the file isn't a Nontoon backup. */
    suspend fun import(context: Context, history: HistoryStore, feeds: FeedStore, input: InputStream): Result {
        val root = read(input)
        val h = root.optJSONObject("history") ?: JSONObject()
        val watched = h.optJSONArray("watched")?.length() ?: 0
        val newWatched = history.importJson(h)
        val (lists, videos) = root.optJSONArray("playlists")?.let { Playlists.importJson(it) } ?: (0 to 0)
        if (videos > 0) Playlists.fillDetails()
        val feedCount = root.optJSONArray("feeds")?.let { feeds.importJson(it) } ?: 0
        root.optJSONObject("settings")?.let { apply(context, it) }
        val dls = root.optJSONArray("downloads")?.let { Downloads.importJson(it) } ?: 0
        // Video files already in the download folder (a USB drive filled on the other device) need no new download
        val linked = runCatching { Downloads.relink(context) }.getOrDefault(0)
        return Result(watched, newWatched, lists, videos, feedCount, dls, linked)
    }

    internal fun read(input: InputStream): JSONObject {
        val b = BufferedInputStream(input)
        b.mark(2)
        val gz = b.read() == 0x1f && b.read() == 0x8b
        b.reset()
        val text = (if (gz) GZIPInputStream(b) else b).bufferedReader().use { it.readText() }
        val root = runCatching { JSONObject(text) }.getOrNull()
        if (root == null || root.optString("app") != APP) throw IOException("Not a Nontoon backup")
        return root
    }

    // --- settings ---------------------------------------------------------------------------------------------

    private fun settings(context: Context) = JSONObject()
        .put("qualityCap", PlayerPrefs.qualityCap(context))
        .put("audioFirst", PlayerPrefs.audioFirst(context))
        .put("sponsorBlock", PlayerPrefs.sponsorBlock(context))
        .put("region", Extractor.savedRegion(context))
        .put("icon", AppIcon.choice(context))
        .put("wifiOnly", Downloads.wifiOnly(context))
        .put("autoUpdate", UpdateChecker.autoCheck(context))

    /** Settings follow the backup (the download folder doesn't: it belongs to this device). */
    private fun apply(context: Context, s: JSONObject) {
        if (s.has("qualityCap")) s.optInt("qualityCap").takeIf { it in PlayerPrefs.CAPS }?.let { PlayerPrefs.setQualityCap(context, it) }
        if (s.has("audioFirst")) PlayerPrefs.setAudioFirst(context, s.optBoolean("audioFirst"))
        if (s.has("sponsorBlock")) PlayerPrefs.setSponsorBlock(context, s.optBoolean("sponsorBlock"))
        if (s.has("region")) s.optString("region").let { if (it != Extractor.savedRegion(context)) Extractor.setRegion(context, it) }
        if (s.has("icon")) s.optString("icon").takeIf { it.isNotEmpty() }?.let { AppIcon.setChoice(context, it) }
        if (s.has("wifiOnly")) Downloads.setWifiOnly(context, s.optBoolean("wifiOnly"))
        if (s.has("autoUpdate")) UpdateChecker.setAutoCheck(context, s.optBoolean("autoUpdate"))
    }
}

/**
 * The item as another device can show it: a thumbnail saved with a download (a local file) is replaced by the
 * site's thumbnail address.
 */
internal fun VideoItem.portable(): VideoItem {
    val t = thumbnailUrl ?: return this
    if (t.startsWith("http")) return this
    val id = SponsorBlock.videoId(url)
    return copy(thumbnailUrl = id?.let { "https://i.ytimg.com/vi/$it/hqdefault.jpg" })
}
