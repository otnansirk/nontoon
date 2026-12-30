package io.github.otnansirk.nontoon.data

/** Our own small models: the UI never sees extractor classes, so an upstream API change touches only data/. */

data class VideoItem(
    val url: String,
    val title: String,
    val channel: String,
    val channelUrl: String?,
    val durationSec: Long,          // -1 = unknown / live
    val thumbnailUrl: String?,
    val viewCount: Long,            // -1 = unknown
    val uploadedAt: Long?,          // epoch millis (often approximate); formatted by the UI
    val isLive: Boolean,
)

data class VideoPage(
    val items: List<VideoItem>,
    /** Opaque token for the next page; null = no more results. */
    val next: PageToken?,
)

/** Wraps the extractor's paging object without exposing it. */
class PageToken internal constructor(
    internal val query: String,
    internal val page: org.schabi.newpipe.extractor.Page,
    internal val live: Boolean = false,
)

data class VideoTrack(
    val url: String,
    val height: Int,                // 0 = unknown
    val label: String,              // "720p", "1080p60"
    val mimeType: String?,
    val videoOnly: Boolean,         // true = needs a separate audio track
    val codec: String? = null,      // "avc1.4d401f" (H.264), "vp9", "av01..."
    val sizeBytes: Long = -1,       // -1 = unknown
    val bitrate: Int = 0,           // bits per second, 0 = unknown
) {
    val h264: Boolean get() = codec?.startsWith("avc") == true
}

data class AudioTrack(
    val url: String,
    val bitrateKbps: Int,
    val mimeType: String?,
    val sizeBytes: Long = -1,       // -1 = unknown
)

data class VideoDetail(
    val item: VideoItem,
    val description: String,
    val likeCount: Long,
    val video: List<VideoTrack>,    // best first
    val audio: List<AudioTrack>,    // best first
    val hlsUrl: String?,            // live streams (and a fallback for VOD)
    val related: List<VideoItem>,
)

/** The few failure cases the UI distinguishes. */
sealed class NontoonError(message: String, cause: Throwable? = null) : Exception(message, cause) {
    class Offline(cause: Throwable?) : NontoonError("No connection", cause)
    class Unavailable(val reason: Reason, cause: Throwable?) : NontoonError("Video unavailable: $reason", cause)
    class Blocked(cause: Throwable?) : NontoonError("Temporarily blocked by the site", cause)
    /** Parsing failed: usually the site changed and the extractor needs an update. */
    class Broken(cause: Throwable?) : NontoonError("Could not read the page", cause)

    enum class Reason { AGE_RESTRICTED, GEO_BLOCKED, PRIVATE, PAID, LIVE_NOT_STARTED, OTHER }
}
