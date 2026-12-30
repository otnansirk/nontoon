package io.github.otnansirk.nontoon.data

import android.content.Context
import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

/**
 * One-time extractor setup + the content region (search results and suggestions follow it). Without a local
 * JavaScript decoder the extractor falls back to the PipePipe project's public decoder service (api.pipepipe.dev)
 * for stream URL signatures; it receives only those strings.
 */
object Extractor {
    @Volatile private var done = false
    private var language = "id"

    /** Current region code ("ID"); part of cache keys so results refresh after a change. */
    @Volatile var country: String = "ID"
        private set

    /** Region choices in Settings (code to name); "" = follow the device. */
    val REGIONS = listOf(
        "" to "Auto (device)", "ID" to "Indonesia", "MY" to "Malaysia", "SG" to "Singapore", "PH" to "Philippines",
        "TH" to "Thailand", "VN" to "Vietnam", "IN" to "India", "JP" to "Japan", "KR" to "South Korea",
        "AU" to "Australia", "SA" to "Saudi Arabia", "DE" to "Germany", "NL" to "Netherlands",
        "GB" to "United Kingdom", "US" to "United States",
    )

    @Synchronized
    fun init(locale: Locale = Locale.getDefault(), region: String = "") {
        if (done) return
        language = locale.language.ifEmpty { "id" }
        country = region.ifEmpty { locale.country.ifEmpty { "ID" } }
        NewPipe.init(OkHttpDownloader(), Localization(language, country), ContentCountry(country))
        done = true
    }

    /** Saved region ("" = device). */
    fun savedRegion(context: Context): String =
        context.getSharedPreferences("app", Context.MODE_PRIVATE).getString("region", "") ?: ""

    @Synchronized
    fun setRegion(context: Context, region: String) {
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString("region", region).apply()
        country = region.ifEmpty { Locale.getDefault().country.ifEmpty { "ID" } }
        NewPipe.setPreferredLocalization(Localization(language, country))
        NewPipe.setPreferredContentCountry(ContentCountry(country))
    }
}
