package me.ri3d.openauto.input;

import org.junit.Test;

import static me.ri3d.openauto.aa.Wire.*;
import static org.junit.Assert.*;

public class TrackButtonsTest {
    private final TrackButtons buttons = new TrackButtons();

    @Test public void vendorOrdinalsAreNotAndroidKeysOrRawMcuBytes() {
        assertEquals(BTN_NEXT, buttons.adayo(22, 1, 0));
        assertEquals(BTN_PREV, buttons.adayo(23, 1, 10));
        for (int other : new int[]{-1, 0, 7, 8, 20, 21, 87, 88, 133}) {
            assertEquals(0, buttons.adayo(other, 1, 20));
            assertEquals(0, buttons.adayo(other, 2, 30));
        }
    }

    @Test public void oneClickPerPressEvenWithRepeatAndLongStates() {
        assertEquals(0, buttons.adayo(22, 0, 0));
        assertEquals(0, buttons.adayo(22, 99, 0));
        assertEquals(BTN_NEXT, buttons.adayo(22, 1, 10));
        assertEquals(0, buttons.adayo(22, 1, 50));
        assertEquals(0, buttons.adayo(22, 3, 500));
        assertEquals(0, buttons.adayo(22, 4, 850));
        assertEquals(BTN_NEXT, buttons.adayo(22, 1, 900));
        assertEquals(0, buttons.adayo(22, 2, 930));
        assertEquals(BTN_NEXT, buttons.adayo(22, 1, 980));
        assertEquals(0, buttons.adayo(22, 2, 1020));
    }

    @Test public void acceptsShortReleaseOnlyAndRecoversFromAMissingRelease() {
        assertEquals(0, buttons.adayo(23, 4, 0));
        assertEquals(BTN_PREV, buttons.adayo(23, 2, 500));
        assertEquals(BTN_PREV, buttons.adayo(23, 1, 900));
        assertEquals(BTN_PREV, buttons.adayo(23, 1, 3900));
        assertEquals(0, buttons.adayo(23, 2, 4000));
    }

    @Test public void ignoresEchoesInEitherOrderWithoutBlockingOtherDirectionOrDoubleTaps() {
        assertTrue(buttons.accept(BTN_NEXT, true, 0));
        assertFalse(buttons.accept(BTN_NEXT, false, 40));
        assertTrue(buttons.accept(BTN_PREV, false, 45));
        assertFalse(buttons.accept(BTN_PREV, true, 50));
        assertTrue(buttons.accept(BTN_NEXT, true, 100));
        assertFalse(buttons.accept(BTN_NEXT, false, 120));
        assertTrue(buttons.accept(BTN_NEXT, false, 700));
        assertTrue(buttons.accept(BTN_NEXT, false, 720));
        assertTrue(buttons.accept(BTN_BACK, true, 730));
        assertTrue(buttons.accept(BTN_BACK, false, 740));
    }
}
