package me.ri3d.openauto.input;

import static android.view.KeyEvent.*;
import static me.ri3d.openauto.aa.Wire.*;

/** Resolve keys delivered to the foreground projection. Zero leaves the event with Android. */
public final class Controls {
    private Controls() {}

    public static final int IGNORE = -1, PREVIOUS_ITEM = -2, NEXT_ITEM = -3, MIXER = -4;

    /** Negative identifiers keep raw scan codes separate from Android key codes. */
    public static int identity(int key, int scan) {
        switch (key) {
            case KEYCODE_BACK:
            case KEYCODE_HOME:
            case KEYCODE_POWER:
            case KEYCODE_APP_SWITCH:
            case KEYCODE_SLEEP:
            case KEYCODE_WAKEUP:
                return 0;
            case KEYCODE_UNKNOWN:
                return scan > 0 ? -scan : 0;
            default:
                return key;
        }
    }

    public static int action(int key, int override, boolean media, boolean navigation) {
        if (override != 0) return override;
        if (navigation) {
            switch (key) {
                case KEYCODE_ENTER:
                case KEYCODE_NUMPAD_ENTER:
                case KEYCODE_DPAD_CENTER: return BTN_ENTER;
                case KEYCODE_DPAD_LEFT: return BTN_LEFT;
                case KEYCODE_DPAD_RIGHT: return BTN_RIGHT;
                case KEYCODE_DPAD_UP: return BTN_UP;
                case KEYCODE_DPAD_DOWN: return BTN_DOWN;
            }
        }
        if (!media) return 0;
        switch (key) {
            case KEYCODE_HEADSETHOOK:
            case KEYCODE_MEDIA_PLAY_PAUSE: return BTN_TOGGLE_PLAY;
            case KEYCODE_MEDIA_PLAY: return BTN_PLAY;
            case KEYCODE_MEDIA_PAUSE: return BTN_PAUSE;
            case KEYCODE_MEDIA_NEXT: return BTN_NEXT;
            case KEYCODE_MEDIA_PREVIOUS: return BTN_PREV;
            case KEYCODE_ASSIST:
            case KEYCODE_VOICE_ASSIST:
            case KEYCODE_SEARCH: return BTN_MICROPHONE_1;
            case KEYCODE_CALL: return BTN_CALL;
            case KEYCODE_ENDCALL: return BTN_END_CALL;
            default: return 0;
        }
    }

    public static final class Wheel {
        private float fraction;
        public int steps(float distance, boolean reverse) {
            if (Float.isNaN(distance) || Float.isInfinite(distance)) return 0;
            float total = fraction + (reverse ? -distance : distance);
            int steps = (int) total;
            fraction = Math.abs(total) > 8 ? 0 : total - steps;
            return Math.max(-8, Math.min(8, steps));
        }
    }
}
