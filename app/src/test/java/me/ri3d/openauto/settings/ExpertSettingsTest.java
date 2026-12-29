package me.ri3d.openauto.settings;

import org.junit.Test;

import java.util.Arrays;
import java.util.HashSet;
import java.util.Set;

import static org.junit.Assert.*;

public class ExpertSettingsTest {
    @Test public void onlyTheExactCodeUnlocksExpertSettings() {
        assertTrue(ExpertSettings.acceptsCode("1001"));
        assertFalse(ExpertSettings.acceptsCode(null));
        for (String invalid : new String[]{"", "1", "10", "100", "1000", "1002", "01001",
                "10010", " 1001", "1001 ", "1001\n", "+1001", "1OO1", "１００１"}) {
            assertFalse(invalid, ExpertSettings.acceptsCode(invalid));
        }
    }

    @Test public void recoveryOnlyResetsExpertOverrides() {
        Set<String> expected = new HashSet<>(Arrays.asList(
                Prefs.VIDEO_OUT, Prefs.DECODER, Prefs.HEVC, Prefs.YOUTUBE,
                Prefs.MUSIC_STREAM, Prefs.VOICE_STREAM, Prefs.ALERT_STREAM, Prefs.AUDIO_FOCUS, Prefs.AAC,
                Prefs.INPUT_SOURCE, Prefs.ECHO, Prefs.NOISE, Prefs.GAIN,
                Prefs.DIRECT, Prefs.PREFER_5));
        assertEquals(expected, new HashSet<>(ExpertSettings.OVERRIDE_KEYS));
        assertEquals(expected.size(), ExpertSettings.OVERRIDE_KEYS.size());
    }
}
