package me.ri3d.openauto.media;

/**
 * Bounded PCM between the protocol reader and AudioTrack. The capacity is measured in sample
 * frames, independent of how the phone splits them into packets. Reads never hold the monitor
 * during playback, and the producer never waits for space.
 */
final class PcmBuffer {
    private final byte[] data;
    private final int frameBytes;
    private int head, size;

    PcmBuffer(int capacityFrames, int frameBytes) {
        this.frameBytes = frameBytes;
        data = new byte[capacityFrames * frameBytes];
    }

    /** Keep recent audio on overflow. Return how many complete sample frames were displaced. */
    synchronized int write(byte[] source, int offset, int length) {
        int excess = size + length - data.length;
        int dropped = 0;
        if (excess > 0) {
            // Round up so that even a packet split inside a sample cannot swap stereo channels.
            dropped = (excess + frameBytes - 1) / frameBytes;
            int discard = dropped * frameBytes;
            int fromQueue = Math.min(size, discard);
            head = (head + fromQueue) % data.length;
            size -= fromQueue;
            offset += discard - fromQueue;
            length -= discard - fromQueue;
        }
        int tail = (head + size) % data.length;
        int first = Math.min(length, data.length - tail);
        System.arraycopy(source, offset, data, tail, first);
        if (length > first) System.arraycopy(source, offset + first, data, 0, length - first);
        size += length;
        if (size >= frameBytes) notifyAll();
        return dropped;
    }

    synchronized int frames() { return size / frameBytes; }

    /** Wait only while new samples arrive. A short track still plays out and close can interrupt. */
    synchronized void awaitReserve(int frames, int quietMs) throws InterruptedException {
        long deadline = System.nanoTime() + 1_000_000_000L;
        while (size / frameBytes < frames && System.nanoTime() < deadline) {
            int before = size;
            wait(quietMs);
            if (size == before) return;
        }
    }

    /** Return complete frames only. A timeout lets the player finish a short sound. */
    synchronized int read(byte[] out, int timeoutMs) throws InterruptedException {
        if (size < frameBytes && timeoutMs > 0) wait(timeoutMs);
        int length = Math.min(size, out.length);
        length -= length % frameBytes;
        int first = Math.min(length, data.length - head);
        System.arraycopy(data, head, out, 0, first);
        if (length > first) System.arraycopy(data, 0, out, first, length - first);
        head = (head + length) % data.length;
        size -= length;
        return length;
    }
}
