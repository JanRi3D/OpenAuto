package me.ri3d.openauto.settings;

import static android.content.res.Configuration.*;
import org.junit.Test;
import static org.junit.Assert.*;

public class NightModeTest {
    @Test public void followSystemSeparatesTheNightBitsFromTheVehicleType() {
        assertTrue(NightMode.active("system", 12, UI_MODE_TYPE_CAR | UI_MODE_NIGHT_YES));
        assertFalse(NightMode.active("system", 23, UI_MODE_TYPE_CAR | UI_MODE_NIGHT_NO));
        assertTrue(NightMode.active("system", 23, UI_MODE_NIGHT_UNDEFINED));
        assertFalse(NightMode.active("system", 8, UI_MODE_NIGHT_UNDEFINED));
    }

    @Test public void explicitAndClockChoicesIgnoreSystemTheme() {
        assertTrue(NightMode.active("night", 12, UI_MODE_NIGHT_NO));
        assertFalse(NightMode.active("day", 22, UI_MODE_NIGHT_YES));
        assertTrue(NightMode.active("auto", 6, UI_MODE_NIGHT_NO));
        assertFalse(NightMode.active("auto", 7, UI_MODE_NIGHT_YES));
        assertFalse(NightMode.active("auto", 19, UI_MODE_NIGHT_YES));
        assertTrue(NightMode.active("auto", 20, UI_MODE_NIGHT_NO));
    }
}
