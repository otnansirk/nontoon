package io.github.otnansirk.nontoon.update

import org.junit.Assert.assertTrue
import org.junit.Test

class VersionCompareTest {
    @Test fun compare() {
        assertTrue(UpdateChecker.compare("0.2.0", "0.1.9") > 0)
        assertTrue(UpdateChecker.compare("0.1.10", "0.1.9") > 0)
        assertTrue(UpdateChecker.compare("1.0", "1.0.0") == 0)
        assertTrue(UpdateChecker.compare("0.1.0", "0.1.1") < 0)
        assertTrue(UpdateChecker.compare("0.2.0-beta", "0.2.0") == 0)
    }
}
