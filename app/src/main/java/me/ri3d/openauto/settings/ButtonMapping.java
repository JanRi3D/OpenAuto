package me.ri3d.openauto.settings;

import android.app.Activity;
import android.app.Dialog;
import android.os.Handler;
import android.view.KeyEvent;

import me.ri3d.openauto.R;
import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.input.Controls;
import me.ri3d.openauto.input.RadioKeys;
import me.ri3d.openauto.ui.Dialogs;

/** Learn one key inside an explicit dialog. Only projection applies the saved overrides. */
public final class ButtonMapping {
    private enum Action {
        PLAY(Wire.BTN_TOGGLE_PLAY, R.string.action_toggle_play),
        NEXT(Wire.BTN_NEXT, R.string.action_next),
        PREVIOUS(Wire.BTN_PREV, R.string.action_previous),
        VOICE(Wire.BTN_MICROPHONE_1, R.string.action_assistant),
        CALL(Wire.BTN_CALL, R.string.action_call), HANG_UP(Wire.BTN_END_CALL, R.string.action_hang_up),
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

    private interface Save { void save(int action); }

    private static final int ANDROID_FIRST_MS = 400;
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

    public String radioName(String id) { return host.getString(R.string.radio_key_label, RadioKeys.label(id)); }

    public String currentAction(int id) { return actionName(prefs.mapping(id)); }
    public String radioAction(String id) { return actionName(prefs.radioKey(id)); }

    private String actionName(int value) {
        for (Action a : Action.values()) if (a.code == value) return host.getString(a.title);
        return host.getString(R.string.remove_mapping);
    }

    /**
     * Some radios send both an Android key and a message of their own for one press. The key wins, whichever
     * comes first: it has a default job, so a second way in would run two actions at once.
     */
    public Dialog listen() {
        pressed = 0;
        Dialogs.Box box = Dialogs.box(host, R.string.press_button).text(host.getText(R.string.learn_hint))
                .waiting(host.getText(R.string.press_waiting))
                .button(R.string.cancel, Dialogs.PLAIN, null);
        box.setOnKeyListener((dialog, key, event) -> {
            int id = Controls.identity(key, event.getScanCode());
            if (id == 0) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) pressed = id;
            if (event.getAction() == KeyEvent.ACTION_UP && id == pressed && !event.isCanceled()) {
                dialog.dismiss();
                choose(id);
            }
            return true;
        });
        Handler wait = new Handler();
        boolean[] heard = new boolean[1];
        RadioKeys radio = new RadioKeys(host, id -> {
            if (heard[0]) return; // the release may follow with a message of its own
            heard[0] = true;
            wait.postDelayed(() -> {
                if (pressed != 0) return;
                box.dismiss();
                choose(id);
            }, ANDROID_FIRST_MS);
        });
        box.setOnDismissListener(dialog -> {
            wait.removeCallbacksAndMessages(null);
            radio.close();
        });
        box.show();
        return box;
    }

    public void choose(int id) { choose(keyName(id), prefs.mapping(id), action -> prefs.mapButton(id, action)); }
    public void choose(String id) { choose(radioName(id), prefs.radioKey(id), action -> prefs.mapRadioKey(id, action)); }

    private void choose(String name, int saved, Save save) {
        Action[] actions = Action.values();
        CharSequence[] names = new CharSequence[actions.length];
        int current = -1;
        for (int i = 0; i < names.length; i++) {
            names[i] = host.getText(actions[i].title);
            if (actions[i].code == saved) current = i;
        }
        Dialogs.Box box = Dialogs.box(host, host.getString(R.string.choose_mapping, name)).wide()
                .choices(names, null, current, 4, i -> {
                    save.save(actions[i].code);
                    changed.run();
                }).button(R.string.cancel, Dialogs.PLAIN, null);
        if (current >= 0) box.button(R.string.remove_mapping, Dialogs.DANGER, () -> {
            save.save(0);
            changed.run();
        });
        box.show();
    }
}
