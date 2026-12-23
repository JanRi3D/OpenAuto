package me.ri3d.openauto;

import android.app.Activity;

import java.util.ArrayList;
import java.util.List;

import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.wireless.AutomaticSetup;
import me.ri3d.openauto.wireless.SavedPhones;

/** The phones the Wi-Fi button can mean: every saved address and automatic pairing. */
final class PhoneChoices {
    static final class Choice {
        final int icon;
        final String title, note;
        final boolean selected;
        private final Runnable save; // null if this one needs setting up first
        private final SetupActivity.Page setup;

        private Choice(int icon, String title, String note, boolean selected, SetupActivity.Page setup, Runnable save) {
            this.icon = icon;
            this.title = title;
            this.note = note;
            this.selected = selected;
            this.setup = setup;
            this.save = save;
        }
    }

    private PhoneChoices() {}

    static List<Choice> list(Activity screen) {
        ConnectionManager cm = ConnectionManager.get(screen);
        Prefs prefs = cm.prefs();
        List<Choice> all = new ArrayList<>();
        for (SavedPhones.Phone phone : prefs.phones()) {
            String name = cm.name(phone.host, phone.port);
            all.add(new Choice(IconView.PHONE, name, name.equals(phone.host) ? screen.getString(R.string.phone_wifi)
                    : screen.getString(R.string.phone_wifi_address, phone.host), !prefs.wirelessAuto()
                    && phone.host.equalsIgnoreCase(prefs.manualIp()) && phone.port == prefs.manualPort(),
                    null, () -> prefs.saveManual(phone.host, phone.port)));
        }
        AutomaticSetup check = AutomaticSetup.check(screen);
        if (check != AutomaticSetup.NO_BLUETOOTH && check != AutomaticSetup.NO_HOTSPOT) {
            boolean auto = prefs.wirelessAuto(), ready = auto || check == AutomaticSetup.READY;
            all.add(new Choice(IconView.BLUETOOTH, screen.getString(R.string.setup_automatic), prefs.btPhone() == null
                    ? screen.getString(R.string.phone_any) : new me.ri3d.openauto.settings.PairedPhones(screen).label(prefs.btPhone()),
                    auto, SetupActivity.Page.AUTOMATIC, ready ? () -> prefs.saveAutomatic(prefs.btPhone()) : null));
        }
        return all;
    }

    /** Remembers the choice without connecting. Returns false if it opened its setup page instead. */
    static boolean save(Activity screen, Choice choice) {
        if (choice.save == null) {
            SetupActivity.open(screen, choice.setup);
            return false;
        }
        if (!choice.selected) choice.save.run();
        return true;
    }

    /** Ends the current connection, if any. The caller has already said so. */
    static void connect(Activity screen, Choice choice) {
        if (!save(screen, choice)) return;
        ConnectionManager.get(screen).switchPhone();
        if (!(screen instanceof ProjectionActivity)) ProjectionActivity.open(screen);
    }

    static void ask(Activity screen) {
        List<Choice> all = list(screen);
        int count = all.size() + 1;
        CharSequence[] titles = new CharSequence[count], notes = new CharSequence[count];
        int selected = -1;
        for (int i = 0; i < all.size(); i++) {
            titles[i] = all.get(i).title;
            notes[i] = all.get(i).note;
            if (all.get(i).selected) selected = i;
        }
        titles[count - 1] = screen.getString(R.string.phone_another);
        notes[count - 1] = screen.getString(R.string.phone_another_note);
        Dialogs.box(screen, R.string.switch_phone).choices(titles, notes, selected, 2, i -> {
            if (i == all.size()) SetupActivity.open(screen, SetupActivity.Page.WIRELESS);
            else connect(screen, all.get(i));
        }).show();
    }
}
