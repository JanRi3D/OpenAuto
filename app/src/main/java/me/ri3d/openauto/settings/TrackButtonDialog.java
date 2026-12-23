package me.ri3d.openauto.settings;

import android.app.Activity;
import android.text.SpannableString;
import android.text.style.RelativeSizeSpan;
import android.view.Gravity;
import android.view.KeyEvent;
import android.widget.LinearLayout;
import android.widget.TextView;

import me.ri3d.openauto.R;
import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.input.AdayoKeys;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.ui.Ui;

/** Counts the two ways a steering wheel button can arrive, without a phone or a projection session. */
public final class TrackButtonDialog implements AdayoKeys.Listener {
    private static final int ANDROID = 0, RADIO = 2; // each followed by its previous button
    private final Activity host;
    private final Prefs prefs;
    private final Dialogs.Box box;
    private final AdayoKeys keys;
    private final int[] presses = new int[4];
    private final TextView[] counters = new TextView[4];
    private final TextView hint, action;
    private int status = R.string.track_wait;

    public TrackButtonDialog(Activity host, Prefs prefs, Runnable changed) {
        this.host = host;
        this.prefs = prefs;
        boolean enabled = prefs.adayoKeys();
        box = Dialogs.box(host, R.string.track_test).text(host.getText(R.string.track_hint));
        line(ANDROID, "Android", R.string.track_android_note);
        line(RADIO, "ADAYO", R.string.track_adayo_note);
        hint = Dialogs.label(host, "", Fonts.MEDIUM, R.dimen.box_text, Skin.NIGHT.fg);
        box.view(hint);
        box.button(R.string.setup_close, Dialogs.PLAIN, null);
        action = box.add(enabled ? R.string.track_disable : R.string.track_enable, Dialogs.MAIN, () -> {
            box.dismiss();
            prefs.put(Prefs.ADAYO_KEYS, !enabled);
            changed.run();
        });
        box.setOnKeyListener((d, key, event) -> {
            if (key != KeyEvent.KEYCODE_MEDIA_NEXT && key != KeyEvent.KEYCODE_MEDIA_PREVIOUS) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                count(ANDROID, key == KeyEvent.KEYCODE_MEDIA_NEXT);
            }
            return true;
        });
        keys = new AdayoKeys(host, this);
        box.setOnDismissListener(d -> keys.close());
        update();
        box.show();
    }

    private void line(int first, String name, int note) {
        LinearLayout row = new LinearLayout(host);
        row.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout label = new LinearLayout(host);
        label.setOrientation(LinearLayout.VERTICAL);
        label.addView(Dialogs.label(host, name, Fonts.SEMIBOLD, R.dimen.row_title, Skin.NIGHT.fg));
        label.addView(Dialogs.label(host, host.getText(note), Fonts.REGULAR, R.dimen.row_note, Skin.NIGHT.muted));
        row.addView(label, new LinearLayout.LayoutParams(0, -2, 34));
        for (int i = first; i < first + 2; i++) {
            counters[i] = Dialogs.label(host, "", Fonts.SEMIBOLD, R.dimen.box_button_text, Skin.NIGHT.fg);
            counters[i].setGravity(Gravity.CENTER);
            counters[i].setBackground(Skin.shape(Skin.NIGHT.ground, Skin.NIGHT.edge, Ui.dp(host, 1.5f),
                    host.getResources().getDimension(R.dimen.scene_option_radius)));
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, host.getResources().getDimensionPixelSize(R.dimen.box_button_h), 33);
            lp.leftMargin = host.getResources().getDimensionPixelSize(R.dimen.scene_gap);
            row.addView(counters[i], lp);
        }
        box.view(row);
    }

    private void count(int way, boolean next) {
        presses[next ? way : way + 1]++;
        update();
    }

    @Override public void onTrack(int code) {
        if (code == Wire.BTN_NEXT || code == Wire.BTN_PREV) count(RADIO, code == Wire.BTN_NEXT);
    }

    @Override public void onStatus(boolean available) {
        status = available ? R.string.track_connected : R.string.track_missing;
        update();
    }

    private void update() {
        for (int i = 0; i < counters.length; i++) {
            SpannableString text = new SpannableString(host.getString(i % 2 == 0 ? R.string.track_count_next : R.string.track_count_previous, presses[i]));
            int number = text.toString().indexOf(String.valueOf(presses[i]));
            if (number >= 0) text.setSpan(new RelativeSizeSpan(1.5f), number, number + String.valueOf(presses[i]).length(), 0);
            counters[i].setText(text);
        }
        hint.setText(!prefs.mediaKeys() ? R.string.track_media_off
                : presses[ANDROID] > 0 && presses[ANDROID + 1] > 0 ? R.string.track_android : status);
        boolean detected = presses[RADIO] + presses[RADIO + 1] > 0;
        action.setEnabled(prefs.adayoKeys() || (prefs.mediaKeys() && detected && status == R.string.track_connected));
        action.setAlpha(action.isEnabled() ? 1f : .4f);
    }

    public void dismiss() { box.dismiss(); }
}
