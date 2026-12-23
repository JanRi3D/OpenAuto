package me.ri3d.openauto.settings;

import static java.lang.Math.asin;
import static java.lang.Math.atan2;
import static java.lang.Math.cos;
import static java.lang.Math.sin;
import static java.lang.Math.toDegrees;
import static java.lang.Math.toRadians;

/**
 * Where the sun stands, after the Astronomical Almanac's low precision formula (0.01° until 2050). Asking
 * for the height now, rather than for the times of sunrise and sunset, needs no time zone and also holds
 * where the sun does not set at all.
 */
final class Sun {
    private static final long NOON_2000 = 946728000000L; // 1 January 2000, 12:00 UTC
    /** The upper edge touches the horizon: half the sun's width plus refraction. */
    private static final double HORIZON = -0.833;

    private Sun() {}

    static boolean down(long utcMs, double latitude, double longitude) {
        return height(utcMs, latitude, longitude) < HORIZON;
    }

    /** Degrees above the horizon, negative below it. */
    static double height(long utcMs, double latitude, double longitude) {
        double days = (utcMs - NOON_2000) / 86400000.0;
        double anomaly = toRadians(357.528 + 0.9856003 * days);
        double path = toRadians(280.460 + 0.9856474 * days + 1.915 * sin(anomaly) + 0.020 * sin(2 * anomaly));
        double tilt = toRadians(23.439 - 0.0000004 * days);
        double ascension = atan2(cos(tilt) * sin(path), cos(path));
        double declination = asin(sin(tilt) * sin(path));
        double siderealDegrees = 280.46062 + 360.98564737 * days + longitude;
        double hourAngle = toRadians(siderealDegrees) - ascension;
        double lat = toRadians(latitude);
        return toDegrees(asin(sin(lat) * sin(declination) + cos(lat) * cos(declination) * cos(hourAngle)));
    }
}
