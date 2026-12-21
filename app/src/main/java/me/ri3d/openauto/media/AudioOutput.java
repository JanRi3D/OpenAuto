package me.ri3d.openauto.media;

import android.media.AudioFormat;
import android.media.AudioManager;
import android.media.AudioTrack;
import android.os.Build;
import android.os.Process;
import android.util.Log;

import me.ri3d.openauto.aa.Media;

/**
 * PCM playback through AudioTrack (streaming mode). The reader thread queues PCM samples. A
 * player thread writes them so AudioTrack's blocking write never stalls protocol reads.
 *
 * Audio shares the link with video, so packets come late whenever the phone or the head unit is
 * busy, and the track's buffer has to absorb that. Android starts a track only once its buffer is
 * full, but a track that ran dry plays every packet the moment it arrives: after one long delay,
 * each small one is heard. A track that runs dry is therefore paused until its buffer is full again.
 */
public final class AudioOutput implements Media.AudioOut {
    private static final String TAG = "AudioOutput";
    private static final int CHUNK = 8192;
    /** Target playout cushion. The extra queue capacity absorbs bursts without delaying startup. */
    private static final int CUSHION_MS = 500;
    private static final int TRACK_MS = 180;
    private Playout playout;
    public volatile int bufferedMs;

    public void enableAdaptiveMusic() { playout = new Playout(); }
    public int targetMs() { return playout == null ? CUSHION_MS : playout.targetMs(); }
    private static final int BURST_MS = CUSHION_MS + 100;

    private final String name;
    private volatile PcmBuffer queue;
    private volatile AacPlayer aac;
    private AudioTrack track;
    private Thread thread;
    private int frameBytes, lowFrames;
    private final int channel;
    private AudioMix mix = AudioMix.DEFAULT;
    private boolean ducked, mutedForCall;
    private float focus = 1f, speed = -1;
    private int stream = AudioManager.STREAM_MUSIC;
    private Runnable activity;

    void configure(int route, Runnable activity) {
        stream = AudioPolicy.route(route);
        this.activity = activity;
    }

    synchronized void environment(float focus, boolean call, float speed) {
        this.focus = focus;
        this.mutedForCall = call;
        this.speed = speed;
        applyVolume();
    }
    public volatile long bytesPlayed, framesDropped, writeErrors, refills;

    AudioOutput(String name, int channel) {
        this.name = name;
        this.channel = channel;
    }

    /** Independent PCM stream with its route and mixer level selected before opening the track. */
    public AudioOutput(String name, int channel, int route, AudioMix mix) {
        this(name, channel);
        configure(route, null);
        setMix(mix);
    }

    @Override
    public synchronized boolean open(int sampleRate, int channels) {
        close();
        int chCfg = channels == 2 ? AudioFormat.CHANNEL_OUT_STEREO : AudioFormat.CHANNEL_OUT_MONO;
        int min = AudioTrack.getMinBufferSize(sampleRate, chCfg, AudioFormat.ENCODING_PCM_16BIT);
        if (min <= 0) {
            Log.e(TAG, name + ": unsupported format " + sampleRate + "/" + channels);
            return false;
        }
        frameBytes = channels * 2;
        lowFrames = min / 2 / frameBytes; // the minimum buffer holds two or more mixer periods; a track below one period is starving
        int size = min + sampleRate * frameBytes * (playout == null ? CUSHION_MS : TRACK_MS) / 1000;
        for (int attempt = 0; attempt < 2; attempt++) {
            try {
                track = new AudioTrack(stream, sampleRate, chCfg, AudioFormat.ENCODING_PCM_16BIT, size, AudioTrack.MODE_STREAM);
                if (track.getState() == AudioTrack.STATE_INITIALIZED) break;
                track.release();
                track = null;
            } catch (RuntimeException e) {
                Log.w(TAG, name + ": " + e);
            }
            if (stream == AudioManager.STREAM_MUSIC) return false;
            stream = AudioManager.STREAM_MUSIC;
        }
        if (track == null) return false;
        applyVolume();
        PcmBuffer pending = new PcmBuffer(sampleRate * (playout == null ? BURST_MS : 1400) / 1000, frameBytes);
        queue = pending;
        if (playout != null && Build.VERSION.SDK_INT < 21) playout.legacyMixer(sampleRate, min / frameBytes);
        AudioTrack output = track;
        thread = new Thread(() -> loop(output, pending, sampleRate, min / frameBytes), "audio-" + name);
        thread.start();
        Log.i(TAG, name + ": open " + sampleRate + " Hz x" + channels + ", buffer " + size + " B");
        return true;
    }

    private void loop(AudioTrack t, PcmBuffer pending, int sampleRate, int minFrames) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        byte[] pcm = new byte[CHUNK];
        byte[] silence = new byte[CHUNK];
        int written = 0; // frames; wraps around like the playback head position
        long nextAdjust = 0;
        int rate = sampleRate;
        boolean canAdjust = playout != null;
        try {
            while (queue == pending) {
                int len = pending.read(pcm, 100);
                if (queue != pending) return;
                boolean playing = t.getPlayState() == AudioTrack.PLAYSTATE_PLAYING;
                if (len == 0) {
                    // a short sound, or the end of a stream, may never fill a paused track: pad it with silence
                    if (!playing && written != t.getPlaybackHeadPosition()) {
                        int n;
                        while (queue == pending && (n = t.write(silence, 0, silence.length)) > 0) written += n / frameBytes;
                        if (queue == pending) t.play();
                    }
                    continue;
                }
                if (playing && written - t.getPlaybackHeadPosition() < lowFrames) {
                    t.pause(); // ran dry: play on once the buffer is full again
                    if (playout != null) playout.underrun();
                    refills++;
                    Log.i(TAG, name + ": ran dry, refilling");
                }
                int off = 0;
                while (off < len && queue == pending) {
                    int n = t.write(pcm, off, len - off);
                    if (n < 0) {
                        writeErrors++;
                        break;
                    }
                    off += n;
                    if (off < len) {
                        if (playout != null && t.getPlayState() != AudioTrack.PLAYSTATE_PLAYING) {
                            int occupied = written + off / frameBytes - t.getPlaybackHeadPosition();
                            int reserve = playout.reserve(sampleRate, occupied, minFrames);
                            pending.awaitReserve(reserve, 200);
                            if (queue != pending) return;
                        }
                        t.play();
                    }
                }
                written += off / frameBytes;
                bytesPlayed += off;
                long now = System.nanoTime();
                if (now >= nextAdjust) {
                    nextAdjust = now + 500_000_000L;
                    int depth = pending.frames() + Math.max(0, written - t.getPlaybackHeadPosition() - minFrames);
                    bufferedMs = depth * 1000 / sampleRate;
                    if (canAdjust && playing) {
                        int wanted = playout.rate(sampleRate, bufferedMs);
                        if (rate != wanted) {
                            try { canAdjust = t.setPlaybackRate(wanted) == AudioTrack.SUCCESS; }
                            catch (RuntimeException unsupported) { canAdjust = false; }
                            if (canAdjust) rate = wanted;
                        }
                    }
                }
            }
        } catch (InterruptedException ignored) {
        } catch (RuntimeException e) {
            Log.e(TAG, name + ": " + e);
        }
    }

    @Override
    public synchronized boolean startAac(Runnable failed) {
        if (queue == null || aac != null) return false;
        aac = new AacPlayer(this::writePcm, failed);
        aac.start();
        return true;
    }

    @Override public void write(byte[] data, int off, int len) {
        if (activity != null && len > 0) activity.run();
        AacPlayer decoder = aac;
        if (decoder != null) decoder.offer(data, off, len);
        else writePcm(data, off, len);
    }

    private void writePcm(byte[] data, int off, int len) {
        PcmBuffer pending = queue;
        if (pending != null) {
            if (playout != null) {
                playout.packetSize(len / frameBytes, 48000); // only the stereo music channel is adaptive
                playout.arrival(System.nanoTime() / 1_000_000L);
            }
            framesDropped += pending.write(data, off, len);
        }
    }

    public String stats() {
        return name + ": played " + bytesPlayed / 1024 + " KiB, refilled " + refills
                + " times, dropped " + framesDropped + " PCM frames, write errors " + writeErrors
                + (playout == null ? "" : ", target " + targetMs() + " ms");
    }

    /** The phone ended the stream. What is still buffered plays out, so the end of a prompt is not cut off. */
    @Override
    public void stop() {
    }

    @Override
    public synchronized void close() {
        queue = null;
        if (aac != null) { aac.shutdown(); aac = null; }
        if (thread != null) {
            thread.interrupt();
            try { thread.join(1000); } catch (InterruptedException ignored) { }
            thread = null;
        }
        if (track != null) {
            if (bytesPlayed > 0) Log.i(TAG, stats());
            try { track.stop(); } catch (IllegalStateException ignored) { }
            track.release();
            track = null;
        }
    }

    @Override
    public synchronized void setDucked(boolean d) {
        if (ducked == d) return;
        ducked = d;
        applyVolume();
    }

    synchronized void setMix(AudioMix next) {
        float old = mix.gain(channel, ducked);
        mix = next;
        if (old != next.gain(channel, ducked)) applyVolume();
    }

    @SuppressWarnings("deprecation")
    private void applyVolume() {
        AudioTrack t = track;
        if (t == null) return;
        float v = AudioPolicy.gain(mix.gain(channel, ducked), focus, mutedForCall, speed);
        if (Build.VERSION.SDK_INT >= 21) t.setVolume(v); else t.setStereoVolume(v, v);
    }
}
