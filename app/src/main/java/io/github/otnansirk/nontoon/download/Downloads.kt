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
import io.github.otnansirk.nontoon.data.toJson
import io.github.otnansirk.nontoon.data.toVideoItem
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import org.json.JSONArray
import org.json.JSONObject
import java.io.File

enum class DlState { QUEUED, WAITING_WIFI, RUNNING, SAVING, PAUSED, FAILED, DONE }

/** What the user picked in the download dialog. [height] 0 = audio only. */
data class DlRequest(val audioOnly: Boolean, val height: Int, val audioKbps: Int)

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
        update(id) { if (it.state == DlState.PAUSED || it.state == DlState.FAILED) it.copy(state = DlState.QUEUED, error = null) else it }
        start(context)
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
        .put("label", label).put("state", state.name).put("done", doneBytes).put("total", totalBytes)
        .put("file", file).put("segments", segments).put("error", error).put("createdAt", createdAt)

    private fun JSONObject.toDownload(): Download? {
        val item = optJSONObject("item")?.toVideoItem() ?: return null
        fun str(k: String) = optString(k).takeIf { it.isNotEmpty() && it != "null" }
        return Download(
            id = optString("id"), item = item,
            request = DlRequest(optBoolean("audioOnly"), optInt("height"), optInt("audioKbps")),
            label = optString("label"),
            state = runCatching { DlState.valueOf(optString("state")) }.getOrDefault(DlState.FAILED),
            doneBytes = optLong("done"), totalBytes = optLong("total", -1),
            file = str("file"), segments = str("segments"), error = str("error"),
            createdAt = optLong("createdAt"),
        )
    }
}
