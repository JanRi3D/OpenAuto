package me.ri3d.openauto.wireless;

public final class Startup {
    private Startup() {}
    public static boolean matches(String selected, String device) {
        return selected != null && !selected.isEmpty() && selected.equalsIgnoreCase(device);
    }
    public static boolean onNetwork(String selected, String ssid) {
        if (ssid == null || selected == null || selected.isEmpty()) return false;
        if (ssid.startsWith("\"") && ssid.endsWith("\"") && ssid.length() >= 2) ssid = ssid.substring(1, ssid.length() - 1);
        return !"<unknown ssid>".equals(ssid) && selected.equals(ssid);
    }
    /**
     * Radios rarely boot with the car. Most sleep and tell their own apps about the ignition, each maker in
     * its own words. The manifest lists the same actions.
     */
    static final String[] IGNITION = {
            "android.intent.action.QUICKBOOT_POWERON", "com.htc.intent.action.QUICKBOOT_POWERON",
            "android.intent.action.ACTION_BOOT_IPO",       // MediaTek
            "autochips.intent.action.QB_POWERON",          // Autochips AC8
            "com.fyt.boot.ACCON", "com.glsx.boot.ACCON", "com.qf.action.ACC_ON", "xy.android.acc.on",
            "com.cayboy.action.ACC_ON", "com.carboy.action.ACC_ON", "com.microntek.startApp"};

    public static java.util.List<String> ignitionActions() { return java.util.Arrays.asList(IGNITION); }

    public static boolean canConnect(boolean enabled, boolean automatic, String host, int port) {
        return enabled && (automatic || ManualLaunch.eligible(true, false, host, port));
    }
    public static boolean acceptPairing(String selected, String device, boolean paired) {
        return paired && (selected == null || matches(selected, device));
    }
    public static boolean directReady(boolean owner, String name, String key, String ip) {
        return owner && name != null && !name.isEmpty() && key != null && key.length() >= 8
                && ip != null && ip.matches("[0-9.]+") && ManualAddress.validHost(ip);
    }
}
