package me.ri3d.openauto.settings;

import android.content.res.Configuration;

/** Phone colour scheme. Radios without a system theme signal can still use the clock. */
public final class NightMode {
    private NightMode() {}

    public static boolean active(String mode, int hour, int uiMode) {
        if ("day".equals(mode)) return false;
        if ("night".equals(mode)) return true;
        if ("system".equals(mode)) {
            int signal = uiMode & Configuration.UI_MODE_NIGHT_MASK;
            if (signal == Configuration.UI_MODE_NIGHT_YES) return true;
            if (signal == Configuration.UI_MODE_NIGHT_NO) return false;
        }
        return hour >= 20 || hour < 7;
    }
}
