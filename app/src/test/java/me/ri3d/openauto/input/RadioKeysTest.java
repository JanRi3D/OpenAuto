package me.ri3d.openauto.input;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertNotEquals;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.util.Collections;
import java.util.HashMap;
import java.util.LinkedHashMap;
import java.util.Map;

public class RadioKeysTest {
    private static final String ACTION = "com.microntek.irkeyDown";

    @Test public void theSameButtonAlwaysHasTheSameName() {
        Map<String, Object> one = new LinkedHashMap<>(), other = new LinkedHashMap<>();
        one.put("keyCode", 22);
        one.put("source", "wheel");
        one.put("time", 123456L);
        other.put("time", 999999L);
        other.put("source", "wheel");
        other.put("keyCode", 22);
        assertEquals("com.microntek.irkeyDown keyCode=22 source=wheel", RadioKeys.identity(ACTION, one));
        assertEquals(RadioKeys.identity(ACTION, one), RadioKeys.identity(ACTION, other));
    }

    @Test public void anotherButtonOrItsReleaseIsSomethingElse() {
        Map<String, Object> press = new HashMap<>();
        press.put("key", (byte) 3);
        press.put("down", true);
        Map<String, Object> release = new HashMap<>(press), next = new HashMap<>(press);
        release.put("down", false);
        next.put("key", (byte) 4);
        assertNotEquals(RadioKeys.identity("a", press), RadioKeys.identity("a", release));
        assertNotEquals(RadioKeys.identity("a", press), RadioKeys.identity("a", next));
        assertNotEquals(RadioKeys.identity("a", press), RadioKeys.identity("b", press));
    }

    @Test public void oddValuesCannotGrowTheName() {
        Map<String, Object> odd = new HashMap<>();
        odd.put("object", new Object());
        odd.put("none", null);
        odd.put("long", new String(new char[500]));
        assertEquals("a", RadioKeys.identity("a", odd));
        for (int i = 0; i < 100; i++) odd.put("key" + i, i);
        assertEquals(200, RadioKeys.identity("a", odd).length());
    }

    @Test public void labelsShowWhatDiffers() {
        assertEquals("keyCode=22", RadioKeys.label(RadioKeys.identity(ACTION, Collections.singletonMap("keyCode", (Object) 22))));
        assertEquals("next", RadioKeys.label("com.eryanet.music.next"));
    }

    @Test public void aHeldButtonCountsOnce() {
        RadioKeys.Held held = new RadioKeys.Held();
        assertTrue(held.fresh("a", 0));
        for (int t = 100; t <= 1000; t += 100) assertFalse(held.fresh("a", t));
        assertTrue(held.fresh("a", 1200)); // pressed again
        assertTrue(held.fresh("b", 1210)); // another one
    }
}
