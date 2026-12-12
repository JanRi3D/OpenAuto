package me.ri3d.openauto.wireless;

import android.content.Context;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;

/** The station connection is unrelated to a radio-hosted network. */
public final class LinkInfo {
    public final int frequency, signal;

    public LinkInfo(int frequency, int signal) {
        this.frequency = frequency;
        this.signal = signal;
    }

    @SuppressWarnings("deprecation")
    public static LinkInfo station(Context context) {
        try {
            WifiManager manager = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo info = manager == null ? null : manager.getConnectionInfo();
            if (info != null) return new LinkInfo(Build.VERSION.SDK_INT >= 21 ? info.getFrequency() : 0, info.getRssi());
        } catch (RuntimeException ignored) { }
        return new LinkInfo(0, 0);
    }

    @Override public String toString() {
        return (frequency > 0 ? "  " + frequency + " MHz" : "") + (signal < 0 && signal > -127 ? "  " + signal + " dBm" : "");
    }
}
