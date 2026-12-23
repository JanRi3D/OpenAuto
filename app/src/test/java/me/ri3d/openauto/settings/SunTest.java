package me.ri3d.openauto.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Calendar;
import java.util.TimeZone;

/** Against published times of sunrise and sunset. */
public class SunTest {
    private static final long MARGIN = 6 * 60000;

    private static long utc(int year, int month, int day, int hour, int minute) {
        Calendar c = Calendar.getInstance(TimeZone.getTimeZone("UTC"));
        c.clear();
        c.set(year, month - 1, day, hour, minute);
        return c.getTimeInMillis();
    }

    private static void sets(long at, double lat, double lon) {
        assertFalse(Sun.down(at - MARGIN, lat, lon));
        assertTrue(Sun.down(at + MARGIN, lat, lon));
    }

    private static void rises(long at, double lat, double lon) {
        assertTrue(Sun.down(at - MARGIN, lat, lon));
        assertFalse(Sun.down(at + MARGIN, lat, lon));
    }

    @Test public void berlinInSummerAndWinter() {
        rises(utc(2026, 6, 21, 2, 43), 52.5, 13.4);
        sets(utc(2026, 6, 21, 19, 33), 52.5, 13.4);
        rises(utc(2026, 12, 21, 7, 15), 52.5, 13.4);
        sets(utc(2026, 12, 21, 14, 54), 52.5, 13.4);
    }

    @Test public void otherHemispheres() {
        sets(utc(2026, 12, 21, 9, 5), -33.9, 151.2);   // Sydney
        sets(utc(2026, 3, 20, 23, 8), 40.7, -74.0);    // New York
    }

    @Test public void daysWithoutSunsetOrSunrise() {
        for (int hour = 0; hour < 24; hour++) { // Tromsø
            assertFalse(Sun.down(utc(2026, 6, 21, hour, 0), 69.6, 18.9));
            assertTrue(Sun.down(utc(2026, 12, 21, hour, 0), 69.6, 18.9));
        }
    }

    @Test public void overheadAtTheEquatorAtTheEquinox() {
        assertEquals(90, Sun.height(utc(2026, 3, 20, 12, 7), 0, 0), 1);
    }
}
