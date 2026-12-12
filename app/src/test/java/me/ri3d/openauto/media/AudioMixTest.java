package me.ri3d.openauto.media;

import org.junit.Test;

import static me.ri3d.openauto.aa.Wire.*;
import static org.junit.Assert.*;

public class AudioMixTest {
    @Test public void defaultsMatchExistingPlayback() {
        AudioMix mix = AudioMix.DEFAULT;
        assertEquals(1f, mix.gain(CH_MEDIA_AUDIO, false), 0);
        assertEquals(.25f, mix.gain(CH_MEDIA_AUDIO, true), 0);
        assertEquals(1f, mix.gain(CH_SPEECH_AUDIO, false), 0);
        assertEquals(1f, mix.gain(CH_SYSTEM_AUDIO, false), 0);
    }

    @Test public void promptsOnlyReduceMusicAndReleaseRestoresItsLevel() {
        AudioMix mix = new AudioMix(80, 65, 20, 25);
        assertEquals(.8f, mix.gain(CH_MEDIA_AUDIO, false), .00001);
        assertEquals(.2f, mix.gain(CH_MEDIA_AUDIO, true), .00001);
        assertEquals(.65f, mix.gain(CH_SPEECH_AUDIO, true), .00001);
        assertEquals(.2f, mix.gain(CH_SYSTEM_AUDIO, true), .00001);
        assertEquals(.8f, mix.gain(CH_MEDIA_AUDIO, false), .00001);
        // Changing the level during a direction applies the same relative reduction.
        assertEquals(.1f, new AudioMix(40, 65, 20, 25).gain(CH_MEDIA_AUDIO, true), .00001);
    }

    @Test public void levelsCannotAmplifyAndZeroCanMute() {
        AudioMix mix = new AudioMix(130, -40, 900, -20);
        assertEquals(1f, mix.gain(CH_MEDIA_AUDIO, false), 0);
        assertEquals(0f, mix.gain(CH_MEDIA_AUDIO, true), 0);
        assertEquals(0f, mix.gain(CH_SPEECH_AUDIO, false), 0);
        assertEquals(1f, mix.gain(CH_SYSTEM_AUDIO, false), 0);
        assertEquals(.8f, new AudioMix(80, 100, 100, 100).gain(CH_MEDIA_AUDIO, true), .00001);
        assertEquals(0f, new AudioMix(0, 100, 100, 25).gain(CH_MEDIA_AUDIO, true), 0);
    }
}
