package io.github.otnansirk.nontoon.data

import kotlinx.coroutines.runBlocking
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.BeforeClass
import org.junit.Test
import java.util.Locale

/**
 * Live check against the site: search, paging, suggestions, detail, and that a stream URL really answers.
 * Skipped unless run with `-Pnetwork=true` (`./gradlew :app:testDebugUnitTest -Pnetwork=true`).
 */
class RepositorySmokeTest {
    companion object {
        @BeforeClass @JvmStatic
        fun init() {
            assumeTrue(System.getProperty("nontoon.network") == "true")
            Extractor.init(Locale("id", "ID"))
        }
    }

    @Test
    fun searchPagingDetailAndPlayableUrl() = runBlocking {
        val page = VideoRepository.search("lagu santai")
        println("search: ${page.items.size} videos, next=${page.next != null}")
        assertTrue(page.items.isNotEmpty())
        page.next?.let { println("page 2: ${VideoRepository.searchMore(it).items.size} videos") }

        println("suggestions: ${VideoRepository.suggestions("dewa 1")}")

        val d = VideoRepository.detail(page.items.first().url)
        println("detail: ${d.item.title} | video=${d.video.map { it.label + (if (it.videoOnly) "" else "+a") }} " +
            "audio=${d.audio.map { it.bitrateKbps }} hls=${d.hlsUrl != null} related=${d.related.size}")
        assertTrue(d.video.isNotEmpty() || d.hlsUrl != null)

        val url = d.audio.firstOrNull()?.url ?: d.video.first().url
        val req = okhttp3.Request.Builder().url(url).header("Range", "bytes=0-1023")
            .header("User-Agent", OkHttpDownloader.USER_AGENT).build()
        okhttp3.OkHttpClient().newCall(req).execute().use {
            println("probe -> HTTP ${it.code}")
            assertTrue(it.code in 200..299)
        }
        assertNotNull(d.item.thumbnailUrl)
    }
}
