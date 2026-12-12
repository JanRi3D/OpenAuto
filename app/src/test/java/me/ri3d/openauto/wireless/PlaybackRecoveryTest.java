package me.ri3d.openauto.wireless;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackRecoveryTest {
    @Test public void retriesIncludeFailedRedialsAndStopAfterTheBudget() {
        PlaybackRecovery r = new PlaybackRecovery();
        assertEquals(-1, r.retry(false));
        assertEquals(2000, r.retry(true));
        assertEquals(4000, r.retry(false));
        assertEquals(6000, r.retry(false));
        assertEquals(-1, r.retry(false));
        r.reset();
        assertEquals(-1, r.retry(false));
    }

    @Test public void resumeOnlyOnceForTheSamePhoneAfterAShortDrop() {
        PlaybackRecovery r = new PlaybackRecovery();
        r.remember("A", 5000, 4750);
        assertTrue(r.take("A", 12000));
        assertFalse(r.take("A", 12001));
        r.remember("A", 5000, 4750);
        assertFalse(r.take("B", 6000));
        assertFalse(r.take("A", 6000));
        r.remember("A", 5000, 4750);
        assertFalse(r.take("A", 66000));
    }

    @Test public void pausedOrStoppedMusicIsLeftAlone() {
        PlaybackRecovery r = new PlaybackRecovery();
        r.remember("A", 9500, 5000);
        assertFalse(r.take("A", 10000));
        r.remember("A", 10000, 9999);
        r.reset();
        assertFalse(r.take("A", 12000));
        r.remember("", 10000, 9900);
        assertFalse(r.take("", 12000));
    }
}
