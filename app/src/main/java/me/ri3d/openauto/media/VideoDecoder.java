package me.ri3d.openauto.media;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.os.Looper;
import android.util.Log;
import android.view.Surface;

import java.nio.ByteBuffer;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import me.ri3d.openauto.aa.H264;
import me.ri3d.openauto.aa.Media;
import me.ri3d.openauto.aa.VideoQueue;
import me.ri3d.openauto.diag.Decoders;

/**
 * H.264 to a Surface through the API 16 MediaCodec path (getInputBuffers / dequeue loops). The
 * reader thread hands access units to a {@link VideoQueue}; the decoder thread feeds the codec and
 * renders every output buffer as soon as it is ready (lowest latency on old devices). Parameter sets
 * (SPS/PPS) are submitted with BUFFER_FLAG_CODEC_CONFIG for decoders that need them before the first
 * frame. No coded frame is ever dropped; see VideoQueue for how a slow decoder is handled.
 */
public final class VideoDecoder implements Media.VideoOut {
    private static final String TAG = "VideoDecoder";

    private final Object lock = new Object();
    private final VideoQueue queue = new VideoQueue(VideoQueue.CAPACITY);
    private final MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();

    /** How the video margins are removed when the Surface has the shape of the content area. */
    public static final int CROP_NONE = 0;   // not here: the view shows the whole frame or crops it itself
    public static final int CROP_SCALE = 1;  // the codec's scaling mode: applied by a hardware composer
    public static final int CROP_STREAM = 2; // cropping fields written into the stream's SPS, plus the scaling mode

    private Surface surface;
    private volatile int crop;
    private volatile int marginWidth, marginHeight;
    private int width, height;
    private boolean opened;
    private MediaCodec codec;
    private ByteBuffer[] inputs;
    private Thread thread;
    private volatile boolean running;
    private volatile String error;
    private boolean configFed; // decoder thread only
    private DecoderProgress progress;
    private String mime = Decoders.AVC;
    public volatile long restarts;

    public void useHevc() {
        mime = Decoders.HEVC;
        queue.useHevc();
    }
    public int backlog() { return queue.size(); }

    public void enableStallRecovery() { progress = new DecoderProgress(); }
    private volatile int maxInputSize; // 0: the decoder's default; raised when a unit did not fit

    public volatile long framesRendered;
    private volatile long framesBeforeSurface;
    public volatile long firstFrameAtMs, lastFrameAtMs;
    public volatile String outputFormat;
    public volatile String codecName;
    /** Settings › Expert › Decoder can select software decoding if the hardware decoder misbehaves. */
    public volatile boolean preferSoftware;

    /**
     * The Surface to render on; null when it is gone. Called from the UI thread.
     *
     * @param crop one of CROP_NONE, CROP_SCALE, CROP_STREAM
     */
    public void setSurface(Surface s, int crop) {
        synchronized (lock) {
            if (surface == s && this.crop == crop) return;
            this.crop = crop;
            Log.i(TAG, "surface " + (s == null ? "removed" : "set") + (opened ? " (stream open)" : " (no stream yet)"));
            if (surface != null) stopCodec(); // keep any units waiting for the first Surface
            framesBeforeSurface = framesRendered;
            surface = s;
            if (opened && s != null) startCodec();
        }
    }

    /** The video margins of the current stream; only used when the decoder does the cropping. */
    public void setMargins(int marginWidth, int marginHeight) {
        this.marginWidth = marginWidth;
        this.marginHeight = marginHeight;
    }

    public boolean hasSurface() {
        synchronized (lock) {
            return surface != null;
        }
    }

    /** A still map remains a valid picture until the output surface changes. */
    public boolean hasPicture() {
        return framesRendered > framesBeforeSurface;
    }

    /** Sender thread. Recheck the surface after waiting for any pending codec work. */
    public boolean prepareFirstFrameRetry(Surface expected, boolean restartDecoder) {
        synchronized (lock) {
            if (!opened || surface != expected || surface == null || !surface.isValid() || hasPicture()) return false;
            if (restartDecoder) {
                boolean preferred = preferSoftware;
                boolean useSoftware = codecName == null || !Decoders.isSoftware(codecName);
                stopCodec();
                restarts++;
                error = null;
                // Try another decoder for this surface without changing the saved preference.
                preferSoftware = useSoftware;
                try { startCodec(); } finally { preferSoftware = preferred; }
            }
            return running && !hasPicture();
        }
    }

    public String error() {
        return error;
    }

    @Override
    public boolean feedback(Feedback f) {
        queue.setFeedback(f);
        return true;
    }

    @Override
    public boolean open(int w, int h, int fps) {
        synchronized (lock) {
            width = w;
            height = h;
            opened = true;
            error = null;
            // Fail SETUP only when the device has no suitable decoder at all; a missing Surface just waits.
            if (Decoders.decoders(mime).isEmpty()) {
                error = "no " + mime + " decoder on this device";
                Log.e(TAG, error);
                return false;
            }
            // Hold the first keyframe while Android creates the Surface. The phone then waits for
            // decoder acknowledgements once its window is full, without blocking audio or control.
            queue.setOpen(true);
            if (surface != null) startCodec(); else Log.i(TAG, "stream open, waiting for a Surface");
            return true;
        }
    }

    /**
     * Tries the decoders by name, hardware first. {@code createDecoderByType} takes whatever the device
     * lists first, and a real head unit lists the software decoder before its hardware one.
     */
    private void startCodec() {
        List<String> names = new ArrayList<>();
        for (String n : Decoders.decoders(mime)) { // hardware first
            if (preferSoftware && Decoders.isSoftware(n)) names.add(0, n); else names.add(n);
        }
        String failures = "";
        for (String name : names) {
            MediaCodec c = null;
            try {
                c = MediaCodec.createByCodecName(name);
                MediaFormat f = MediaFormat.createVideoFormat(mime, width, height);
                if (maxInputSize > 0) f.setInteger(MediaFormat.KEY_MAX_INPUT_SIZE, maxInputSize);
                c.configure(f, surface, null, 0);
                c.start();
                applyScaling(c);
                codec = c;
                codecName = name;
                break;
            } catch (Throwable t) {
                failures += name + ": " + t + "; ";
                Log.w(TAG, "decoder " + name + " failed to start: " + t);
                if (c != null) {
                    try { c.release(); } catch (Throwable ignored) { }
                }
            }
        }
        if (codec == null) {
            closeQueue();
            error = names.isEmpty() ? "no " + mime + " decoder on this device" : "no decoder could start (" + failures + ")";
            Log.e(TAG, error);
            return;
        }
        try {
            inputs = codec.getInputBuffers();
            configFed = false;
            running = true;
            queue.setOpen(true); // also reopen after a Surface change or codec restart
            thread = new Thread(this::loop, "video-decoder");
            thread.start();
            Log.i(TAG, "decoder started " + width + "x" + height + " using " + codecName + ", input buffers of " + inputs[0].capacity() + " bytes" + (crop == CROP_SCALE ? ", cropping by scaling mode" : crop == CROP_STREAM ? ", cropping through the stream" : ""));
        } catch (Throwable t) {
            error = "decoder start failed: " + t;
            Log.e(TAG, error);
            running = false;
            closeQueue();
            releaseCodec();
        }
    }

    /**
     * Centre-crops the frame to the shape of the Surface, which has the shape of the content area.
     * Only a hardware composer applies this mode: where the system composites the layer with the GPU
     * (Android 4.1 emulator) the whole frame is stretched instead. Has to be repeated for new output
     * buffers.
     */
    private void applyScaling(MediaCodec c) {
        if (crop == CROP_NONE) return;
        try {
            c.setVideoScalingMode(MediaCodec.VIDEO_SCALING_MODE_SCALE_TO_FIT_WITH_CROPPING);
        } catch (RuntimeException e) {
            Log.w(TAG, "scaling mode not accepted: " + e);
        }
    }

    /**
     * Discarded frames are acknowledged to the phone, and Android forbids network access on the UI thread,
     * where a Surface goes away. The message would be encrypted but never sent, which ends the session.
     */
    private void closeQueue() {
        if (Looper.myLooper() != Looper.getMainLooper()) {
            queue.setOpen(false);
            return;
        }
        Thread t = new Thread(() -> queue.setOpen(false), "video-discard");
        t.start();
        try { t.join(1500); } catch (InterruptedException ignored) { }
    }

    private void stopCodec() {
        running = false;
        closeQueue();
        Thread t = thread;
        if (t != null) {
            t.interrupt();
            try { t.join(1500); } catch (InterruptedException ignored) { }
            thread = null;
        }
        releaseCodec();
    }

    private void releaseCodec() {
        if (codec != null) {
            try { codec.stop(); } catch (Throwable ignored) { }
            try { codec.release(); } catch (Throwable ignored) { }
            codec = null;
            inputs = null;
        }
    }

    @Override
    public void write(byte[] data, int off, int len, long ptsUs) {
        queue.offer(data, off, len, ptsUs);
    }

    private void loop() {
        MediaCodec c = codec;
        try {
            while (running) {
                VideoQueue.Unit u = queue.take(20);
                if (u != null) {
                    try {
                        if (u.config) {
                            feedConfig(c, u.data, u.len);
                        } else {
                            // A decoder started after the parameter sets went by gets the remembered ones first.
                            byte[] config = queue.lastConfig();
                            if (!configFed && config != null) feedConfig(c, config, config.length);
                            feed(c, u.data, u.len, u.pts, 0);
                        }
                    } finally {
                        // Keep the full queue capacity even if the surface disappears while feeding a unit.
                        queue.done(u);
                    }
                }
                drain(c);
            }
        } catch (InterruptedException ignored) {
        } catch (Throwable t) {
            error = "decoder failed: " + t;
            Log.e(TAG, error);
            running = false;
            queue.setOpen(false);
        }
    }

    /**
     * Parameter sets. With CROP_STREAM the video margins are written into the SPS as frame cropping,
     * the standard way to tell a decoder what part of the picture to show. Not the default: one
     * decoder (Android 16 emulator) applied the cropped size but not the top offset and showed a
     * shifted picture, and Android 4.1 shows a software decoder's output uncropped.
     */
    private void feedConfig(MediaCodec c, byte[] data, int len) throws InterruptedException {
        int mw = marginWidth, mh = marginHeight;
        if (Decoders.AVC.equals(mime) && crop == CROP_STREAM && (mw | mh) != 0) {
            byte[] cropped = H264.cropSps(data, 0, len, mw, mh);
            if (cropped != null) {
                data = cropped;
                len = cropped.length;
            }
            if (!configFed) Log.i(TAG, cropped != null ? "stream cropped by " + mw + "x" + mh + " through its SPS" : "SPS could not be rewritten, relying on the scaling mode");
        }
        feed(c, data, len, 0, MediaCodec.BUFFER_FLAG_CODEC_CONFIG);
        configFed = true;
    }

    private void feed(MediaCodec c, byte[] data, int len, long pts, int flags) throws InterruptedException {
        while (running) {
            if (progress != null && flags == 0 && progress.stalled(System.nanoTime() / 1_000_000L, framesRendered)) {
                restarts++;
                Log.w(TAG, "No video output for 2.5 seconds with input pending, restarting decoder");
                restart(c);
                return;
            }
            int idx = c.dequeueInputBuffer(10_000);
            if (idx >= 0) {
                ByteBuffer in = inputs[idx];
                if (len > in.capacity()) {
                    if (maxInputSize >= len) throw new IllegalStateException(len + " byte unit, decoder kept " + in.capacity() + " byte input buffers");
                    growInput(c, len, in.capacity());
                    return;
                }
                in.clear();
                in.put(data, 0, len);
                c.queueInputBuffer(idx, 0, len, pts, flags);
                return;
            }
            drain(c); // input starved because outputs are not consumed yet
        }
    }

    /**
     * A unit larger than the decoder's input buffers: a keyframe of a detailed map is several times the
     * usual size, and decoders size their buffers on their own unless told. Restarts the codec with room
     * for it; the unit is acknowledged and the stream resumes at the next keyframe.
     */
    private void growInput(MediaCodec c, int len, int capacity) {
        maxInputSize = Math.max(len * 2, width * height * 3 / 4);
        Log.w(TAG, len + " byte unit does not fit the " + capacity + " byte input buffers, restarting with " + maxInputSize);
        restart(c);
    }

    private void restart(MediaCodec c) {
        running = false; // this thread ends; the restart joins it
        new Thread(() -> {
            synchronized (lock) {
                if (codec != c) return; // replaced or closed meanwhile; a new codec already gets the larger size
                stopCodec();
                startCodec();
            }
        }, "video-restart").start();
    }

    @SuppressWarnings("deprecation")
    private void drain(MediaCodec c) {
        while (running) {
            int out = c.dequeueOutputBuffer(info, 0);
            if (out >= 0) {
                c.releaseOutputBuffer(out, true);
                long now = System.currentTimeMillis();
                if (framesRendered == 0) firstFrameAtMs = now;
                lastFrameAtMs = now;
                framesRendered++;
                if (framesRendered % 300 == 0) Log.i(TAG, stats()); // about every 10 s at 30 fps
            } else if (out == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                outputFormat = String.valueOf(c.getOutputFormat());
                Log.i(TAG, "output format " + outputFormat);
                applyScaling(c);
            } else if (out == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) {
                applyScaling(c); // the scaling mode is reset with new buffers; they are never touched directly
            } else {
                return;
            }
        }
    }

    /** One line of counters for logs and Diagnostics. */
    public String stats() {
        long span = Math.max(1, lastFrameAtMs - firstFrameAtMs);
        return String.format(Locale.US, "video: in %d units (%d KiB), queued %d, discarded %d, keyframe requests %d, rendered %d (%.1f fps avg), queue %d, %s",
                queue.unitsIn, queue.bytesIn / 1024, queue.unitsQueued, queue.unitsDiscarded, queue.keyframeRequests, framesRendered,
                framesRendered > 1 ? (framesRendered - 1) * 1000.0 / span : 0.0, queue.size(), codecName);
    }

    @Override
    public void close() {
        synchronized (lock) {
            if (opened && queue.unitsIn > 0) Log.i(TAG, stats());
            opened = false;
            stopCodec();
        }
    }
}
