package me.ri3d.openauto.settings;

import android.content.Context;
import android.content.res.Configuration;

import java.util.Calendar;

/** Phone colour scheme. Radios without a theme signal, light sensor or position can still use the clock. */
public final class NightMode {
    public static final String DAY = "day", NIGHT = "night", CLOCK = "auto", SYSTEM = "system", SUNSET = "sunset", SENSOR = "sensor";
    public static final int DARK_FROM = 20, LIGHT_FROM = 7;

    private NightMode() {}

    public static boolean now(Context context) { return now(context, new Prefs(context).night()); }

    public static boolean now(Context context, String mode) {
        Prefs prefs = new Prefs(context);
        Boolean dark = null;
        if (SUNSET.equals(mode)) {
            double[] place = Place.read(prefs.place());
            if (place != null) dark = Sun.down(System.currentTimeMillis(), place[0], place[1]);
        } else if (SENSOR.equals(mode)) {
            dark = AmbientLight.dark(context);
        }
        return active(mode, Calendar.getInstance().get(Calendar.HOUR_OF_DAY), prefs.darkFrom(), prefs.lightFrom(),
                context.getResources().getConfiguration().uiMode, dark);
    }

    /** {@code dark} is what the sun or the sensor says, or null while that is unknown. */
    static boolean active(String mode, int hour, int from, int to, int uiMode, Boolean dark) {
        if (DAY.equals(mode)) return false;
        if (NIGHT.equals(mode)) return true;
        if (SYSTEM.equals(mode)) {
            int signal = uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (signal == Configuration.UI_MODE_NIGHT_YES) return true;
            if (signal == Configuration.UI_MODE_NIGHT_NO) return false;
        }
        if ((SUNSET.equals(mode) || SENSOR.equals(mode)) && dark != null) return dark;
        return from <= to ? hour >= from && hour < to : hour >= from || hour < to;
    }
}
