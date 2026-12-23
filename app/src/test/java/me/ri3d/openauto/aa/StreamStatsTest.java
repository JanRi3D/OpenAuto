package me.ri3d.openauto.aa;

import org.junit.Test;
import static org.junit.Assert.*;

public class StreamStatsTest {
    @Test public void aControlPingDoesNotHideMediaGaps() {
        StreamStats m = new StreamStats();
        m.receive(Wire.CH_VIDEO, 100000, 10);
        m.receive(Wire.CH_MEDIA_AUDIO, 50000, 20);
        m.receive(Wire.CH_CONTROL, 12, 160);
        m.receive(Wire.CH_VIDEO, 250000, 300);
        m.receive(Wire.CH_MEDIA_AUDIO, 100000, 340);
        assertEquals(290, m.video.maxGapMs);
        assertEquals(320, m.audio.maxGapMs);
        assertEquals(500000, m.bytes());
        m.audio.pause();
        m.receive(Wire.CH_MEDIA_AUDIO, 1, 15000);
        assertEquals(320, m.audio.maxGapMs);
    }

    @Test public void onlyAnOutstandingWriteCanTimeOut() {
        StreamStats m = new StreamStats();
        assertFalse(m.stuck(90000));
        m.beginWrite(10000);
        assertFalse(m.stuck(10100));
        assertTrue(m.stuck(20000));
        m.endWrite(20000);
        assertFalse(m.stuck(60000));
        assertEquals(10000, m.maxWriteMs);
    }

    @Test public void ratesArePerIntervalAndResetAcrossSessions() {
        StreamStats.Meter meter = new StreamStats.Meter();
        assertFalse(meter.sample(10, 4, 800));
        assertTrue(meter.sample(1010, 34, 1000800));
        assertEquals("30.0", meter.fps());
        assertTrue(meter.sample(1510, 49, 1500800));
        assertEquals("8.0", meter.rate());
        assertTrue(meter.sample(2010, 49, 1500800));
        assertEquals("0.0", meter.fps());
    }
}
