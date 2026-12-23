package me.ri3d.openauto.settings;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertNull;

import org.junit.Test;

public class AmbientLightTest {
    @Test public void theFirstReadingCountsAtOnce() {
        AmbientLight.Level level = new AmbientLight.Level();
        assertNull(level.dark(0));
        level.read(5, 0);
        assertEquals(true, level.dark(0));
    }

    @Test public void aChangeHasToLastEvenWhenTheSensorFallsSilent() {
        AmbientLight.Level level = new AmbientLight.Level();
        level.read(500, 0);
        level.read(3, 1000);
        assertEquals(false, level.dark(5999));
        assertEquals(true, level.dark(6000)); // no further reading
        level.read(500, 7000);
        assertEquals(true, level.dark(7001));
        assertEquals(false, level.dark(12000));
    }

    @Test public void bridgesLampsAndTheRangeBetweenChangeNothing() {
        AmbientLight.Level level = new AmbientLight.Level();
        level.read(500, 0);
        level.read(3, 1000);
        level.read(400, 3000); // a bridge
        assertEquals(false, level.dark(60000));
        level.read(50, 61000); // neither dark nor light
        assertEquals(false, level.dark(90000));
        level.read(3, 91000);
        assertEquals(true, level.dark(96000));
        level.read(50, 97000);
        assertEquals(true, level.dark(120000));
        level.read(200, 121000); // a street lamp
        level.read(2, 122000);
        assertEquals(true, level.dark(130000));
    }

    @Test public void aChangeThatWasDueIsNotLostToTheNextReading() {
        AmbientLight.Level level = new AmbientLight.Level();
        level.read(500, 0);
        level.read(3, 1000);
        level.read(500, 10000); // dark for nine seconds, and nobody asked
        assertEquals(true, level.dark(10001));
        assertEquals(false, level.dark(15000));
    }
}
