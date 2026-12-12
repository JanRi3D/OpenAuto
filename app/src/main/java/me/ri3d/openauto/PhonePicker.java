package me.ri3d.openauto;

import android.app.Activity;
import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.wireless.AutomaticSetup;
import me.ri3d.openauto.wireless.SavedPhones;

final class PhonePicker {
    private PhonePicker() {}

    static void show(Activity screen, boolean connect) {
        ConnectionManager manager = ConnectionManager.get(screen);
        Prefs prefs = manager.prefs();
        SavedPhones.Phone[] saved = prefs.phones();
        String[] choices = new String[saved.length + 2];
        for (int i = 0; i < saved.length; i++) choices[i] = saved[i].toString();
        choices[saved.length] = screen.getString(R.string.setup_manual);
        choices[saved.length + 1] = screen.getString(R.string.setup_automatic);
        Dialogs.builder(screen, R.string.switch_phone).setItems(choices, (dialog, index) -> {
            if (index == saved.length) {
                SetupActivity.open(screen, SetupActivity.Page.MANUAL);
            } else if (index > saved.length) {
                PairedPhones paired = new PairedPhones(screen);
                if (paired.isEmpty() || AutomaticSetup.check(screen) != AutomaticSetup.READY) {
                    SetupActivity.open(screen, SetupActivity.Page.AUTOMATIC);
                    return;
                }
                paired.choose(screen, phone -> choose(screen, paired.label(phone), connect, () -> prefs.saveAutomatic(phone)));
            } else {
                SavedPhones.Phone phone = saved[index];
                choose(screen, phone.toString(), connect, () -> prefs.saveManual(phone.host, phone.port));
            }
        }).show();
    }

    private static void choose(Activity screen, String label, boolean connect, Runnable save) {
        ConnectionManager manager = ConnectionManager.get(screen);
        Runnable apply = () -> {
            save.run();
            if (connect) {
                manager.switchPhone();
                if (!(screen instanceof ProjectionActivity)) ProjectionActivity.open(screen);
            } else screen.recreate();
        };
        if (connect && manager.isBusy()) {
            Dialogs.builder(screen, R.string.switch_phone).setMessage(screen.getString(R.string.switch_desc, label))
                    .setPositiveButton(R.string.connect, (d, w) -> apply.run()).setNegativeButton(R.string.cancel, null).show();
        } else apply.run();
    }
}
