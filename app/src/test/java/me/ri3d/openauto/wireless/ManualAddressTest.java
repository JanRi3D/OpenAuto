package me.ri3d.openauto.wireless;

import org.junit.Test;

import static org.junit.Assert.*;

public class ManualAddressTest {
    @Test public void acceptsPhoneAddressesAndLocalNames() {
        for (String host : new String[]{"192.168.43.1", "10.0.2.2", "my-phone.local", "phone", "fe80::a", "::1"}) {
            assertTrue(host, ManualAddress.validHost(host));
        }
    }

    @Test public void rejectsTyposUrlsAndEmbeddedPorts() {
        for (String host : new String[]{"", "0.0.0.0", "255.255.255.255", "192.168.1", "256.0.1.1",
                "10..1.1", "10.1.2.999999999", "http://phone", "10.0.0.1:5277", "bad host", "bad::ip",
                "-name", "a..b", "192.168.1.1/"}) {
            assertFalse(host, ManualAddress.validHost(host));
        }
    }

    @Test public void displaysAddressesWithUnambiguousPorts() {
        assertEquals("10.0.2.2:5277", ManualAddress.endpoint("10.0.2.2", 5277));
        assertEquals("[fe80::a]:5277", ManualAddress.endpoint("fe80::a", 5277));
    }

    @Test public void requiresAValidTcpPort() {
        for (String bad : new String[]{"", "0", "-1", "65536", "99999999999", "abc", "+80"}) {
            assertEquals(-1, ManualAddress.port(bad));
        }
        assertEquals(1, ManualAddress.port("1"));
        assertEquals(5277, ManualAddress.port("5277"));
        assertEquals(65535, ManualAddress.port("65535"));
    }

    @Test public void formatsTheHotspotHintInAndroidByteOrder() {
        assertNull(ManualAddress.gateway(0));
        assertNull(ManualAddress.gateway(-1));
        assertEquals("192.168.43.1", ManualAddress.gateway(0x012ba8c0));
        assertEquals("10.0.2.254", ManualAddress.gateway(0xfe02000a));
    }
}
