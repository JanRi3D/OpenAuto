package me.ri3d.openauto.settings;

import android.app.Activity;
import android.app.AlertDialog;
import android.view.KeyEvent;

import me.ri3d.openauto.R;
import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.input.Controls;
import me.ri3d.openauto.ui.Dialogs;

/** Learn one key inside an explicit dialog. Only projection applies the saved overrides. */
public final class ButtonMapping {
    private enum Action {
        PLAY(Wire.BTN_TOGGLE_PLAY, R.string.action_toggle_play),
        NEXT(Wire.BTN_NEXT, R.string.action_next),
        PREVIOUS(Wire.BTN_PREV, R.string.action_previous),
        VOICE(Wire.BTN_MICROPHONE_1, R.string.action_assistant),
        MIXER(Controls.MIXER, R.string.mixer),
        HOME(Wire.BTN_HOME, R.string.action_home),
        BACK(Wire.BTN_BACK, R.string.action_back),
        ENTER(Wire.BTN_ENTER, R.string.action_enter),
        PREVIOUS_ITEM(Controls.PREVIOUS_ITEM, R.string.action_previous_item),
        NEXT_ITEM(Controls.NEXT_ITEM, R.string.action_next_item),
        UP(Wire.BTN_UP, R.string.action_up), DOWN(Wire.BTN_DOWN, R.string.action_down),
        LEFT(Wire.BTN_LEFT, R.string.action_left), RIGHT(Wire.BTN_RIGHT, R.string.action_right),
        IGNORE(Controls.IGNORE, R.string.action_ignore);

        final int code, title;
        Action(int code, int title) { this.code = code; this.title = title; }
    }

    private final Activity host;
    private final Prefs prefs;
    private final Runnable changed;
    private int pressed;

    public ButtonMapping(Activity host, Prefs prefs, Runnable changed) {
        this.host = host;
        this.prefs = prefs;
        this.changed = changed;
    }

    public String keyName(int id) {
        if (id < 0) return host.getString(R.string.scan_label, -id);
        String name = KeyEvent.keyCodeToString(id).replace("KEYCODE_", "").replace('_', ' ');
        return host.getString(R.string.key_label, name);
    }

    public String currentAction(int id) {
        int value = prefs.mapping(id);
        for (Action a : Action.values()) if (a.code == value) return host.getString(a.title);
        return host.getString(R.string.remove_mapping);
    }

    public void listen() {
        pressed = 0;
        Dialogs.builder(host, R.string.press_button).setMessage(R.string.learn_hint)
                .setNegativeButton(R.string.cancel, null)
                .setOnKeyListener((dialog, key, event) -> {
                    int id = Controls.identity(key, event.getScanCode());
                    if (id == 0) return false;
                    if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) pressed = id;
                    if (event.getAction() == KeyEvent.ACTION_UP && id == pressed && !event.isCanceled()) {
                        dialog.dismiss();
                        choose(id);
                    }
                    return true;
                }).show();
    }

    public void choose(int id) {
        Action[] actions = Action.values();
        String[] names = new String[actions.length];
        int current = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = host.getString(actions[i].title);
            if (actions[i].code == prefs.mapping(id)) current = i;
        }
        AlertDialog.Builder chooser = Dialogs.builder(host, host.getString(R.string.choose_mapping, keyName(id)))
                .setSingleChoiceItems(names, current, (dialog, index) -> {
                    prefs.mapButton(id, actions[index].code);
                    dialog.dismiss();
                    changed.run();
                }).setNegativeButton(R.string.cancel, null);
        if (current >= 0) chooser.setNeutralButton(R.string.remove_mapping, (dialog, which) -> {
            prefs.mapButton(id, 0);
            changed.run();
        });
        chooser.show();
    }
}
