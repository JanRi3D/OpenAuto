package me.ri3d.openauto.wireless;

import org.junit.Test;
import static org.junit.Assert.*;

public class StartupTest {
    @Test public void onlyChosenDeviceCanStartProjection() {
        assertTrue(Startup.matches("AA:BB:01", "aa:bb:01"));
        assertFalse(Startup.matches("AA:BB:01", "AA:BB:02"));
        assertFalse(Startup.matches("", ""));
        assertFalse(Startup.matches(null, "AA:BB:01"));
    }
    @Test public void ignoresUnknownNetworksAndHandlesQuotedNames() {
        assertTrue(Startup.onNetwork("Car WiFi", "\"Car WiFi\""));
        assertFalse(Startup.onNetwork("Car WiFi", "car wifi"));
        assertFalse(Startup.onNetwork("<unknown ssid>", "<unknown ssid>"));
        assertFalse(Startup.onNetwork("", null));
    }
    @Test public void launchAllowsAutomaticWithoutAnExistingNetwork() {
        assertTrue(Startup.canConnect(true, true, "", 0));
        assertFalse(Startup.canConnect(false, true, "", 0));
        assertFalse(Startup.canConnect(true, false, "localhost", 5277));
    }
    @Test public void savedPhonesAreUniqueRecentAndRestorableIncludingIPv6() {
        String list = SavedPhones.remember("", "a.local", 5277);
        list = SavedPhones.remember(list, "fd00::2", 5280);
        list = SavedPhones.remember(list, "A.local", 5277);
        SavedPhones.Phone[] phones = SavedPhones.read(list + ",bad,foo|0");
        assertEquals(2, phones.length);
        assertEquals("A.local:5277", phones[0].toString());
        assertEquals("[fd00::2]:5280", phones[1].toString());
        for (int i = 0; i < 10; i++) list = SavedPhones.remember(list, "car" + i, 5277);
        assertEquals(6, SavedPhones.read(list).length);
        assertEquals("car9:5277", SavedPhones.read(list)[0].toString());
    }
    @Test public void onlySelectedPhoneGetsAnIncomingPairingResponse() {
        assertFalse(Startup.acceptPairing("ABC", "DEF", true));
        assertFalse(Startup.acceptPairing(null, "ABC", false));
        assertTrue(Startup.acceptPairing(null, "ABC", true));
    }
    @Test public void groupMustBeOwnedAndReadyBeforeBroadcasting() {
        assertFalse(Startup.directReady(false, "DIRECT-aa", "12345678", "192.168.49.1"));
        assertFalse(Startup.directReady(true, "DIRECT-aa", null, "192.168.49.1"));
        assertFalse(Startup.directReady(true, "DIRECT-aa", "12345678", "0.0.0.0"));
        assertTrue(Startup.directReady(true, "DIRECT-aa", "12345678", "192.168.49.1"));
    }
}
