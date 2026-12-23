package me.ri3d.openauto.settings;

import static android.content.res.Configuration.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class NightModeTest {
    private static boolean active(String mode, int hour, int uiMode) { return NightMode.active(mode, hour, 20, 7, uiMode, null); }

    @Test public void followSystemSeparatesTheNightBitsFromTheVehicleType() {
        assertTrue(active("system", 12, UI_MODE_TYPE_CAR | UI_MODE_NIGHT_YES));
        assertFalse(active("system", 23, UI_MODE_TYPE_CAR | UI_MODE_NIGHT_NO));
        assertTrue(active("system", 23, UI_MODE_NIGHT_UNDEFINED));
        assertFalse(active("system", 8, UI_MODE_NIGHT_UNDEFINED));
    }

    @Test public void explicitAndClockChoicesIgnoreSystemTheme() {
        assertTrue(active("night", 12, UI_MODE_NIGHT_NO));
        assertFalse(active("day", 22, UI_MODE_NIGHT_YES));
        assertTrue(active("auto", 6, UI_MODE_NIGHT_NO));
        assertFalse(active("auto", 7, UI_MODE_NIGHT_YES));
        assertFalse(active("auto", 19, UI_MODE_NIGHT_YES));
        assertTrue(active("auto", 20, UI_MODE_NIGHT_NO));
    }

    @Test public void clockHoursCanBeMovedAndNeedNotCrossMidnight() {
        assertFalse(NightMode.active("auto", 21, 22, 5, 0, null));
        assertTrue(NightMode.active("auto", 22, 22, 5, 0, null));
        assertTrue(NightMode.active("auto", 4, 22, 5, 0, null));
        assertFalse(NightMode.active("auto", 5, 22, 5, 0, null));
        assertTrue(NightMode.active("auto", 1, 0, 6, 0, null));
        assertFalse(NightMode.active("auto", 23, 0, 6, 0, null));
        for (int hour = 0; hour < 24; hour++) assertFalse(NightMode.active("auto", hour, 8, 8, 0, null)); // no night at all
    }

    @Test public void sunAndSensorDecideOnceTheyKnowAndLeaveOtherChoicesAlone() {
        for (String mode : new String[]{"sunset", "sensor"}) {
            assertTrue(NightMode.active(mode, 12, 20, 7, UI_MODE_NIGHT_NO, true));
            assertFalse(NightMode.active(mode, 23, 20, 7, UI_MODE_NIGHT_YES, false));
            assertTrue(NightMode.active(mode, 23, 20, 7, UI_MODE_NIGHT_NO, null));
            assertFalse(NightMode.active(mode, 12, 20, 7, UI_MODE_NIGHT_YES, null));
        }
        assertFalse(NightMode.active("day", 23, 20, 7, 0, true));
        assertFalse(NightMode.active("auto", 12, 20, 7, 0, true));
    }

    @Test public void onlyARoughPlaceIsSavedAndDamagedOnesAreIgnored() {
        assertEquals("52.5,13.4", Place.write(52.51627, 13.37770));
        assertArrayEquals(new double[]{-33.9, 151.2}, Place.read("-33.9,151.2"), 0);
        for (String bad : new String[]{null, "", "52.5", "a,b", "95.0,10.0", "10.0,181.0", "1,2,3", "NaN,1"}) assertNull(bad, Place.read(bad));
    }
}
