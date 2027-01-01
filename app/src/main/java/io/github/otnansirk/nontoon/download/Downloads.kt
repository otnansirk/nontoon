package io.github.otnansirk.nontoon.download

import android.content.Context
import android.content.Intent
import android.net.ConnectivityManager
import android.net.NetworkCapabilities
import android.net.Uri
import android.provider.DocumentsContract
import androidx.core.content.ContextCompat
import io.github.otnansirk.nontoon.data.SponsorBlock
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.data.portable
import io.github.otnansirk.nontoon.data.toJson
import io.github.otnansirk.nontoon.data.toVideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

/** [BACKUP] = listed by an imported backup, not downloaded on this device yet (starts only when the user asks). */
enum class DlState { QUEUED, WAITING_WIFI, RUNNING, SAVING, PAUSED, FAILED, DONE, BACKUP }

/** What the user picked in the download dialog. [height] 0 = audio only. */
/** [audioTrackId]: language track for videos with original + dubbed sound; null = the original. */
data class DlRequest(val audioOnly: Boolean, val height: Int, val audioKbps: Int, val audioTrackId: String? = null)

data class Download(
    val id: String,
    /** The video; once done its thumbnail points at the local copy, so lists show it offline. */
    val item: VideoItem,
    val request: DlRequest,
    /** "720p · 128 kbps" / "Audio · 128 kbps" */
    val label: String,
    val state: DlState = DlState.QUEUED,
    val doneBytes: Long = 0,
    val totalBytes: Long = -1,
    /** Finished file: absolute path (internal) or content:// URI (chosen folder). */
    val file: String? = null,
    /** SponsorBlock segments (JSON) saved with the video, so skipping works offline too. */
    val segments: String? = null,
    val error: String? = null,
    val createdAt: Long = System.currentTimeMillis(),
) {
    val progress: Float get() = if (totalBytes > 0) (doneBytes.toFloat() / totalBytes).coerceIn(0f, 1f) else 0f
    val uri: Uri? get() = file?.let { if (it.startsWith("content:")) Uri.parse(it) else Uri.fromFile(File(it)) }
}

/**
 * Offline downloads: the list (a small JSON file), the storage settings and the queue. [DownloadService] does the
 * work. Default place: "Nontoon Downloads" in the app's own storage; or a folder the user picks (SD card / USB
 * drive), where a "Nontoon Downloads" folder is made too.
 */
object Downloads {
    private lateinit var app: Context
    private val _list = MutableStateFlow<List<Download>>(emptyList())
    val list: StateFlow<List<Download>> = _list.asStateFlow()

    private const val PREFS = "downloads"
    const val FOLDER = "Nontoon Downloads"

    fun init(context: Context) {
        app = context.applicationContext
        // A download that was running when the app was killed continues from where it stopped
        _list.value = load().map { if (it.state == DlState.RUNNING || it.state == DlState.WAITING_WIFI || it.state == DlState.SAVING) it.copy(state = DlState.QUEUED) else it }
    }

    // --- queue ------------------------------------------------------------------------------------------------

    fun enqueue(context: Context, item: VideoItem, request: DlRequest, label: String) {
        val id = SponsorBlock.videoId(item.url) ?: item.url.hashCode().toString()
        val old = _list.value.firstOrNull { it.id == id }
        if (old != null && old.state == DlState.DONE && old.request == request) return
        if (old != null) removeFiles(old)
        val d = Download(id, item, request, label)
        set(listOf(d) + _list.value.filter { it.id != id })
        start(context)
    }

    // Not while saving: joining the tracks takes seconds and can't stop half-way
    fun pause(id: String) = update(id) { if (it.state == DlState.DONE || it.state == DlState.SAVING) it else it.copy(state = DlState.PAUSED) }

    fun resume(context: Context, id: String) {
        update(id) { if (it.state == DlState.PAUSED || it.state == DlState.FAILED || it.state == DlState.BACKUP) it.copy(state = DlState.QUEUED, error = null) else it }
        start(context)
    }

    // --- backup -----------------------------------------------------------------------------------------------

    /** "Download all" in the From backup section: queue every listed video (Wi-Fi only etc. still apply). */
    fun downloadAllBackup(context: Context) {
        set(_list.value.map { if (it.state == DlState.BACKUP) it.copy(state = DlState.QUEUED, error = null) else it })
        start(context)
    }

    fun clearBackup() = set(_list.value.filter { it.state != DlState.BACKUP })

    /** The download list for a backup file: what was downloaded or wanted, never the files themselves. */
    fun exportJson(): JSONArray = JSONArray().apply {
        _list.value.forEach { d ->
            put(JSONObject().put("id", d.id).put("item", d.item.portable().toJson())
                .put("audioOnly", d.request.audioOnly).put("height", d.request.height).put("audioKbps", d.request.audioKbps)
                .put("audioTrack", d.request.audioTrackId)
                .put("label", d.label).put("size", d.totalBytes).put("fileName", fileNameOf(d)))
        }
    }

    /** Videos from a backup that this device doesn't have yet are listed as [DlState.BACKUP]. Returns how many. */
    fun importJson(arr: JSONArray): Int {
        val have = _list.value.map { it.id }.toHashSet()
        val fresh = (0 until arr.length()).mapNotNull { i ->
            val o = arr.optJSONObject(i) ?: return@mapNotNull null
            val item = o.optJSONObject("item")?.toVideoItem() ?: return@mapNotNull null
            val id = o.optString("id").ifEmpty { return@mapNotNull null }
            if (!have.add(id)) return@mapNotNull null
            Download(
                id, item, DlRequest(o.optBoolean("audioOnly"), o.optInt("height"), o.optInt("audioKbps"), o.optString("audioTrack").takeIf { it.isNotEmpty() && it != "null" }), o.optString("label"),
                state = DlState.BACKUP, totalBytes = o.optLong("size", -1),
            )
        }
        if (fresh.isNotEmpty()) set(_list.value + fresh)
        return fresh.size
    }

    private fun fileNameOf(d: Download): String? {
        val f = d.file ?: return null
        if (!f.startsWith("content:")) return File(f).name
        return runCatching {
            app.contentResolver.query(Uri.parse(f), arrayOf(DocumentsContract.Document.COLUMN_DISPLAY_NAME), null, null, null)?.use { c ->
                if (c.moveToFirst()) c.getString(0) else null
            }
        }.getOrNull()
    }

    private val FILE_ID = Regex("\\[([A-Za-z0-9_-]{11})]\\.(mp4|m4a)$")

    /**
     * Links video files already in the download folder (e.g. a USB drive filled on another device): our file names
     * end in "[videoId].mp4", so a listed video (from a backup, or one whose download didn't finish here) becomes
     * downloaded without fetching it again, and unknown files are added from their name. Slow-ish (reads the
     * folder and makes thumbnails): call off the main thread. Returns how many videos were linked.
     */
    fun relink(context: Context): Int {
        val files = folderFiles(context)
        if (files.isEmpty()) return 0
        var linked = 0
        for ((name, uri, size) in files) {
            val m = FILE_ID.find(name) ?: continue
            val id = m.groupValues[1]
            val audio = m.groupValues[2] == "m4a"
            val old = _list.value.firstOrNull { it.id == id }
            if (old != null && (old.state == DlState.DONE && exists(old) || old.state == DlState.RUNNING || old.state == DlState.SAVING)) continue
            val info = probe(context, uri)
            val thumb = File(thumbsDir(context), "$id.jpg").let { t ->
                if (t.length() == 0L) runCatching { info.frame?.let { b -> t.outputStream().use { b.compress(android.graphics.Bitmap.CompressFormat.JPEG, 80, it) } } }
                if (t.length() > 0) Uri.fromFile(t).toString() else null
            }
            val base = old?.item ?: VideoItem(
                url = "https://www.youtube.com/watch?v=$id",
                title = name.substringBeforeLast(" [").ifBlank { "Video" }, channel = "", channelUrl = null,
                durationSec = info.durationSec, thumbnailUrl = "https://i.ytimg.com/vi/$id/hqdefault.jpg",
                viewCount = -1, uploadedAt = null, isLive = false,
            )
            val d = (old ?: Download(id, base, DlRequest(audio, if (audio) 0 else info.height, 128),
                if (audio) "Audio" else if (info.height > 0) "${info.height}p" else "Video")).copy(
                item = base.copy(thumbnailUrl = thumb ?: base.thumbnailUrl), state = DlState.DONE,
                file = if (uri.scheme == "file") uri.path else uri.toString(),
                doneBytes = size, totalBytes = size, error = null,
            )
            set(listOf(d) + _list.value.filter { it.id != id })
            linked++
        }
        return linked
    }

    private class Probe(val durationSec: Long, val height: Int, val frame: android.graphics.Bitmap?)

    private fun probe(context: Context, uri: Uri): Probe {
        val r = android.media.MediaMetadataRetriever()
        return try {
            r.setDataSource(context, uri)
            val ms = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_DURATION)?.toLongOrNull() ?: -1
            val h = r.extractMetadata(android.media.MediaMetadataRetriever.METADATA_KEY_VIDEO_HEIGHT)?.toIntOrNull() ?: 0
            val frame = if (h > 0) runCatching {
                if (android.os.Build.VERSION.SDK_INT >= 27)
                    r.getScaledFrameAtTime(minOf(ms / 10, 30_000L).coerceAtLeast(0) * 1000, android.media.MediaMetadataRetriever.OPTION_CLOSEST_SYNC, 480, 270)
                else r.getFrameAtTime(minOf(ms / 10, 30_000L).coerceAtLeast(0) * 1000)
            }.getOrNull() else null
            Probe(if (ms > 0) ms / 1000 else -1, h, frame)
        } catch (_: Exception) { Probe(-1, 0, null) } finally { runCatching { r.release() } }
    }

    /** (name, uri, size) of the files in "Nontoon Downloads" where downloads go now (not created when missing). */
    private fun folderFiles(context: Context): List<Triple<String, Uri, Long>> {
        val tree = folder(context) ?: return internalDir(context).listFiles().orEmpty()
            .filter { it.isFile }.map { Triple(it.name, Uri.fromFile(it), it.length()) }
        return runCatching {
            val rootId = DocumentsContract.getTreeDocumentId(tree)
            val cols = arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME,
                DocumentsContract.Document.COLUMN_MIME_TYPE, DocumentsContract.Document.COLUMN_SIZE)
            val dirId = context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId), cols, null, null, null)?.use { c ->
                var found: String? = null
                while (c.moveToNext()) if (c.getString(1) == FOLDER && c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) { found = c.getString(0); break }
                found
            } ?: return emptyList()
            val out = ArrayList<Triple<String, Uri, Long>>()
            context.contentResolver.query(DocumentsContract.buildChildDocumentsUriUsingTree(tree, dirId), cols, null, null, null)?.use { c ->
                while (c.moveToNext()) {
                    if (c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) continue
                    out += Triple(c.getString(1), DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0)), c.getLong(3))
                }
            }
            out
        }.getOrDefault(emptyList())
    }

    fun remove(id: String) {
        val d = _list.value.firstOrNull { it.id == id } ?: return
        set(_list.value.filter { it.id != id })
        removeFiles(d)
    }

    /** Starts the worker when something is waiting (also called when the app opens). */
    fun start(context: Context) {
        if (_list.value.none { it.state == DlState.QUEUED }) return
        ContextCompat.startForegroundService(context, Intent(context, DownloadService::class.java))
    }

    internal fun next(): Download? = _list.value.lastOrNull { it.state == DlState.QUEUED } // oldest first

    internal fun get(id: String): Download? = _list.value.firstOrNull { it.id == id }

    internal fun update(id: String, change: (Download) -> Download) {
        set(_list.value.map { if (it.id == id) change(it) else it })
    }

    /** Finished download of [url] whose file is still there (a USB drive may have been taken out). */
    fun done(url: String): Download? {
        val d = _list.value.firstOrNull { it.item.url == url && it.state == DlState.DONE } ?: return null
        return d.takeIf { exists(it) }
    }

    fun exists(d: Download): Boolean {
        val f = d.file ?: return false
        return if (f.startsWith("content:")) runCatching {
            app.contentResolver.openFileDescriptor(Uri.parse(f), "r")?.use { true } ?: false
        }.getOrDefault(false) else File(f).exists()
    }

    private fun removeFiles(d: Download) {
        d.file?.let { f ->
            if (f.startsWith("content:")) runCatching { DocumentsContract.deleteDocument(app.contentResolver, Uri.parse(f)) }
            else File(f).delete()
        }
        partsDir(app).listFiles()?.filter { it.name.startsWith(d.id + ".") }?.forEach { it.delete() }
        File(thumbsDir(app), "${d.id}.jpg").delete()
    }

    // --- settings -----------------------------------------------------------------------------------------------

    fun wifiOnly(context: Context): Boolean = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getBoolean("wifi_only", true)
    fun setWifiOnly(context: Context, on: Boolean) =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).edit().putBoolean("wifi_only", on).apply()

    /** Folder picked by the user (tree URI), or null = the app's own storage. */
    fun folder(context: Context): Uri? =
        context.getSharedPreferences(PREFS, Context.MODE_PRIVATE).getString("folder", null)?.let(Uri::parse)

    fun setFolder(context: Context, tree: Uri?) {
        val prefs = context.getSharedPreferences(PREFS, Context.MODE_PRIVATE)
        folder(context)?.let { old ->
            if (old != tree) runCatching {
                context.contentResolver.releasePersistableUriPermission(old, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
            }
        }
        tree?.let {
            context.contentResolver.takePersistableUriPermission(it, Intent.FLAG_GRANT_READ_URI_PERMISSION or Intent.FLAG_GRANT_WRITE_URI_PERMISSION)
        }
        prefs.edit().putString("folder", tree?.toString()).apply()
    }

    /** Short name of where downloads go: "Internal storage" or "SD / USB". */
    fun locationName(context: Context): String {
        val tree = folder(context) ?: return "Internal storage"
        return if (DocumentsContract.getTreeDocumentId(tree).substringBefore(':') == "primary") "Internal storage" else "SD / USB"
    }

    /**
     * Full folder path the way file managers and other apps see it, e.g.
     * "/storage/emulated/0/Android/data/io.github.otnansirk.nontoon/files/Nontoon Downloads" or
     * "/storage/1A2B-3C4D/Movies/Nontoon Downloads" for a picked SD card / USB folder.
     */
    fun locationPath(context: Context): String {
        val tree = folder(context) ?: return internalDir(context).path
        val doc = DocumentsContract.getTreeDocumentId(tree) // e.g. "1A2B-3C4D:Movies"
        val volume = doc.substringBefore(':')
        val root = if (volume == "primary") "/storage/emulated/0" else "/storage/$volume"
        return listOf(root, doc.substringAfter(':', ""), FOLDER).filter { it.isNotEmpty() }.joinToString("/")
    }

    fun internalDir(context: Context): File =
        File(context.getExternalFilesDir(null) ?: context.filesDir, FOLDER).apply { mkdirs() }

    /**
     * Unfinished pieces and the joined file before it is copied out live in internal app storage: joining reads and
     * writes many small pieces, which is many times slower through shared storage or a USB drive.
     */
    internal fun partsDir(context: Context): File {
        val dir = File(context.filesDir, "download-parts").apply { mkdirs() }
        // pieces from older versions (shared storage): move them over once
        context.getExternalFilesDir(null)?.let { File(it, ".parts") }?.takeIf { it.isDirectory }?.let { old ->
            old.listFiles()?.forEach { f -> runCatching { f.copyTo(File(dir, f.name), overwrite = true); f.delete() } }
            old.delete()
        }
        return dir
    }

    internal fun thumbsDir(context: Context): File = File(context.filesDir, "download-thumbs").apply { mkdirs() }

    /** Free space where finished files go; -1 when it can't be read (a picked folder). */
    fun freeBytes(context: Context): Long = if (folder(context) == null) internalDir(context).usableSpace else -1

    fun onWifi(context: Context): Boolean {
        val cm = context.getSystemService(ConnectivityManager::class.java) ?: return false
        val caps = cm.getNetworkCapabilities(cm.activeNetwork) ?: return false
        return caps.hasTransport(NetworkCapabilities.TRANSPORT_WIFI) || caps.hasTransport(NetworkCapabilities.TRANSPORT_ETHERNET)
    }

    // --- storage of the list -----------------------------------------------------------------------------------

    private val listFile get() = File(app.filesDir, "downloads.json")

    @Synchronized
    private fun set(list: List<Download>) {
        _list.value = list
        runCatching {
            val tmp = File(app.filesDir, "downloads.json.tmp")
            tmp.writeText(JSONArray().apply { list.forEach { put(it.toJson()) } }.toString())
            tmp.renameTo(listFile)
        }
    }

    private fun load(): List<Download> = runCatching {
        val arr = JSONArray(listFile.readText())
        (0 until arr.length()).mapNotNull { arr.optJSONObject(it)?.toDownload() }
    }.getOrDefault(emptyList())

    private fun Download.toJson() = JSONObject()
        .put("id", id).put("item", item.toJson())
        .put("audioOnly", request.audioOnly).put("height", request.height).put("audioKbps", request.audioKbps)
        .put("audioTrack", request.audioTrackId)
        .put("label", label).put("state", state.name).put("done", doneBytes).put("total", totalBytes)
        .put("file", file).put("segments", segments).put("error", error).put("createdAt", createdAt)

    private fun JSONObject.toDownload(): Download? {
        val item = optJSONObject("item")?.toVideoItem() ?: return null
        fun str(k: String) = optString(k).takeIf { it.isNotEmpty() && it != "null" }
        return Download(
            id = optString("id"), item = item,
            request = DlRequest(optBoolean("audioOnly"), optInt("height"), optInt("audioKbps"), str("audioTrack")),
            label = optString("label"),
            state = runCatching { DlState.valueOf(optString("state")) }.getOrDefault(DlState.FAILED),
            doneBytes = optLong("done"), totalBytes = optLong("total", -1),
            file = str("file"), segments = str("segments"), error = str("error"),
            createdAt = optLong("createdAt"),
        )
    }
}
