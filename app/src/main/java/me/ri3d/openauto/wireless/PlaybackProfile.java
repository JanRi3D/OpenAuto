package me.ri3d.openauto.wireless;

public final class PlaybackProfile {
    public final int height, fps;
    public final boolean compress;

    public PlaybackProfile(int requestedHeight, int requestedFps, int mhz, int dbm, boolean adaptive, boolean degraded) {
        boolean narrow = mhz >= 2400 && mhz <= 2500;
        boolean weak = dbm > -127 && dbm <= -76;
        compress = adaptive && (degraded || narrow || weak);
        int cap = degraded && requestedHeight <= 720 ? 480 : 720;
        height = compress ? Math.min(cap, requestedHeight) : requestedHeight;
        fps = compress ? 30 : requestedFps;
    }

    public static boolean troubled(long refills, long restarts, long interruptions) {
        return refills >= 2 || restarts >= 2 || interruptions >= 3;
    }
}
