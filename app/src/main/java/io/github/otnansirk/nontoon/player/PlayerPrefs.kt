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
}
