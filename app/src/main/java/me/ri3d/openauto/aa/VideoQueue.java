package me.ri3d.openauto.aa;

import java.util.Arrays;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/**
 * Coded video between the protocol reader thread and the decoder thread.
 *
 * A real phone sends one keyframe when the stream starts and only predicted frames after it
 * (observed: 1 IDR, then 2320 P frames). A coded frame may therefore never be left out: every later
 * picture would be built on the missing one. An earlier version dropped the oldest unit when the
 * decoder fell behind, which a real head unit showed as a screen full of artifacts, and lost the
 * only keyframe when the stream started before the decoder did (sound but no picture).
 *
 * This queue never drops a single frame:
 * <ul>
 * <li>Each unit is acknowledged when the decoder has taken it, not when it arrives. The phone sends
 *     at most {@code max_unacked} frames ahead, so a slow decoder slows the phone down.</li>
 * <li>If the queue overflows anyway, or decoding starts in the middle of a stream, everything up to
 *     the next keyframe is discarded (and acknowledged) and the phone is asked for a keyframe.</li>
 * </ul>
 */
public final class VideoQueue {
    public static final int CAPACITY = 24;

    /** One access unit, or the parameter sets (SPS/PPS) that precede a keyframe. */
    public static final class Unit {
        public byte[] data = new byte[0]; // allocate storage only for slots actually used
        public int len;
        public long pts, arrivedNs;
        public boolean config;
        boolean ack;
    }

    private static final long REQUEST_INTERVAL_MS = 2000;
    private static final int MAX_UNANSWERED = 5;

    private final ArrayBlockingQueue<Unit> queue, pool;
    private volatile Media.VideoOut.Feedback feedback;
    private volatile boolean open;
    private volatile boolean awaitingKeyframe = true;
    private volatile byte[] lastConfig;
    private long lastRequestMs;
    private int unanswered;

    public volatile long unitsIn, bytesIn, unitsQueued, unitsDiscarded, keyframeRequests;

    private boolean hevc;

    /** Set before opening a new queue. The codec is fixed for the session. */
    public void useHevc() { hevc = true; }

    private boolean randomAccess(byte[] d, int off, int len) {
        if (!hevc) return H264.isKeyframe(d, off, len);
        int end = off + len;
        for (int p = H264.nalStart(d, off, end); p >= 0 && p + 1 < end; p = H264.nalStart(d, p + 2, end)) {
            int type = (d[p] >> 1) & 63;
            if (type <= 31) return type >= 16 && type <= 21; // BLA, IDR or CRA
        }
        return false;
    }

    public VideoQueue(int capacity) {
        queue = new ArrayBlockingQueue<>(capacity);
        pool = new ArrayBlockingQueue<>(capacity);
        for (int i = 0; i < capacity; i++) pool.offer(new Unit());
    }

    public void setFeedback(Media.VideoOut.Feedback f) {
        feedback = f;
    }

    /** A stream can start before its first Surface. Attaching the decoder keeps that first keyframe. */
    public void setOpen(boolean on) {
        if (on && open) return;
        if (!on) open = false;
        awaitingKeyframe = true;
        unanswered = 0;
        if (on) {
            open = true;
            return;
        }
        // Acknowledging can take long on a bad link. Leave the frames alone once the queue is open again.
        for (Unit u; !open && (u = queue.poll()) != null; ) discard(u);
    }

    /** Reader thread: one message from the phone. Always results in exactly one acknowledgement. */
    public void offer(byte[] data, int off, int len, long pts) {
        unitsIn++;
        bytesIn += len;
        int split = parameterSetEnd(data, off, len, hevc);
        if (split > 0) {
            if (!hevc) {
                // Android codecs expect the parameter sets themselves, without a leading AUD.
                int first = H264.nalStart(data, off, off + split);
                if ((data[first] & 31) == 9) {
                    int skip = nextNalOffset(data, first, off + split) - off;
                    off += skip;
                    len -= skip;
                    split -= skip;
                }
            }
            rememberConfig(data, off, split);
        }
        if (!open) { // nothing can decode it; the stream is restarted from a keyframe when a decoder appears
            unitsDiscarded++;
            acknowledge();
            return;
        }
        boolean frame = split < len;
        if (frame && awaitingKeyframe) {
            if (randomAccess(data, off + split, len - split)) {
                awaitingKeyframe = false;
                unanswered = 0;
            } else {
                requestKeyframe(); // may give up waiting
                if (awaitingKeyframe) { // this frame cannot be decoded
                    unitsDiscarded++;
                    frame = false;
                }
            }
        }
        if (split == 0 && !frame) {
            acknowledge();
            return;
        }
        if (split > 0 && !put(data, off, split, pts, true, !frame)) return;
        if (frame) put(data, off + split, len - split, pts, false, true);
    }

    // Some encoders deliver SPS and PPS in separate messages. Preserve both for a new decoder.
    // Replace any older PPS instead of appending to the saved config on every update.
    private void rememberConfig(byte[] data, int off, int len) {
        byte[] previous = lastConfig;
        if (!hevc && previous != null && (data[H264.nalStart(data, off, off + len)] & 31) == 8) {
            int sps = H264.nalStart(previous, 0, previous.length);
            if (sps >= 0 && (previous[sps] & 31) == 7) {
                int prefix = nextNalOffset(previous, sps, previous.length);
                byte[] combined = Arrays.copyOf(previous, prefix + len);
                System.arraycopy(data, off, combined, prefix, len);
                lastConfig = combined;
                return;
            }
        }
        lastConfig = Arrays.copyOfRange(data, off, off + len);
    }

    private static int nextNalOffset(byte[] data, int header, int end) {
        int next = H264.nalStart(data, header + 1, end);
        if (next < 0) return end;
        return next - header > 4 && data[next - 4] == 0 ? next - 4 : next - 3;
    }

    private boolean put(byte[] data, int off, int len, long pts, boolean config, boolean ack) {
        Unit u = pool.poll();
        if (u == null) {
            // The decoder is not keeping up and the phone did not wait for acknowledgements. Start over
            // from a fresh keyframe instead of decoding with a hole in the stream.
            unitsDiscarded++;
            discardQueued();
            awaitingKeyframe = true;
            requestKeyframe();
            acknowledge();
            return false;
        }
        if (u.data.length < len) u.data = new byte[Math.max(64 * 1024, len + len / 4)];
        System.arraycopy(data, off, u.data, 0, len);
        u.len = len;
        u.pts = pts;
        u.arrivedNs = System.nanoTime();
        u.config = config;
        u.ack = ack;
        queue.offer(u); // cannot fail: a pooled unit was free, so the queue has room
        unitsQueued++;
        return true;
    }

    private void discardQueued() {
        for (Unit u; (u = queue.poll()) != null; ) discard(u);
    }

    private void discard(Unit u) {
        unitsDiscarded++;
        boolean ack = u.ack;
        pool.offer(u);
        if (ack) acknowledge();
    }

    private void acknowledge() {
        Media.VideoOut.Feedback f = feedback;
        if (f != null) f.consumed();
    }

    /** At most one request per two seconds; after a few unanswered ones the stream is decoded as it is. */
    private void requestKeyframe() {
        long now = System.currentTimeMillis();
        if (now - lastRequestMs < REQUEST_INTERVAL_MS) return;
        if (unanswered >= MAX_UNANSWERED) {
            awaitingKeyframe = false; // this phone does not answer the request; better a damaged picture than none
            return;
        }
        lastRequestMs = now;
        unanswered++;
        keyframeRequests++;
        Media.VideoOut.Feedback f = feedback;
        if (f != null) f.needKeyframe();
    }

    /** Decoder thread: the next unit, or null after the timeout. Give it back with {@link #done}. */
    public Unit take(long timeoutMs) throws InterruptedException {
        return queue.poll(timeoutMs, TimeUnit.MILLISECONDS);
    }

    /** Decoder thread: the unit is in the codec. Acknowledges it to the phone and recycles the buffer. */
    public void done(Unit u) {
        boolean ack = u.ack;
        pool.offer(u);
        if (ack) acknowledge(); // a fast peer can send the next unit as soon as the ACK goes out
    }

    /** The parameter sets as last received, for a decoder that starts after they went by; may be null. */
    public byte[] lastConfig() {
        return lastConfig;
    }

    public int size() {
        return queue.size();
    }

    /**
     * If the unit starts with SPS/PPS NALs, returns the offset where the first slice NAL begins
     * (or len when the unit holds parameter sets only); 0 without leading parameter sets.
     */
    static int parameterSetEnd(byte[] d, int off, int len) {
        return parameterSetEnd(d, off, len, false);
    }

    private static int parameterSetEnd(byte[] d, int off, int len, boolean hevc) {
        int end = off + len;
        int p = H264.nalStart(d, off, end);
        if (p >= 0 && (hevc ? ((d[p] >> 1) & 63) == 35 : (d[p] & 31) == 9)) {
            p = H264.nalStart(d, p + (hevc ? 2 : 1), end);
        }
        if (p < 0 || (hevc ? ((d[p] >> 1) & 63) != 32 : (d[p] & 31) != 7 && (d[p] & 31) != 8)) return 0;
        while (true) {
            int next = H264.nalStart(d, p + 1, end);
            if (next < 0) return len;
            int type = hevc ? (d[next] >> 1) & 63 : d[next] & 0x1F;
            if (hevc ? (type < 32 || type > 34) : (type != 7 && type != 8 && type != 6)) { // first non-parameter NAL (slice/IDR)
                int startCode = next - 3;
                if (startCode > off && d[startCode - 1] == 0) startCode--; // 4-byte start code
                return startCode - off;
            }
            p = next;
        }
    }
}
