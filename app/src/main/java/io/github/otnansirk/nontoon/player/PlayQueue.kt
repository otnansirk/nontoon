package io.github.otnansirk.nontoon.player

import android.content.Context
import androidx.annotation.OptIn
import androidx.media3.common.ForwardingPlayer
import androidx.media3.common.Player
import androidx.media3.common.util.UnstableApi
import io.github.otnansirk.nontoon.data.Network
import io.github.otnansirk.nontoon.data.Playlist
import io.github.otnansirk.nontoon.data.VideoDetail
import io.github.otnansirk.nontoon.data.VideoItem
import io.github.otnansirk.nontoon.data.VideoRepository
import io.github.otnansirk.nontoon.download.Downloads
import kotlinx.coroutines.CoroutineScope
import kotlinx.coroutines.Dispatchers
import kotlinx.coroutines.Job
import kotlinx.coroutines.SupervisorJob
import kotlinx.coroutines.flow.MutableSharedFlow
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.SharedFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asSharedFlow
import kotlinx.coroutines.flow.asStateFlow
import kotlinx.coroutines.launch
import java.util.concurrent.ConcurrentHashMap

/** A playlist being played in order (or shuffled). */
data class QueueState(val playlistId: String, val name: String, val items: List<VideoItem>, val index: Int, val shuffled: Boolean) {
    val current: VideoItem get() = items[index]
    val hasNext: Boolean get() = index < items.lastIndex
    val next: VideoItem? get() = items.getOrNull(index + 1)
}

/**
 * "Play all": the next video of the playlist starts when one ends. Each video is resolved only when its turn comes
 * (stream URLs expire), so the queue is just the list of items. Playing a video that isn't in the queue ends it.
 * Next / previous are also offered to the MediaSession ([sessionPlayer]): notification and steering-wheel buttons.
 */
object PlayQueue {
    private val scope = CoroutineScope(SupervisorJob() + Dispatchers.Main)
    private val _state = MutableStateFlow<QueueState?>(null)
    val state: StateFlow<QueueState?> = _state.asStateFlow()

    private val _advanced = MutableSharedFlow<VideoItem>(extraBufferCapacity = 4)
    /** The queue moved on by itself (or by a media button): the open video page follows it. */
    val advanced: SharedFlow<VideoItem> = _advanced.asSharedFlow()

    /** Start position for [VideoDetail] (saved resume point) + recording it in the history. Set by the app. */
    var onStart: ((VideoDetail) -> Long)? = null

    private var appContext: Context? = null
    private var job: Job? = null
    private var session: QueuePlayer? = null

    /** Returns the video to open first (the page then starts it as usual). */
    fun start(context: Context, playlist: Playlist, index: Int, shuffle: Boolean): VideoItem? {
        appContext = context.applicationContext
        val all = playlist.entries.map { it.item }
        if (all.isEmpty()) return null
        val items = if (shuffle) all.shuffled() else all
        _state.value = QueueState(playlist.id, playlist.name, items, if (shuffle) 0 else index.coerceIn(0, all.lastIndex), shuffle)
        session?.commandsChanged()
        return _state.value?.current
    }

    fun clear() {
        job?.cancel()
        if (_state.value != null) { _state.value = null; session?.commandsChanged() }
    }

    /** Any video was started: keep the queue position in step, or end the queue when it's not part of it. */
    internal fun onPlay(url: String) {
        val s = _state.value ?: return
        val i = s.items.indexOfFirst { it.url == url }
        if (i < 0) clear() else if (i != s.index) { _state.value = s.copy(index = i); session?.commandsChanged() }
    }

    internal fun onEnded() { if (_state.value?.hasNext == true) next() }

    fun next() {
        val s = _state.value ?: return
        if (s.hasNext) go(s.index + 1, +1)
    }

    /** Back to the start of the video when it has played a few seconds, else the previous video. */
    fun previous() {
        val s = _state.value ?: return
        val p = PlayerHolder.player
        if (p != null && p.currentPosition > 3_000 || s.index == 0) { p?.seekTo(0); return }
        go(s.index - 1, -1)
    }

    /** Resolve and play item [i]; a video that can't play (removed, or offline and not downloaded) is skipped. */
    private fun go(i: Int, step: Int, skipsLeft: Int = 5) {
        val s = _state.value ?: return
        val item = s.items.getOrNull(i) ?: return
        val context = appContext ?: return
        _state.value = s.copy(index = i)
        session?.commandsChanged()
        job?.cancel()
        job = scope.launch {
            val dl = Downloads.done(item.url)
            val detail = when {
                Network.online.value -> runCatching { VideoRepository.detail(item.url) }.getOrNull()
                    ?: dl?.let { offlineDetail(it.item) }
                    ?: MediaCache.offlineDetail(context, item.url)
                dl != null -> offlineDetail(dl.item)
                else -> MediaCache.offlineDetail(context, item.url)
            }
            if (_state.value?.index != i) return@launch
            if (detail == null) {
                if (skipsLeft > 0 && s.items.getOrNull(i + step) != null) go(i + step, step, skipsLeft - 1)
                return@launch
            }
            val now = PlayerHolder.now.value
            val audioOnly = now?.audioOnly ?: PlayerPrefs.audioFirst(context)
            PlayerHolder.play(context, detail, audioOnly, onStart?.invoke(detail) ?: 0L)
            if (now?.autoAudio == true) PlayerHolder.markAutoAudio()
            _advanced.tryEmit(detail.item)
        }
    }

    private fun offlineDetail(item: VideoItem) = VideoDetail(item, "", -1, emptyList(), emptyList(), null, emptyList())

    /** The player handed to the MediaSession: the app's player plus queue-aware next / previous. */
    @OptIn(UnstableApi::class)
    fun sessionPlayer(player: Player): Player = QueuePlayer(player).also { session = it }

    @OptIn(UnstableApi::class)
    private class QueuePlayer(player: Player) : ForwardingPlayer(player) {
        /** Session listeners, each wrapped so the commands they are told about include ours. */
        private val wrapped = ConcurrentHashMap<Player.Listener, Augmented>()

        private fun extra(): IntArray {
            val s = _state.value ?: return IntArray(0)
            val list = mutableListOf(Player.COMMAND_SEEK_TO_PREVIOUS, Player.COMMAND_SEEK_TO_PREVIOUS_MEDIA_ITEM)
            if (s.hasNext) list += listOf(Player.COMMAND_SEEK_TO_NEXT, Player.COMMAND_SEEK_TO_NEXT_MEDIA_ITEM)
            return list.toIntArray()
        }

        fun augment(c: Player.Commands): Player.Commands = c.buildUpon().addAll(*extra()).build()

        override fun getAvailableCommands(): Player.Commands = augment(super.getAvailableCommands())
        override fun isCommandAvailable(command: Int): Boolean = super.isCommandAvailable(command) || command in extra()
        override fun hasNextMediaItem(): Boolean = _state.value?.hasNext ?: super.hasNextMediaItem()
        override fun hasPreviousMediaItem(): Boolean = _state.value?.let { it.index > 0 } ?: super.hasPreviousMediaItem()

        override fun seekToNext() { if (_state.value != null) next() else super.seekToNext() }
        override fun seekToNextMediaItem() { if (_state.value != null) next() else super.seekToNextMediaItem() }
        override fun seekToPrevious() { if (_state.value != null) previous() else super.seekToPrevious() }
        override fun seekToPreviousMediaItem() { if (_state.value != null) previous() else super.seekToPreviousMediaItem() }

        override fun addListener(listener: Player.Listener) {
            val a = Augmented(listener, this)
            wrapped[listener] = a
            super.addListener(a)
        }

        override fun removeListener(listener: Player.Listener) {
            wrapped.remove(listener)?.let { super.removeListener(it) }
        }

        fun commandsChanged() {
            val c = availableCommands
            wrapped.keys.forEach { it.onAvailableCommandsChanged(c) }
        }
    }

    private class Augmented(val listener: Player.Listener, val owner: QueuePlayer) : Player.Listener by listener {
        override fun onAvailableCommandsChanged(availableCommands: Player.Commands) =
            listener.onAvailableCommandsChanged(owner.augment(availableCommands))
        override fun equals(other: Any?) = other is Augmented && other.listener == listener
        override fun hashCode() = listener.hashCode()
    }
}
