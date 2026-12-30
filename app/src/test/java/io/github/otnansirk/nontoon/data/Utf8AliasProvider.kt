package io.github.otnansirk.nontoon.data

import java.nio.charset.Charset
import java.nio.charset.spi.CharsetProvider

/**
 * JVM tests only: the extractor's search sort filter asks for the charset "UTF_8", which Android (ICU) accepts but
 * the desktop JDK does not. Maps that name to UTF-8 so the live smoke test can run.
 */
class Utf8AliasProvider : CharsetProvider() {
    override fun charsets(): MutableIterator<Charset> = mutableListOf<Charset>().iterator()
    override fun charsetForName(charsetName: String): Charset? =
        if (charsetName.equals("UTF_8", ignoreCase = true)) Charsets.UTF_8 else null
}
