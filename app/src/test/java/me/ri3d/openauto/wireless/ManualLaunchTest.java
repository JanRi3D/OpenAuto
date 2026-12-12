package me.ri3d.openauto.wireless;

import org.junit.Test;

import static me.ri3d.openauto.wireless.ManualLaunch.*;
import static org.junit.Assert.*;

public class ManualLaunchTest {
    @Test public void onlyStartForTheOptedInSavedManualTarget() {
        assertTrue(eligible(true, false, "phone.local", 5278));
        assertTrue(eligible(true, false, "192.168.1.15", 5277));
        assertFalse(eligible(false, false, "phone.local", 5278));
        assertFalse(eligible(true, true, "phone.local", 5278));
        assertFalse(eligible(true, false, "", 5277));
        assertFalse(eligible(true, false, "phone.local", 0));
        assertFalse(eligible(true, false, "127.0.0.1", 5277));
        assertFalse(eligible(true, false, "::1", 5277));
        assertFalse(eligible(true, false, "localhost", 5277));
    }

    @Test public void afterWifiIsReadyAllowThreeSecondsToCancelAndDialOnce() {
        ManualLaunch launch = new ManualLaunch(1000);
        assertEquals(WAITING, launch.tick(1000, false));
        assertEquals(3, launch.tick(3000, true));
        assertEquals(2, launch.tick(4100, true));
        assertEquals(1, launch.tick(5999, true));
        assertEquals(CONNECT, launch.tick(6000, true));
        assertEquals(STOP, launch.tick(7000, true));
    }

    @Test public void connectingJustBeforeTimeoutStillGivesTheFullCountdown() {
        ManualLaunch launch = new ManualLaunch(0);
        assertEquals(WAITING, launch.tick(14000, false));
        assertEquals(3, launch.tick(14500, true));
        assertEquals(1, launch.tick(16500, true));
        assertEquals(CONNECT, launch.tick(17500, true));
        assertEquals(STOP, launch.tick(19000, true));
    }

    @Test public void wifiLossRestartsCountdownAndWaitingIsBounded() {
        ManualLaunch launch = new ManualLaunch(100);
        assertEquals(3, launch.tick(100, true));
        assertEquals(WAITING, launch.tick(2600, false));
        assertEquals(3, launch.tick(3600, true));
        assertEquals(WAITING, launch.tick(6400, false));
        assertEquals(STOP, launch.tick(16100, true));
        assertEquals(STOP, launch.tick(18000, true));
    }
}
