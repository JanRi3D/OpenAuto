package me.ri3d.openauto.media;

import android.media.MediaCodec;
import android.media.MediaFormat;
import android.util.Log;

import java.nio.ByteBuffer;
import java.util.concurrent.ArrayBlockingQueue;
import java.util.concurrent.TimeUnit;

/** Raw AAC-LC access units. All codec calls stay off the shared session reader. */
final class AacPlayer extends Thread {
    interface Sink { void pcm(byte[] data, int off, int len); }

    private static final class Packet {
        final byte[] bytes = new byte[4096];
        int size;
    }

    private final ArrayBlockingQueue<Packet> free = new ArrayBlockingQueue<>(64);
    private final ArrayBlockingQueue<Packet> ready = new ArrayBlockingQueue<>(64);
    private final Sink sink;
    private final Runnable failed;
    private volatile boolean stopping;
    private volatile boolean overflow;

    AacPlayer(Sink sink, Runnable failed) {
        super("music-aac");
        this.sink = sink;
        this.failed = failed;
        for (int i = 0; i < 64; i++) free.add(new Packet());
    }

    void offer(byte[] data, int off, int len) {
        Packet p = free.poll();
        if (p == null || len <= 0 || len > p.bytes.length) {
            overflow = true;
            return;
        }
        System.arraycopy(data, off, p.bytes, 0, len);
        p.size = len;
        ready.add(p);
    }

    void shutdown() {
        stopping = true;
        interrupt();
        if (currentThread() != this) {
            try { join(750); } catch (InterruptedException e) { currentThread().interrupt(); }
        }
    }

    @SuppressWarnings("deprecation") // API 16 buffer arrays
    @Override public void run() {
        MediaCodec decoder = null;
        try {
            MediaFormat f = MediaFormat.createAudioFormat("audio/mp4a-latm", 48000, 2);
            f.setByteBuffer("csd-0", ByteBuffer.wrap(new byte[]{0x11, (byte) 0x90}));
            decoder = MediaCodec.createDecoderByType("audio/mp4a-latm");
            decoder.configure(f, null, null, 0);
            decoder.start();
            ByteBuffer[] inputs = decoder.getInputBuffers(), outputs = decoder.getOutputBuffers();
            MediaCodec.BufferInfo info = new MediaCodec.BufferInfo();
            byte[] pcm = new byte[8192];
            Packet p = null;
            long sequence = 0;
            int noProgress = 0;
            while (!stopping) {
                if (overflow || noProgress > 40) throw new IllegalStateException("AAC input stalled");
                if (p == null) p = ready.poll(10, TimeUnit.MILLISECONDS);
                if (p != null) {
                    int i = decoder.dequeueInputBuffer(5000);
                    noProgress++;
                    if (i >= 0) {
                        ByteBuffer b = inputs[i];
                        b.clear();
                        b.put(p.bytes, 0, p.size);
                        decoder.queueInputBuffer(i, 0, p.size, sequence++ * 1024000L / 48, 0);
                        free.add(p);
                        p = null;
                    }
                }
                while (!stopping) {
                    int i = decoder.dequeueOutputBuffer(info, 0);
                    if (i == MediaCodec.INFO_TRY_AGAIN_LATER) break;
                    if (i == MediaCodec.INFO_OUTPUT_BUFFERS_CHANGED) outputs = decoder.getOutputBuffers();
                    if (i == MediaCodec.INFO_OUTPUT_FORMAT_CHANGED) {
                        MediaFormat out = decoder.getOutputFormat();
                        if (out.getInteger(MediaFormat.KEY_SAMPLE_RATE) != 48000 ||
                                out.getInteger(MediaFormat.KEY_CHANNEL_COUNT) != 2) {
                            throw new IllegalStateException("Unexpected AAC output format");
                        }
                    }
                    if (i < 0) continue;
                    if (info.size > 0) {
                        if (pcm.length < info.size) pcm = new byte[info.size];
                        ByteBuffer b = outputs[i];
                        b.limit(info.offset + info.size);
                        b.position(info.offset);
                        b.get(pcm, 0, info.size);
                        sink.pcm(pcm, 0, info.size);
                        noProgress = 0;
                    }
                    decoder.releaseOutputBuffer(i, false);
                }
            }
        } catch (InterruptedException ignored) {
        } catch (Exception e) {
            if (!stopping) {
                Log.w("AudioOutput", "AAC failed, falling back to PCM", e);
                failed.run();
            }
        } finally {
            if (decoder != null) {
                try { decoder.stop(); } catch (RuntimeException ignored) {}
                try { decoder.release(); } catch (RuntimeException ignored) {}
            }
        }
    }
}
