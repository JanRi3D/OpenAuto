package me.ri3d.openauto.media;

import org.junit.Test;

import java.util.Arrays;
import java.util.Random;

import static org.junit.Assert.*;

public class PcmBufferTest {
    @Test(timeout = 2000) public void prefillDoesNotLoseSamplesOrHangOnAShortClip() throws Exception {
        PcmBuffer q = new PcmBuffer(1000, 4);
        q.write(new byte[64], 0, 64);
        q.awaitReserve(800, 30);
        assertEquals(16, q.frames());
        assertEquals(64, q.read(new byte[80], 0));
    }

    @Test public void delayedHalfSecondSurvivesAnyPacketSize() throws Exception {
        byte[] source = new byte[48000 * 4 / 2];
        new Random(11).nextBytes(source);
        for (int packet : new int[]{512, 2048, 3840, 8192, 16384, 4095}) {
            PcmBuffer buffer = new PcmBuffer(24000, 4);
            for (int i = 0; i < source.length; i += packet) {
                assertEquals(0, buffer.write(source, i, Math.min(packet, source.length - i)));
            }
            byte[] actual = new byte[source.length];
            byte[] block = new byte[8192];
            int total = 0, count;
            while ((count = buffer.read(block, 0)) > 0) {
                System.arraycopy(block, 0, actual, total, count);
                total += count;
            }
            assertEquals(source.length, total);
            assertArrayEquals(source, actual);
        }
    }

    @Test public void wrapsAndDropsOnlyWholeOldFrames() throws Exception {
        PcmBuffer q = new PcmBuffer(3, 4);
        byte[] source = sequence(24);
        assertEquals(0, q.write(source, 0, 10));
        assertEquals(4, q.read(new byte[6], 0));
        assertEquals(1, q.write(source, 10, 10));
        byte[] out = new byte[12];
        assertEquals(12, q.read(out, 0));
        assertArrayEquals(Arrays.copyOfRange(source, 8, 20), out);
        assertEquals(0, q.read(out, 0));
    }

    @Test public void oversizedPacketKeepsNewestAudioAndPreservesSplitFrame() throws Exception {
        PcmBuffer q = new PcmBuffer(3, 4);
        byte[] source = sequence(24);
        assertEquals(0, q.write(source, 0, 2));
        assertEquals(0, q.read(new byte[12], 0));
        assertEquals(3, q.write(source, 2, 19));
        assertEquals(0, q.write(source, 21, 3));
        byte[] out = new byte[12];
        assertEquals(12, q.read(out, 0));
        assertArrayEquals(Arrays.copyOfRange(source, 12, 24), out);
    }

    @Test public void shortMonoPromptDoesNotWaitForFullBuffer() throws Exception {
        PcmBuffer q = new PcmBuffer(8000, 2);
        byte[] prompt = sequence(640);
        q.write(prompt, 0, prompt.length);
        byte[] out = new byte[8192];
        assertEquals(prompt.length, q.read(out, 0));
        assertArrayEquals(prompt, Arrays.copyOf(out, prompt.length));
    }

    private static byte[] sequence(int length) {
        byte[] data = new byte[length];
        for (int i = 0; i < length; i++) data[i] = (byte) i;
        return data;
    }
}
