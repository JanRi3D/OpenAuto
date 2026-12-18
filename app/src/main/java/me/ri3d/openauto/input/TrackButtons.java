package me.ri3d.openauto.input;

import static me.ri3d.openauto.aa.Wire.BTN_NEXT;
import static me.ri3d.openauto.aa.Wire.BTN_PREV;

/** HM4Q02D dispatcher ordinals are distinct from both Android key codes and MCU bytes. */
public final class TrackButtons {
    private static final int NEXT = 22, PREV = 23;
    private static final int DOWN = 1, UP = 2, LONG = 3, LONG_UP = 4;
    private static final int LOST_RELEASE_MS = 1500, ECHO_MS = 300;
    private final Button next = new Button(), prev = new Button();

    static boolean isTrack(int key) { return key == NEXT || key == PREV; }

    /** The dispatcher may supply a full press or only a short release to a media source. */
    public int adayo(int key, int state, long now) {
        if (key == NEXT && next.press(state, now)) return BTN_NEXT;
        if (key == PREV && prev.press(state, now)) return BTN_PREV;
        return 0;
    }

    /** Some radios also deliver the same press as an Android key or media session command. */
    public boolean accept(int code, boolean fromRadio, long now) {
        if (code != BTN_NEXT && code != BTN_PREV) return true;
        Button button = code == BTN_NEXT ? next : prev;
        if (button.radio != fromRadio && now - button.sent < ECHO_MS) return false;
        button.radio = fromRadio;
        button.sent = now;
        return true;
    }

    private static final class Button {
        long held = -1, released = -ECHO_MS, sent = -ECHO_MS;
        boolean radio;

        boolean press(int state, long now) {
            if (state == DOWN || state == LONG) {
                boolean fresh = held < 0 || now - held >= LOST_RELEASE_MS;
                held = now;
                return state == DOWN && fresh;
            }
            if (state != UP && state != LONG_UP) return false;
            boolean releaseOnly = state == UP && held < 0 && now - released >= ECHO_MS;
            held = -1;
            released = now;
            return releaseOnly;
        }
    }
}
