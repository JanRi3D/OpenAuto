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
