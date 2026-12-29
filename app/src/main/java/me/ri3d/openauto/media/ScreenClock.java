package me.ri3d.openauto.media;

import android.os.Handler;
import android.os.HandlerThread;
import android.os.Process;
import android.view.Choreographer;

/** Shows decoded frames in step with the screen, on a thread of its own so that a busy screen of ours delays nothing. */
final class ScreenClock implements Choreographer.FrameCallback {
    private final HandlerThread thread = new HandlerThread("video-screen", Process.THREAD_PRIORITY_URGENT_DISPLAY);
    private final DueFrames frames = new DueFrames();
    private final DueFrames.Output output;
    private Choreographer choreographer; // belongs to the thread; its callbacks can be requested from anywhere
    private boolean waiting, closed;

    ScreenClock(DueFrames.Output output) {
        this.output = output;
        thread.start();
        new Handler(thread.getLooper()).post(() -> {
            synchronized (this) {
                choreographer = Choreographer.getInstance();
                if (waiting && !closed) choreographer.postFrameCallback(this);
            }
        });
    }

    synchronized void add(int index, long dueNs) {
        frames.add(index, dueNs);
        if (waiting) return;
        waiting = true;
        if (choreographer != null) choreographer.postFrameCallback(this);
    }

    @Override public synchronized void doFrame(long refreshNs) {
        if (closed) return;
        waiting = frames.refresh(refreshNs, output);
        if (waiting) choreographer.postFrameCallback(this);
    }

    /** No frame is handed out once this returns. */
    synchronized void close() {
        closed = true;
        thread.quit();
    }
}
