package me.ri3d.openauto.media;

import org.junit.Test;
import static org.junit.Assert.*;

public class DecoderProgressTest {
    @Test public void busyDecoderWithoutOutputTriggersARestart() {
        DecoderProgress d = new DecoderProgress();
        for (int i = 0; i < 2500; i += 100) assertFalse(d.stalled(i, 100));
        assertTrue(d.stalled(2500, 100));
    }

    @Test public void idleScreenAndSlowFramesDoNotCauseRestarts() {
        DecoderProgress d = new DecoderProgress();
        for (int i = 0; i < 10000; i += 100) assertFalse(d.stalled(i, i / 2000));
        for (int i = 10000; i < 30000; i += 2000) assertFalse(d.stalled(i, 5));
        assertFalse(d.stalled(30000, 5));
    }

    @Test public void repeatedFailuresStopAfterTwoRestartsUntilVideoRecovers() {
        DecoderProgress d = new DecoderProgress();
        int retries = 0;
        for (int i = 0; i < 20000; i += 50) if (d.stalled(i, 0)) retries++;
        assertEquals(2, retries);
        for (int i = 0; i < 180; i++) assertFalse(d.stalled(20000 + i * 33, i + 1));
        for (int i = 26000; i < 30000; i += 50) if (d.stalled(i, 180)) retries++;
        assertEquals(3, retries);
    }
}
