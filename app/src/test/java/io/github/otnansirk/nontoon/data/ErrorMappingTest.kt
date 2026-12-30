package io.github.otnansirk.nontoon.data

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test
import org.schabi.newpipe.extractor.exceptions.AgeRestrictedContentException
import org.schabi.newpipe.extractor.exceptions.AntiBotException
import org.schabi.newpipe.extractor.exceptions.ParsingException
import java.net.UnknownHostException

class ErrorMappingTest {
    @Test fun offline() = assertTrue(VideoRepository.map(UnknownHostException("x")) is NontoonError.Offline)

    @Test fun blocked() = assertTrue(VideoRepository.map(AntiBotException(-1, "429", "u", null)) is NontoonError.Blocked)

    @Test fun ageRestricted() {
        val e = VideoRepository.map(AgeRestrictedContentException("age")) as NontoonError.Unavailable
        assertEquals(NontoonError.Reason.AGE_RESTRICTED, e.reason)
    }

    @Test fun parsingIsBroken() = assertTrue(VideoRepository.map(ParsingException("changed")) is NontoonError.Broken)

    @Test fun wrappedCauseIsUnwrapped() =
        assertTrue(VideoRepository.map(RuntimeException(UnknownHostException("x"))) is NontoonError.Offline)
}
