package io.github.otnansirk.nontoon.data

import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.async
import kotlinx.coroutines.launch
import kotlinx.coroutines.withContext
import org.schabi.newpipe.extractor.InfoItem
import org.schabi.newpipe.extractor.ServiceList
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.AntiBotException
import org.schabi.newpipe.extractor.exceptions.ContentNotAvailableException
import org.schabi.newpipe.extractor.exceptions.GeographicRestrictionException
import org.schabi.newpipe.extractor.exceptions.LiveNotStartException
import org.schabi.newpipe.extractor.exceptions.PaidContentException
import org.schabi.newpipe.extractor.exceptions.PrivateContentException
import org.schabi.newpipe.extractor.exceptions.ReCaptchaException
import org.schabi.newpipe.extractor.search.SearchInfo
import org.schabi.newpipe.extractor.search.filter.FilterItem
import org.schabi.newpipe.extractor.stream.DeliveryMethod
import org.schabi.newpipe.extractor.stream.StreamInfo
import org.schabi.newpipe.extractor.stream.StreamInfoItem
import org.schabi.newpipe.extractor.stream.StreamType
import java.io.IOException
import java.net.SocketTimeoutException
import java.net.UnknownHostException

/**
 * Everything the app asks the extractor. All calls are suspend + IO and throw only [NontoonError].
 * Call [Extractor.init] once before use (done in NontoonApp).
 */
object VideoRepository {
    private val yt get() = ServiceList.YouTube

    /** [live] = only streams that are live now (the site's "Live" search feature). */
    suspend fun search(query: String, live: Boolean = false): VideoPage = io {
        val info = SearchInfo.getInfo(yt, handler(query, live))
        VideoPage(info.relatedItems.toVideoItems(), info.nextPage?.let { PageToken(query, it, live) })
    }

    suspend fun searchMore(token: PageToken): VideoPage = io {
        val page = SearchInfo.getMoreItems(yt, handler(token.query, token.live), token.page)
        VideoPage(
            page.items.toVideoItems(),
            page.nextPage?.takeIf { page.hasNextPage() }?.let { PageToken(token.query, it, token.live) }
        )
    }

    private fun handler(query: String, live: Boolean) =
        yt.searchQHFactory.fromQuery(query, listOf(videosFilter()), if (live) listOf(liveFilter()) else emptyList())

    suspend fun suggestions(query: String): List<String> = io {
        if (query.isBlank()) emptyList() else yt.suggestionExtractor.suggestionList(query).take(8)
    }

    /**
     * Stream info, kept in memory for [DETAIL_TTL_MS] (a few entries only) so reopening a video or rebuilding the
     * feed is instant. Stream URLs stay valid for hours; the player re-fetches once if one expired anyway.
     */
    suspend fun detail(url: String, fresh: Boolean = false): VideoDetail {
        val now = System.currentTimeMillis()
        val job = synchronized(detailCache) {
            if (!fresh) detailCache[url]?.takeIf { now - it.first < DETAIL_TTL_MS }?.let { return it.second }
            // One request per video at a time: two parallel fetches of the same video make the site reject the
            // stream URLs of the first one (HTTP 403), so a touch-down prefetch and the page share one request.
            inFlight[url]?.takeIf { !fresh } ?: prefetchScope.async { fetchDetail(url) }.also { d ->
                inFlight[url] = d
                d.invokeOnCompletion { synchronized(detailCache) { if (inFlight[url] === d) inFlight.remove(url) } }
            }
        }
        val d = try {
            job.await()
        } catch (e: kotlinx.coroutines.CancellationException) {
            throw e
        } catch (e: Exception) {
            throw map(e)
        }
        synchronized(detailCache) { detailCache[url] = System.currentTimeMillis() to d }
        return d
    }

    /** Starts loading a video's info in the background (e.g. on touch-down), ignoring errors. */
    fun prefetch(url: String) {
        prefetchScope.launch { runCatching { detail(url) } }
    }

    private const val DETAIL_TTL_MS = 20 * 60 * 1000L
    private val detailCache = object : LinkedHashMap<String, Pair<Long, VideoDetail>>(16, 0.75f, true) {
        override fun removeEldestEntry(eldest: MutableMap.MutableEntry<String, Pair<Long, VideoDetail>>) = size > 12
    }
    private val inFlight = HashMap<String, kotlinx.coroutines.Deferred<VideoDetail>>()
    private val prefetchScope = kotlinx.coroutines.CoroutineScope(kotlinx.coroutines.SupervisorJob() + Dispatchers.IO)

    // --- mapping ---------------------------------------------------------------------------------------------

    private fun liveFilter(): FilterItem =
        yt.searchQHFactory.availableSortFilter.filterGroups
            .flatMap { it.filterItems.toList() }
            .first { it.name == "Live" }

    private fun videosFilter(): FilterItem =
        yt.searchQHFactory.availableContentFilter.filterGroups
            .flatMap { it.filterItems.toList() }
            .first { it.name == "videos" }

    private fun List<InfoItem>.toVideoItems(): List<VideoItem> =
        filterIsInstance<StreamInfoItem>().map { it.toVideoItem() }

    private fun StreamInfoItem.toVideoItem() = VideoItem(
        url = url,
        title = name.orEmpty(),
        channel = uploaderName.orEmpty(),
        channelUrl = uploaderUrl,
        durationSec = duration,
        thumbnailUrl = thumbnailUrl,
        viewCount = viewCount,
        uploadedAt = runCatching { uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull(),
        isLive = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM,
    )

    /**
     * Plain files / HLS through the light client first; the site's newer protocol (SABR, needs a playback token from
     * a hidden WebView) only when those are missing or the light client hits the bot check ("auto"), never
     * ("classic") or always ("sabr"). Devices without a working WebView never try SABR.
     */
    private fun fetchDetail(url: String): VideoDetail {
        val method = Extractor.playbackMethod
        // "New" (forced) still tries on a paused device: the user asked for it
        val canSabr = if (method == "sabr") io.github.otnansirk.nontoon.player.PoToken.hasWebView()
            else io.github.otnansirk.nontoon.player.PoToken.Provider.available()
        fun sabrOnce() = Extractor.withClient(sabr = true) { StreamInfo.getInfo(yt, url) }.toDetail()
        // The site sometimes still asks for a bot check on the first token: once more with a fresh one
        fun sabr() = runCatching { sabrOnce() }.getOrElse { e ->
            if (map(e) !is NontoonError.Blocked) throw e
            io.github.otnansirk.nontoon.player.PoToken.Provider.reset()
            sabrOnce()
        }
        if (method == "sabr" && canSabr) {
            // "New" forced but it failed: a video through the classic way beats an error
            return runCatching { sabr() }.getOrElse { e ->
                android.util.Log.w("Nontoon", "SABR failed, using classic: ${e.message}")
                runCatching { Extractor.withClient(sabr = false) { StreamInfo.getInfo(yt, url) }.toDetail() }.getOrElse { ce ->
                    // Both failed: report the clearer reason (a bot check beats the timeout of a retry)
                    throw if (map(ce) is NontoonError.Blocked || map(e) !is NontoonError.Blocked) ce else e
                }
            }
        }
        val classic = runCatching { Extractor.withClient(sabr = false) { StreamInfo.getInfo(yt, url) }.toDetail() }
        val d = classic.getOrNull()
        val playable = d != null && (d.video.isNotEmpty() || d.audio.isNotEmpty() || d.hlsUrl != null)
        if (playable || method == "classic" || !canSabr) return classic.getOrThrow()
        val err = classic.exceptionOrNull()
        // Only worth a second request when the light client gave nothing playable or was stopped by the bot check
        if (err != null && map(err) !is NontoonError.Blocked && map(err) !is NontoonError.Broken) throw err
        return runCatching { sabr() }.getOrElse { e ->
            android.util.Log.w("Nontoon", "SABR fallback failed: ${e.message}")
            d ?: throw (err ?: e)
        }
    }

    private fun StreamInfo.toDetail(): VideoDetail {
        val live = streamType == StreamType.LIVE_STREAM || streamType == StreamType.AUDIO_LIVE_STREAM
        val progressiveVideo = (videoStreams.map { it to false } + videoOnlyStreams.map { it to true })
            .filter { (s, _) -> s.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && s.content.isNotEmpty() }
            .map { (s, videoOnly) ->
                VideoTrack(
                    s.content, s.height.coerceAtLeast(0), s.resolution.orEmpty(), s.format?.mimeType, videoOnly,
                    codec = s.codec, sizeBytes = sizeOf(s.itagItem?.contentLength, s.content), bitrate = s.bitrate,
                )
            }
            // per height prefer H.264 (hardware decoders on old HUs, and MP4 muxing for downloads), then MP4, then WebM
            .sortedWith(
                compareByDescending<VideoTrack> { it.height }
                    .thenBy { if (it.h264) 0 else if (it.mimeType == "video/mp4") 1 else 2 }
            )
            .distinctBy { it.height to it.videoOnly }
        val progressiveAudio = audioStreams
            .filter { it.deliveryMethod == DeliveryMethod.PROGRESSIVE_HTTP && it.content.isNotEmpty() }
            .map {
                AudioTrack(
                    it.content, it.averageBitrate, it.format?.mimeType, sizeOf(it.itagItem?.contentLength, it.content),
                    trackId = it.audioTrackId, trackName = it.audioTrackName, locale = it.audioLocale,
                )
            }
            .sortedByDescending { it.bitrateKbps }
        // SABR (the mweb client): no per-file URLs; the tracks carry "sabr:<itag>" and the player drives a session
        val sabrAudio = audioStreams.filter { it.deliveryMethod == DeliveryMethod.SABR }
        val sabrInfo = (sabrAudio.firstOrNull()?.deliveryMethodInfo
            ?: videoOnlyStreams.firstOrNull { it.deliveryMethod == DeliveryMethod.SABR }?.deliveryMethodInfo)
            as? org.schabi.newpipe.extractor.services.youtube.sabr.YoutubeSabrInfo
        val useSabr = sabrInfo != null && progressiveVideo.isEmpty() && progressiveAudio.isEmpty()
        fun sabrSize(itag: Int): Long = sabrInfo?.formats?.firstOrNull { it.itag == itag }?.contentLength?.takeIf { it > 0 } ?: -1
        val sabrVideo = if (!useSabr) emptyList() else videoOnlyStreams
            .filter { it.deliveryMethod == DeliveryMethod.SABR }
            .map { s ->
                VideoTrack(
                    SabrSource.SCHEME + s.itag, s.height.coerceAtLeast(0), s.resolution.orEmpty(), s.format?.mimeType,
                    videoOnly = true, codec = s.codec, bitrate = s.bitrate, sizeBytes = sabrSize(s.itag),
                )
            }
            .sortedWith(compareByDescending<VideoTrack> { it.height }.thenBy { if (it.h264) 0 else if (it.mimeType == "video/mp4") 1 else 2 })
            .distinctBy { it.height }
        val sabrAudioTracks = if (!useSabr) emptyList() else sabrAudio.filter { !it.isDrc }
            .map {
                AudioTrack(
                    SabrSource.SCHEME + it.itag, it.averageBitrate, it.format?.mimeType,
                    trackId = it.audioTrackId, trackName = it.audioTrackName, locale = it.audioLocale,
                    sizeBytes = sabrSize(it.itag),
                )
            }
            .sortedByDescending { it.bitrateKbps }
        return VideoDetail(
            item = VideoItem(
                url = url, title = name.orEmpty(), channel = uploaderName.orEmpty(), channelUrl = uploaderUrl,
                durationSec = duration, thumbnailUrl = thumbnailUrl, viewCount = viewCount,
                uploadedAt = runCatching { uploadDate?.offsetDateTime()?.toInstant()?.toEpochMilli() }.getOrNull(),
                isLive = live,
            ),
            description = description?.content.orEmpty(),
            likeCount = likeCount,
            video = if (useSabr) sabrVideo else progressiveVideo,
            audio = if (useSabr) sabrAudioTracks else progressiveAudio,
            hlsUrl = hlsUrl.takeIf { !it.isNullOrEmpty() },
            related = relatedItems.orEmpty().toVideoItems().distinctBy { it.url },
            subtitles = subtitles.orEmpty().mapNotNull { sub ->
                val tag = sub.languageTag?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                val content = sub.content?.takeIf { it.isNotEmpty() } ?: return@mapNotNull null
                SubtitleTrack(
                    languageTag = tag,
                    name = runCatching { sub.displayLanguageName }.getOrNull()?.takeIf { it.isNotEmpty() } ?: tag,
                    autoGenerated = sub.isAutoGenerated,
                    mimeType = sub.format?.mimeType ?: "application/ttml+xml",
                    content = content, isUrl = sub.isUrl,
                )
            }.distinctBy { it.key },
            sabr = if (useSabr) SabrSource(sabrInfo!!, sabrAudio) else null,
        )
    }

    /** Stream size from the itag info, else from the URL's "clen" parameter; -1 when unknown. */
    private fun sizeOf(itagLength: Long?, url: String): Long =
        itagLength?.takeIf { it > 0 }
            ?: Regex("[?&]clen=(\\d+)").find(url)?.groupValues?.get(1)?.toLongOrNull()
            ?: -1

    // --- errors ----------------------------------------------------------------------------------------------

    private suspend fun <T> io(block: () -> T): T = withContext(Dispatchers.IO) {
        try {
            block()
        } catch (e: Exception) {
            throw map(e)
        }
    }

    internal fun map(e: Throwable): NontoonError = when (e) {
        is NontoonError -> e
        is UnknownHostException, is SocketTimeoutException -> NontoonError.Offline(e)
        is AntiBotException, is ReCaptchaException -> NontoonError.Blocked(e)
        is AgeRestrictedContentException -> NontoonError.Unavailable(NontoonError.Reason.AGE_RESTRICTED, e)
        is GeographicRestrictionException -> NontoonError.Unavailable(NontoonError.Reason.GEO_BLOCKED, e)
        is PrivateContentException -> NontoonError.Unavailable(NontoonError.Reason.PRIVATE, e)
        is PaidContentException -> NontoonError.Unavailable(NontoonError.Reason.PAID, e)
        is LiveNotStartException -> NontoonError.Unavailable(NontoonError.Reason.LIVE_NOT_STARTED, e)
        is ContentNotAvailableException -> NontoonError.Unavailable(NontoonError.Reason.OTHER, e)
        is IOException -> NontoonError.Offline(e)
        else -> e.cause?.takeIf { it !== e }?.let { c -> map(c).takeIf { it !is NontoonError.Broken } }
            ?: NontoonError.Broken(e)
    }
}
