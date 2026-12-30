package io.github.otnansirk.nontoon.ui

import io.github.otnansirk.nontoon.data.VideoItem
import java.util.Locale

object Format {
    fun duration(sec: Long): String? {
        if (sec <= 0) return null
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    fun views(n: Long): String? = when {
        n < 0 -> null
        n >= 1_000_000_000 -> compact(n / 1e9) + "B views"
        n >= 1_000_000 -> compact(n / 1e6) + "M views"
        n >= 1_000 -> compact(n / 1e3) + "K views"
        n == 1L -> "1 view"
        else -> "$n views"
    }

    private fun compact(v: Double) =
        if (v < 10) String.format(Locale.US, "%.1f", v).removeSuffix(".0") else v.toLong().toString()

    fun meta(item: VideoItem): String =
        listOfNotNull(
            item.channel.takeIf { it.isNotBlank() },
            if (item.isLive) "LIVE" else views(item.viewCount),
            item.uploaded?.takeIf { !item.isLive },
        ).joinToString(" · ")
}
