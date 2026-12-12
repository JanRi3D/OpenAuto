package me.ri3d.openauto;

import java.net.InetAddress;

import org.junit.Test;
import static org.junit.Assert.*;

public class RadioGpsTest {
    @Test public void manualConnectionMustMatchSavedEndpoint() {
        assertTrue(RadioGps.savedEndpoint("192.168.10.3", 5277, "192.168.10.3", 5277));
        assertFalse(RadioGps.savedEndpoint("192.168.10.4", 5277, "192.168.10.3", 5277));
        assertFalse(RadioGps.savedEndpoint("192.168.10.3", 5278, "192.168.10.3", 5277));
        assertFalse(RadioGps.savedEndpoint(null, 5277, "", 5277));
    }

    @Test public void checkTheConnectedPeerEvenWhenTheNameMatches() throws Exception {
        InetAddress local = InetAddress.getByName("192.168.10.2");
        assertTrue(RadioGps.externalPeer(InetAddress.getByName("192.168.10.3"), local));
        assertFalse(RadioGps.externalPeer(local, local));
        assertFalse(RadioGps.externalPeer(InetAddress.getByName("127.0.0.1"), local));
        assertFalse(RadioGps.externalPeer(InetAddress.getByName("0:0:0:0:0:0:0:1"), local));
        assertFalse(RadioGps.externalPeer(null, local));
    }
}
