package io.github.otnansirk.nontoon.player

import android.content.Context

/** Player settings (tiny, so plain SharedPreferences). */
object PlayerPrefs {
    private const val FILE = "player"
    val CAPS = listOf(480, 720, 1080)
    const val DEFAULT_CAP = 720 // light enough for 2-4 GB HUs

    fun qualityCap(context: Context): Int =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getInt("quality_cap", DEFAULT_CAP)

    fun setQualityCap(context: Context, cap: Int) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putInt("quality_cap", cap).apply()

    /**
     * How videos are fetched: "auto" = plain files / HLS first, the site's newer protocol (SABR, needs a WebView
     * token) only when those are missing; "classic" = never SABR; "sabr" = always SABR.
     */
    fun playbackMethod(context: Context): String =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("playback_method", "auto") ?: "auto"

    fun setPlaybackMethod(context: Context, method: String) {
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("playback_method", method).apply()
        io.github.otnansirk.nontoon.data.Extractor.playbackMethod = method
    }

    /** Skip sponsor segments with SponsorBlock (owner 2027-01-01: off by default). */
    fun sponsorBlock(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("sponsorblock", false)

    fun setSponsorBlock(context: Context, on: Boolean) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("sponsorblock", on).apply()

    /** Make "Audio only" the main button on the video page (handy while driving). */
    fun audioFirst(context: Context): Boolean =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getBoolean("audio_first", false)

    fun setAudioFirst(context: Context, on: Boolean) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putBoolean("audio_first", on).apply()

    /** Last caption choice ("en|cc"); null = captions off. Used for the next videos when they have it. */
    fun captions(context: Context): String? =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).getString("captions", null)

    fun setCaptions(context: Context, key: String?) =
        context.getSharedPreferences(FILE, Context.MODE_PRIVATE).edit().putString("captions", key).apply()
}
