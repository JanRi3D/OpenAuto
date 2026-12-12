package me.ri3d.openauto.media;

import org.junit.Test;
import static org.junit.Assert.*;

public class PlayoutTest {
    @Test public void largePacketsCoverHalfSecondGapPlusOnePacket() {
        Playout p = new Playout();
        p.packetSize(1024, 48000);
        assertEquals(500, p.targetMs());
        p.packetSize(2048, 48000);
        assertTrue(p.targetMs() >= 543);
        for (int i = 0; i < 320; i++) {
            p.packetSize(2048, 48000);
            p.arrival(1000L + i * 43);
        }
        assertTrue("stable sessions should still shed excess latency", p.targetMs() < 543);
    }

    @Test public void legacyMixerHasOneExtraBufferAtStartupAndStillSettles() {
        Playout p = new Playout();
        p.legacyMixer(48000, 2229);
        assertEquals(547, p.targetMs());
        p.legacyMixer(48000, 2229);
        assertEquals(547, p.targetMs());
        for (int i = 0; i < 1000; i++) p.arrival(1000L + i * 21);
        assertTrue(p.targetMs() < 500);
        p.legacyMixer(48000, 19200);
        assertEquals(600, p.targetMs());
    }

    @Test public void reserveCountsHardwareFramesAlreadyQueuedInsteadOfAssumingFullTrack() {
        Playout p = new Playout();
        // 500 ms of usable music above the driver's 46 ms low-water area at 48 kHz.
        assertEquals(24000, p.reserve(48000, 2205, 2205));
        assertEquals(15360, p.reserve(48000, 10845, 2205));
        assertEquals(0, p.reserve(48000, 30000, 2205));
    }

    @Test public void stableMusicShrinksReserveAndAGapRebuildsIt() {
        Playout p = new Playout();
        int initial = p.targetMs();
        for (int i = 0; i < 2000; i++) p.arrival(1000 + i * 20L);
        assertTrue(p.targetMs() < initial);
        assertTrue(p.targetMs() >= 240);
        p.arrival(41400);
        assertTrue(p.targetMs() >= 500);
        p.underrun();
        assertTrue(p.targetMs() > 500);
        for (int i = 0; i < 100; i++) p.underrun();
        assertTrue(p.targetMs() <= 800);
    }

    @Test public void rateFollowsLongTermDepthWithASmallLimit() {
        Playout p = new Playout();
        assertEquals(48000, p.rate(48000, 500));
        assertEquals(48000, p.rate(48000, 530));
        int low = p.rate(48000, 70);
        int high = p.rate(48000, 1100);
        assertTrue(low < 48000 && low >= 47760);
        assertTrue(high > 48000 && high <= 48240);
    }

    @Test public void silenceBetweenTracksDoesNotCountAsJitter() {
        Playout p = new Playout();
        p.arrival(10);
        p.arrival(11000);
        assertEquals(500, p.targetMs());
    }
}
