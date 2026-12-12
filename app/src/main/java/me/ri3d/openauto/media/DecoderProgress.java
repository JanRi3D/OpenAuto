package me.ri3d.openauto.media;

/** Sampled only when there is a video frame to feed or the decoder is still refusing one. */
final class DecoderProgress {
    private long previous = -1, waitingSince, rendered, atRestart;
    private int restarts;

    boolean stalled(long nowMs, long framesRendered) {
        if (previous < 0 || nowMs - previous >= 500 || framesRendered != rendered) {
            // A quiet stream, a detached surface or a new output frame interrupts the wait.
            waitingSince = nowMs;
            if (framesRendered - atRestart >= 150) restarts = 0;
        }
        previous = nowMs;
        rendered = framesRendered;
        if (nowMs - waitingSince < 2500 || restarts >= 2) return false;
        restarts++;
        atRestart = framesRendered;
        previous = -1;
        return true;
    }
}
