package me.ri3d.openauto.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class SkinTest {
    @Test public void themeWinsOverNightMode() {
        assertEquals("day", Skin.mode("light", "night"));
        assertEquals("night", Skin.mode("dark", "day"));
        for (String night : new String[]{"day", "night", "auto", "sunset", "system", "sensor"}) assertEquals(night, Skin.mode("auto", night));
    }

    @Test public void fixedThemesIgnoreTheTime() {
        for (int hour = 0; hour < 24; hour++) {
            assertSame(Skin.DAY, Skin.pick(Skin.mode("light", "auto"), false, hour));
            assertSame(Skin.NIGHT, Skin.pick(Skin.mode("dark", "auto"), true, hour));
        }
    }

    @Test public void autoFollowsTheDay() {
        assertSame(Skin.NIGHT, Skin.pick("auto", true, 6));
        assertSame(Skin.DAWN, Skin.pick("auto", false, 7));
        assertSame(Skin.DAY, Skin.pick("auto", false, 9));
        assertSame(Skin.DUSK, Skin.pick("auto", false, 18));
        assertSame(Skin.NIGHT, Skin.pick("auto", true, 20));
    }

    @Test public void aLateSunsetStaysInTheEveningColours() {
        assertSame(Skin.DUSK, Skin.pick("sunset", false, 21));
        assertSame(Skin.DAWN, Skin.pick("sunset", false, 5));
        assertSame(Skin.DAY, Skin.pick("system", false, 23)); // the radio says "light"
    }
}
