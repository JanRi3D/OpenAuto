package me.ri3d.openauto.wireless;

import java.net.InetAddress;

/** A discovered endpoint still has to be chosen in the guide before it can be used. */
public final class Discovery {
    private Discovery() {}

    public static String address(InetAddress host, int port) {
        if (host == null || host.isAnyLocalAddress() || host.isLoopbackAddress() || host.isMulticastAddress()
                || port < 1 || port > 65535) return null;
        String address = host.getHostAddress();
        return address != null && ManualAddress.validHost(address) ? address : null;
    }
}
