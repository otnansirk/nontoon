package io.github.otnansirk.nontoon.player

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNotNull
import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test

class PoTokenTest {
    private val page = """
        <script>ytcfg.set({"EVENT_ID":"ev1"});</script>
        <script>ytcfg.set({"INNERTUBE_CONTEXT":{"client":{"clientName":"WEB","clientVersion":"2.20270101.00.00"}},
          "VISITOR_DATA":"Cgt2aXNpdG9y%3D%3D",
          "WEB_PLAYER_CONTEXT_CONFIGS":{"WEB_PLAYER_CONTEXT_CONFIG_ID_KEVLAR_WATCH":
            {"serializedExperimentFlags":"a=1&html5_generate_content_po_token=true&b"}}});</script>
        <script>window.ytAtN({'R':'{\x22bgChallenge\x22:{\x22program\x22:\x22prog\x22,\x22globalName\x22:\x22gn\x22,\x22interpreterUrl\x22:{\x22privateDoNotAccessOrElseTrustedResourceUrlWrappedValue\x22:\x22//www.google.com/js/th/x.js\x22}}}'});</script>
    """.trimIndent()

    @Test
    fun parsesChallengeAndContext() {
        val b = PoToken.parseBootstrap(page)
        assertEquals("Cgt2aXNpdG9y==", b.visitorData)
        assertEquals("2.20270101.00.00", b.clientVersion)
        assertEquals("ev1", b.eventId)
        assertEquals("content", b.binding)
        assertEquals("prog", b.program)
        assertEquals("gn", b.globalName)
        assertEquals("https://www.google.com/js/th/x.js", b.interpreterUrl)
    }

    @Test(expected = IllegalStateException::class)
    fun pageWithoutChallengeFails() {
        PoToken.parseBootstrap("<script>ytcfg.set({\"EVENT_ID\":\"x\"});</script>")
    }

    /** Live: the site's home page still carries what the token needs (run with -Pnetwork=true). */
    @Test
    fun liveHomePageHasChallenge() {
        assumeTrue(System.getProperty("nontoon.network") == "true")
        val ua = "Mozilla/5.0 (Linux; Android 14; K) AppleWebKit/537.36 (KHTML, like Gecko) Chrome/140.0.0.0 Mobile Safari/537.36"
        val b = PoToken.fetchBootstrap(ua)
        println("bootstrap: binding=${b.binding} client=${b.clientVersion} inlineJs=${b.interpreterJs != null} url=${b.interpreterUrl}")
        assertTrue(b.visitorData.isNotEmpty())
        assertNotNull(b.interpreterJs ?: b.interpreterUrl)
    }
}
