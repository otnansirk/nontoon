package io.github.otnansirk.nontoon.data

import android.content.Context
import android.telephony.TelephonyManager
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

    /** Region choices in Settings (code to name); "" = detect on the device ([deviceCountry]). */
    val REGIONS = listOf(
        "" to "Auto (from SIM / time zone)", "ID" to "Indonesia", "MY" to "Malaysia", "SG" to "Singapore", "PH" to "Philippines",
        "TH" to "Thailand", "VN" to "Vietnam", "IN" to "India", "JP" to "Japan", "KR" to "South Korea",
        "AU" to "Australia", "SA" to "Saudi Arabia", "DE" to "Germany", "NL" to "Netherlands",
        "GB" to "United Kingdom", "US" to "United States",
    )

    /**
     * The extractor's default player client ("mweb") now returns only SABR streams, a session protocol that needs
     * a PO token and its own data source; we play plain files and HLS. "visionos" still returns both without a
     * token (checked 2027-01-01; "tv_samsung" hits the bot check). Re-check with the live smoke test after each
     * extractor bump.
     */
    private const val PLAYER_CLIENT = "visionos"
    private const val SABR_CLIENT = "mweb"
    private val clientLock = Any()

    /** PlayerPrefs.playbackMethod, kept here for the data layer (set at start and when changed). */
    @Volatile var playbackMethod: String = "auto"

    /**
     * Runs [block] with the extractor asking as [client] ("mweb" = SABR streams). The client is a global setting of
     * the extractor, so stream fetches take turns.
     */
    fun <T> withClient(sabr: Boolean, block: () -> T): T = synchronized(clientLock) {
        NewPipe.setYoutubePlayerClient(if (sabr) SABR_CLIENT else PLAYER_CLIENT)
        try { block() } finally { NewPipe.setYoutubePlayerClient(PLAYER_CLIENT) }
    }

    @Synchronized
    fun init(context: Context, region: String = savedRegion(context), locale: Locale = Locale.getDefault()) {
        if (done) return
        language = locale.language.ifEmpty { "id" }
        country = region.ifEmpty { deviceCountry(context) }
        NewPipe.init(OkHttpDownloader(), Localization(language, country), ContentCountry(country))
        NewPipe.setYoutubePlayerClient(PLAYER_CLIENT)
        io.github.otnansirk.nontoon.player.PoToken.Provider.init(context)
        playbackMethod = io.github.otnansirk.nontoon.player.PlayerPrefs.playbackMethod(context)
        // SABR segments left over from a killed process (the player deletes them on release)
        Thread { runCatching { java.io.File(context.cacheDir, "sabr-segments").deleteRecursively() } }.start()
        done = true
    }

    /** Without an Android context (JVM tests): region from [locale]. */
    @Synchronized
    fun init(locale: Locale) {
        if (done) return
        language = locale.language.ifEmpty { "id" }
        country = locale.country.ifEmpty { "ID" }
        NewPipe.init(OkHttpDownloader(), Localization(language, country), ContentCountry(country))
        NewPipe.setYoutubePlayerClient(PLAYER_CLIENT)
        done = true
    }

    /**
     * Country for "Auto", read on the device only (no location permission, nothing sent beyond the region code the
     * site gets anyway): SIM country, then the mobile network, then the time zone (HUs usually have no SIM and an
     * en-US language), then the language setting, then Indonesia.
     */
    fun deviceCountry(context: Context): String {
        fun ok(c: String?) = c?.trim()?.uppercase()?.takeIf { it.length == 2 && it.all(Char::isLetter) }
        val tm = runCatching { context.getSystemService(TelephonyManager::class.java) }.getOrNull()
        return ok(runCatching { tm?.simCountryIso }.getOrNull())
            ?: ok(runCatching { tm?.networkCountryIso }.getOrNull())
            ?: ok(runCatching { android.icu.util.TimeZone.getRegion(java.util.TimeZone.getDefault().id) }.getOrNull())
            ?: ok(Locale.getDefault().country)
            ?: "ID"
    }

    /** English country name for a code ("ID" -> "Indonesia"). */
    fun countryName(code: String): String = Locale("", code).getDisplayCountry(Locale.ENGLISH).ifEmpty { code }

    /**
     * Quietly narrows a built-in feed's English keyword to the user's country ("music" -> "music Indonesia"), so
     * Music / Live / Podcast show local content. Not for the US (the keywords are already its default market).
     */
    fun localize(query: String): String = if (country == "US") query else "$query ${countryName(country)}"

    /** Saved region ("" = device). */
    fun savedRegion(context: Context): String =
        context.getSharedPreferences("app", Context.MODE_PRIVATE).getString("region", "") ?: ""

    @Synchronized
    fun setRegion(context: Context, region: String) {
        context.getSharedPreferences("app", Context.MODE_PRIVATE).edit().putString("region", region).apply()
        country = region.ifEmpty { deviceCountry(context) }
        NewPipe.setPreferredLocalization(Localization(language, country))
        NewPipe.setPreferredContentCountry(ContentCountry(country))
    }
}
