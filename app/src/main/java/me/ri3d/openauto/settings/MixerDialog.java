package me.ri3d.openauto.settings;

import android.app.Dialog;
import android.content.Context;

import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.Dialogs;

/** A dialog over projection keeps the video Surface alive while the user adjusts the mix. */
public final class MixerDialog {
    private final Dialogs.Box box;

    public MixerDialog(Context host) {
        Faders faders = new Faders(host);
        box = Dialogs.box(host, R.string.mixer).view(faders);
        box.add(R.string.mixer_reset, Dialogs.PLAIN, faders::reset);
        box.add(R.string.mixer_done, Dialogs.SAFE, box::dismiss);
    }

    public Dialog show() {
        box.show();
        return box;
    }
}
