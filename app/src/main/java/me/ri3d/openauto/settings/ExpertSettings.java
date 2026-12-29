package me.ri3d.openauto.settings;

import android.content.SharedPreferences;

import java.util.Arrays;
import java.util.Collections;
import java.util.List;

/** Keep recovery available even when the expert controls are locked. */
public final class ExpertSettings {
    private ExpertSettings() {}

    static final List<String> OVERRIDE_KEYS = Collections.unmodifiableList(Arrays.asList(
            Prefs.VIDEO_OUT, Prefs.DECODER, Prefs.HEVC, Prefs.YOUTUBE,
            Prefs.AAC, Prefs.MUSIC_STREAM, Prefs.VOICE_STREAM, Prefs.ALERT_STREAM, Prefs.AUDIO_FOCUS,
            Prefs.INPUT_SOURCE, Prefs.ECHO, Prefs.NOISE, Prefs.GAIN,
            Prefs.DIRECT, Prefs.PREFER_5));

    public static boolean acceptsCode(String value) {
        return "1001".equals(value);
    }

    public static boolean hasOverrides(Prefs prefs) {
        for (String key : OVERRIDE_KEYS) {
            if (prefs.raw().contains(key)) return true;
        }
        return false;
    }

    public static void restoreDefaults(Prefs prefs) {
        SharedPreferences.Editor change = prefs.raw().edit();
        for (String key : OVERRIDE_KEYS) change.remove(key);
        change.apply();
    }
}
