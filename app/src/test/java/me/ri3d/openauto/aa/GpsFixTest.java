package me.ri3d.openauto.aa;

import org.junit.Test;
import me.ri3d.openauto.proto.ProtoReader;
import static org.junit.Assert.*;

public class GpsFixTest {
    @Test public void signedCoordinatesAndOptionalMeasurementUnits() {
        GpsFix fix = GpsFix.create(1700000000123L, 400, -12.3456789, 147.1234567, 3.25, -5.2, 1.25, 270.75);
        byte[] bytes = fix.encode().toBytes();
        ProtoReader r = new ProtoReader(bytes, 0, bytes.length);
        assertEquals(1700000000123L, r.nextField(1).int64());
        assertEquals(-123456789, r.nextField(2).int32());
        assertEquals(1471234567, r.nextField(3).int32());
        assertEquals(3250, r.nextField(4).int32());
        assertEquals(-520, r.nextField(5).int32());
        assertEquals(1250, r.nextField(6).int32());
        assertEquals(270750000, r.nextField(7).int32());
        assertFalse(r.next());
    }

    @Test public void dropInvalidStaleOrUnreliableFixes() {
        assertNull(sample(10001, 10, 1, 2));
        assertNull(sample(-3000, 10, 1, 2));
        assertNull(sample(0, Double.NaN, 1, 2));
        assertNull(sample(0, 91, 1, 2));
        assertNull(sample(0, 10, 181, 2));
        assertNull(sample(0, 10, 1, -3));
        assertNull(sample(0, 10, 1, 150));
        assertNull(sample(0, 10, 1, Double.POSITIVE_INFINITY));
    }

    @Test public void oldGpsWithoutAccuracyGetsConservativeUncertainty() {
        GpsFix fix = sample(10, 45, 80, Double.NaN);
        assertNotNull(fix);
        byte[] bytes = fix.encode().toBytes();
        ProtoReader r = new ProtoReader(bytes, 0, bytes.length);
        for (int i = 1; i <= 3; i++) r.nextField(i).skip();
        assertEquals(100000, r.nextField(4).int32());
        assertNull(sample(20000, 45, 80, Double.NaN));
    }

    @Test public void missingMotionMeasurementsStayAbsent() {
        byte[] bytes = sample(0, 0, 0, 5).encode().toBytes();
        ProtoReader r = new ProtoReader(bytes, 0, bytes.length);
        for (int i = 1; i <= 4; i++) r.nextField(i).skip();
        assertFalse(r.next());
    }

    private GpsFix sample(long age, double lat, double lon, double accuracy) {
        return GpsFix.create(1700000000123L, age, lat, lon, accuracy, Double.NaN, -1, 360);
    }
}
