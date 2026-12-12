package me.ri3d.openauto.media;

public final class AudioPolicy {
    private AudioPolicy() {}
    public static int route(int stream) {
        // Music, voice call, notification. Never use alarm or ring.
        return stream == 0 || stream == 5 ? stream : 3;
    }
    public static int input(int source) {
        // MIC, VOICE_RECOGNITION or VOICE_COMMUNICATION, never call recording.
        return source == 1 || source == 7 ? source : 6;
    }
    public static float gain(float mix, float focus, boolean call, float metersPerSecond) {
        // Leave headroom at low speed. Never change the system volume or exceed the mixer setting.
        float speed = metersPerSecond >= 0 ? .8f + Math.min(.2f, metersPerSecond / 150) : 1;
        return call ? 0 : mix * focus * speed;
    }
}
