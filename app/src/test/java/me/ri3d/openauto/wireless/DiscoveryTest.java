package me.ri3d.openauto.wireless;

import org.junit.Test;
import java.net.InetAddress;
import static org.junit.Assert.*;

public class DiscoveryTest {
    @Test public void onlyUsableServiceAddressesAreOffered() throws Exception {
        assertEquals("192.168.10.5", Discovery.address(InetAddress.getByName("192.168.10.5"), 5277));
        assertNull(Discovery.address(InetAddress.getByName("127.0.0.1"), 5277));
        assertNull(Discovery.address(InetAddress.getByName("224.0.0.1"), 5277));
        assertNull(Discovery.address(InetAddress.getByName("0.0.0.0"), 5277));
        assertNull(Discovery.address(InetAddress.getByName("192.168.10.5"), 0));
        assertNull(Discovery.address(null, 5277));
    }
}
