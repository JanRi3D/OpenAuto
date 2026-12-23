package me.ri3d.openauto.wireless;

import android.annotation.SuppressLint;
import android.content.Context;
import android.net.wifi.SoftApConfiguration;
import android.net.wifi.WifiConfiguration;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import android.util.Log;

import java.lang.reflect.Method;
import java.net.Inet4Address;
import java.net.InetAddress;
import java.net.NetworkInterface;
import java.util.Collections;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import me.ri3d.openauto.LocalizedActivity;
import me.ri3d.openauto.R;
import me.ri3d.openauto.diag.DeviceInfo;

/**
 * Starts the head unit's Wi-Fi access point that the phone joins for projection.
 *
 * API 16–25: the hidden {@code WifiManager.setWifiApEnabled} via reflection (no public API exists;
 * works on most pre-Oreo devices, and Diagnostics shows whether the method is present).
 * API 26+: {@code startLocalOnlyHotspot}, which picks its own SSID/passphrase (we pass them to the
 * phone over Bluetooth). The setup guide checks the required permissions before starting it.
 */
public final class Hotspot {
    private static final String TAG = "Hotspot";

    public interface Callback {
        void onStarted(String ssid, String passphrase, String bssid, String ip);
        void onFailed(String reason);
    }

    private final Context ctx;
    private final WifiManager wm;
    private final Handler main = new Handler(Looper.getMainLooper());
    private Object reservation; // WifiManager.LocalOnlyHotspotReservation on API 26+
    private boolean legacyStarted;
    private DirectGroup direct;

    public void startDirect(boolean prefer5, Callback cb) {
        direct = new DirectGroup(ctx, cb);
        direct.start(prefer5);
    }

    public int frequency() { return direct == null ? 0 : direct.frequency; }

    public Hotspot(Context ctx) {
        this.ctx = ctx.getApplicationContext();
        wm = (WifiManager) this.ctx.getSystemService(Context.WIFI_SERVICE);
    }

    public static boolean supported(Context ctx) {
        if (Build.VERSION.SDK_INT >= 26) {
            return ctx.getPackageManager().hasSystemFeature(android.content.pm.PackageManager.FEATURE_WIFI);
        }
        return DeviceInfo.wifiApApi(ctx);
    }

    /** In the language chosen in OpenAuto, which the application context does not know. */
    private String text(int id) { return LocalizedActivity.strings(ctx).getString(id); }

    public void start(final String ssid, final String passphrase, final Callback cb) {
        if (wm == null) {
            cb.onFailed(text(R.string.err_hotspot_unsupported));
            return;
        }
        if (Build.VERSION.SDK_INT >= 26) startLocalOnly(cb);
        else startLegacy(ssid, passphrase, cb);
    }

    // ---- API 26+ -------------------------------------------------------------------------------

    @SuppressLint("MissingPermission") // caller checks Perms.hasHotspot
    private void startLocalOnly(final Callback cb) {
        if (Build.VERSION.SDK_INT < 26) return;
        try {
            wm.startLocalOnlyHotspot(new WifiManager.LocalOnlyHotspotCallback() {
                @Override
                @SuppressWarnings("deprecation")
                public void onStarted(WifiManager.LocalOnlyHotspotReservation r) {
                    reservation = r;
                    String ssid, pass;
                    if (Build.VERSION.SDK_INT >= 30) {
                        SoftApConfiguration c = r.getSoftApConfiguration();
                        ssid = c == null ? null : c.getSsid();
                        pass = c == null ? null : c.getPassphrase();
                    } else {
                        WifiConfiguration c = r.getWifiConfiguration();
                        ssid = c == null ? null : c.SSID;
                        pass = c == null ? null : c.preSharedKey;
                    }
                    if (ssid == null || pass == null) {
                        cb.onFailed(text(R.string.hotspot_failed));
                        return;
                    }
                    waitForAddress(r, ssid, pass, cb, 20);
                }

                @Override
                public void onFailed(int reason) {
                    Log.w(TAG, "Hotspot start failed: " + reason);
                    int message;
                    switch (reason) {
                        case ERROR_NO_CHANNEL: message = R.string.hotspot_no_channel; break;
                        case ERROR_INCOMPATIBLE_MODE: message = R.string.hotspot_busy; break;
                        case ERROR_TETHERING_DISALLOWED: message = R.string.hotspot_restricted; break;
                        default: message = R.string.hotspot_failed;
                    }
                    cb.onFailed(text(message));
                }

                @Override
                public void onStopped() {
                    // The system withdrew it (tethering, Wi-Fi switched off). After our own stop() it is already null.
                    if (reservation == null) return;
                    reservation = null;
                    cb.onFailed(text(R.string.hotspot_stopped));
                }
            }, main);
        } catch (RuntimeException e) {
            Log.w(TAG, "Hotspot start failed", e);
            cb.onFailed(text(e instanceof SecurityException
                    ? R.string.err_location_permission : R.string.hotspot_failed));
        }
    }

    // The local-only hotspot callback can precede its network interface getting an IPv4 address.
    private void waitForAddress(Object owner, String ssid, String pass, Callback cb, int remaining) {
        if (owner != reservation) return;
        String ip = apAddress();
        if (ip != null) {
            Log.i(TAG, "local-only hotspot up: " + ssid + " at " + ip);
            cb.onStarted(ssid, pass, macOf(ip), ip);
        } else if (remaining > 0) {
            main.postDelayed(() -> waitForAddress(owner, ssid, pass, cb, remaining - 1), 250);
        } else {
            cb.onFailed(text(R.string.hotspot_failed));
        }
    }

    // ---- API 16–25 -----------------------------------------------------------------------------

    private void startLegacy(final String ssid, final String passphrase, final Callback cb) {
        new Thread(() -> {
            try {
                WifiConfiguration c = new WifiConfiguration();
                c.SSID = ssid;
                c.preSharedKey = passphrase;
                c.allowedKeyManagement.clear();
                c.allowedKeyManagement.set(4); // WifiConfiguration.KeyMgmt.WPA2_PSK (hidden constant)
                c.allowedAuthAlgorithms.set(WifiConfiguration.AuthAlgorithm.OPEN);
                if (wm.isWifiEnabled()) wm.setWifiEnabled(false); // AP and station are exclusive here
                Method m = wm.getClass().getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class);
                Object ok = m.invoke(wm, c, true);
                if (!Boolean.TRUE.equals(ok)) throw new IllegalStateException("setWifiApEnabled returned " + ok);
                Method state = wm.getClass().getMethod("getWifiApState");
                long deadline = System.currentTimeMillis() + 10000;
                int st = -1;
                while (System.currentTimeMillis() < deadline) {
                    st = (Integer) state.invoke(wm);
                    if (st == 13 || st == 3) break; // WIFI_AP_STATE_ENABLED is 13 on 4.x (3 on very old builds)
                    Thread.sleep(250);
                }
                if (st != 13 && st != 3) throw new IllegalStateException("hotspot did not come up (state " + st + ")");
                legacyStarted = true;
                String ip = null;
                for (int i = 0; i < 20 && ip == null; i++) {
                    ip = apAddress();
                    if (ip == null) Thread.sleep(250);
                }
                final String ipFinal = ip == null ? "192.168.43.1" : ip; // Android's default tethering address
                Log.i(TAG, "legacy hotspot up: " + ssid + " at " + ipFinal + (ip == null ? " (assumed)" : ""));
                main.post(() -> cb.onStarted(ssid, passphrase, macOf(ipFinal), ipFinal));
            } catch (final Exception e) {
                Log.w(TAG, "legacy hotspot failed", e);
                main.post(() -> cb.onFailed(text(R.string.hotspot_failed)));
            }
        }, "hotspot").start();
    }

    public void stop() {
        if (direct != null) { direct.stop(); return; }
        if (Build.VERSION.SDK_INT >= 26) {
            if (reservation != null) {
                try {
                    ((WifiManager.LocalOnlyHotspotReservation) reservation).close();
                } catch (RuntimeException ignored) {
                }
                reservation = null;
            }
            return;
        }
        if (legacyStarted && wm != null) {
            legacyStarted = false;
            try {
                Method m = wm.getClass().getMethod("setWifiApEnabled", WifiConfiguration.class, boolean.class);
                m.invoke(wm, null, false);
            } catch (Exception e) {
                Log.w(TAG, "disable hotspot: " + e);
            }
        }
    }

    /** IPv4 address of the AP interface, see {@link #apAddress(Map)}. */
    static String apAddress() {
        Map<String, List<InetAddress>> interfaces = new LinkedHashMap<>();
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                interfaces.put(ni.getName(), Collections.list(ni.getInetAddresses()));
            }
        } catch (Exception ignored) {
        }
        return apAddress(interfaces);
    }

    /**
     * A private IPv4 address on an interface named wlan, ap, swlan or softap. With Wi-Fi client and hotspot
     * running together (Android 11+) wlan0 is the station and the AP is another interface, so wlan0 counts
     * only when no other one has such an address (older devices run their AP on wlan0).
     */
    static String apAddress(Map<String, List<InetAddress>> interfaces) {
        String wlan0 = null;
        for (Map.Entry<String, List<InetAddress>> e : interfaces.entrySet()) {
            String n = e.getKey().toLowerCase(Locale.ROOT);
            if (!(n.startsWith("wlan") || n.startsWith("ap") || n.startsWith("swlan") || n.startsWith("softap"))) continue;
            for (InetAddress a : e.getValue()) {
                if (!(a instanceof Inet4Address) || !a.isSiteLocalAddress()) continue;
                if (!n.equals("wlan0")) return a.getHostAddress();
                if (wlan0 == null) wlan0 = a.getHostAddress();
            }
        }
        return wlan0;
    }

    /** MAC of the interface holding {@code ip}, as "aa:bb:cc:dd:ee:ff"; empty when unknown (API 23+ hides it). */
    static String macOf(String ip) {
        if (ip == null) return "";
        try {
            for (NetworkInterface ni : Collections.list(NetworkInterface.getNetworkInterfaces())) {
                for (InetAddress a : Collections.list(ni.getInetAddresses())) {
                    if (ip.equals(a.getHostAddress())) {
                        byte[] mac = ni.getHardwareAddress();
                        if (mac == null) return "";
                        StringBuilder sb = new StringBuilder();
                        for (byte b : mac) sb.append(sb.length() == 0 ? "" : ":").append(String.format(Locale.US, "%02x", b & 0xFF));
                        return sb.toString();
                    }
                }
            }
        } catch (Exception ignored) {
        }
        return "";
    }
}
