package me.ri3d.openauto.wireless;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;
import static org.junit.Assert.fail;

import org.junit.Test;

import java.io.ByteArrayInputStream;
import java.io.ByteArrayOutputStream;
import java.io.IOException;
import java.io.InputStream;
import java.util.Arrays;
import java.util.Collections;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.atomic.AtomicBoolean;

/** The headset link that makes a phone look for wireless Android Auto, against a scripted phone. */
public class HandsFreeTest {
    private static final UUID MUSIC = UUID.fromString("0000110a-0000-1000-8000-00805f9b34fb");

    private static InputStream phone(String says) throws IOException { return new ByteArrayInputStream(says.getBytes("US-ASCII")); }

    @Test public void usesTheAssignedNumbers() {
        assertEquals("00001108-0000-1000-8000-00805f9b34fb", HandsFree.HEADSET.toString());
        assertEquals("00001112-0000-1000-8000-00805f9b34fb", HandsFree.HEADSET_GATEWAY.toString());
        assertEquals("0000111e-0000-1000-8000-00805f9b34fb", HandsFree.HANDS_FREE.toString());
        assertEquals("0000111f-0000-1000-8000-00805f9b34fb", HandsFree.HANDS_FREE_GATEWAY.toString());
    }

    @Test public void opensAHandsFreeConnection() throws Exception {
        ByteArrayOutputStream sent = new ByteArrayOutputStream();
        InputStream phone = phone("\r\n+BRSF: 871\r\n\r\nOK\r\n"
                + "\r\n+CIND: (\"call\",(0,1)),(\"service\",(0,1))\r\n\r\nOK\r\n"
                + "\r\n+CIND: 0,1\r\n\r\nOK\r\n"
                + "\r\n+CIEV: 2,1\r\n\r\nOK\r\n\r\nRING\r\n");
        HandsFree.open(phone, sent);
        assertEquals("AT+BRSF=0\rAT+CIND=?\rAT+CIND?\rAT+CMER=3,0,0,1\r", sent.toString("US-ASCII"));
        HandsFree.idle(phone); // the ring stays unanswered, the end is not an error
        assertEquals(-1, phone.read());
    }

    @Test(timeout = 5000) public void refusalHangUpAndNoiseEndTheExchange() throws Exception {
        for (String answer : new String[]{"\r\nERROR\r\n", "\r\n+CME ERROR: 3\r\n", "", "\r\n+BRSF: 1\r\n", new String(new char[5000]).replace('\0', 'x')}) {
            try {
                HandsFree.open(phone(answer), new ByteArrayOutputStream());
                fail(answer);
            } catch (IOException expected) {
            }
        }
    }

    @Test public void callsWhatThePhoneOffersButNeverAnIPhone() {
        assertEquals(Arrays.asList(HandsFree.HEADSET_GATEWAY, HandsFree.HANDS_FREE_GATEWAY), HandsFree.gateways(null));
        assertEquals(Collections.singletonList(HandsFree.HANDS_FREE_GATEWAY),
                HandsFree.gateways(Arrays.asList(MUSIC, HandsFree.HANDS_FREE_GATEWAY)));
        assertEquals(2, HandsFree.gateways(Collections.singletonList(MUSIC)).size()); // an incomplete list
        assertEquals(Collections.emptyList(), HandsFree.gateways(Arrays.asList(HandsFree.HANDS_FREE_GATEWAY, HandsFree.APPLE)));
        assertEquals(Collections.emptyList(), HandsFree.gateways(Collections.singletonList(HandsFree.APPLE)));
    }

    @Test public void aRadioWithItsOwnHandsFreeKeepsIt() {
        assertTrue(HandsFree.builtIn(Arrays.asList(MUSIC, HandsFree.HANDS_FREE)));
        assertFalse(HandsFree.builtIn(Arrays.asList(MUSIC, HandsFree.HANDS_FREE_GATEWAY))); // set up like a phone
        assertFalse(HandsFree.builtIn(null));
    }

    @Test(timeout = 5000) public void waitsForAPhoneThatReactsAndGivesUpOnOneThatDoesNot() throws Exception {
        AtomicBoolean live = new AtomicBoolean(true), asked = new AtomicBoolean();
        assertFalse(HandsFree.await(new CountDownLatch(1), asked, live, 5));
        asked.set(true);
        assertTrue(HandsFree.await(new CountDownLatch(1), asked, live, 5));
        assertFalse("used up", asked.get());
        assertFalse("hung up without asking", HandsFree.await(new CountDownLatch(0), asked, live, 5000));
        live.set(false); // on Wi-Fi: the server closes the link
        assertTrue(HandsFree.await(new CountDownLatch(0), asked, live, 5000));
    }
}
