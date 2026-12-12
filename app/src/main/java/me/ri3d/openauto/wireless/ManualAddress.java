package me.ri3d.openauto.wireless;

import java.net.InetAddress;
import java.net.UnknownHostException;

/** Validation for manual Wi-Fi. Typing an address never triggers a DNS lookup or a connection. */
public final class ManualAddress {
    private ManualAddress() {}

    public static boolean validHost(String host) {
        if (host.isEmpty() || host.length() > 253) return false;
        if (host.indexOf(':') >= 0) {
            if (!host.matches("[0-9a-fA-F:.]+")) return false;
            try {
                InetAddress.getByName(host); // colon and numeric characters only: IPv6 literal
                return true;
            } catch (UnknownHostException e) {
                return false;
            }
        }
        String[] parts = host.split("\\.", -1);
        if (host.matches("[0-9.]+")) {
            if (parts.length != 4 || host.equals("0.0.0.0") || host.equals("255.255.255.255")) return false;
            for (String part : parts) {
                if (part.isEmpty() || part.length() > 3 || Integer.parseInt(part) > 255) return false;
            }
            return true;
        }
        for (String part : parts) {
            if (!part.matches("[a-zA-Z0-9-]{1,63}") || part.startsWith("-") || part.endsWith("-")) return false;
        }
        return true;
    }

    public static String endpoint(String host, int port) {
        return (host.indexOf(':') >= 0 ? "[" + host + "]" : host) + ":" + port;
    }

    /** -1 means the input must be corrected before saving. */
    public static int port(String input) {
        if (!input.matches("[0-9]{1,5}")) return -1;
        int port = Integer.parseInt(input);
        return port >= 1 && port <= 65535 ? port : -1;
    }

    /** A DHCP gateway may be the phone only if the radio joined the phone's hotspot. */
    public static String gateway(int address) {
        if (address == 0 || address == -1) return null;
        return (address & 255) + "." + ((address >>> 8) & 255) + "."
                + ((address >>> 16) & 255) + "." + (address >>> 24);
    }
}
