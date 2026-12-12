package me.ri3d.openauto.media;

import org.junit.Test;
import static org.junit.Assert.*;

public class AudioPolicyTest {
    @Test public void unsupportedRouteAndInputUseDefaults() {
        assertEquals(3, AudioPolicy.route(77));
        assertEquals(5, AudioPolicy.route(5));
        assertEquals(0, AudioPolicy.route(0));
        assertEquals(6, AudioPolicy.input(77));
        assertEquals(1, AudioPolicy.input(1));
        assertEquals(7, AudioPolicy.input(7));
    }
    @Test public void focusAndCallsNeverBoostMutedMusic() {
        assertEquals(0, AudioPolicy.gain(1, 1, true, 30), 0);
        assertEquals(.125, AudioPolicy.gain(.5f, .25f, false, -1), .001);
        assertEquals(0, AudioPolicy.gain(1, 0, false, 32), 0);
    }
    @Test public void speedGainStaysWithinMixerLevel() {
        assertEquals(.4f, AudioPolicy.gain(.5f, 1, false, 0), .001);
        assertEquals(.5f, AudioPolicy.gain(.5f, 1, false, 70), .001);
    }
}
