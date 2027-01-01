/*
 * Ported from PipePipe (https://github.com/InfinityLoop1308/PipePipeClient), GPL-3.0:
 * app/src/main/java/org/schabi/newpipe/player/datasource/SabrLogicException.java. ExoPlayer 2 -> AndroidX Media3, PipePipe-only hooks replaced.
 */
package io.github.otnansirk.nontoon.player.sabr;

import java.io.IOException;

public final class SabrLogicException extends IOException {
    SabrLogicException(final String message) {
        super(message);
    }

    SabrLogicException(final String message, final Throwable cause) {
        super(message, cause);
    }
}
