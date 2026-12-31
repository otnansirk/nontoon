package io.github.otnansirk.nontoon.ui

import androidx.compose.runtime.mutableStateListOf
import io.github.otnansirk.nontoon.data.VideoItem

sealed interface Screen {
    data object Home : Screen
    data class Search(val query: String? = null) : Screen
    data class Video(val item: VideoItem) : Screen
    data object Settings : Screen
    /** The "You" page: history, playlists, downloads (no account) */
    data object You : Screen
    data object History : Screen
    data object Downloads : Screen
    data class Playlist(val id: String) : Screen
}

/** Tiny back stack; no navigation library needed for three screens. */
class Navigator {
    val stack = mutableStateListOf<Screen>(Screen.Home)
    val current: Screen get() = stack.last()
    val canGoBack: Boolean get() = stack.size > 1

    fun open(screen: Screen) {
        // Re-opening a video replaces the one on top (related → related) instead of piling up.
        if (screen is Screen.Video && current is Screen.Video) stack[stack.lastIndex] = screen else stack += screen
        if (stack.size > 12) stack.removeAt(1)
    }

    fun back() { if (canGoBack) stack.removeAt(stack.lastIndex) }
}
