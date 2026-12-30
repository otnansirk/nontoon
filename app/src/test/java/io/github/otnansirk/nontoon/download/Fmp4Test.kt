package io.github.otnansirk.nontoon.download

import org.junit.Assert.assertTrue
import org.junit.Assume.assumeTrue
import org.junit.Test
import java.io.File

/**
 * Joins real downloaded pieces. Runs only when FMP4_DIR points at a folder with `full.video` + `full.audio`
 * (fragmented MP4 pieces from the site); check the result with ffprobe afterwards (`joined.mp4`).
 */
class Fmp4Test {
    @Test fun joinsRealPieces() {
        val dir = System.getenv("FMP4_DIR")?.let(::File)
        assumeTrue(dir != null && File(dir, "full.video").exists())
        val out = File(dir, "joined.mp4")
        val t = System.currentTimeMillis()
        assertTrue(Fmp4.join(File(dir, "full.video"), File(dir, "full.audio"), out))
        println("joined ${out.length()} bytes in ${System.currentTimeMillis() - t} ms")
        assertTrue(out.length() > File(dir, "full.video").length())
    }
}
