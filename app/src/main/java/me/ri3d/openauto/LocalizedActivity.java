package me.ri3d.openauto;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import java.util.Locale;
import me.ri3d.openauto.settings.Prefs;

/** Keep the language local to OpenAuto, including radios without per-app language settings. */
@SuppressWarnings("deprecation")
public abstract class LocalizedActivity extends Activity {
    private String applied;

    private static String choice(Context context) {
        return context.getSharedPreferences("openauto", Context.MODE_PRIVATE).getString(Prefs.LANGUAGE, "");
    }

    /** Connection failures, notifications and overlays may originate outside an activity. */
    static Resources strings(Context context) {
        return localized(context, choice(context)).getResources();
    }

    private static Context localized(Context base, String applied) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        if (!applied.isEmpty()) {
            Locale locale = "de".equals(applied) ? Locale.GERMAN : Locale.ENGLISH;
            if (Build.VERSION.SDK_INT >= 17) {
                config.setLocale(locale);
                base = base.createConfigurationContext(config);
            } else {
                config.locale = locale;
                base.getResources().updateConfiguration(config, base.getResources().getDisplayMetrics());
            }
        } else if (Build.VERSION.SDK_INT < 17) {
            config.locale = Resources.getSystem().getConfiguration().locale;
            base.getResources().updateConfiguration(config, base.getResources().getDisplayMetrics());
        }
        return base;
    }

    @Override protected void attachBaseContext(Context base) {
        applied = choice(base);
        super.attachBaseContext(localized(base, applied));
    }

    @Override protected void onStart() {
        super.onStart();
        if (!applied.equals(choice(this))) recreate();
    }
}
