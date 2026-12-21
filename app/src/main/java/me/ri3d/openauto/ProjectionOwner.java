package me.ri3d.openauto;

/** One session controls audio, the display and the foreground notification at a time. */
public enum ProjectionOwner {
    ANDROID_AUTO, CARPLAY, PLAYBACK;

    static final String CARPLAY_ACTIVITY = "me.ri3d.openauto.carplay.CarPlayActivity";
    private static volatile ProjectionOwner current;

    public boolean acquire() {
        synchronized (ProjectionOwner.class) {
            // A phone switch continues the Android Auto session. A second playback test must
            // wait for its predecessor's decoder thread to finish releasing its surface.
            if (current != null) return this == ANDROID_AUTO && current == ANDROID_AUTO;
            current = this;
            return true;
        }
    }

    public void release() {
        synchronized (ProjectionOwner.class) {
            if (current == this) current = null;
        }
    }

    public boolean active() { return current == this; }

    static boolean blocksAndroidAuto() {
        ProjectionOwner session = current;
        return session != null && session != ANDROID_AUTO;
    }
}
