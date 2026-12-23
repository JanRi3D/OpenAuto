package me.ri3d.openauto.aa;

import java.util.Locale;

/** One instance per session. Only the reader writes the inbound counters. Times are monotonic ms. */
public final class StreamStats {
    public static final class Stream {
        public volatile long lastMs, maxGapMs, bytes, interruptions;

        void record(long now, int length) {
            if (lastMs != 0 && now - lastMs >= 350 && now - lastMs <= 3000) interruptions++;
            if (lastMs != 0) maxGapMs = Math.max(maxGapMs, now - lastMs);
            lastMs = now;
            bytes += length;
        }

        void pause() { lastMs = 0; }
    }

    public final Stream video = new Stream(), audio = new Stream();
    private volatile long writingSince = -1;
    public volatile long maxWriteMs;

    void receive(int channel, int len, long now) {
        if (channel == Wire.CH_VIDEO) video.record(now, len);
        if (channel == Wire.CH_MEDIA_AUDIO) audio.record(now, len);
    }

    public long bytes() { return video.bytes + audio.bytes; }

    void beginWrite(long now) { writingSince = now; }

    void endWrite(long now) {
        maxWriteMs = Math.max(maxWriteMs, now - writingSince);
        writingSince = -1;
    }

    boolean stuck(long now) {
        long start = writingSince;
        return start >= 0 && now - start >= 8000;
    }

    public String summary() {
        return "Longest gaps (ms) · video " + video.maxGapMs + " · music " + audio.maxGapMs
                + " · longest send " + maxWriteMs;
    }

    /** Owned by the display. Sampling must never reset protocol counters. */
    public static final class Meter {
        private long at = -1, oldFrames, oldBytes;
        private String fps = "", rate = "";

        /** False until two samples are at least 450 ms apart. */
        public boolean sample(long now, long frames, long bytes) {
            long dt = now - at;
            if (at >= 0 && dt < 450) return !fps.isEmpty();
            if (at >= 0) {
                fps = String.format(Locale.US, "%.1f", (frames - oldFrames) * 1000.0 / dt);
                rate = String.format(Locale.US, "%.1f", (bytes - oldBytes) * .008 / dt);
            }
            at = now;
            oldFrames = frames;
            oldBytes = bytes;
            return !fps.isEmpty();
        }

        public String fps() { return fps; }
        /** Mbit/s */
        public String rate() { return rate; }
    }
}
