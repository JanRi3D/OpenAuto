package me.ri3d.openauto.wireless;

import java.io.IOException;
import java.io.InputStream;
import java.io.OutputStream;
import java.nio.charset.Charset;
import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collection;
import java.util.List;
import java.util.UUID;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

/**
 * The car's end of a Bluetooth headset link. A phone looks for wireless Android Auto when a headset or
 * car kit connects, so OpenAuto poses as one until the phone is on Wi-Fi. It cannot carry call audio:
 * the link must not outlive that moment, and a radio with a hands-free service of its own keeps its own.
 */
final class HandsFree {
    /** What the car offers: a plain headset, which needs no opening exchange when the phone calls first. */
    static final UUID HEADSET = service(0x1108);
    static final UUID HANDS_FREE = service(0x111E);
    /** The matching services on the phone. */
    static final UUID HEADSET_GATEWAY = service(0x1112), HANDS_FREE_GATEWAY = service(0x111F);
    /** Only Apple devices offer this one. */
    static final UUID APPLE = UUID.fromString("00000000-deca-fade-deca-deafdecacafe");

    private static final Charset ASCII = Charset.forName("US-ASCII");
    private static final int MAX_LINE = 1024;

    private HandsFree() {}

    private static UUID service(int number) {
        return new UUID((long) number << 32 | 0x1000, 0x800000805F9B34FBL);
    }

    /** Whether the radio's own Bluetooth already plays the car kit. {@code offered} is null when unknown. */
    static boolean builtIn(Collection<UUID> offered) {
        return offered != null && (offered.contains(HANDS_FREE) || offered.contains(HEADSET));
    }

    /** The services to call on a phone, simplest first. {@code offered} is null when Android has no list. */
    static List<UUID> gateways(Collection<UUID> offered) {
        List<UUID> all = Arrays.asList(HEADSET_GATEWAY, HANDS_FREE_GATEWAY);
        if (offered == null) return all;
        List<UUID> known = new ArrayList<>(all);
        if (offered.contains(APPLE)) known.clear();
        else if (known.retainAll(offered) && known.isEmpty()) return all; // an incomplete list
        return known;
    }

    /**
     * Opens a hands-free connection. The phone counts the car as connected after four answered commands:
     * features (none here, which also leaves out the optional steps), the names of its indicators, their
     * values, and the request to report changes.
     */
    static void open(InputStream in, OutputStream out) throws IOException {
        for (String command : new String[]{"AT+BRSF=0", "AT+CIND=?", "AT+CIND?", "AT+CMER=3,0,0,1"}) {
            out.write((command + "\r").getBytes(ASCII));
            out.flush();
            String answer;
            do {
                answer = line(in);
                if (answer == null) throw new IOException("the phone hung up after " + command);
                if (answer.startsWith("ERROR") || answer.startsWith("+CME ERROR")) {
                    throw new IOException("the phone refused " + command);
                }
            } while (!answer.equals("OK"));
        }
    }

    /** Reads past rings and signal levels until the phone or {@link WirelessServer} closes the link. */
    static void idle(InputStream in) throws IOException {
        byte[] ignored = new byte[256];
        while (in.read(ignored) >= 0) { }
    }

    /** The next line with text, or null at the end. Answers are framed by CR LF on both sides. */
    private static String line(InputStream in) throws IOException {
        StringBuilder text = new StringBuilder();
        for (int c; (c = in.read()) >= 0; ) {
            if (c != '\r' && c != '\n') {
                if (text.length() == MAX_LINE) throw new IOException("the phone sent an endless line");
                text.append((char) c);
            } else if (text.length() > 0) return text.toString().trim();
        }
        return null;
    }

    /**
     * Waits for a phone to act on the link. Every request for the Wi-Fi credentials ({@code asked}) buys
     * it another {@code roundMs} to join. Returns whether the phone reacted at all.
     */
    static boolean await(CountDownLatch hungUp, AtomicBoolean asked, AtomicBoolean live, long roundMs) throws InterruptedException {
        boolean answered = false;
        while (!hungUp.await(roundMs, TimeUnit.MILLISECONDS)) {
            if (!asked.getAndSet(false)) break;
            answered = true;
        }
        return answered || asked.get() || !live.get();
    }
}
