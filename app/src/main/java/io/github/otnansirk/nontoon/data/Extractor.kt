package io.github.otnansirk.nontoon.data

import org.schabi.newpipe.extractor.NewPipe
import org.schabi.newpipe.extractor.localization.ContentCountry
import org.schabi.newpipe.extractor.localization.Localization
import java.util.Locale

/**
 * One-time extractor setup. Without a local JavaScript decoder the extractor falls back to the PipePipe project's
 * public decoder service (api.pipepipe.dev) for stream URL signatures; it receives only those strings.
 * A local WebView decoder can replace it later (see docs/PLAN.md).
 */
object Extractor {
    @Volatile private var done = false

    @Synchronized
    fun init(locale: Locale = Locale.getDefault()) {
        if (done) return
        val country = locale.country.ifEmpty { "ID" }
        NewPipe.init(OkHttpDownloader(), Localization(locale.language.ifEmpty { "id" }, country), ContentCountry(country))
        done = true
    }
}
