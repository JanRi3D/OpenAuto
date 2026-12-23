package me.ri3d.openauto;

import android.app.Activity;
import android.content.Context;
import android.content.res.Configuration;
import android.content.res.Resources;
import android.os.Build;
import android.os.Bundle;
import java.util.Locale;
import me.ri3d.openauto.settings.Prefs;

/** Keep the language local to OpenAuto, including radios without per-app language settings. */
@SuppressWarnings("deprecation")
public abstract class LocalizedActivity extends Activity {
    /** What {@link Prefs#LANGUAGE} can hold. Each one but English needs a res/values folder. "" follows Android. */
    static final String[] LANGUAGES = {"", "en", "de", "fr", "es", "it", "pt", "nl", "pl"};
    /** Every language in its own words, so that people find theirs when the menus are in another one. */
    static final String[] LANGUAGE_NAMES = {null, "English", "Deutsch", "Français", "Español", "Italiano", "Português",
            "Nederlands", "Polski"};

    private String applied;
    private int size; // tells the size buckets in res/values* apart

    private static String choice(Context context) {
        return context.getSharedPreferences("openauto", Context.MODE_PRIVATE).getString(Prefs.LANGUAGE, "");
    }

    /** Connection failures, notifications and overlays may originate outside an activity. */
    public static Resources strings(Context context) {
        return localized(context, choice(context)).getResources();
    }

    private static Context localized(Context base, String applied) {
        Configuration config = new Configuration(base.getResources().getConfiguration());
        if (!applied.isEmpty()) {
            Locale locale = new Locale(applied);
            if (Build.VERSION.SDK_INT >= 17) {
                // Only the language: a full copy would also fix the size and orientation of this moment.
                Configuration language = new Configuration();
                language.fontScale = 0;
                language.setLocale(locale);
                base = base.createConfigurationContext(language);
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

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        size = getResources().getDimensionPixelSize(R.dimen.scene_side);
    }

    @Override protected void onStart() {
        super.onStart();
        if (!applied.equals(choice(this))) recreate();
    }

    /** True for screens that can start again at any time, so that they fit after a turn or in a split screen. */
    protected boolean followsSize() { return false; }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        // Android starts some screens in portrait and turns them at once.
        if (followsSize() && size != getResources().getDimensionPixelSize(R.dimen.scene_side)) recreate();
    }
}
