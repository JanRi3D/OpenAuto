package me.ri3d.openauto;

import org.junit.After;
import org.junit.Test;

import static me.ri3d.openauto.ProjectionOwner.*;
import static org.junit.Assert.*;

public class ProjectionOwnerTest {
    @After public void release() {
        for (ProjectionOwner session : values()) session.release();
    }

    @Test public void playbackBlocksNewAttemptsUntilTheDecoderExits() {
        assertTrue(PLAYBACK.acquire());
        assertTrue(blocksAndroidAuto());
        assertFalse(PLAYBACK.acquire());
        assertFalse(CARPLAY.acquire());
        assertFalse(ANDROID_AUTO.acquire());
        PLAYBACK.release();
        assertFalse(blocksAndroidAuto());
    }

    @Test public void onlyTheOwnerCanReleaseTheSession() {
        assertTrue(CARPLAY.acquire());
        ANDROID_AUTO.release();
        assertTrue(CARPLAY.active());
        assertFalse(ANDROID_AUTO.acquire());
        CARPLAY.release();
        assertTrue(ANDROID_AUTO.acquire());
        assertFalse(CARPLAY.acquire());
        assertTrue("Android Auto can switch phones", ANDROID_AUTO.acquire());
    }
}
