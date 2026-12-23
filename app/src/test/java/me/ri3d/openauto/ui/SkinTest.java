package me.ri3d.openauto.ui;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertSame;

import org.junit.Test;

public class SkinTest {
    @Test public void themeWinsOverNightMode() {
        assertEquals("day", Skin.mode("light", "night"));
        assertEquals("night", Skin.mode("dark", "day"));
        for (String night : new String[]{"day", "night", "auto", "system"}) assertEquals(night, Skin.mode("auto", night));
    }

    @Test public void fixedThemesIgnoreTheTime() {
        for (int hour = 0; hour < 24; hour++) {
            assertSame(Skin.DAY, Skin.pick(Skin.mode("light", "auto"), hour, 0));
            assertSame(Skin.NIGHT, Skin.pick(Skin.mode("dark", "auto"), hour, 0));
        }
    }

    @Test public void autoFollowsTheDay() {
        assertSame(Skin.NIGHT, Skin.pick("auto", 6, 0));
        assertSame(Skin.DAWN, Skin.pick("auto", 7, 0));
        assertSame(Skin.DAY, Skin.pick("auto", 9, 0));
        assertSame(Skin.DUSK, Skin.pick("auto", 18, 0));
        assertSame(Skin.NIGHT, Skin.pick("auto", 20, 0));
    }
}
