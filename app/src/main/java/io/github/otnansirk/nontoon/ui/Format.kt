package io.github.otnansirk.nontoon.ui

import io.github.otnansirk.nontoon.data.VideoItem
import java.util.Locale

object Format {
    fun duration(sec: Long): String? {
        if (sec <= 0) return null
        val h = sec / 3600; val m = (sec % 3600) / 60; val s = sec % 60
        return if (h > 0) String.format(Locale.US, "%d:%02d:%02d", h, m, s) else String.format(Locale.US, "%d:%02d", m, s)
    }

    /** "310 MB", "1.2 GB"; empty when [known] is false. */
    fun size(bytes: Long, known: Boolean = bytes > 0): String = when {
        !known -> ""
        bytes >= 1L shl 30 -> String.format(java.util.Locale.US, "%.1f GB", bytes / (1L shl 30).toDouble())
        else -> "${(bytes + (1 shl 19)) / (1 shl 20)} MB"
    }

    fun clock(ms: Long): String {
        val sec = (ms / 1000).coerceAtLeast(0)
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

    /** "3 days ago" style, English. The site's own text can't be used: the extractor requests it in Zulu. */
    fun ago(epochMs: Long, now: Long = System.currentTimeMillis()): String? {
        val sec = (now - epochMs) / 1000
        if (sec < 0) return null
        fun unit(n: Long, name: String) = "$n $name${if (n == 1L) "" else "s"} ago"
        return when {
            sec < 60 -> "just now"
            sec < 3600 -> unit(sec / 60, "minute")
            sec < 86_400 -> unit(sec / 3600, "hour")
            sec < 7 * 86_400 -> unit(sec / 86_400, "day")
            sec < 30 * 86_400 -> unit(sec / (7 * 86_400), "week")
            sec < 365 * 86_400 -> unit(sec / (30 * 86_400), "month")
            else -> unit(sec / (365 * 86_400), "year")
        }
    }

    fun meta(item: VideoItem): String =
        listOfNotNull(
            item.channel.takeIf { it.isNotBlank() },
            if (item.isLive) "LIVE" else views(item.viewCount),
            item.uploadedAt?.takeIf { !item.isLive }?.let { ago(it) },
        ).joinToString(" · ")
}
