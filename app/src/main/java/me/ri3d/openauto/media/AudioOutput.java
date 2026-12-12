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
    private static final int BURST_MS = CUSHION_MS + 100;

    private final String name;
    private volatile PcmBuffer queue;
    private AudioTrack track;
    private Thread thread;
    private int frameBytes, lowFrames;
    private volatile boolean ducked;
    public volatile long bytesPlayed, framesDropped, writeErrors, refills;

    public AudioOutput(String name) {
        this.name = name;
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
        int size = min + sampleRate * frameBytes * CUSHION_MS / 1000; // the minimum covers the device's output latency, which starting a track drains at once
        try {
            track = new AudioTrack(AudioManager.STREAM_MUSIC, sampleRate, chCfg, AudioFormat.ENCODING_PCM_16BIT, size, AudioTrack.MODE_STREAM);
        } catch (IllegalArgumentException e) {
            Log.e(TAG, name + ": " + e);
            return false;
        }
        if (track.getState() != AudioTrack.STATE_INITIALIZED) {
            track.release();
            track = null;
            return false;
        }
        applyVolume();
        PcmBuffer pending = new PcmBuffer(sampleRate * BURST_MS / 1000, frameBytes);
        queue = pending;
        AudioTrack output = track;
        thread = new Thread(() -> loop(output, pending), "audio-" + name);
        thread.start();
        Log.i(TAG, name + ": open " + sampleRate + " Hz x" + channels + ", buffer " + size + " B");
        return true;
    }

    private void loop(AudioTrack t, PcmBuffer pending) {
        Process.setThreadPriority(Process.THREAD_PRIORITY_AUDIO);
        byte[] pcm = new byte[CHUNK];
        byte[] silence = new byte[CHUNK];
        int written = 0; // frames; wraps around like the playback head position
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
                    if (off < len) t.play(); // only a track that is not playing takes less: its buffer is full
                }
                written += off / frameBytes;
                bytesPlayed += off;
            }
        } catch (InterruptedException ignored) {
        } catch (RuntimeException e) {
            Log.e(TAG, name + ": " + e);
        }
    }

    @Override
    public void write(byte[] data, int off, int len) {
        PcmBuffer pending = queue;
        if (pending != null) framesDropped += pending.write(data, off, len);
    }

    public String stats() {
        return name + ": played " + bytesPlayed / 1024 + " KiB, refilled " + refills
                + " times, dropped " + framesDropped + " PCM frames, write errors " + writeErrors;
    }

    /** The phone ended the stream. What is still buffered plays out, so the end of a prompt is not cut off. */
    @Override
    public void stop() {
    }

    @Override
    public synchronized void close() {
        queue = null;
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
    public void setDucked(boolean d) {
        ducked = d;
        applyVolume();
    }

    @SuppressWarnings("deprecation")
    private void applyVolume() {
        AudioTrack t = track;
        if (t == null) return;
        float v = ducked ? 0.25f : 1f;
        if (Build.VERSION.SDK_INT >= 21) t.setVolume(v); else t.setStereoVolume(v, v);
    }
}
