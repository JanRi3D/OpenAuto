package me.ri3d.openauto.media;

import java.util.ArrayDeque;

/**
 * Decoded frames waiting for their time, handed out at most one per screen refresh. Android shows a
 * single frame per refresh: given two it drops the older one, and the refresh after that repeats a
 * picture. Not thread-safe; {@link ScreenClock} guards it.
 */
final class DueFrames {
    interface Output {
        /** @param show false gives the frame back unseen because a newer one is overdue as well */
        void frame(int index, boolean show);
    }

    /** With two frames this late, playback catches up instead of staying behind the phone. */
    static final long LATE_NS = 34_000_000;

    private final ArrayDeque<long[]> waiting = new ArrayDeque<>(); // buffer index, due time

    void add(int index, long dueNs) {
        waiting.add(new long[]{index, dueNs});
    }

    /** The screen refreshes at {@code nowNs}. Returns true while frames are left for later refreshes. */
    boolean refresh(long nowNs, Output out) {
        long[] first = waiting.peek();
        if (first == null) return false;
        if (first[1] <= nowNs) {
            waiting.poll();
            for (long[] newer; (newer = waiting.peek()) != null && newer[1] + LATE_NS <= nowNs; first = waiting.poll()) {
                out.frame((int) first[0], false);
            }
            out.frame((int) first[0], true);
        }
        return !waiting.isEmpty();
    }
}
