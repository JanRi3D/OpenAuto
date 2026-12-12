package me.ri3d.openauto.media;

import me.ri3d.openauto.aa.Wire;

/** Linear track levels in percent. The last control is relative to the chosen music level. */
public final class AudioMix {
    public static final AudioMix DEFAULT = new AudioMix(100, 100, 100, 25);
    public final int music, speech, system, duringPrompts;

    public AudioMix(int music, int speech, int system, int duringPrompts) {
        this.music = clamp(music);
        this.speech = clamp(speech);
        this.system = clamp(system);
        this.duringPrompts = clamp(duringPrompts);
    }

    private static int clamp(int value) {
        return Math.max(0, Math.min(100, value));
    }

    float gain(int channel, boolean ducked) {
        switch (channel) {
            case Wire.CH_MEDIA_AUDIO: return ducked ? music * duringPrompts / 10000f : music / 100f;
            case Wire.CH_SPEECH_AUDIO: return speech / 100f;
            case Wire.CH_SYSTEM_AUDIO: return system / 100f;
            default: throw new IllegalArgumentException("Unexpected audio channel " + channel);
        }
    }
}
