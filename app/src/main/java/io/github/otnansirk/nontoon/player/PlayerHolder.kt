package io.github.otnansirk.nontoon.player

import android.content.ComponentName
import android.content.Context
import android.net.Uri
import androidx.annotation.OptIn
import androidx.media3.common.AudioAttributes
import androidx.media3.common.C
import androidx.media3.common.MediaItem
import androidx.media3.common.MimeTypes
import androidx.media3.common.MediaMetadata
import androidx.media3.common.PlaybackException
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import androidx.media3.datasource.okhttp.OkHttpDataSource
import androidx.media3.exoplayer.DefaultLoadControl
import androidx.media3.exoplayer.upstream.DefaultLoadErrorHandlingPolicy
import androidx.media3.exoplayer.upstream.LoadErrorHandlingPolicy
import androidx.media3.datasource.HttpDataSource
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
import io.github.otnansirk.nontoon.data.SkipSegment
import io.github.otnansirk.nontoon.data.SponsorBlock
import io.github.otnansirk.nontoon.data.VideoRepository
import io.github.otnansirk.nontoon.data.VideoTrack
import io.github.otnansirk.nontoon.data.SubtitleTrack
import io.github.otnansirk.nontoon.data.Tracks
import androidx.media3.common.Format
import androidx.media3.extractor.ExtractorsFactory
import androidx.media3.extractor.text.DefaultSubtitleParserFactory
import androidx.media3.extractor.text.SubtitleExtractor
import kotlinx.coroutines.withContext
import kotlinx.coroutines.withTimeoutOrNull
import java.io.File
import io.github.otnansirk.nontoon.download.Download
import io.github.otnansirk.nontoon.download.Downloads
import androidx.media3.datasource.DefaultDataSource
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
    /** Label of the chosen video track ("720p") for progressive files; null for HLS (adaptive) and audio-only. */
    val quality: String?,
    /** True when we switched to audio-only only because the app went to the background. */
    val autoAudio: Boolean = false,
    /** Playing the HLS manifest (adaptive; audio-only = video track switched off, no reload). */
    val hls: Boolean = false,
    /** Playing the downloaded file (audio-only = video track switched off, no reload). */
    val offline: Boolean = false,
    /** Language track playing (videos with original + dubbed sound); null = the video has only one. */
    val audioTrackId: String? = null,
    /** Caption shown ([io.github.otnansirk.nontoon.data.SubtitleTrack.key]); null = off. */
    val subtitleKey: String? = null,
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
            // Start after ~0.7 s of media instead of the default 2.5 s (our streams are plain progressive files on
            // a fast CDN, so a short start buffer is safe); keep up to 40 s ahead, which is light on 2 GB HUs.
            .setLoadControl(
                DefaultLoadControl.Builder()
                    .setBufferDurationsMs(15_000, 40_000, 700, 2_000)
                    .build()
            )
            .build()
        p.addListener(object : Player.Listener {
            override fun onIsPlayingChanged(isPlaying: Boolean) {
                if (!isPlaying) savePosition()
            }

            override fun onPlayerError(error: PlaybackException) = recover(error)
            override fun onTracksChanged(tracks: androidx.media3.common.Tracks) {
                tracks.groups.filter { it.isSelected && it.type == C.TRACK_TYPE_AUDIO }.forEach { g ->
                    (0 until g.length).filter { g.isTrackSelected(it) }.forEach { i ->
                        android.util.Log.i("Nontoon", "audio track: ${g.getTrackFormat(i).language} ${g.getTrackFormat(i).label}")
                    }
                }
            }
            override fun onPlaybackStateChanged(state: Int) {

                if (state == Player.STATE_ENDED) {
                    _now.value?.let { onPosition?.invoke(it.detail.item.url, 0) }
                    PlayQueue.onEnded() // Play all: the next video of the playlist
                }
            }
        })
        exo = p
        return p
    }

    val player: ExoPlayer? get() = exo

    /**
     * Load and play [detail]. Prefers the HLS manifest: segmented + adaptive, so it starts in ~1–2 s even deep into
     * a long video, and audio-only just switches the video track off. Progressive files are the fallback.
     */
    fun play(context: Context, detail: VideoDetail, audioOnly: Boolean, startMs: Long = 0) {
        player(context)
        resolveChoices(detail)
        // A caption is on: get its file first (a failed caption download must never stop playback)
        if (subKey != null && subFile == null && !online(context)) subKey = null
        if (subKey != null && subFile == null) {
            val url = detail.item.url
            scope.launch {
                fetchSubtitle(detail)
                if (choiceUrl == url) startPlay(context, detail, audioOnly, startMs)
            }
            return
        }
        startPlay(context, detail, audioOnly, startMs)
    }

    private fun startPlay(context: Context, detail: VideoDetail, audioOnly: Boolean, startMs: Long) {
        PlayQueue.onPlay(detail.item.url)
        if (_now.value?.detail?.item?.url != detail.item.url) {
            recoverStage = 0
            loadSegments(context, detail)
        }
        // Downloaded: always the local file (works offline, no data). An audio-only download is used for video
        // too when there is no connection.
        val dl = Downloads.done(detail.item.url)
        if (dl != null && (audioOnly || !dl.request.audioOnly || !online(context))) {
            playLocal(context, detail, dl, audioOnly || dl.request.audioOnly, startMs)
            return
        }
        if (detail.sabr != null) { playSabr(detail, audioOnly, startMs); return }
        play(context, detail, audioOnly, startMs, useHls = detail.hlsUrl != null && !cacheFirst(detail))
    }

    /**
     * With the video cache on, a non-live video plays from its plain files (through [MediaCache], under a stable
     * key) instead of HLS, so what is watched stays playable offline and a later download can reuse it.
     */
    private fun cacheFirst(d: VideoDetail) =
        MediaCache.enabled(appContext) && !d.item.isLive && d.audio.isNotEmpty()

    // --- SABR (the site's newer protocol, player/sabr) -----------------------------------------------------------

    private var sabrJob: Job? = null

    /**
     * Plays a SABR detail. Building the source talks to the site (session + first timelines), so it happens off the
     * main thread; the page shows the player as loading meanwhile. Audio only: the lowest video is fetched with its
     * track switched off (a SABR source always carries both).
     */
    private fun playSabr(d: VideoDetail, audioOnly: Boolean, startMs: Long, playWhenReady: Boolean = true) {
        val sabr = d.sabr ?: return
        val p = player(appContext)
        ensureService()
        val cap = PlayerPrefs.qualityCap(appContext)
        val track = d.video.filter { it.height in 1..cap }.maxByOrNull { it.height } ?: d.video.minByOrNull { it.height }
        val fetched = if (audioOnly) d.video.minByOrNull { it.height } else track
        val audioId = audioChoice.takeIf { choiceUrl == d.item.url } ?: Tracks.defaultAudioId(d.audio)
        _now.value = NowPlaying(d, audioOnly, if (audioOnly) null else track?.label)
            .copy(audioTrackId = audioId, subtitleKey = subKey.takeIf { subFile != null })
        sabrJob?.cancel()
        sabrJob = scope.launch {
            val source = try {
                withContext(Dispatchers.IO) {
                    val spec = io.github.otnansirk.nontoon.player.sabr.SabrSessionHelper.createSourceSpec(
                        sabr.info.videoId, fetched?.let { io.github.otnansirk.nontoon.data.SabrSource.itagOf(it.url) } ?: 0,
                        audioId, sabr.audioStreams, sabr.info
                    )
                    io.github.otnansirk.nontoon.player.sabr.SabrDashMediaSource(
                        appContext, mediaItem(d).buildUpon().setUri("sabr://" + sabr.info.videoId).build(), spec, startMs
                    )
                }
            } catch (e: kotlinx.coroutines.CancellationException) {
                throw e
            } catch (e: Exception) {
                android.util.Log.w("Nontoon", "SABR source failed", e)
                if (_now.value?.detail?.item?.url == d.item.url) notice("Can't play this video right now")
                return@launch
            }
            if (_now.value?.detail?.item?.url != d.item.url) return@launch
            applyTracks(p, videoOff = audioOnly)
            p.setMediaSource(withSubtitle(source), startMs.coerceAtLeast(0))
            p.prepare()
            p.playWhenReady = playWhenReady
            startSaving()
        }
    }

    private fun playLocal(context: Context, detail: VideoDetail, dl: Download, audioOnly: Boolean, startMs: Long) {
        val p = player(context)
        ensureService()
        val uri = dl.uri ?: return
        val source = withSubtitle(
            ProgressiveMediaSource.Factory(DefaultDataSource.Factory(appContext))
                .createMediaSource(mediaItem(detail).buildUpon().setUri(uri).build())
        )
        applyTracks(p, videoOff = audioOnly)
        _now.value = NowPlaying(detail, audioOnly, if (dl.request.audioOnly) null else "${dl.request.height}p", offline = true)
            .copy(subtitleKey = subKey.takeIf { subFile != null })
        p.setMediaSource(source, startMs.coerceAtLeast(0))
        p.prepare()
        p.play()
        startSaving()
    }

    private fun online(context: Context): Boolean {
        return io.github.otnansirk.nontoon.data.Network.online.value
    }

    private fun play(context: Context, detail: VideoDetail, audioOnly: Boolean, startMs: Long, useHls: Boolean) {
        if (detail.sabr != null) { playSabr(detail, audioOnly, startMs); return }
        val p = player(context)
        ensureService()
        val source = buildSource(detail, audioOnly, useHls) ?: run { notice("Can't play this video right now"); return }
        val hls = source.second == null && detail.hlsUrl != null && (useHls || detail.item.isLive || detail.video.isEmpty())
        applyTracks(p, videoOff = audioOnly && hls)
        _now.value = NowPlaying(detail, audioOnly, if (audioOnly || hls) null else source.second?.label, hls = hls)
            .copy(audioTrackId = audioChoice ?: Tracks.defaultAudioId(detail.audio), subtitleKey = subKey.takeIf { subFile != null })
        p.setMediaSource(source.first, startMs.coerceAtLeast(0))
        p.prepare()
        p.play()
        startSaving()
    }

    /**
     * Quality cap, H.264 first (hardware decoders on old HUs), the video track on/off for HLS audio-only, the
     * language track (HLS carries all of them; without a preference the player would pick the device language,
     * i.e. a dub) and the caption.
     */
    private fun applyTracks(p: ExoPlayer, videoOff: Boolean) {
        val d = _now.value?.detail?.takeIf { it.item.url == choiceUrl } ?: pendingDetail
        val audioLang = d?.let { Tracks.localeOf(it.audio, audioChoice) }
        val textLang = subKey?.takeIf { subFile != null }?.substringBefore('|')
        p.trackSelectionParameters = p.trackSelectionParameters.buildUpon()
            .setMaxVideoSize(Int.MAX_VALUE, PlayerPrefs.qualityCap(appContext))
            .setPreferredVideoMimeType(MimeTypes.VIDEO_H264)
            .setTrackTypeDisabled(C.TRACK_TYPE_VIDEO, videoOff)
            .setPreferredAudioLanguages(*listOfNotNull(audioLang).toTypedArray())
            .setPreferredTextLanguages(*listOfNotNull(textLang).toTypedArray())
            .setSelectUndeterminedTextLanguage(textLang != null)
            .build()
    }

    // --- audio language track + captions ----------------------------------------------------------------------

    /** Choices belong to one video: a new video starts with the original sound and the remembered caption. */
    private var choiceUrl: String? = null
    private var pendingDetail: VideoDetail? = null
    private var audioChoice: String? = null
    private var subKey: String? = null
    private var subFile: File? = null

    /** Captions offered for [d]: the video's own, plus one translated by the site into the device language. */
    fun subtitleOptions(d: VideoDetail): List<SubtitleTrack> =
        Tracks.sortedSubtitles(d.subtitles) + listOfNotNull(Tracks.translatedOption(d.subtitles))

    private fun resolveChoices(d: VideoDetail) {
        pendingDetail = d
        if (choiceUrl == d.item.url) return
        choiceUrl = d.item.url
        audioChoice = null
        subFile = null
        subKey = Tracks.pickSubtitle(subtitleOptions(d), PlayerPrefs.captions(appContext))?.key
    }

    /** Pick another language track of the playing video (keeps the position). */
    fun setAudioTrack(id: String) {
        val n = _now.value ?: return
        val p = exo ?: return
        if (n.offline || n.audioTrackId == id) return
        audioChoice = id
        if (n.hls) {
            applyTracks(p, videoOff = n.audioOnly)
            _now.value = n.copy(audioTrackId = id)
            return
        }
        reload(n.copy(audioTrackId = id))
    }

    /** Turn captions on ([key] from [subtitleOptions]) or off (null). Remembered for the next videos. */
    fun setSubtitle(key: String?) {
        val n = _now.value ?: return
        PlayerPrefs.setCaptions(appContext, key)
        subKey = key
        subFile = null
        if (key == null) { reload(n.copy(subtitleKey = null)); return }
        val url = n.detail.item.url
        scope.launch {
            fetchSubtitle(n.detail)
            val cur = _now.value ?: return@launch
            if (cur.detail.item.url == url && subKey == key) reload(cur.copy(subtitleKey = key.takeIf { subFile != null }))
        }
    }

    /** Rebuild the source at the current position (new audio file or caption). */
    private fun reload(n: NowPlaying) {
        val p = exo ?: return
        val pos = p.currentPosition
        val wasPlaying = p.playWhenReady
        if (!n.offline && n.detail.sabr != null) { playSabr(n.detail, n.audioOnly, pos, wasPlaying); return }
        val source = if (n.offline) {
            val uri = Downloads.done(n.detail.item.url)?.uri ?: return
            withSubtitle(
                ProgressiveMediaSource.Factory(DefaultDataSource.Factory(appContext))
                    .createMediaSource(mediaItem(n.detail).buildUpon().setUri(uri).build())
            )
        } else buildSource(n.detail, n.audioOnly, useHls = n.hls)?.first ?: return
        _now.value = n
        applyTracks(p, videoOff = n.audioOnly && (n.hls || n.offline))
        p.setMediaSource(source, pos)
        p.prepare()
        p.playWhenReady = wasPlaying
    }

    /** Download the chosen caption to a small cache file; on failure captions stay off for this video. */
    private suspend fun fetchSubtitle(d: VideoDetail) {
        val key = subKey ?: return
        val sub = subtitleOptions(d).firstOrNull { it.key == key }
            ?: Tracks.pickSubtitle(subtitleOptions(d), key)
        val file = sub?.let {
            withTimeoutOrNull(8_000) {
                withContext(Dispatchers.IO) {
                    runCatching {
                        val body = if (!it.isUrl) it.content else http.newCall(
                            okhttp3.Request.Builder().url(it.content).header("User-Agent", OkHttpDownloader.USER_AGENT).build()
                        ).execute().use { r -> if (r.isSuccessful) r.body.string() else null }
                        if (body.isNullOrBlank() || !body.contains("<tt") || !body.contains("<p")) return@runCatching null // a "Sorry" HTML page on 429
                        val dir = File(appContext.cacheDir, "captions").apply { mkdirs() }
                        dir.listFiles()?.filter { f -> System.currentTimeMillis() - f.lastModified() > 86_400_000 }?.forEach { f -> f.delete() }
                        File(dir, "${(d.item.url + it.key).hashCode().toUInt()}.ttml").apply { writeText(body) }
                    }.getOrNull()
                }
            }
        }
        if (subKey != key) return
        subFile = file
        if (file == null) { subKey = null; notice("Captions not available") } // off for this video only
        else subCache = sub
    }
    private var subCache: SubtitleTrack? = null

    /** The caption file merged in as a text track (nothing when captions are off). */
    private fun withSubtitle(source: MediaSource): MediaSource {
        val file = subFile ?: return source
        val sub = subCache ?: return source
        val fmt = Format.Builder()
            .setId("cc")
            .setSampleMimeType(sub.mimeType)
            .setLanguage(sub.languageTag)
            .setLabel(Tracks.subtitleLabel(sub))
            .setSelectionFlags(C.SELECTION_FLAG_DEFAULT)
            .build()
        val parsers = DefaultSubtitleParserFactory()
        if (!parsers.supportsFormat(fmt)) return source
        val extractors = ExtractorsFactory { arrayOf(SubtitleExtractor(parsers.create(fmt), fmt)) }
        val text = ProgressiveMediaSource.Factory(DefaultDataSource.Factory(appContext), extractors)
            .createMediaSource(MediaItem.fromUri(Uri.fromFile(file)))
        return MergingMediaSource(source, text)
    }

    /** Switch between video and audio-only at the current position. */
    fun setAudioOnly(audioOnly: Boolean, auto: Boolean = false) {
        val n = _now.value ?: return
        val p = exo ?: return
        if (n.audioOnly == audioOnly) { if (!auto) _now.value = n.copy(autoAudio = false); return }
        if (n.offline) {
            val dl = Downloads.done(n.detail.item.url)
            if (dl != null && dl.request.audioOnly && !audioOnly) {
                // Only the sound was downloaded: stream the video when online
                if (online(appContext) && (n.detail.video.isNotEmpty() || n.detail.hlsUrl != null)) {
                    play(appContext, n.detail, false, p.currentPosition, useHls = n.detail.hlsUrl != null)
                }
                return
            }
            applyTracks(p, videoOff = audioOnly)
            _now.value = n.copy(audioOnly = audioOnly, autoAudio = auto && audioOnly)
            return
        }
        if (n.hls) {
            applyTracks(p, videoOff = audioOnly)
            _now.value = n.copy(audioOnly = audioOnly, autoAudio = auto && audioOnly)
            return
        }
        val pos = p.currentPosition
        val wasPlaying = p.playWhenReady
        if (n.detail.sabr != null) { playSabr(n.detail, audioOnly, pos, wasPlaying); _now.value = _now.value?.copy(autoAudio = auto && audioOnly); return }
        val source = buildSource(n.detail, audioOnly) ?: return
        _now.value = n.copy(audioOnly = audioOnly, quality = if (audioOnly) null else source.second?.label, autoAudio = auto && audioOnly)
        p.setMediaSource(source.first, pos)
        p.prepare()
        p.playWhenReady = wasPlaying
    }

    /** New quality cap: HLS adapts in place; a progressive file is reloaded at the current position. */
    fun reloadForQuality() {
        val n = _now.value ?: return
        val p = exo ?: return
        if (n.hls || n.offline) { applyTracks(p, videoOff = n.audioOnly); return }
        if (n.audioOnly) return
        val pos = p.currentPosition
        if (n.detail.sabr != null) { playSabr(n.detail, false, pos, p.playWhenReady); return }
        val source = buildSource(n.detail, false) ?: return
        _now.value = n.copy(quality = source.second?.label)
        p.setMediaSource(source.first, pos)
        p.prepare()
    }

    /** The queue started the next video while the app is in the background: keep "audio only until back". */
    internal fun markAutoAudio() { _now.value = _now.value?.copy(autoAudio = true) }

    fun stop() {
        PlayQueue.clear()
        segmentJob?.cancel(); skipJob?.cancel()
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

    /**
     * Don't retry HTTP 4xx (a 403 never heals by retrying; the default policy waits ~10 s on it). The error goes
     * straight to [recover], which fetches fresh URLs and then falls back to HLS.
     */
    private object FailFastOn4xx : DefaultLoadErrorHandlingPolicy() {
        override fun getRetryDelayMsFor(info: LoadErrorHandlingPolicy.LoadErrorInfo): Long {
            val e = info.exception
            if (e is HttpDataSource.InvalidResponseCodeException && e.responseCode in 400..499) return C.TIME_UNSET
            return super.getRetryDelayMsFor(info)
        }
    }

    private fun buildSource(d: VideoDetail, audioOnly: Boolean, useHls: Boolean = false): Pair<MediaSource, VideoTrack?>? {
        val item = mediaItem(d)
        val progressive = ProgressiveMediaSource.Factory(MediaCache.factory(appContext, dataSource))
            .setLoadErrorHandlingPolicy(FailFastOn4xx)
        if (d.item.isLive || (d.video.isEmpty() && d.audio.isEmpty()) || (useHls && d.hlsUrl != null)) {
            val hls = d.hlsUrl ?: return null
            return withSubtitle(
                HlsMediaSource.Factory(dataSource).setLoadErrorHandlingPolicy(FailFastOn4xx)
                    .createMediaSource(item.buildUpon().setUri(hls).build())
            ) to null
        }
        val langAudio = Tracks.audioFor(d.audio, audioChoice.takeIf { choiceUrl == d.item.url })
        val audio = langAudio.firstOrNull { it.mimeType == "audio/mp4" } ?: langAudio.firstOrNull()
        val audioKey = audio?.let { MediaCache.audioKey(d.item, it) }
        if (audioOnly) {
            val url = audio?.url ?: return null
            MediaCache.remember(appContext, d, null, audio)
            return withSubtitle(progressive.createMediaSource(item.buildUpon().setUri(url).setCustomCacheKey(audioKey).build())) to null
        }
        val cap = PlayerPrefs.qualityCap(appContext)
        // the best height under the cap; at that height H.264 in MP4 first (HU decoders, and the same file a
        // download takes, so a download can reuse the cache)
        val best = d.video.filter { it.height in 1..cap }.maxOfOrNull { it.height }
        val track = best?.let { h ->
            d.video.filter { it.height == h }.let { same ->
                same.firstOrNull { it.h264 && it.videoOnly && it.mimeType == "video/mp4" } ?: same.first()
            }
        } ?: d.video.minByOrNull { it.height } ?: return null
        MediaCache.remember(appContext, d, track, audio.takeIf { track.videoOnly })
        val video = progressive.createMediaSource(
            item.buildUpon().setUri(track.url).setCustomCacheKey(MediaCache.videoKey(d.item, track)).build()
        )
        if (!track.videoOnly || audio == null) return withSubtitle(video) to track
        val sound = progressive.createMediaSource(MediaItem.Builder().setUri(Uri.parse(audio.url)).setCustomCacheKey(audioKey).build())
        return withSubtitle(MergingMediaSource(true, video, sound)) to track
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

    /**
     * Playback HTTP error (expired URL; progressive files also get an occasional 403 on the first try):
     * 1st time fetch fresh URLs and replay; 2nd time switch HLS <-> progressive files; then give up and show the
     * error on the player.
     */
    private var recoverStage = 0

    private fun recover(error: PlaybackException) {
        val n = _now.value ?: return
        val url = n.detail.item.url
        val pos = exo?.currentPosition ?: 0
        val failed = (error.cause as? HttpDataSource.InvalidResponseCodeException)
        android.util.Log.w("Nontoon", "playback error stage=$recoverStage hls=${n.hls} offline=${n.offline} http=${failed?.responseCode}")
        val fromCache = n.detail.audio.any { it.url.startsWith(MediaCache.SCHEME) }
        if (!n.offline && (fromCache || !online(appContext))) {
            // Played from the cache without a connection and reached the part that isn't cached
            notice("Connect to the internet to keep watching")
            if (fromCache && online(appContext)) scope.launch {
                runCatching { VideoRepository.detail(url, fresh = true) }.onSuccess { fresh ->
                    if (_now.value?.detail?.item?.url == url) play(appContext, fresh, n.audioOnly, pos, useHls = false)
                }
            }
            return
        }
        if (n.offline) {
            // Local file unreadable (e.g. the USB drive was taken out): stream it instead when possible
            scope.launch {
                runCatching { VideoRepository.detail(url, fresh = true) }.onSuccess { fresh ->
                    if (_now.value?.detail?.item?.url == url) play(appContext, fresh, n.audioOnly, pos, useHls = fresh.hlsUrl != null)
                }
            }
            return
        }
        when (recoverStage) {
            0 -> {
                recoverStage = 1
                scope.launch {
                    runCatching { VideoRepository.detail(url, fresh = true) }.onSuccess { fresh ->
                        if (_now.value?.detail?.item?.url == url) play(appContext, fresh, n.audioOnly, pos, useHls = n.hls)
                    }
                }
            }
            1 -> {
                // Same kind of source failed twice: try the other kind (HLS <-> progressive files)
                recoverStage = 2
                val d = _now.value?.detail ?: return
                if (d.sabr != null) { notice("Can't play this video right now"); return }
                if (n.hls && (d.video.isNotEmpty() || d.audio.isNotEmpty())) play(appContext, d, n.audioOnly, pos, useHls = false)
                else if (!n.hls && d.hlsUrl != null) play(appContext, d, n.audioOnly, pos, useHls = true)
            }
        }
    }

    // --- SponsorBlock --------------------------------------------------------------------------------------------

    private val _skipNotice = MutableStateFlow<String?>(null)
    /** "Skipped sponsor" for a moment after an automatic skip (shown on the player). */
    val skipNotice: StateFlow<String?> = _skipNotice.asStateFlow()
    fun notice(msg: String) {
        _skipNotice.value = msg
        scope.launch { delay(2_500); if (_skipNotice.value == msg) _skipNotice.value = null }
    }
    private var segments: List<SkipSegment> = emptyList()
    private val skipped = HashSet<Int>()
    private var segmentJob: Job? = null
    private var skipJob: Job? = null

    private fun loadSegments(context: Context, detail: VideoDetail) {
        segments = emptyList(); skipped.clear(); segmentJob?.cancel(); skipJob?.cancel()
        _skipNotice.value = null // a notice from the previous video never stays on the new one
        if (detail.item.isLive || !PlayerPrefs.sponsorBlock(context.applicationContext)) return
        val url = detail.item.url
        segmentJob = scope.launch {
            // Saved with a download (works offline); otherwise ask SponsorBlock
            val found = Downloads.done(url)?.segments?.let { saved ->
                runCatching {
                    val arr = org.json.JSONArray(saved)
                    (0 until arr.length()).map { i -> arr.getJSONObject(i).let { SkipSegment(it.getLong("s"), it.getLong("e"), it.getString("c")) } }
                }.getOrNull()
            } ?: SponsorBlock.segments(url)
            if (found.isEmpty() || _now.value?.detail?.item?.url != url) return@launch
            segments = found
            skipJob = scope.launch {
                while (isActive) {
                    delay(300)
                    val p = exo ?: continue
                    if (!p.isPlaying) continue
                    val pos = p.currentPosition
                    val i = segments.indexOfFirst { pos >= it.startMs && pos < it.endMs - 500 }
                    // Each segment once: seeking back into it on purpose doesn't skip again
                    if (i < 0 || !skipped.add(i)) continue
                    val seg = segments[i]
                    p.seekTo(minOf(seg.endMs, p.duration.takeIf { it > 0 } ?: seg.endMs))
                    notice("Skipped ${SponsorBlock.label(seg.category)}")
                }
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
