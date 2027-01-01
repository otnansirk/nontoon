package io.github.otnansirk.nontoon.download

import android.app.Notification
import android.app.NotificationChannel
import android.app.NotificationManager
import android.app.PendingIntent
import android.app.Service
import android.content.Intent
import android.content.pm.ServiceInfo
import android.media.MediaCodec
import android.media.MediaExtractor
import android.media.MediaFormat
import android.media.MediaMuxer
import android.net.Uri
import android.os.Build
import android.os.IBinder
import android.provider.DocumentsContract
import androidx.core.app.NotificationCompat
import androidx.core.app.ServiceCompat
import io.github.otnansirk.nontoon.MainActivity
import io.github.otnansirk.nontoon.data.AudioTrack
import io.github.otnansirk.nontoon.data.OkHttpDownloader
import io.github.otnansirk.nontoon.player.MediaCache
import io.github.otnansirk.nontoon.data.SponsorBlock
import io.github.otnansirk.nontoon.data.VideoRepository
import io.github.otnansirk.nontoon.data.VideoDetail
import io.github.otnansirk.nontoon.data.VideoTrack
import io.github.otnansirk.nontoon.data.Tracks
import io.github.otnansirk.nontoon.player.PlayerPrefs
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import okhttp3.OkHttpClient
import okhttp3.Request
import org.json.JSONArray
import org.json.JSONObject
import java.io.File
import java.io.FileOutputStream
import java.io.IOException
import java.nio.ByteBuffer
import java.util.concurrent.TimeUnit

/**
 * Works through the download queue one video at a time (light on HUs): fresh stream URLs, video + audio fetched in
 * 4 MB ranges (resumable, and the site serves ranges faster than one long request), joined into one MP4 with the
 * system muxer (no re-encoding), then written to the download folder. Waits while Wi-Fi-only is on and there is
 * no Wi-Fi.
 */
class DownloadService : Service() {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.IO)
    private var worker: Job? = null
    private val http by lazy {
        OkHttpClient.Builder().connectTimeout(20, TimeUnit.SECONDS).readTimeout(30, TimeUnit.SECONDS).build()
    }

    /** Thrown inside the worker when the user paused or removed the current download. */
    private class Stopped : Exception()

    override fun onBind(intent: Intent?): IBinder? = null

    override fun onStartCommand(intent: Intent?, flags: Int, startId: Int): Int {
        foreground(notification("Preparing download", null))
        if (worker == null) worker = scope.launch {
            locks(true)
            while (true) {
                val next = Downloads.next()
                if (next != null) { process(next.id); continue }
                // Decide on the main thread, like onStartCommand: a resume that arrives now is never lost
                val stop = withContext(Dispatchers.Main) {
                    if (Downloads.next() != null) false
                    else {
                        worker = null
                        locks(false)
                        ServiceCompat.stopForeground(this@DownloadService, ServiceCompat.STOP_FOREGROUND_REMOVE)
                        stopSelf()
                        true
                    }
                }
                if (stop) break
            }
        }
        return START_NOT_STICKY
    }

    // CPU and Wi-Fi stay awake while downloading with the screen off (a foreground service alone doesn't do that)
    private val wake by lazy {
        getSystemService(android.os.PowerManager::class.java)
            .newWakeLock(android.os.PowerManager.PARTIAL_WAKE_LOCK, "nontoon:download").apply { setReferenceCounted(false) }
    }
    @Suppress("DEPRECATION")
    private val wifi by lazy {
        getSystemService(android.net.wifi.WifiManager::class.java)
            .createWifiLock(android.net.wifi.WifiManager.WIFI_MODE_FULL_HIGH_PERF, "nontoon:download").apply { setReferenceCounted(false) }
    }

    private fun locks(on: Boolean) = runCatching {
        if (on) { wake.acquire(6 * 60 * 60 * 1000L); wifi.acquire() } else { if (wake.isHeld) wake.release(); if (wifi.isHeld) wifi.release() }
    }

    override fun onDestroy() {
        locks(false)
        scope.coroutineContext[Job]?.cancel()
        super.onDestroy()
    }

    private suspend fun process(id: String) {
        Downloads.get(id) ?: return
        try {
            // Already whole in the video cache: copied from it, no connection needed
            val cached = Downloads.get(id)?.let { MediaCache.offlineDetail(this, it.item.url) }
                ?.takeIf { c -> runCatching { pickCached(c, Downloads.get(id)!!.request) }.getOrNull() != null }
            if (cached == null) waitForNetwork(id)
            Downloads.update(id) { it.copy(state = DlState.RUNNING, error = null) }
            val d = Downloads.get(id) ?: return
            val detail = if (cached == null) VideoRepository.detail(d.item.url, fresh = true)
                else runCatching { VideoRepository.detail(d.item.url, fresh = true) }.getOrDefault(cached)
            val (video, audio) = pickCached(cached, d.request) ?: pick(detail.video, detail.audio, d.request)
            val keys = listOfNotNull(video?.let { MediaCache.videoKey(detail.item, it) }, MediaCache.audioKey(detail.item, audio))
            val parts = Downloads.partsDir(this)
            val vPart = File(parts, "$id.video")
            val aPart = File(parts, "$id.audio")
            val total = (video?.sizeBytes?.takeIf { it > 0 } ?: 0) + (audio.sizeBytes.takeIf { it > 0 } ?: 0)
            if (total > 0) {
                Downloads.update(id) { it.copy(totalBytes = total) }
                // the rest of the download + the joined copy (the finished file replaces the pieces)
                val need = total - vPart.length() - aPart.length() + total
                val free = parts.usableSpace
                if (free in 0 until need) throw IOException("Not enough space (${mb(need)} needed, ${mb(free)} free)")
            }

            // Thumbnail + SponsorBlock segments, so the video looks and skips the same offline
            val thumb = runCatching { saveThumb(id, detail.item.thumbnailUrl) }.getOrNull()
            val segments = if (PlayerPrefs.sponsorBlock(this) && cached == null) runCatching {
                JSONArray().apply {
                    SponsorBlock.segments(d.item.url).forEach {
                        put(JSONObject().put("s", it.startMs).put("e", it.endMs).put("c", it.category))
                    }
                }.toString()
            }.getOrNull() else null

            var base = 0L
            val progress: (Long) -> Unit = { n -> Downloads.update(id) { it.copy(doneBytes = base + n) } }
            val sabr = detail.sabr
            if (sabr != null) {
                // The site's newer protocol: no file URLs, the segments come through a SABR session
                val spec = io.github.otnansirk.nontoon.player.sabr.SabrSessionHelper.createSourceSpec(
                    sabr.info.videoId,
                    io.github.otnansirk.nontoon.data.SabrSource.itagOf((video ?: detail.video.minByOrNull { it.height })?.url ?: ""),
                    audio.trackId, sabr.audioStreams, sabr.info
                )
                var lastReport = 0L
                val sabrProgress = io.github.otnansirk.nontoon.player.sabr.SabrDownloader.Progress { n ->
                    checkActive(id)
                    progress(n)
                    val now = System.currentTimeMillis()
                    if (now - lastReport > 700) {
                        lastReport = now
                        Downloads.get(id)?.let { notify(notification(it.item.title, null, it.progress)) }
                    }
                }
                io.github.otnansirk.nontoon.player.sabr.SabrDownloader.download(this, spec, true, aPart, sabrProgress)
                base = aPart.length()
                if (video != null) io.github.otnansirk.nontoon.player.sabr.SabrDownloader.download(this, spec, false, vPart, sabrProgress)
            } else {
                fetch(id, audio.url, aPart, progress, MediaCache.audioKey(detail.item, audio))
                base = aPart.length()
                if (video != null) fetch(id, video.url, vPart, progress, MediaCache.videoKey(detail.item, video))
            }

            checkActive(id)
            Downloads.update(id) { it.copy(state = DlState.SAVING) }
            notify(notification(d.item.title, "Saving…"))
            val name = fileName(detail.item.title, id, if (d.request.audioOnly) "m4a" else "mp4")
            val joined = File(parts, "$id.joined")
            joined.delete()
            try {
                when {
                    // audio only: the piece already is a playable .m4a
                    video == null -> if (!aPart.renameTo(joined)) aPart.copyTo(joined, overwrite = true)
                    // fast path: copy whole fragments (seconds); the system muxer goes sample by sample (minutes)
                    runCatching { Fmp4.join(vPart, aPart, joined) }.getOrDefault(false) -> Unit
                    else -> mux(MediaMuxer(joined.path, MediaMuxer.OutputFormat.MUXER_OUTPUT_MPEG_4), listOf(vPart, aPart))
                }
            } catch (e: Exception) { joined.delete(); throw e }
            vPart.delete(); aPart.delete()
            val out = try { copyOut(joined, name, if (d.request.audioOnly) "audio/mp4" else "video/mp4") } finally { joined.delete() }
            if (Downloads.get(id) == null) { deleteOutput(out); return } // removed while saving
            Downloads.update(id) {
                it.copy(
                    state = DlState.DONE, file = out, segments = segments,
                    item = detail.item.copy(thumbnailUrl = thumb ?: detail.item.thumbnailUrl),
                    doneBytes = it.totalBytes.coerceAtLeast(it.doneBytes), error = null,
                )
            }
            // The download now holds these files: no second copy in the video cache
            runCatching { MediaCache.forget(this, d.item.url, keys) }
        } catch (_: Stopped) {
            // paused or removed: nothing to do, the parts stay for resuming
        } catch (e: Exception) {
            android.util.Log.w("NontoonDownload", "download $id failed", e)
            val offWifi = Downloads.wifiOnly(this) && !Downloads.onWifi(this)
            Downloads.update(id) {
                // paused or resumed by the user in the meantime: keep their choice
                if (it.state != DlState.RUNNING && it.state != DlState.SAVING && it.state != DlState.WAITING_WIFI) it
                else if (offWifi) it.copy(state = DlState.QUEUED)
                else it.copy(state = DlState.FAILED, error = message(e))
            }
            if (offWifi) delay(3_000)
        }
    }

    /** Wi-Fi only: wait (state "Waiting for Wi-Fi") until there is Wi-Fi, or the user pauses/removes it. */
    private suspend fun waitForNetwork(id: String) {
        while (Downloads.wifiOnly(this) && !Downloads.onWifi(this)) {
            val d = Downloads.get(id) ?: throw Stopped()
            if (d.state != DlState.QUEUED && d.state != DlState.WAITING_WIFI) throw Stopped()
            if (d.state != DlState.WAITING_WIFI) Downloads.update(id) { it.copy(state = DlState.WAITING_WIFI) }
            notify(notification(d.item.title, "Waiting for Wi-Fi"))
            delay(3_000)
        }
    }

    /** H.264 video in MP4 at the chosen height (or the nearest below) + MP4/AAC audio of the chosen language track nearest the chosen bitrate. */
    private fun pick(videos: List<VideoTrack>, audios: List<AudioTrack>, r: DlRequest): Pair<VideoTrack?, AudioTrack> {
        val audio = Tracks.audioFor(audios, r.audioTrackId).filter { it.mimeType == "audio/mp4" }.minByOrNull { kotlin.math.abs(it.bitrateKbps - r.audioKbps) }
            ?: throw IOException("No compatible audio format")
        if (r.audioOnly) return null to audio
        val mp4 = videos.filter { it.videoOnly && it.mimeType == "video/mp4" && it.h264 }
        val video = mp4.filter { it.height <= r.height }.maxByOrNull { it.height } ?: mp4.minByOrNull { it.height }
            ?: throw IOException("No compatible video format")
        return video to audio
    }

    /**
     * The cached tracks when the cache holds exactly what [r] asks for, whole (same H.264/MP4 format, height,
     * language track); null otherwise.
     */
    private fun pickCached(cached: VideoDetail?, r: DlRequest): Pair<VideoTrack?, AudioTrack>? {
        cached ?: return null
        val audio = cached.audio.firstOrNull() ?: return null
        if (audio.mimeType != "audio/mp4" || (r.audioTrackId != null && audio.trackId != r.audioTrackId)) return null
        if (!MediaCache.complete(this, MediaCache.audioKey(cached.item, audio) ?: return null)) return null
        if (r.audioOnly) return null to audio
        val video = cached.video.firstOrNull()
            ?.takeIf { it.videoOnly && it.mimeType == "video/mp4" && it.h264 && it.height == r.height } ?: return null
        if (!MediaCache.complete(this, MediaCache.videoKey(cached.item, video) ?: return null)) return null
        return video to audio
    }

    /**
     * Resumable ranged download into [part]; checks for pause/remove between buffers. Parts already in the video
     * cache under [key] (same file, watched before) are copied from it instead of downloaded again.
     */
    private fun fetch(id: String, url: String, part: File, onBytes: (Long) -> Unit, key: String? = null) {
        var pos = part.length()
        var total = key?.let { MediaCache.length(this, it) }?.takeIf { it > 0 } ?: -1L
        var lastReport = 0L
        val buf = ByteArray(64 * 1024)
        FileOutputStream(part, true).use { out ->
            while (total < 0 || pos < total) {
                checkActive(id)
                val have = if (key != null && total > 0) MediaCache.cachedFrom(this, key, pos).coerceAtMost(total - pos) else 0L
                if (have > 0) {
                    MediaCache.copy(this, key!!, pos, have, out) { n ->
                        pos += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 700) {
                            lastReport = now
                            checkActive(id)
                            onBytes(pos)
                            Downloads.get(id)?.let { notify(notification(it.item.title, null, it.progress)) }
                        }
                    }
                    continue
                }
                if (url.startsWith(MediaCache.SCHEME)) throw IOException("No connection")
                val req = Request.Builder().url(url)
                    .header("User-Agent", OkHttpDownloader.USER_AGENT)
                    .header("Range", "bytes=$pos-${pos + CHUNK - 1}")
                    .build()
                http.newCall(req).execute().use { resp ->
                    when (resp.code) {
                        206 -> total = resp.header("Content-Range")?.substringAfter('/')?.toLongOrNull() ?: -1
                        200 -> if (pos > 0) { out.channel.truncate(0); pos = 0 }
                        416 -> return
                        else -> throw IOException("HTTP ${resp.code}")
                    }
                    val input = resp.body.byteStream()
                    var got = 0L
                    while (true) {
                        val n = input.read(buf)
                        if (n < 0) break
                        out.write(buf, 0, n)
                        pos += n; got += n
                        val now = System.currentTimeMillis()
                        if (now - lastReport > 700) {
                            lastReport = now
                            checkActive(id)
                            onBytes(pos)
                            Downloads.get(id)?.let { notify(notification(it.item.title, null, it.progress)) }
                        }
                    }
                    if (resp.code == 200) total = pos // whole file in one response
                    if (got == 0L) throw IOException("Empty response")
                }
            }
        }
        onBytes(pos)
    }

    /**
     * Stops unless this download is still the running one. Pause → Resume leaves it QUEUED: the worker stops here
     * and picks it up again as RUNNING, so the list never shows "Queued" for a download that is moving.
     */
    private fun checkActive(id: String) {
        val d = Downloads.get(id)
        if (d == null || d.state != DlState.RUNNING) throw Stopped()
    }

    private fun deleteOutput(out: String) {
        if (out.startsWith("content:")) runCatching { DocumentsContract.deleteDocument(contentResolver, Uri.parse(out)) }
        else File(out).delete()
    }

    /** Joins the tracks (each file's first track) into one MP4, interleaved by time. No re-encoding. */
    private fun mux(muxer: MediaMuxer, files: List<File>) {
        val sources = files.map { f ->
            MediaExtractor().apply {
                setDataSource(f.path)
                val t = (0 until trackCount).first { i ->
                    val mime = getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
                    mime.startsWith("video/") || mime.startsWith("audio/")
                }
                selectTrack(t)
            }
        }
        try {
            val tracks = sources.map { muxer.addTrack(it.getTrackFormat(selectedTrack(it))) }
            muxer.start()
            // Direct buffer: a heap buffer gets copied whole across JNI for every sample (minutes for a long video)
            val buffer = ByteBuffer.allocateDirect(4 * 1024 * 1024)
            val info = MediaCodec.BufferInfo()
            val active = sources.indices.toMutableSet()
            while (active.isNotEmpty()) {
                // next sample = the source that is furthest behind in time
                val i = active.minBy { sources[it].sampleTime }
                val ex = sources[i]
                val size = ex.readSampleData(buffer, 0)
                if (size < 0) { active.remove(i); continue }
                val keyFrame = ex.sampleFlags and MediaExtractor.SAMPLE_FLAG_SYNC != 0
                info.set(0, size, ex.sampleTime, if (keyFrame) MediaCodec.BUFFER_FLAG_KEY_FRAME else 0)
                muxer.writeSampleData(tracks[i], buffer, info)
                ex.advance()
            }
            muxer.stop()
        } finally {
            sources.forEach { it.release() }
            muxer.release()
        }
    }

    private fun selectedTrack(ex: MediaExtractor): Int = (0 until ex.trackCount).first { i ->
        val mime = ex.getTrackFormat(i).getString(MediaFormat.KEY_MIME).orEmpty()
        mime.startsWith("video/") || mime.startsWith("audio/")
    }

    /** Copies the finished file into the download folder in large blocks. Returns its path or URI. */
    private fun copyOut(src: File, name: String, mime: String): String {
        val tree = Downloads.folder(this)
        if (tree == null) {
            val dir = Downloads.internalDir(this)
            val file = File(dir, name)
            val tmp = File(dir, "$name.part")
            try {
                src.inputStream().use { i -> tmp.outputStream().use { o -> i.copyTo(o, 1 shl 20) } }
                file.delete()
                if (!tmp.renameTo(file)) throw IOException("Could not save the file")
            } finally { tmp.delete() }
            return file.path
        }
        val dir = safFolder(tree)
        val doc = DocumentsContract.createDocument(contentResolver, dir, mime, name) ?: throw IOException("Could not create the file")
        try {
            val out = contentResolver.openOutputStream(doc, "w") ?: throw IOException("Could not open the file")
            src.inputStream().use { i -> out.use { o -> i.copyTo(o, 1 shl 20) } }
        } catch (e: Exception) {
            runCatching { DocumentsContract.deleteDocument(contentResolver, doc) }
            throw e
        }
        return doc.toString()
    }

    /** "Nontoon Downloads" inside the picked folder (made when missing). */
    private fun safFolder(tree: Uri): Uri {
        val rootId = DocumentsContract.getTreeDocumentId(tree)
        val children = DocumentsContract.buildChildDocumentsUriUsingTree(tree, rootId)
        contentResolver.query(
            children,
            arrayOf(DocumentsContract.Document.COLUMN_DOCUMENT_ID, DocumentsContract.Document.COLUMN_DISPLAY_NAME, DocumentsContract.Document.COLUMN_MIME_TYPE),
            null, null, null
        )?.use { c ->
            while (c.moveToNext()) {
                if (c.getString(1) == Downloads.FOLDER && c.getString(2) == DocumentsContract.Document.MIME_TYPE_DIR) {
                    return DocumentsContract.buildDocumentUriUsingTree(tree, c.getString(0))
                }
            }
        }
        val root = DocumentsContract.buildDocumentUriUsingTree(tree, rootId)
        return DocumentsContract.createDocument(contentResolver, root, DocumentsContract.Document.MIME_TYPE_DIR, Downloads.FOLDER)
            ?: throw IOException("Storage not available")
    }

    private fun saveThumb(id: String, url: String?): String? {
        url ?: return null
        val file = File(Downloads.thumbsDir(this), "$id.jpg")
        if (file.length() > 0) return Uri.fromFile(file).toString()
        return runCatching {
            http.newCall(Request.Builder().url(url).header("User-Agent", OkHttpDownloader.USER_AGENT).build()).execute().use { r ->
                if (!r.isSuccessful) return null
                file.outputStream().use { r.body.byteStream().copyTo(it) }
            }
            Uri.fromFile(file).toString()
        }.getOrNull()
    }

    private fun fileName(title: String, id: String, ext: String): String {
        val clean = title.replace(Regex("[\\\\/:*?\"<>|\\p{Cntrl}]"), " ").replace(Regex("\\s+"), " ").trim().take(80)
        return "${clean.ifEmpty { "video" }} [$id].$ext"
    }

    private fun message(e: Exception): String = when {
        e is IOException && e.message?.startsWith("Not enough space") == true -> e.message!!
        e is IOException && e.message?.startsWith("No compatible") == true -> e.message!!
        e is io.github.otnansirk.nontoon.data.NontoonError.Offline || e is java.net.UnknownHostException -> "No connection"
        e is IOException && e.message == "Storage not available" -> "Download folder not available"
        else -> "Download failed"
    }

    private fun mb(b: Long) = "${b / (1024 * 1024)} MB"

    // --- notification ---------------------------------------------------------------------------------------

    private fun notification(title: String, text: String?, progress: Float? = null): Notification {
        val nm = getSystemService(NotificationManager::class.java)
        if (nm.getNotificationChannel(CHANNEL) == null) {
            nm.createNotificationChannel(NotificationChannel(CHANNEL, "Downloads", NotificationManager.IMPORTANCE_LOW))
        }
        val open = PendingIntent.getActivity(
            this, 1, Intent(this, MainActivity::class.java).addFlags(Intent.FLAG_ACTIVITY_SINGLE_TOP),
            PendingIntent.FLAG_IMMUTABLE or PendingIntent.FLAG_UPDATE_CURRENT
        )
        return NotificationCompat.Builder(this, CHANNEL)
            .setSmallIcon(android.R.drawable.stat_sys_download)
            .setContentTitle(title)
            .setContentText(text ?: progress?.let { "${(it * 100).toInt()}%" })
            .setProgress(100, ((progress ?: 0f) * 100).toInt(), progress == null && text == null)
            .setOngoing(true).setOnlyAlertOnce(true).setSilent(true)
            .setContentIntent(open)
            .build()
    }

    private fun foreground(n: Notification) {
        ServiceCompat.startForeground(
            this, NOTIFICATION_ID, n,
            if (Build.VERSION.SDK_INT >= 29) ServiceInfo.FOREGROUND_SERVICE_TYPE_DATA_SYNC else 0
        )
    }

    private fun notify(n: Notification) = getSystemService(NotificationManager::class.java).notify(NOTIFICATION_ID, n)

    private companion object {
        const val CHANNEL = "downloads"
        const val NOTIFICATION_ID = 42
        const val CHUNK = 4L * 1024 * 1024
    }
}
