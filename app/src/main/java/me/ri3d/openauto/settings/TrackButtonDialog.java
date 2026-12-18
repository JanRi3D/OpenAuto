package me.ri3d.openauto.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.KeyEvent;
import android.widget.Button;

import me.ri3d.openauto.R;
import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.input.AdayoKeys;
import me.ri3d.openauto.ui.Dialogs;

/** Test the two input paths independently, without a phone or a projection session. */
public final class TrackButtonDialog implements AdayoKeys.Listener {
    private final Activity host;
    private final Prefs prefs;
    private final AlertDialog dialog;
    private final AdayoKeys keys;
    private int androidNext, androidPrev, radioNext, radioPrev;
    private int status = R.string.track_wait;

    public TrackButtonDialog(Activity host, Prefs prefs, Runnable changed) {
        this.host = host;
        this.prefs = prefs;
        boolean enabled = prefs.adayoKeys();
        dialog = Dialogs.builder(host, R.string.track_test)
                .setMessage(host.getString(R.string.track_wait))
                .setNegativeButton(R.string.cancel, null)
                .setPositiveButton(enabled ? R.string.track_disable : R.string.track_enable, (d, which) -> {
                    prefs.put(Prefs.ADAYO_KEYS, !enabled);
                    changed.run();
                })
                .setOnKeyListener((d, key, event) -> {
                    if (key != KeyEvent.KEYCODE_MEDIA_NEXT && key != KeyEvent.KEYCODE_MEDIA_PREVIOUS) return false;
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                        if (key == KeyEvent.KEYCODE_MEDIA_NEXT) androidNext++;
                        else androidPrev++;
                        update();
                    }
                    return true;
                }).show();
        keys = new AdayoKeys(host, this);
        dialog.setOnDismissListener(d -> keys.close());
        update();
    }

    @Override public void onTrack(int code) {
        if (code == Wire.BTN_NEXT) radioNext++;
        if (code == Wire.BTN_PREV) radioPrev++;
        update();
    }

    @Override public void onStatus(boolean available) {
        status = available ? R.string.track_connected : R.string.track_missing;
        update();
    }

    private void update() {
        boolean detected = radioNext + radioPrev > 0;
        int hint = !prefs.mediaKeys() ? R.string.track_media_off
                : androidNext > 0 && androidPrev > 0 ? R.string.track_android : status;
        dialog.setMessage(host.getString(R.string.track_counts, androidNext, androidPrev, radioNext, radioPrev)
                + "\n\n" + host.getString(hint));
        Button action = dialog.getButton(AlertDialog.BUTTON_POSITIVE);
        action.setEnabled(prefs.adayoKeys() || (prefs.mediaKeys() && detected && status == R.string.track_connected));
        action.setAlpha(action.isEnabled() ? 1f : .4f);
    }

    public void dismiss() { dialog.dismiss(); }
}
