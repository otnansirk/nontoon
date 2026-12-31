package io.github.otnansirk.nontoon.data

import org.json.JSONArray
import java.io.InputStream
import java.text.SimpleDateFormat
import java.util.Locale
import java.util.zip.ZipInputStream

/**
 * Reads the watch history from a Google Takeout export: the whole .zip, or the extracted `watch-history.json`
 * (recommended) or `watch-history.html` (Takeout's default). Ads, removed videos and non-video entries are skipped.
 * Nothing is sent anywhere: the file is read on the device.
 */
object TakeoutImport {
    class Watched(val item: VideoItem, val watchedAt: Long)

    /** A playlist from Takeout: its title and videos (only ids are exported, so titles are empty for now). */
    class ImportedPlaylist(val name: String, val videos: List<Pair<VideoItem, Long>>)

    class Result(val watched: List<Watched>, val playlists: List<ImportedPlaylist>)

    /** Newest first, one entry per video (its latest watch). Empty when the file holds no watch history. */
    fun read(input: InputStream, name: String?): List<Watched> = readAll(input, name).watched

    /** Watch history + playlists from a Takeout .zip, or one extracted file (history .json/.html or a playlist .csv). */
    fun readAll(input: InputStream, name: String?): Result {
        val head = input.buffered()
        head.mark(4)
        val zip = head.read() == 'P'.code && head.read() == 'K'.code
        head.reset()
        if (zip) return fromZip(head)
        val text = head.readBytes().toString(Charsets.UTF_8)
        if (name?.endsWith(".csv") == true) return Result(emptyList(), listOfNotNull(parsePlaylistCsv(text, name)))
        return Result(latest(parse(text, name)), emptyList())
    }

    private fun latest(raw: List<Watched>) =
        raw.groupBy { it.item.url }.map { (_, v) -> v.maxBy { it.watchedAt } }.sortedByDescending { it.watchedAt }

    /** Picks the watch-history file and every playlist CSV inside the archive (folder names are translated). */
    private fun fromZip(input: InputStream): Result {
        var best: List<Watched> = emptyList()
        var bestScore = -1
        val playlists = ArrayList<ImportedPlaylist>()
        ZipInputStream(input).use { z ->
            while (true) {
                val e = z.nextEntry ?: break
                val n = e.name.lowercase()
                if (!e.isDirectory && n.endsWith(".csv")) {
                    parsePlaylistCsv(z.readBytes().toString(Charsets.UTF_8), e.name)?.let { playlists += it }
                    continue
                }
                if (e.isDirectory || !(n.endsWith(".json") || n.endsWith(".html"))) continue
                val score = when {
                    "watch-history" in n || "watch history" in n -> 3
                    "watch" in n || "tonton" in n -> 2
                    ("histor" in n || "riwayat" in n) && "search" !in n && "telusur" !in n && "penelusuran" !in n &&
                        "comment" !in n && "komentar" !in n -> 1
                    else -> -1
                }
                if (score <= bestScore) continue
                val found = parse(z.readBytes().toString(Charsets.UTF_8), n)
                if (found.isNotEmpty()) { best = found; bestScore = score }
            }
        }
        return Result(latest(best), playlists)
    }

    private val VIDEO_ID = Regex("^[A-Za-z0-9_-]{11}$")

    /**
     * A playlist CSV. Current Takeout: "<title>-videos.csv" with rows "Video ID,Playlist video creation timestamp".
     * Older Takeout: "<title>.csv" with a header block (… Title …), a blank line, then "Video Id,Time Added" rows.
     * Files without video rows (playlists.csv metadata, subscriptions.csv) give null.
     */
    internal fun parsePlaylistCsv(text: String, path: String): ImportedPlaylist? {
        val lines = text.removePrefix("\uFEFF").lines()
        var title: String? = null
        val videos = ArrayList<Pair<VideoItem, Long>>()
        lines.forEachIndexed { i, line ->
            val cells = csvCells(line)
            if (cells.isEmpty()) return@forEachIndexed
            // old layout: header "Playlist Id,Channel Id,Time Created,Time Updated,Title,…" then the values row
            if (i == 0 && cells.size >= 5 && cells[0].contains("Playlist", ignoreCase = true)) {
                val t = cells.indexOfFirst { it.equals("Title", ignoreCase = true) }
                if (t >= 0) title = lines.getOrNull(1)?.let(::csvCells)?.getOrNull(t)?.takeIf { it.isNotBlank() }
                return@forEachIndexed
            }
            val id = cells[0].trim()
            if (!VIDEO_ID.matches(id)) return@forEachIndexed
            val at = cells.getOrNull(1)?.let { ts ->
                runCatching { java.time.OffsetDateTime.parse(ts.trim().replace(" UTC", "Z")).toInstant().toEpochMilli() }.getOrNull()
                    ?: runCatching { java.time.Instant.parse(ts.trim()).toEpochMilli() }.getOrNull()
            } ?: 0L
            videos += VideoItem(
                url = "https://www.youtube.com/watch?v=$id", title = "", channel = "", channelUrl = null, durationSec = -1,
                thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg", viewCount = -1, uploadedAt = null, isLive = false,
            ) to at
        }
        if (videos.isEmpty()) return null
        val file = path.substringAfterLast('/').substringBeforeLast('.')
        val name = title ?: file.removeSuffix("-videos").removeSuffix("-video").trim().ifEmpty { "Imported playlist" }
        return ImportedPlaylist(name, videos.distinctBy { it.first.url })
    }

    /** Splits one CSV line (quoted cells with "" escapes). */
    private fun csvCells(line: String): List<String> {
        if (line.isBlank()) return emptyList()
        val out = ArrayList<String>(); val cur = StringBuilder(); var quoted = false; var i = 0
        while (i < line.length) {
            val c = line[i]
            when {
                quoted && c == '"' && line.getOrNull(i + 1) == '"' -> { cur.append('"'); i++ }
                c == '"' -> quoted = !quoted
                c == ',' && !quoted -> { out += cur.toString(); cur.clear() }
                else -> cur.append(c)
            }
            i++
        }
        out += cur.toString()
        return out
    }

    internal fun parse(text: String, name: String?): List<Watched> {
        val t = text.trimStart()
        return if (t.startsWith("[") || name?.endsWith(".json") == true) parseJson(t) else parseHtml(text)
    }

    // --- JSON: [{ "title": "Watched …", "titleUrl": "…watch?v=…", "subtitles": [{ "name", "url" }], "time": ISO }] ---

    private fun parseJson(text: String): List<Watched> {
        val arr = runCatching { JSONArray(text) }.getOrNull() ?: return emptyList()
        val rows = ArrayList<Triple<String, String, Pair<String, String?>>>() // id, title, channel
        val times = ArrayList<Long>()
        for (i in 0 until arr.length()) {
            val o = arr.optJSONObject(i) ?: continue
            if (o.has("details")) continue // "From Google Ads"
            val id = SponsorBlock.videoId(o.optString("titleUrl")) ?: continue
            val ch = o.optJSONArray("subtitles")?.optJSONObject(0)
            rows += Triple(id, o.optString("title"), (ch?.optString("name").orEmpty()) to ch?.optString("url")?.takeIf { it.isNotEmpty() })
            times += parseIso(o.optString("time")) ?: -1
        }
        val prefix = commonPrefix(rows.map { it.second })
        return rows.mapIndexed { i, (id, title, ch) -> watched(id, title.removePrefix(prefix), ch.first, ch.second, times[i]) }
            .let(::fillTimes)
    }

    // --- HTML: Watched <a href="…watch?v=…">Title</a><br><a href="…channel…">Channel</a><br>Date<br> ---

    private val HTML_ENTRY = Regex(
        """<a href="(https?://[^"]*?(?:watch\?v=|youtu\.be/)[^"]+)">(.*?)</a>\s*<br>\s*(?:<a href="([^"]+)">(.*?)</a>\s*<br>\s*)?([^<]{6,80}?)\s*<br>""",
        RegexOption.DOT_MATCHES_ALL
    )

    private fun parseHtml(text: String): List<Watched> {
        val out = ArrayList<Watched>()
        // One "outer-cell" per activity; ads carry a "Details" block with "From Google Ads"
        val cells = text.split("outer-cell").drop(1).ifEmpty { listOf(text) }
        for (cell in cells) {
            if ("Google Ads" in cell) continue
            val m = HTML_ENTRY.find(cell) ?: continue
            val id = SponsorBlock.videoId(unescape(m.groupValues[1])) ?: continue
            val title = unescape(m.groupValues[2]).trim()
            if (title.startsWith("http")) continue // removed video: the link text is just the URL
            out += watched(id, title, unescape(m.groupValues[4]).trim(), m.groupValues[3].ifEmpty { null }, parseDate(m.groupValues[5].trim()) ?: -1)
        }
        return fillTimes(out)
    }

    // --- helpers -------------------------------------------------------------------------------------------------

    private fun watched(id: String, title: String, channel: String, channelUrl: String?, at: Long) = Watched(
        VideoItem(
            url = "https://www.youtube.com/watch?v=$id",
            title = title.ifBlank { "Video" },
            channel = channel,
            channelUrl = channelUrl,
            durationSec = -1,
            thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
            viewCount = -1,
            uploadedAt = null,
            isLive = false,
        ),
        at,
    )

    /** Entries whose date couldn't be read keep the file's order (newest first) just below their neighbour. */
    private fun fillTimes(list: List<Watched>): List<Watched> {
        var last = list.firstOrNull { it.watchedAt > 0 }?.watchedAt ?: (System.currentTimeMillis() - 86_400_000L)
        return list.map { w ->
            if (w.watchedAt > 0) { last = w.watchedAt; w } else { last -= 1_000; Watched(w.item, last) }
        }
    }

    private val KNOWN_PREFIXES = listOf(
        "Watched ", "Telah menonton ", "Menonton ", "Viste ", "Has visto ", "Assistiu a ", "Assistiu ", "Vous avez regardé ",
        "Angesehen: ", "Hai guardato ", "Đã xem ", "ดู ", "Watched: ",
    )

    /**
     * The action word Takeout puts before every title ("Watched ", "Menonton "...): a known one when almost all titles
     * start with it, otherwise the first word only if every title shares it (never more, so real titles stay whole).
     */
    internal fun commonPrefix(titles: List<String>): String {
        if (titles.isEmpty()) return ""
        KNOWN_PREFIXES.firstOrNull { p -> titles.count { it.startsWith(p) } >= titles.size * 0.9 }?.let { return it }
        val first = titles[0].substringBefore(' ', "") + " "
        return if (first.length > 1 && titles.size >= 3 && titles.all { it.startsWith(first) }) first else ""
    }

    private fun parseIso(s: String): Long? = runCatching { java.time.Instant.parse(s).toEpochMilli() }.getOrNull()

    /** Takeout HTML dates are written in the account's language, e.g. "May 1, 2024, 12:34:56 PM WIB" or "1 Mei 2024, 12.34.56 WIB". */
    internal fun parseDate(raw: String): Long? {
        val s = raw.replace('\u202F', ' ').replace('\u00A0', ' ').trim()
        val noZone = s.replace(Regex("\\s+[A-Z]{2,5}([+-]\\d{1,2}(:?\\d{2})?)?$"), "")
        val id = Locale.forLanguageTag("id")
        val tries = listOf(
            "MMM d, yyyy, h:mm:ss a" to Locale.ENGLISH,
            "d MMM yyyy, HH:mm:ss" to Locale.ENGLISH,
            "d MMM yyyy, HH.mm.ss" to id,
            "d MMM yyyy HH.mm.ss" to id,
            "d MMM yyyy, HH:mm:ss" to id,
            "d MMMM yyyy, HH.mm.ss" to id,
            "dd/MM/yyyy, HH:mm:ss" to Locale.ENGLISH,
        )
        for ((pattern, locale) in tries) {
            val f = SimpleDateFormat(pattern, locale).apply { isLenient = false }
            runCatching { return f.parse(noZone)!!.time }
        }
        return null
    }

    private fun unescape(s: String) = s
        .replace("&amp;", "&").replace("&quot;", "\"").replace("&#39;", "'").replace("&lt;", "<").replace("&gt;", ">")
        .replace(Regex("&#(\\d+);")) { it.groupValues[1].toInt().toChar().toString() }
}
