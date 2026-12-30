package io.github.otnansirk.nontoon.ui

import org.junit.Assert.assertEquals
import org.junit.Test

class FormatTest {
    private val now = 1_800_000_000_000L
    private fun ago(sec: Long) = Format.ago(now - sec * 1000, now)

    @Test fun relative() {
        assertEquals("just now", ago(30))
        assertEquals("1 minute ago", ago(60))
        assertEquals("5 hours ago", ago(5 * 3600))
        assertEquals("2 days ago", ago(2 * 86_400))
        assertEquals("3 weeks ago", ago(21 * 86_400))
        assertEquals("1 month ago", ago(31 * 86_400))
        assertEquals("2 years ago", ago(800L * 86_400))
    }

    @Test fun duration() {
        assertEquals("3:42", Format.duration(222))
        assertEquals("1:16:50", Format.duration(4610))
        assertEquals(null, Format.duration(0))
    }

    @Test fun views() {
        assertEquals("13M views", Format.views(13_400_000))
        assertEquals("1.2K views", Format.views(1_234))
        assertEquals("327K views", Format.views(327_000))
    }
}
