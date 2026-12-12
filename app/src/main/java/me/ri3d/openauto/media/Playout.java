package me.ri3d.openauto.media;

/** Wireless music only. Keep the hardware queue separate from the reserve for late packets. */
final class Playout {
    private volatile int target = 500;
    private long previous = -1, quietSince = -1;

    int targetMs() { return target; }

    synchronized void arrival(long now) {
        long gap = now - previous;
        if (previous < 0 || gap >= 2000) {
            quietSince = now;
        } else if (gap > 120) {
            target = Math.max(target, (int) Math.min(800, gap + 100));
            quietSince = now;
        } else if (now - quietSince >= 8000) {
            target = Math.max(240, target - 40);
            quietSince = now;
        }
        previous = now;
    }

    synchronized void underrun() {
        target = Math.min(800, target + 100);
        quietSince = previous;
    }

    // Leave ordinary packet-size fluctuations alone. Correct slowly without discarding samples.
    int rate(int rate, int depthMs) {
        int error = depthMs - target;
        if (Math.abs(error) < 40) return rate;
        return rate + rate * Math.max(-100, Math.min(100, error)) / 20000;
    }
}
