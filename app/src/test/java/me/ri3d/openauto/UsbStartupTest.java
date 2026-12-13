package me.ri3d.openauto;

import android.content.Intent;
import org.junit.Test;

import static me.ri3d.openauto.ConnectionManager.Phase;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

public class UsbStartupTest {
    @Test public void aFreshAttachmentCanStartOrReplaceAnEmptyWirelessWait() {
        assertTrue(ConnectionManager.canAutoStartUsb(Phase.IDLE, true, Intent.FLAG_ACTIVITY_NEW_TASK));
        assertTrue(ConnectionManager.canAutoStartUsb(Phase.ERROR, true, 0));
        assertTrue(ConnectionManager.canAutoStartUsb(Phase.HOTSPOT, true, 0));
        assertTrue(ConnectionManager.canAutoStartUsb(Phase.WIRELESS_WAITING, true, 0));
    }

    @Test public void noRestartDuringAccessorySwitchOrAnotherConnection() {
        for (Phase phase : new Phase[]{Phase.USB_PERMISSION, Phase.USB_SWITCHING, Phase.CONNECTING,
                Phase.VERSION, Phase.HANDSHAKE, Phase.DISCOVERY, Phase.READY, Phase.PROJECTING, Phase.RECONNECTING}) {
            assertFalse(phase.name(), ConnectionManager.canAutoStartUsb(phase, true, 0));
        }
    }

    @Test public void disabledAndRestoredLaunchesNeverStartUsb() {
        for (Phase phase : Phase.values()) {
            assertFalse(ConnectionManager.canAutoStartUsb(phase, false, 0));
            assertFalse(ConnectionManager.canAutoStartUsb(phase, true,
                    Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY));
        }
    }
}
