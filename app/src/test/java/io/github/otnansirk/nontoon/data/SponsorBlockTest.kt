package io.github.otnansirk.nontoon.data

import org.junit.Assert.assertEquals
import org.junit.Test

class SponsorBlockTest {
    @Test fun videoId() {
        assertEquals("dQw4w9WgXcQ", SponsorBlock.videoId("https://www.youtube.com/watch?v=dQw4w9WgXcQ&t=1"))
        assertEquals("dQw4w9WgXcQ", SponsorBlock.videoId("https://youtu.be/dQw4w9WgXcQ"))
    }

    @Test fun parsePicksOwnVideoAndSkipsShortOrMuteSegments() {
        val json = """[
          {"videoID":"other000000","segments":[{"category":"sponsor","actionType":"skip","segment":[1,50]}]},
          {"videoID":"dQw4w9WgXcQ","segments":[
            {"category":"selfpromo","actionType":"skip","segment":[120.5,140]},
            {"category":"sponsor","actionType":"skip","segment":[10,30.25]},
            {"category":"sponsor","actionType":"mute","segment":[60,70]},
            {"category":"interaction","actionType":"skip","segment":[80,80.4]}]}]"""
        val s = SponsorBlock.parse(json, "dQw4w9WgXcQ")
        assertEquals(listOf(SkipSegment(10_000, 30_250, "sponsor"), SkipSegment(120_500, 140_000, "selfpromo")), s)
    }
}
