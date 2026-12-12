package me.ri3d.openauto.wireless;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlaybackProfileTest {
    @Test public void narrowLinksLimitOnlyHighSettings() {
        PlaybackProfile p = new PlaybackProfile(1080, 60, 2437, -62, true, false);
        assertEquals(720, p.height);
        assertEquals(30, p.fps);
        assertTrue(p.compress);
        assertEquals(480, new PlaybackProfile(480, 30, 2412, -60, true, false).height);
        assertTrue(new PlaybackProfile(1080, 60, 5220, -82, true, false).compress);
    }

    @Test public void goodOrUnknownWifiAndManualOverridesKeepQuality() {
        for (int mhz : new int[]{0, 5180, 5955}) {
            PlaybackProfile p = new PlaybackProfile(1080, 60, mhz, -127, true, false);
            assertEquals(1080, p.height);
            assertEquals(60, p.fps);
            assertFalse(p.compress);
        }
        assertEquals(1080, new PlaybackProfile(1080, 60, 2462, -89, false, true).height);
    }

    @Test public void repeatedStallsBackOffOneStepEvenAt720p30() {
        assertEquals(480, new PlaybackProfile(720, 30, 5180, -65, true, true).height);
        assertEquals(720, new PlaybackProfile(1080, 60, 5180, -65, true, true).height);
        assertFalse(PlaybackProfile.troubled(1, 0, 0));
        assertTrue(PlaybackProfile.troubled(2, 0, 0));
        assertTrue(PlaybackProfile.troubled(0, 2, 0));
        assertTrue(PlaybackProfile.troubled(0, 0, 3));
    }
}
