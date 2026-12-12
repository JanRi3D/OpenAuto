package me.ri3d.openauto.settings;

public final class DisplayOptions {
    private DisplayOptions() {}
    public static float pipRatio(int width, int height) {
        if (width <= 0 || height <= 0) return 16f / 9;
        return Math.max(.43f, Math.min(2.35f, (float) width / height));
    }
    public static int position(int requested, int available, int size) {
        return Math.max(0, Math.min(requested, available - size));
    }
}
