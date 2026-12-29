package me.ri3d.openauto.media;

import java.util.Arrays;

/**
 * Restores the even pace of frames that come in bursts. Passed on as they come, two frames of one burst
 * share a screen refresh and the next gap is twice as long: a moving map stutters although nothing was
 * lost.
 *
 * The phone's timestamps tell when each frame was made. Every frame is due the same time after that,
 * long enough for most late frames to still be on time. This delay follows the source: next to nothing
 * more than the quickest frame when it is steady, and at most {@code maxReserveUs} more. It stays
 * exactly the same until the source really changes, because a frame that is due close to a screen
 * refresh would otherwise fall before or after it at random. Not thread-safe.
 */
final class FramePacer {
    private static final int WINDOW = 96, REVIEW = 8, RECENT = 16;
    private static final long PAUSE_US = 2_000_000, MARGIN_US = 2_000, SLACK_US = 3_000;

    private final long maxReserveUs;
    private final long[] pts = new long[WINDOW], transit = new long[WINDOW], sorted = new long[WINDOW];
    private int count, next;
    private long lastPts, lastReady;
    /** From the phone's timestamp to the screen, across two unrelated clocks: now, and where it is heading. */
    private long delay, wanted;
    private long reserve; // the part of it beyond the quickest frame
    private boolean usable, moving;

    FramePacer(long maxReserveUs) {
        this.maxReserveUs = maxReserveUs;
    }

    void reset() {
        count = next = 0;
    }

    /** When to show a frame that is ready now, in microseconds: at most the reserve from now, or earlier than now for a late one. */
    long due(long ptsUs, long nowUs) {
        if (ptsUs == 0) return nowUs; // sent without a timestamp
        long took = nowUs - ptsUs;
        // A still map sends nothing for minutes, in which two clocks drift apart. A restarted stream may count anew.
        if (count == 0 || ptsUs <= lastPts || nowUs - lastReady > PAUSE_US) {
            reset();
            usable = true;
            if (took > delay) delay = took + reserve;
            wanted = delay;
        }
        if (took < delay - maxReserveUs) wanted = delay = took + reserve; // never hold a frame longer than that
        lastPts = ptsUs;
        lastReady = nowUs;
        pts[next] = ptsUs;
        transit[next] = took;
        next = (next + 1) % WINDOW;
        if (count < WINDOW) count++;
        if (next % REVIEW == 0) review();
        if (!usable) return nowUs;
        if (count < WINDOW || Math.abs(wanted - delay) > SLACK_US) moving = true;
        if (moving) { // in steps too small to see
            delay = delay < wanted ? Math.min(wanted, delay + 1500) : Math.max(wanted, delay - 500);
            moving = delay != wanted;
        }
        return ptsUs + delay;
    }

    private void review() {
        // Nobody documents the unit of the timestamps. Unless they advance like a clock in microseconds, do not use them.
        int newest = (next + WINDOW - 1) % WINDOW, oldest = count < WINDOW ? 0 : next;
        long made = pts[newest] - pts[oldest], ready = made + transit[newest] - transit[oldest];
        if (ready > 300_000) usable = made > ready / 2 && made < ready * 2;
        if (!usable) return;
        if (count >= 2 * RECENT) {
            learn(RECENT);
            if (sorted[0] > delay) { // all late, for example because the decoder has fallen behind: start over from here
                reset();
                delay = wanted;
                return;
            }
        }
        learn(count);
    }

    private void learn(int frames) {
        for (int i = 0; i < frames; i++) sorted[i] = transit[(next + WINDOW - 1 - i) % WINDOW];
        Arrays.sort(sorted, 0, frames);
        reserve = Math.min(maxReserveUs, sorted[(frames - 1) * 95 / 100] - sorted[0] + MARGIN_US);
        wanted = sorted[0] + reserve;
    }
}
