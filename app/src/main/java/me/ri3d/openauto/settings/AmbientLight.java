package me.ri3d.openauto.settings;

import android.content.Context;
import android.hardware.Sensor;
import android.hardware.SensorEvent;
import android.hardware.SensorEventListener;
import android.hardware.SensorManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;

/** The light around the radio. Listens from the first question until {@link #stop}. */
public final class AmbientLight implements SensorEventListener {
    private static AmbientLight active;
    private final Level level = new Level();
    private final SensorManager manager;

    private AmbientLight(SensorManager manager) { this.manager = manager; }

    private static SensorManager manager(Context context) {
        try {
            return (SensorManager) context.getApplicationContext().getSystemService(Context.SENSOR_SERVICE);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    public static boolean supported(Context context) {
        SensorManager manager = manager(context);
        return manager != null && manager.getDefaultSensor(Sensor.TYPE_LIGHT) != null;
    }

    /** Null until the sensor has reported something. */
    static synchronized Boolean dark(Context context) {
        if (active == null) {
            SensorManager manager = manager(context);
            Sensor sensor = manager == null ? null : manager.getDefaultSensor(Sensor.TYPE_LIGHT);
            if (sensor == null) return null;
            active = new AmbientLight(manager);
            manager.registerListener(active, sensor, SensorManager.SENSOR_DELAY_NORMAL, new Handler(Looper.getMainLooper()));
        }
        return active.level.dark(SystemClock.elapsedRealtime());
    }

    public static synchronized void stop() {
        if (active != null) active.manager.unregisterListener(active);
        active = null;
    }

    @Override public void onSensorChanged(SensorEvent event) { level.read(event.values[0], SystemClock.elapsedRealtime()); }
    @Override public void onAccuracyChanged(Sensor sensor, int accuracy) { }

    /**
     * Street lamps, bridges and headlights must not flip the colours: dark and light have limits of their
     * own, and a change has to last. The sensor is silent while the light stays the same, so the time is
     * checked when somebody asks.
     */
    static final class Level {
        private static final float DARK_BELOW = 20, LIGHT_ABOVE = 80; // lux
        private static final int LASTING_MS = 5000;
        private Boolean dark;
        private long changing = -1;

        synchronized void read(float lux, long now) {
            if (dark == null) {
                dark = lux < DARK_BELOW;
                return;
            }
            dark(now); // a change that was due before this reading
            boolean other = dark ? lux > LIGHT_ABOVE : lux < DARK_BELOW;
            if (!other) changing = -1;
            else if (changing < 0) changing = now;
        }

        synchronized Boolean dark(long now) {
            if (changing >= 0 && now - changing >= LASTING_MS) {
                dark = !dark;
                changing = -1;
            }
            return dark;
        }
    }
}
