/*
 * Ported from PipePipe (https://github.com/InfinityLoop1308/PipePipeClient), GPL-3.0:
 * app/src/main/java/org/schabi/newpipe/player/datasource/SabrSegmentPendingException.java. ExoPlayer 2 -> AndroidX Media3, PipePipe-only hooks replaced.
 */
package io.github.otnansirk.nontoon.player.sabr;

import java.io.IOException;

/** Signals that another serialized SABR request may shortly deliver the requested segment. */
final class SabrSegmentPendingException extends IOException {
    SabrSegmentPendingException(final String message) {
        super(message);
    }

    @Override
    public synchronized Throwable fillInStackTrace() {
        return this;
    }
}
