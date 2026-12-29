package me.ri3d.openauto.media;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.List;

import static org.junit.Assert.*;

public class DueFramesTest {
    private static final long REFRESH = 16_666_667L;
    private final DueFrames frames = new DueFrames();
    private final List<Integer> shown = new ArrayList<>(), skipped = new ArrayList<>();

    private boolean refresh(double number) {
        return frames.refresh((long) (number * REFRESH), (index, show) -> (show ? shown : skipped).add(index));
    }

    @Test public void framesThatArriveTogetherGetARefreshEach() {
        for (int i = 0; i < 3; i++) frames.add(i, (long) (i * .3 * REFRESH));
        assertTrue(refresh(1));
        assertEquals(Arrays.asList(0), shown);
        assertTrue(refresh(2));
        assertFalse("the clock can rest", refresh(3));
        assertEquals(Arrays.asList(0, 1, 2), shown);
        assertTrue(skipped.isEmpty());
        assertFalse(refresh(4));
    }

    @Test public void aFrameWaitsForItsTime() {
        frames.add(7, 3 * REFRESH);
        assertTrue(refresh(1));
        assertTrue(refresh(2));
        assertTrue(shown.isEmpty());
        assertFalse(refresh(3));
        assertEquals(Arrays.asList(7), shown);
    }

    @Test public void afterAStallOldFramesMakeWayForTheNewest() {
        for (int i = 0; i < 12; i++) frames.add(i, i * REFRESH);
        assertTrue(refresh(12));
        assertEquals("less than three refreshes behind the phone", Arrays.asList(9), shown);
        assertEquals(9, skipped.size());
        assertTrue(refresh(13));
        assertFalse(refresh(14));
        assertEquals(Arrays.asList(9, 10, 11), shown);
    }

    @Test public void oneLateFrameIsStillShown() {
        frames.add(1, 0);
        assertFalse(refresh(60));
        assertEquals(Arrays.asList(1), shown);
        assertTrue(skipped.isEmpty());
    }
}
