package me.ri3d.openauto.diag;

import org.junit.Test;
import java.io.File;
import java.io.FileInputStream;
import java.util.List;
import static org.junit.Assert.*;

public class VideoTrialTest {
    @Test public void recommendationNeedsRealThroughputAndRespectsTheScreen() {
        assertEquals(720, VideoTrial.recommend(1280, 720, new int[]{64, 42, 33}));
        assertEquals(480, VideoTrial.recommend(1920, 720, new int[]{53, 19, 0}));
        assertEquals(1080, VideoTrial.recommend(1920, 1080, new int[]{81, 60, 42}));
        assertEquals(0, VideoTrial.recommend(1280, 720, new int[]{18, 12, 0}));
    }

    @Test public void sixtyFpsNeedsADecoderThatKeepsUp() {
        assertEquals(30, VideoTrial.fps(30));
        assertEquals(30, VideoTrial.fps(48));
        assertEquals(60, VideoTrial.fps(56));
        assertEquals(60, VideoTrial.fps(72));
    }

    @Test public void testClipsHaveAKeyframeAndCompleteRuns() throws Exception {
        for (int height : new int[]{480, 720, 1080}) {
            File f = new File("src/main/assets/trial/" + height + ".h264");
            assertTrue(f.getPath(), f.isFile());
            try (FileInputStream in = new FileInputStream(f)) {
                List<byte[]> units = VideoTrial.units(in);
                assertEquals(24, units.size());
                assertTrue(me.ri3d.openauto.aa.H264.isKeyframe(units.get(0), 0, units.get(0).length));
                for (byte[] unit : units) assertTrue(unit.length > 10 && unit.length <= 65536);
            }
        }
    }
}
