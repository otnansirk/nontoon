package io.github.otnansirk.nontoon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class TracksTest {
    private fun a(id: String?, name: String?, loc: String?, mime: String = "audio/mp4", kbps: Int = 128) =
        AudioTrack("https://x/$id/$kbps", kbps, mime, trackId = id, trackName = name, locale = loc)

    private val dubbed = listOf(
        a("id.3", "Indonesian", "id"),
        a("en-US.4", "English (US) original", "en"),
        a("en-US.4", "English (US) original", "en", kbps = 48),
        a("es.3", "Spanish", "es"),
    )

    @Test fun originalIsDefaultEvenWhenDeviceLanguageHasADub() {
        assertEquals("en-US.4", Tracks.defaultAudioId(dubbed, deviceLanguage = "id"))
        assertTrue(Tracks.audioFor(dubbed, null).all { it.trackId == "en-US.4" })
        assertEquals("en", Tracks.localeOf(dubbed, null))
    }

    @Test fun chosenTrackWins() {
        assertTrue(Tracks.audioFor(dubbed, "id.3").all { it.trackId == "id.3" })
        assertEquals("id", Tracks.localeOf(dubbed, "id.3"))
    }

    @Test fun choicesListOriginalFirstWithoutDuplicates() {
        val c = Tracks.audioChoices(dubbed)
        assertEquals(3, c.size)
        assertEquals("English (US) · original", c.first().label)
        assertEquals("Indonesian · dubbed", c.first { it.id == "id.3" }.label)
    }

    @Test fun singleTrackVideosHaveNoMenuAndKeepAllFiles() {
        val plain = listOf(a(null, null, null), a(null, null, null, kbps = 48))
        assertTrue(Tracks.audioChoices(plain).isEmpty())
        assertNull(Tracks.defaultAudioId(plain))
        assertEquals(2, Tracks.audioFor(plain, null).size)
    }

    @Test fun withoutOriginalMarkPreferNonDub() {
        val t = listOf(a("en.3", "English", "en"), a("id", "Indonesia", "id"))
        assertEquals("id", Tracks.defaultAudioId(t, deviceLanguage = "en"))
    }

    private fun s(tag: String, auto: Boolean = false, url: Boolean = true) =
        SubtitleTrack(tag, tag.uppercase(), auto, "application/ttml+xml", if (url) "https://x/timedtext?v=1&lang=$tag" else "<tt/>", url)

    @Test fun translatedOptionOnlyWhenLanguageMissing() {
        assertNull(Tracks.translatedOption(listOf(s("id", auto = true)), "id"))
        val tr = Tracks.translatedOption(listOf(s("en", auto = true), s("ja")), "id")!!
        assertTrue(tr.content.endsWith("lang=ja&tlang=id"))
        assertTrue(tr.translated)
        assertEquals("id|tr", tr.key)
        assertNull(Tracks.translatedOption(listOf(s("en", url = false)), "id"))
    }

    @Test fun rememberedCaptionFallsBackToSameLanguage() {
        val subs = listOf(s("en", auto = true), s("id"))
        assertEquals("en|auto", Tracks.pickSubtitle(subs, "en|cc")?.key)
        assertNull(Tracks.pickSubtitle(subs, "fr|cc"))
        assertNull(Tracks.pickSubtitle(subs, null))
    }
}
