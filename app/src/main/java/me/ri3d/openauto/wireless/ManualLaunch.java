package me.ri3d.openauto.wireless;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** One foreground launch. The delay starts only after Wi-Fi is ready. */
public final class ManualLaunch {
    public static final int WAITING = -1, STOP = -2, CONNECT = 0;
    private final long deadline;
    private long readySince = -1;
    private boolean finished;

    public ManualLaunch(long nowMs) {
        deadline = nowMs + 15000;
    }

    public static boolean eligible(boolean enabled, boolean automatic, String host, int port) {
        if (!enabled || automatic || port < 1 || port > 65535 || !ManualAddress.validHost(host)) return false;
        if (host.indexOf(':') < 0 && !host.matches("[0-9.]+")) return !"localhost".equalsIgnoreCase(host);
        try {
            // Numeric literals only. Never resolve a saved hostname on the UI thread.
            InetAddress address = InetAddress.getByName(host);
            return !address.isLoopbackAddress() && !address.isAnyLocalAddress();
        } catch (UnknownHostException e) {
            return false;
        }
    }

    /** Positive results are whole seconds to show in the cancel button. */
    public int tick(long nowMs, boolean wifiReady) {
        // The deadline limits waiting for Wi-Fi. A countdown already shown still gets all three seconds.
        if (finished || (nowMs >= deadline && (readySince < 0 || !wifiReady))) {
            finished = true;
            return STOP;
        }
        if (!wifiReady) {
            readySince = -1;
            return WAITING;
        }
        if (readySince < 0) readySince = nowMs;
        long remaining = readySince + 3000 - nowMs;
        if (remaining > 0) return (int) ((remaining + 999) / 1000);
        finished = true;
        return CONNECT;
    }
}
