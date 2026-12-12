package me.ri3d.openauto.media;

import org.junit.Test;
import static org.junit.Assert.*;
import static me.ri3d.openauto.media.UsbVideoStartup.Action.*;

public class UsbVideoStartupTest {
    private final UsbVideoStartup video = new UsbVideoStartup();

    @Test public void phoneStartsButSendsNothing() {
        assertEquals(WAIT, video.tick(100, true, true, false, false));
        assertEquals(WAIT, video.tick(3099, true, true, false, false));
        assertEquals(REQUEST, video.tick(3100, true, true, false, false));
        assertEquals(WAIT, video.tick(7099, true, true, false, false));
        assertEquals(HELP, video.tick(7100, true, true, false, false));
        assertEquals(HELP, video.tick(60000, true, true, false, false));
    }

    @Test public void inputWithoutOutputGetsOneDecoderRetryEvenIfThePhoneRestarts() {
        assertEquals(WAIT, video.tick(0, true, true, false, true));
        assertEquals(REQUEST, video.tick(3000, true, true, false, true));
        assertEquals(WAIT, video.tick(3001, true, true, false, true));
        assertEquals(RESTART_DECODER, video.tick(7000, true, true, false, true));
        assertEquals(WAIT, video.tick(9000, true, true, false, true));
        assertEquals(HELP, video.tick(12000, true, true, false, true));
        assertEquals(HELP, video.tick(31000, true, true, false, true));
        assertEquals(WAIT, video.tick(32000, true, true, true, true));
    }

    @Test public void aStaticMapNeverTriggersRecovery() {
        video.tick(0, true, true, false, false);
        assertEquals(WAIT, video.tick(250, true, true, true, true));
        assertEquals(WAIT, video.tick(30000, true, true, true, true));
    }

    @Test public void permissionPromptsOrLeavingProjectionResetTheWait() {
        video.tick(0, true, true, false, false);
        assertEquals(WAIT, video.tick(3000, false, true, false, false));
        assertEquals(WAIT, video.tick(30000, true, true, false, false));
        assertEquals(REQUEST, video.tick(33000, true, true, false, false));
        video.reset();
        assertEquals(WAIT, video.tick(36000, true, true, false, false));
    }

    @Test public void noVideoFocusRequestsWithoutASurface() {
        video.tick(0, true, false, false, true);
        assertEquals(WAIT, video.tick(3000, true, false, false, true));
        assertEquals(HELP, video.tick(7000, true, false, false, true));
        assertEquals(WAIT, video.tick(7500, true, true, false, true));
        assertEquals(REQUEST, video.tick(10500, true, true, false, true));
    }
}
