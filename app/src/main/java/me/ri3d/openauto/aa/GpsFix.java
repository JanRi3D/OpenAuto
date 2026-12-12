package me.ri3d.openauto.aa;

import me.ri3d.openauto.proto.ProtoWriter;

/** A single recent GPS observation. No Android dependencies, retention or logging. */
public final class GpsFix {
    private final long timeMs;
    private final double lat, lon, accuracy, altitude, speed, bearing;

    private GpsFix(long timeMs, double lat, double lon, double accuracy, double altitude, double speed, double bearing) {
        this.timeMs = timeMs;
        this.lat = lat;
        this.lon = lon;
        this.accuracy = accuracy;
        this.altitude = altitude;
        this.speed = speed;
        this.bearing = bearing;
    }

    /** Input units are degrees, metres, and metres per second. Missing measurements use NaN. */
    public static GpsFix create(long timeMs, long ageMs, double lat, double lon, double accuracy,
                                double altitude, double speed, double bearing) {
        if (timeMs <= 0 || ageMs < -2000 || ageMs > 10000) return null;
        // The protocol expects an accuracy value. Some Android 4.x providers omit it.
        if (Double.isNaN(accuracy)) accuracy = 100;
        if (!(Math.abs(lat) <= 90 && Math.abs(lon) <= 180 && accuracy >= 0 && accuracy <= 100)) return null;
        return new GpsFix(timeMs, lat, lon, accuracy, altitude, speed, bearing);
    }

    ProtoWriter encode() {
        ProtoWriter fix = new ProtoWriter().uint(1, timeMs)
                .int32(2, (int) Math.round(lat * 1e7)).int32(3, (int) Math.round(lon * 1e7))
                .uint(4, Math.round(accuracy * 1000));
        if (Math.abs(altitude) <= Integer.MAX_VALUE / 100.0) fix.int32(5, (int) Math.round(altitude * 100));
        if (speed >= 0 && speed <= Integer.MAX_VALUE / 1000.0) fix.int32(6, (int) Math.round(speed * 1000));
        if (bearing >= 0 && bearing < 360) fix.int32(7, (int) Math.round(bearing * 1e6));
        return fix;
    }
}
