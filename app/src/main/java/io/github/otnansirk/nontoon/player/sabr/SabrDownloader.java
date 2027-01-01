/*
 * Nontoon (GPL-3.0). Downloads a SABR track with the ported PipePipe bridge (SabrMediaBridge).
 */
package io.github.otnansirk.nontoon.player.sabr;

import android.content.Context;

import androidx.annotation.NonNull;

import org.schabi.newpipe.extractor.exceptions.ExtractionException;
import org.schabi.newpipe.extractor.services.youtube.sabr.YoutubeSabrFormatTimeline;
import org.schabi.newpipe.extractor.services.youtube.sabr.YoutubeSabrInfo;
import org.schabi.newpipe.extractor.services.youtube.sabr.YoutubeSabrSession;
import org.schabi.newpipe.extractor.services.youtube.sabr.media.SabrMediaSegment;

import java.io.File;
import java.io.FileOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.io.RandomAccessFile;
import java.nio.charset.StandardCharsets;
import java.nio.file.Files;

/**
 * Writes one SABR track (audio or video) to a file: the initialization segment followed by every media segment
 * in order. The segments are the original file's fragments, so the result is the same fragmented MP4 a plain
 * download would give, and the normal joining step (download/Fmp4) works on it.
 *
 * <p>Resumable: after every segment "<next sequence> <file length>" goes to "<part>.seq"; a restart cuts the file
 * back to that length and continues from that segment with a fresh session.
 */
public final class SabrDownloader {
    /** Called after every segment with the bytes written so far; throw to stop (pause / remove). */
    public interface Progress {
        void onBytes(long written) throws IOException;
    }

    private SabrDownloader() { }

    public static void download(@NonNull final Context context,
                                @NonNull final SabrSourceSpec spec,
                                final boolean audio,
                                @NonNull final File part,
                                @NonNull final Progress progress) throws IOException {
        final File marker = new File(part.getPath() + ".seq");
        final YoutubeSabrSession session;
        try {
            session = SabrSessionHelper.getOrCreateSession(context, spec);
        } catch (final ExtractionException e) {
            throw new IOException("Could not create SABR session for " + spec.getVideoId(), e);
        }
        final SabrMediaBridge bridge = new SabrMediaBridge(context, session, spec);
        try {
            bridge.seedSegments(spec.takeBootstrapMediaSegments());
            final YoutubeSabrInfo.Format format = audio
                    ? spec.getBootstrapAudioFormat() : spec.getBootstrapVideoFormat();
            int next = -1;
            long length = 0;
            if (marker.exists() && part.exists()) {
                final String[] saved = new String(Files.readAllBytes(marker.toPath()),
                        StandardCharsets.UTF_8).trim().split(" ");
                next = Integer.parseInt(saved[0]);
                length = Long.parseLong(saved[1]);
            }
            // The preparation returns the initialization (= the segment index) of both tracks
            bridge.prepareTimelines(0);
            if (!bridge.hasTimelines()) throw new IOException("SABR fragments did not provide initialization");
            // Only this track: the other one isn't fetched alongside
            bridge.setSelection(spec.getBootstrapAudioFormat(), spec.getBootstrapVideoFormat(), audio, !audio);
            final YoutubeSabrFormatTimeline timeline = bridge.getTimeline(format);

            if (next < 0) {
                final byte[] init = spec.getInitializationData(format);
                if (init == null) throw new IOException("SABR initialization missing: itag=" + format.getItag());
                try (FileOutputStream out = new FileOutputStream(part, false)) {
                    out.write(init);
                }
                next = timeline.getStartSequence();
                length = part.length();
                writeMarker(marker, next, length);
            } else {
                try (RandomAccessFile f = new RandomAccessFile(part, "rw")) {
                    f.setLength(length);
                }
            }
            progress.onBytes(length);

            final byte[] buffer = new byte[64 * 1024];
            for (int seq = next; seq <= timeline.getEndSequence(); seq++) {
                final SabrSegmentKey key = SabrSegmentKey.media(format, seq);
                final SabrMediaSegment segment = awaitSegment(bridge, key);
                try (InputStream in = segment.openStream();
                     FileOutputStream out = new FileOutputStream(part, true)) {
                    int n;
                    while ((n = in.read(buffer)) >= 0) out.write(buffer, 0, n);
                } finally {
                    bridge.discard(key);
                }
                length = part.length();
                writeMarker(marker, seq + 1, length);
                progress.onBytes(length);
            }
            marker.delete();
        } catch (final ExtractionException e) {
            throw new IOException("SABR download failed: " + e.getMessage(), e);
        } finally {
            bridge.stop();
        }
    }

    @NonNull
    private static SabrMediaSegment awaitSegment(@NonNull final SabrMediaBridge bridge,
                                                 @NonNull final SabrSegmentKey key)
            throws IOException, ExtractionException {
        for (int attempt = 0; ; attempt++) {
            try {
                return bridge.awaitSegment(key);
            } catch (final SabrSegmentPendingException pending) {
                // only one thread uses this bridge, so this is short-lived
                if (attempt > 50) throw pending;
                try {
                    Thread.sleep(100);
                } catch (final InterruptedException e) {
                    Thread.currentThread().interrupt();
                    throw new IOException("Interrupted", e);
                }
            }
        }
    }

    private static void writeMarker(@NonNull final File marker, final int next, final long length)
            throws IOException {
        Files.write(marker.toPath(), (next + " " + length).getBytes(StandardCharsets.UTF_8));
    }
}
