package me.ri3d.openauto.settings;

import org.junit.Test;
import static org.junit.Assert.*;

public class DisplayOptionsTest {
    @Test public void pipBoundsSuitPortraitAndPanoramicRadios() {
        assertEquals(2.35f, DisplayOptions.pipRatio(3840, 720), .001f);
        assertEquals(1.778f, DisplayOptions.pipRatio(1280, 720), .001f);
        assertEquals(.43f, DisplayOptions.pipRatio(320, 960), .001f);
        assertTrue(DisplayOptions.pipRatio(0, 0) > 1);
    }
    @Test public void dragStaysOnScreenEvenAfterRotation() {
        assertEquals(0, DisplayOptions.position(-12, 340, 60));
        assertEquals(280, DisplayOptions.position(900, 340, 60));
        assertEquals(0, DisplayOptions.position(2, 40, 60));
        assertEquals(72, DisplayOptions.position(72, 340, 60));
    }
}
