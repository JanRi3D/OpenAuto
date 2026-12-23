package me.ri3d.openauto.input;

import org.junit.Test;
import static org.junit.Assert.*;
import static android.view.KeyEvent.*;
import static me.ri3d.openauto.aa.Wire.*;

public class ControlsTest {
    @Test public void defaultsRespectSeparateMediaAndNavigationOptions() {
        assertEquals(BTN_NEXT, Controls.action(KEYCODE_MEDIA_NEXT, 0, true, false));
        assertEquals(BTN_PREV, Controls.action(KEYCODE_MEDIA_PREVIOUS, 0, true, false));
        assertEquals(0, Controls.action(KEYCODE_MEDIA_PREVIOUS, 0, false, true));
        assertEquals(0, Controls.action(KEYCODE_MEDIA_NEXT, 0, false, true));
        assertEquals(BTN_ENTER, Controls.action(KEYCODE_ENTER, 0, false, true));
        assertEquals(BTN_ENTER, Controls.action(KEYCODE_DPAD_CENTER, 0, true, true));
        assertEquals(BTN_DOWN, Controls.action(KEYCODE_DPAD_DOWN, 0, true, true));
        assertEquals(0, Controls.action(KEYCODE_DPAD_DOWN, 0, true, false));
        assertEquals(0, Controls.action(KEYCODE_VOLUME_UP, 0, true, true));
        assertEquals(0, Controls.action(KEYCODE_VOLUME_DOWN, 0, true, true));
    }

    @Test public void callKeysFollowTheMediaOption() {
        assertEquals(BTN_CALL, Controls.action(KEYCODE_CALL, 0, true, false));
        assertEquals(BTN_END_CALL, Controls.action(KEYCODE_ENDCALL, 0, true, false));
        assertEquals(0, Controls.action(KEYCODE_CALL, 0, false, true));
    }

    @Test public void mappingsOverrideDefaultsButNeverStealBackOrSystemPower() {
        assertEquals(BTN_MICROPHONE_1, Controls.action(KEYCODE_MEDIA_NEXT, BTN_MICROPHONE_1, true, true));
        assertEquals(Controls.MIXER, Controls.action(KEYCODE_F1, Controls.MIXER, false, false));
        assertEquals(Controls.IGNORE, Controls.action(KEYCODE_MEDIA_NEXT, Controls.IGNORE, true, true));
        assertEquals(0, Controls.identity(KEYCODE_BACK, 123));
        assertEquals(0, Controls.identity(KEYCODE_POWER, 116));
        assertEquals(0, Controls.identity(KEYCODE_HOME, 102));
        assertEquals(KEYCODE_F1, Controls.identity(KEYCODE_F1, 59));
        assertEquals(-59, Controls.identity(KEYCODE_UNKNOWN, 59));
        assertEquals(0, Controls.identity(KEYCODE_UNKNOWN, 0));
        assertEquals(BTN_NEXT, Controls.action(KEYCODE_UNKNOWN, BTN_NEXT, false, false));
    }

    @Test public void wheelAccumulatesSmallStepsAndDoesNotRunAway() {
        Controls.Wheel w = new Controls.Wheel();
        assertEquals(0, w.steps(.5f, false));
        assertEquals(1, w.steps(.5f, false));
        assertEquals(-2, w.steps(2, true));
        assertEquals(-1, w.steps(-1, false));
        assertEquals(0, w.steps(Float.NaN, false));
        assertEquals(8, w.steps(1000, false));
        assertEquals(0, w.steps(0, false));
    }
}
