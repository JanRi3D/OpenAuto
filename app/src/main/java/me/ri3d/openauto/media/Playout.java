package me.ri3d.openauto.media;

/** Wireless music only. Keep the hardware queue separate from the reserve for late packets. */
final class Playout {
    private volatile int target = 500;
    private long previous = -1, quietSince = -1;

    private int largestPacketMs;

    /** A coarse packet can arrive a full packet interval later than the network hold itself. */
    synchronized void packetSize(int frames, int rate) {
        int packetMs = (frames * 1000 + rate - 1) / rate;
        if (packetMs <= largestPacketMs) return;
        largestPacketMs = packetMs;
        if (packetMs > 30) target = Math.max(target, Math.min(800, 500 + packetMs));
    }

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
