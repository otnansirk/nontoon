package io.github.otnansirk.nontoon.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.ExoPlayer
import androidx.media3.exoplayer.hls.HlsMediaSource
import androidx.media3.exoplayer.source.MediaSource
import androidx.media3.exoplayer.source.MergingMediaSource
import androidx.media3.exoplayer.source.ProgressiveMediaSource
import androidx.media3.session.MediaController
import androidx.media3.session.SessionToken
import com.google.common.util.concurrent.ListenableFuture
import io.github.otnansirk.nontoon.data.OkHttpDownloader
import io.github.otnansirk.nontoon.data.VideoDetail
import io.github.otnansirk.nontoon.data.VideoRepository
import io.github.otnansirk.nontoon.data.VideoTrack
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.delay
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.isActive
import kotlinx.coroutines.launch
import okhttp3.OkHttpClient

/** What is loaded in the player right now. */
data class NowPlaying(
    val detail: VideoDetail,
    val audioOnly: Boolean,
    /** Label of the chosen video track ("720p"), null in audio-only. */
    val quality: String?,
    /** True when we switched to audio-only only because the app went to the background. */
    val autoAudio: Boolean = false,
)

/**
 * The single ExoPlayer of the app (same process as the UI). [PlaybackService] wraps it in a MediaSession for the
 * notification, background playback and media/steering-wheel buttons; the UI renders it directly.
 *
 * Streams: video-only progressive track + separate audio track merged; muxed track as fallback; HLS for live.
 */
@OptIn(UnstableApi::class)
object PlayerHolder {
    private lateinit var appContext: Context
    private var exo: ExoPlayer? = null
    private var controllerFuture: ListenableFuture<MediaController>? = null
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private var saveJob: Job? = null
    private var retriedUrl: String? = null

    private val _now = MutableStateFlow<NowPlaying?>(null)
    val now: StateFlow<NowPlaying?> = _now.asStateFlow()

    /** Called with (url, positionMs) periodically and on pause, to keep the resume position. */
    var onPosition: ((String, Long) -> Unit)? = null

    private val http by lazy { OkHttpClient() }
    private val dataSource by lazy {
        OkHttpDataSource.Factory(http).setUserAgent(OkHttpDownloader.USER_AGENT)
    }

    fun player(context: Context): ExoPlayer {
        exo?.let { return it }
        appContext = context.applicationContext
        val p = ExoPlayer.Builder(appContext)
            .setAudioAttributes(
                AudioAttributes.Builder().setUsage(C.USAGE_MEDIA).setContentType(C.AUDIO_CONTENT_TYPE_MOVIE).build(),
                /* handleAudioFocus = */ true
            )
            .setHandleAudioBecomingNoisy(true)
            .setSeekBackIncrementMs(10_000)
            .setSeekForwardIncrementMs(10_000)
            .build()
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) savePosition()
            }

            override fun onPlayerError(error: PlaybackException) = recover(error)

            override fun onPlaybackStateChanged(state: Int) {
                if (state == Player.STATE_READY) retriedUrl = null
                if (state == Player.STATE_ENDED) _now.value?.let { onPosition?.invoke(it.detail.item.url, 0) }
            }
        })
        exo = p
        return p
    }

    val player: ExoPlayer? get() = exo

    /** Load and play [detail]. [startMs] < 0 = keep nothing, start at 0. */
    fun play(context: Context, detail: VideoDetail, audioOnly: Boolean, startMs: Long = 0) {
        val p = player(context)
        ensureService()
        val source = buildSource(detail, audioOnly) ?: return
        _now.value = NowPlaying(detail, audioOnly, if (audioOnly) null else source.second?.label)
        p.setMediaSource(source.first, startMs.coerceAtLeast(0))
        p.prepare()
        p.play()
        startSaving()
    }

    /** Switch between video and audio-only at the current position. */
    fun setAudioOnly(audioOnly: Boolean, auto: Boolean = false) {
        val n = _now.value ?: return
        val p = exo ?: return
        if (n.audioOnly == audioOnly) { if (!auto) _now.value = n.copy(autoAudio = false); return }
        if (n.detail.item.isLive) return // live HLS carries both; nothing to switch
        val pos = p.currentPosition
        val wasPlaying = p.playWhenReady
        val source = buildSource(n.detail, audioOnly) ?: return
        _now.value = n.copy(audioOnly = audioOnly, quality = if (audioOnly) null else source.second?.label, autoAudio = auto && audioOnly)
        p.setMediaSource(source.first, pos)
        p.prepare()
        p.playWhenReady = wasPlaying
    }

    /** New quality cap: reload the video track at the current position. */
    fun reloadForQuality() {
        val n = _now.value ?: return
        if (n.audioOnly || n.detail.item.isLive) return
        val p = exo ?: return
        val pos = p.currentPosition
        val source = buildSource(n.detail, false) ?: return
        _now.value = n.copy(quality = source.second?.label)
        p.setMediaSource(source.first, pos)
        p.prepare()
    }

    fun stop() {
        savePosition()
        saveJob?.cancel()
        exo?.stop()
        exo?.clearMediaItems()
        _now.value = null
    }

    /** Service is going away: release everything. */
    internal fun release() {
        savePosition()
        saveJob?.cancel()
        controllerFuture?.let { MediaController.releaseFuture(it) }
        controllerFuture = null
        exo?.release()
        exo = null
        _now.value = null
    }

    // --- internals -------------------------------------------------------------------------------------------

    /** Connecting a controller starts/binds the session service, which then handles foreground + notification. */
    private fun ensureService() {
        if (controllerFuture != null) return
        val token = SessionToken(appContext, ComponentName(appContext, PlaybackService::class.java))
        controllerFuture = MediaController.Builder(appContext, token).buildAsync()
    }

    private fun buildSource(d: VideoDetail, audioOnly: Boolean): Pair<MediaSource, VideoTrack?>? {
        val item = mediaItem(d)
        val progressive = ProgressiveMediaSource.Factory(dataSource)
        if (d.item.isLive || (d.video.isEmpty() && d.audio.isEmpty())) {
            val hls = d.hlsUrl ?: return null
            return HlsMediaSource.Factory(dataSource).createMediaSource(item.buildUpon().setUri(hls).build()) to null
        }
        val audio = d.audio.firstOrNull { it.mimeType == "audio/mp4" } ?: d.audio.firstOrNull()
        if (audioOnly) {
            val url = audio?.url ?: return null
            return progressive.createMediaSource(item.buildUpon().setUri(url).build()) to null
        }
        val cap = PlayerPrefs.qualityCap(appContext)
        val track = d.video.filter { it.height in 1..cap }.maxByOrNull { it.height }
            ?: d.video.minByOrNull { it.height } ?: return null
        val video = progressive.createMediaSource(item.buildUpon().setUri(track.url).build())
        if (!track.videoOnly || audio == null) return video to track
        val sound = progressive.createMediaSource(MediaItem.fromUri(Uri.parse(audio.url)))
        return MergingMediaSource(true, video, sound) to track
    }

    private fun mediaItem(d: VideoDetail) = MediaItem.Builder()
        .setMediaId(d.item.url)
        .setMediaMetadata(
            MediaMetadata.Builder()
                .setTitle(d.item.title)
                .setArtist(d.item.channel)
                .setArtworkUri(d.item.thumbnailUrl?.let(Uri::parse))
                .build()
        )
        .build()

    /** Stream URLs expire after some hours: on an HTTP error fetch fresh URLs once and continue. */
    private fun recover(error: PlaybackException) {
        val n = _now.value ?: return
        val url = n.detail.item.url
        if (retriedUrl == url) return
        retriedUrl = url
        val pos = exo?.currentPosition ?: 0
        scope.launch {
            runCatching { VideoRepository.detail(url) }.onSuccess { fresh ->
                if (_now.value?.detail?.item?.url == url) play(appContext, fresh, n.audioOnly, pos)
            }
        }
    }

    private fun startSaving() {
        saveJob?.cancel()
        saveJob = scope.launch {
            while (isActive) {
                delay(10_000)
                if (exo?.isPlaying == true) savePosition()
            }
        }
    }

    private fun savePosition() {
        val n = _now.value ?: return
        val p = exo ?: return
        if (n.detail.item.isLive) return
        onPosition?.invoke(n.detail.item.url, p.currentPosition)
    }
}
