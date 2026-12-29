package me.ri3d.openauto.aa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertTrue;

import java.io.ByteArrayOutputStream;
import java.io.DataInputStream;
import java.io.IOException;
import java.io.OutputStream;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.Random;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import me.ri3d.openauto.proto.ProtoReader;
import me.ri3d.openauto.proto.ProtoWriter;

/**
 * A scripted phone for one TCP connection, written independently of the production framing code
 * (own frame parser/builder, JSSE TLS server). It plays the phone's half of the startup in {@link Session}.
 * With {@code video} set it streams those H.264 access units at {@code videoFps} after video START; without
 * it sends one random 100 KB "frame". It checks OUR side of the protocol only; it cannot prove what
 * Google's app does.
 */
final class FakePhone implements Runnable {
    final ServerSocket server;
    final LoopbackTlsServer tls;
    final List<byte[]> video;
    final boolean verbose;
    Socket sock;
    DataInputStream in;
    OutputStream out;
    final List<String> events = Collections.synchronizedList(new ArrayList<>());
    final CountDownLatch mediaAcked = new CountDownLatch(1), audioAcked = new CountDownLatch(1),
            micData = new CountDownLatch(1), bound = new CountDownLatch(1), sensors = new CountDownLatch(2),
            pinged = new CountDownLatch(1), shutdownAcked = new CountDownLatch(1), focusResp = new CountDownLatch(1),
            finished = new CountDownLatch(1);
    volatile Exception error;
    volatile long videoAcks, touches, videoSent, videoHeldBack;
    /** >= 0: stream media audio, stalling this long every 5 s; afterwards send the held-back packets at once (burst) or skip them. */
    int audioStallMs = -1;
    boolean audioBurst;
    int audioFrames = 2048;
    volatile int musicCodec;
    final List<Integer> inputCodes = new ArrayList<>();
    volatile boolean gpsOffered;
    /** What the head unit calls itself: car make 2 and model 3, head unit make 7 and model 8, display name 14. */
    final java.util.Map<Integer, String> identity = new java.util.concurrent.ConcurrentSkipListMap<>();
    boolean requestGps;
    final CountDownLatch gotFix = new CountDownLatch(1);
    final java.util.concurrent.BlockingQueue<byte[]> inputPackets = new java.util.concurrent.LinkedBlockingQueue<>();
    boolean badAacConfig, waitForPlay;
    List<byte[]> aac;
    int ackDelayMs;
    int videoFps = 30;
    /** Deliver frames late and in bursts like a busy Wi-Fi network: most by up to a quarter of this, one in eight by all of it. */
    int videoJitterMs;
    volatile long audioSent, audioAcks;
    // Send AV_START as usual, then withhold video until the receiver requests focus again.
    int silentVideoStarts;
    final CountDownLatch firstVideoFocus = new CountDownLatch(1);
    private boolean videoConfigured;
    private volatile int streamGeneration;
    final Window videoWindow = new Window(), audioWindow = new Window();

    /** Simulate return-path latency without sleeping the phone's reader or blocking the other stream. */
    static final class Window {
        int limit;
        private final ArrayDeque<Long> due = new ArrayDeque<>();
        private long returned;

        synchronized void acknowledge(long availableAtNs) {
            due.addLast(availableAtNs);
        }

        synchronized boolean full(long sent, long nowNs) {
            while (!due.isEmpty() && nowNs - due.peekFirst() >= 0) {
                due.removeFirst();
                returned++;
            }
            return sent - returned >= limit;
        }
    }
    private boolean tlsStarted;
    private volatile boolean streaming;
    private Thread streamer;
    private final Random rnd = new Random(42);

    FakePhone(TlsCredentials creds, ServerSocket server, List<byte[]> video, boolean verbose) throws Exception {
        this.server = server;
        this.tls = new LoopbackTlsServer();
        this.video = video;
        this.verbose = verbose;
    }

    public void run() {
        try {
            sock = server.accept();
            sock.setTcpNoDelay(true);
            in = new DataInputStream(sock.getInputStream());
            out = sock.getOutputStream();
            say("head unit connected from " + sock.getRemoteSocketAddress());
            while (readMessage()) { /* loop */ }
        } catch (Exception e) {
            if (!(e instanceof java.io.EOFException || e instanceof java.net.SocketException)) error = e;
        } finally {
            streaming = false;
            say("connection ended" + (error == null ? "" : ": " + error));
            finished.countDown();
        }
    }

    private void say(String s) {
        events.add(s);
        if (verbose) System.out.println("[fake-phone] " + s);
    }

    /** Own frame parser, independent of FrameAssembler. */
    private boolean readMessage() throws Exception {
        ByteArrayOutputStream msg = new ByteArrayOutputStream();
        int channel = -1;
        boolean control = false;
        while (true) {
            byte[] h = new byte[4];
            try { in.readFully(h); } catch (java.io.EOFException e) { return false; }
            int ch = h[0] & 0xFF, flags = h[1] & 0xFF, len = ((h[2] & 0xFF) << 8) | (h[3] & 0xFF);
            if ((flags & 3) == Wire.FRAME_FIRST) in.readFully(new byte[4]);
            byte[] payload = new byte[len];
            in.readFully(payload);
            if ((flags & Wire.FLAG_ENCRYPTED) != 0) payload = tls.decrypt(payload);
            if (channel >= 0 && channel != ch) throw new IOException("interleaved channels from head unit");
            channel = ch;
            control = (flags & Wire.FLAG_CONTROL) != 0;
            msg.write(payload);
            int type = flags & 3;
            if (type == Wire.FRAME_BULK || type == Wire.FRAME_LAST) break;
        }
        byte[] m = msg.toByteArray();
        int id = ((m[0] & 0xFF) << 8) | (m[1] & 0xFF);
        handle(channel, control, id, m, 2, m.length - 2);
        return true;
    }

    /** Synchronized: encrypt + write must be atomic per message, the TLS server is shared by threads. */
    synchronized void send(int channel, boolean control, int id, byte[] body, boolean encrypted) throws Exception {
        byte[] full = new byte[body.length + 2];
        full[0] = (byte) (id >> 8);
        full[1] = (byte) id;
        System.arraycopy(body, 0, full, 2, body.length);
        int chunks = Math.max(1, (full.length + 16383) / 16384);
        for (int i = 0; i < chunks; i++) {
            int off = i * 16384, len = Math.min(16384, full.length - off);
            byte[] plain = java.util.Arrays.copyOfRange(full, off, off + len);
            byte[] payload = encrypted ? tls.encrypt(plain) : plain;
            int type = chunks == 1 ? Wire.FRAME_BULK : i == 0 ? Wire.FRAME_FIRST : i == chunks - 1 ? Wire.FRAME_LAST : Wire.FRAME_MIDDLE;
            int flags = type | (control ? Wire.FLAG_CONTROL : 0) | (encrypted ? Wire.FLAG_ENCRYPTED : 0);
            ByteArrayOutputStream f = new ByteArrayOutputStream();
            f.write(channel); f.write(flags); f.write(payload.length >> 8); f.write(payload.length);
            if (type == Wire.FRAME_FIRST) { f.write(full.length >>> 24); f.write(full.length >>> 16); f.write(full.length >>> 8); f.write(full.length); }
            f.write(payload);
            out.write(f.toByteArray());
            out.flush();
        }
    }

    static byte[] proto(ProtoWriter w) {
        return w.toBytes();
    }

    void subscribeGps() throws Exception {
        send(Wire.CH_SENSOR, false, Wire.SENSOR_START_REQUEST, proto(new ProtoWriter().uint(1, 1).uint(2, 1000)), true);
    }

    private void handle(int ch, boolean control, int id, byte[] d, int off, int len) throws Exception {
        if (!(ch == Wire.CH_VIDEO && id == Wire.AV_MEDIA_ACK) && !(ch == Wire.CH_INPUT && id == Wire.INPUT_EVENT)) {
            events.add(ch + ":" + Integer.toHexString(id));
        }
        if (ch == Wire.CH_CONTROL) {
            switch (id) {
                case Wire.VERSION_REQUEST:
                    assertEquals(4, len);
                    say("version request " + (d[off] << 8 | d[off + 1]) + "." + (d[off + 2] << 8 | d[off + 3]));
                    send(0, false, Wire.VERSION_RESPONSE, new byte[]{0, 1, 0, 1, 0, 0}, false);
                    break;
                case Wire.SSL_HANDSHAKE: {
                    if (!tlsStarted) { tls.startHandshake(); tlsStarted = true; }
                    byte[] reply = tls.exchange(java.util.Arrays.copyOfRange(d, off, off + len));
                    say("tls handshake flight in " + len + " B, out " + reply.length + " B");
                    if (reply.length > 0) send(0, false, Wire.SSL_HANDSHAKE, reply, false);
                    break;
                }
                case Wire.AUTH_COMPLETE:
                    assertEquals(0, new ProtoReader(d, off, len).nextField(1).int32());
                    say("auth complete; cipher " + tls.ssl.getSession().getProtocol() + " " + tls.ssl.getSession().getCipherSuite());
                    send(0, false, Wire.SERVICE_DISCOVERY_REQUEST, proto(new ProtoWriter().string(4, "Fake Phone").string(5, "Test")), true);
                    break;
                case Wire.SERVICE_DISCOVERY_RESPONSE: {
                    List<Integer> channels = new ArrayList<>();
                    ProtoReader r = new ProtoReader(d, off, len);
                    while (r.next()) {
                        if (r.field() == 1) {
                            ProtoReader cd = r.message(new ProtoReader());
                            int channel = -1;
                            while (cd.next()) {
                                if (cd.field() == 1) {
                                    channel = cd.int32();
                                    channels.add(channel);
                                } else if (cd.field() == 2 && channel == Wire.CH_SENSOR) {
                                    ProtoReader sensors = cd.message(new ProtoReader());
                                    while (sensors.next()) {
                                        if (sensors.field() != 1) { sensors.skip(); continue; }
                                        if (sensors.message(new ProtoReader()).nextField(1).int32() == 1) gpsOffered = true;
                                    }
                                    say("GPS offered " + gpsOffered);
                                } else if (cd.field() == 4 && channel == Wire.CH_INPUT) {
                                    ProtoReader input = cd.message(new ProtoReader());
                                    while (input.next()) {
                                        if (input.field() == 1) inputCodes.add(input.int32()); else input.skip();
                                    }
                                } else if (cd.field() == 3 && channel == Wire.CH_MEDIA_AUDIO) {
                                    musicCodec = cd.message(new ProtoReader()).nextField(1).int32();
                                    say("music codec " + musicCodec);
                                } else cd.skip();
                            }
                        } else if (r.field() == 2 || r.field() == 3 || r.field() == 7 || r.field() == 8 || r.field() == 14) {
                            identity.put(r.field(), r.string());
                        } else r.skip();
                    }
                    say("car and head unit " + identity);
                    say("discovery: channels " + channels);
                    events.add("channels=" + channels);
                    for (int c : channels) send(c, true, Wire.CHANNEL_OPEN_REQUEST, proto(new ProtoWriter().int32(1, 0).int32(2, c)), true);
                    break;
                }
                case Wire.PING_REQUEST:
                    pinged.countDown();
                    send(0, false, Wire.PING_RESPONSE, proto(new ProtoWriter().uint(1, System.currentTimeMillis())), true);
                    break;
                case Wire.AUDIO_FOCUS_RESPONSE:
                    assertEquals(Wire.AUDIO_FOCUS_STATE_GAIN, new ProtoReader(d, off, len).nextField(1).int32());
                    focusResp.countDown();
                    break;
                case Wire.SHUTDOWN_REQUEST:
                    say("head unit requested shutdown");
                    send(0, false, Wire.SHUTDOWN_RESPONSE, new byte[0], true);
                    break;
                case Wire.SHUTDOWN_RESPONSE:
                    shutdownAcked.countDown();
                    break;
                default:
                    say("unexpected control " + Integer.toHexString(id));
            }
            return;
        }
        if (id == Wire.CHANNEL_OPEN_REQUEST) return;
        if (id == Wire.CHANNEL_OPEN_RESPONSE) {
            assertTrue("open response must carry the CONTROL flag", control);
            assertEquals(0, new ProtoReader(d, off, len).nextField(1).int32());
            say("channel " + Wire.channelName(ch) + " open");
            if (ch == Wire.CH_SENSOR) {
                send(ch, false, Wire.SENSOR_START_REQUEST, proto(new ProtoWriter().uint(1, Wire.SENSOR_DRIVING_STATUS).uint(2, 0)), true);
                send(ch, false, Wire.SENSOR_START_REQUEST, proto(new ProtoWriter().uint(1, Wire.SENSOR_NIGHT_DATA).uint(2, 0)), true);
                if (requestGps && gpsOffered) subscribeGps();
            } else if (ch == Wire.CH_INPUT) {
                send(ch, false, Wire.BINDING_REQUEST, proto(new ProtoWriter().int32(1, Wire.BTN_TOGGLE_PLAY)), true);
            } else if (ch == Wire.CH_NAVIGATION) { // route started, turn left into Hauptstraße in 350 m
                send(ch, false, Wire.NAV_STATUS, proto(new ProtoWriter().uint(1, Wire.NAV_ACTIVE)), true);
                byte[] png = {(byte) 0x89, 'P', 'N', 'G'};
                send(ch, false, Wire.NAV_TURN, proto(new ProtoWriter().string(1, "Hauptstraße").uint(2, 1).uint(3, 4)
                        .bytes(4, png, 0, png.length).uint(5, 0).uint(6, 0)), true);
                send(ch, false, Wire.NAV_DISTANCE, proto(new ProtoWriter().uint(1, 352).uint(2, 25).uint(3, 350_000).uint(4, 1)), true);
            } else {
                send(ch, false, Wire.AV_SETUP_REQUEST, proto(new ProtoWriter().uint(1, ch == Wire.CH_MEDIA_AUDIO ? musicCodec : 0)), true);
            }
            return;
        }
        switch (ch) {
            case Wire.CH_SENSOR:
                if (id == Wire.SENSOR_EVENT) {
                    ProtoReader r = new ProtoReader(d, off, len);
                    r.next();
                    say("sensor event field " + r.field());
                    if (r.field() == 13 || r.field() == 10) sensors.countDown();
                    if (r.field() == 10) say("night mode " + r.message(new ProtoReader()).nextField(1).bool());
                    if (r.field() == 1) {
                        ProtoReader fix = r.message(new ProtoReader());
                        assertTrue(fix.nextField(1).int64() > 0);
                        assertTrue(Math.abs(fix.nextField(2).int64()) <= 900000000L);
                        assertTrue(Math.abs(fix.nextField(3).int64()) <= 1800000000L);
                        assertTrue(fix.nextField(4).int32() >= 0);
                        gotFix.countDown();
                    }
                }
                break;
            case Wire.CH_VIDEO:
                if (id == Wire.AV_SETUP_RESPONSE) {
                    ProtoReader setup = new ProtoReader(d, off, len);
                    assertEquals(Wire.AV_SETUP_OK, setup.nextField(1).int32());
                    videoWindow.limit = setup.nextField(2).int32();
                    videoConfigured = true;
                    events.add("video-configured");
                    say("video setup OK, max_unacked " + videoWindow.limit);
                    send(ch, false, Wire.AV_START, proto(new ProtoWriter().int32(1, 7).uint(2, 0)), true);
                    if (video == null) {
                        byte[] frame = new byte[8 + 100_000];
                        rnd.nextBytes(frame);
                        send(ch, false, Wire.AV_MEDIA_WITH_TIMESTAMP, frame, true);
                    } else if (silentVideoStarts == 0) {
                        startStreaming();
                    }
                } else if (id == Wire.AV_MEDIA_ACK) {
                    ProtoReader r = new ProtoReader(d, off, len);
                    assertEquals(7, r.nextField(1).int32());
                    assertEquals(1, r.nextField(2).int32());
                    videoAcks++;
                    videoWindow.acknowledge(System.nanoTime() + ackDelayMs * 1_000_000L);
                    mediaAcked.countDown();
                } else if (id == Wire.VIDEO_FOCUS_INDICATION) {
                    int mode = new ProtoReader(d, off, len).nextField(1).int32();
                    say("video focus " + (mode == Wire.VIDEO_FOCUS_FOCUSED ? "FOCUSED" : "UNFOCUSED"));
                    if (mode == Wire.VIDEO_FOCUS_FOCUSED) {
                        events.add("video-focused");
                        firstVideoFocus.countDown();
                    }
                    if (video != null && videoConfigured) {
                        if (mode == Wire.VIDEO_FOCUS_FOCUSED && !streaming) {
                            if (silentVideoStarts > 0) silentVideoStarts--;
                            else startStreaming();
                        }
                        if (mode == Wire.VIDEO_FOCUS_UNFOCUSED) streaming = false;
                    }
                }
                break;
            case Wire.CH_MEDIA_AUDIO:
                if (id == Wire.AV_SETUP_RESPONSE) {
                    ProtoReader setup = new ProtoReader(d, off, len);
                    assertEquals(Wire.AV_SETUP_OK, setup.nextField(1).int32());
                    audioWindow.limit = setup.nextField(2).int32();
                    say("audio setup OK, max_unacked " + audioWindow.limit);
                    send(ch, false, Wire.AV_START, proto(new ProtoWriter().int32(1, 3).uint(2, 0)), true);
                    if (musicCodec == 2) {
                        if (badAacConfig) {
                            send(ch, false, Wire.AV_MEDIA, new byte[]{0x12, 0x10}, true); // 44.1 kHz
                            break;
                        }
                        send(ch, false, Wire.AV_MEDIA, new byte[]{17, (byte) 144}, true);
                        audioFrames = 1024;
                    }
                    if (waitForPlay) break;
                    if (audioStallMs >= 0) streamAudio(); else send(ch, false, Wire.AV_MEDIA_WITH_TIMESTAMP, new byte[8 + 3840], true);
                } else if (id == Wire.AV_MEDIA_ACK) {
                    assertEquals(3, new ProtoReader(d, off, len).nextField(1).int32());
                    audioAcks++;
                    audioWindow.acknowledge(System.nanoTime() + ackDelayMs * 1_000_000L);
                    audioAcked.countDown();
                }
                break;
            case Wire.CH_AV_INPUT:
                if (id == Wire.AV_SETUP_RESPONSE) {
                    send(ch, false, Wire.AV_INPUT_OPEN_REQUEST, proto(new ProtoWriter().bool(1, true).bool(2, false).bool(3, false).int32(4, 1)), true);
                } else if (id == Wire.AV_INPUT_OPEN_RESPONSE) {
                    ProtoReader r = new ProtoReader(d, off, len);
                    r.nextField(1).int32();
                    int value = r.nextField(2).int32();
                    say("mic open response value " + value + (value == 0 ? " (OK)" : " (FAIL)"));
                    if (!verbose) assertEquals("mic open must succeed", 0, value);
                } else if (id == Wire.AV_MEDIA_WITH_TIMESTAMP) {
                    long ts = 0;
                    for (int i = 0; i < 8; i++) ts = (ts << 8) | (d[off + i] & 0xFF);
                    if (micData.getCount() > 0) say("mic data " + (len - 8) + " B, ts " + ts);
                    send(ch, false, Wire.AV_MEDIA_ACK, proto(new ProtoWriter().int32(1, 0).uint(2, 1)), true);
                    micData.countDown();
                }
                break;
            case Wire.CH_INPUT:
                if (id == Wire.BINDING_RESPONSE) {
                    assertEquals(0, new ProtoReader(d, off, len).nextField(1).int32());
                    bound.countDown();
                } else if (id == Wire.INPUT_EVENT) {
                    if (!verbose) inputPackets.add(java.util.Arrays.copyOfRange(d, off, off + len));
                    touches++;
                    events.add("touch");
                    if (verbose) {
                        ProtoReader r = new ProtoReader(d, off, len);
                        StringBuilder sb = new StringBuilder("input event");
                        while (r.next()) {
                            if (r.field() == 3) {
                                ProtoReader t = r.message(new ProtoReader());
                                while (t.next()) {
                                    if (t.field() == 1) {
                                        ProtoReader l = t.message(new ProtoReader());
                                        while (l.next()) { sb.append(' ').append(l.field() == 1 ? "x=" : l.field() == 2 ? "y=" : "id=").append(l.int32()); }
                                    } else if (t.field() == 3) sb.append(" action=").append(t.int32()); else t.skip();
                                }
                            } else if (r.field() == 4) {
                                ProtoReader buttons = r.message(new ProtoReader());
                                ProtoReader key = buttons.nextField(1).message(new ProtoReader());
                                int code = key.nextField(1).int32();
                                boolean pressed = key.nextField(2).bool();
                                sb.append(" button=").append(code).append(" pressed=").append(pressed);
                                if (waitForPlay && code == Wire.BTN_PLAY && !pressed) {
                                    waitForPlay = false;
                                    streamAudio();
                                }
                            } else if (r.field() == 6) {
                                ProtoReader wheel = r.message(new ProtoReader()).nextField(1).message(new ProtoReader());
                                sb.append(" wheel=").append(wheel.nextField(1).int32())
                                        .append(" delta=").append(wheel.nextField(2).int32());
                            } else r.skip();
                        }
                        say(sb.toString());
                    }
                }
                break;
            default:
                break;
        }
    }

    /**
     * Streams the file from its first access unit (a keyframe), like a phone that gained video focus.
     * Honours max_unacked the way the protocol intends: no new frame while that many are unacknowledged.
     */
    private void startStreaming() {
        streaming = true;
        final int generation = ++streamGeneration;
        streamer = new Thread(() -> {
            long nextFrame = System.nanoTime();
            final long started = nextFrame;
            final long period = 1_000_000_000L / videoFps;
            int i = 0;
            try {
                while (streaming && generation == streamGeneration) {
                    // Absolute deadlines avoid adding timer rounding and TLS work to every 33 ms frame.
                    long delay = nextFrame - System.nanoTime();
                    if (delay > 0) {
                        TimeUnit.NANOSECONDS.sleep(delay);
                        continue;
                    }
                    if (videoWindow.full(videoSent, System.nanoTime())) {
                        videoHeldBack++;
                        Thread.sleep(5);
                        continue;
                    }
                    if (videoJitterMs > 0) { // later frames wait behind a late one, then arrive together
                        long late = rnd.nextInt(8) == 0 ? videoJitterMs * 1_000_000L : rnd.nextInt(videoJitterMs * 250_000);
                        long wait = nextFrame + late - System.nanoTime();
                        if (wait > 0) TimeUnit.NANOSECONDS.sleep(wait);
                    }
                    byte[] au = video.get(i);
                    byte[] body = new byte[8 + au.length];
                    long ts = (nextFrame - started) / 1000; // the phone's clock runs on while it waits for an acknowledgement
                    for (int k = 0; k < 8; k++) body[k] = (byte) (ts >>> (56 - 8 * k));
                    System.arraycopy(au, 0, body, 8, au.length);
                    videoSent++;
                    send(Wire.CH_VIDEO, false, Wire.AV_MEDIA_WITH_TIMESTAMP, body, true);
                    i = (i + 1) % video.size();
                    // No accumulated catch-up burst if the receiver was blocked for many frames.
                    long behind = videoJitterMs * 2_000_000L;
                    nextFrame = Math.max(nextFrame + period, System.nanoTime() - behind);
                }
            } catch (Exception e) {
                if (streaming) error = e;
            }
        }, "fake-phone-video");
        streamer.setDaemon(true);
        streamer.start();
    }

    /** A 375 Hz tone, 48 kHz stereo in packets of audioFrames, with the stalls of {@link #audioStallMs}. */
    private void streamAudio() {
        Thread t = new Thread(() -> {
            byte[] body = new byte[8 + 4 * audioFrames];
            for (int i = 0; i < audioFrames; i++) { // each block of 128 frames is a whole period
                short s = (short) (3000 * Math.sin(2 * Math.PI * 375 * i / 48000.0));
                for (int k = 8 + i * 4; k < 12 + i * 4; k += 2) { body[k] = (byte) s; body[k + 1] = (byte) (s >> 8); }
            }
            long start = System.currentTimeMillis(), sent = 0, stallAt = 5000;
            try {
                while (!sock.isClosed()) {
                    long ms = System.currentTimeMillis() - start;
                    if (audioStallMs > 0 && ms >= stallAt) {
                        Thread.sleep(audioStallMs);
                        stallAt += 5000;
                        if (!audioBurst) sent = (System.currentTimeMillis() - start) * 48 / audioFrames;
                    } else if (sent < ms * 48 / audioFrames && !audioWindow.full(audioSent, System.nanoTime())) {
                        audioSent++;
                        byte[] packet = musicCodec == 2 && aac != null ? aac.get((int) (sent % aac.size())) : body;
                        send(Wire.CH_MEDIA_AUDIO, false, Wire.AV_MEDIA_WITH_TIMESTAMP, packet, true);
                        sent++;
                    } else {
                        Thread.sleep(5);
                    }
                }
            } catch (Exception e) {
                if (!sock.isClosed()) error = e;
            }
        }, "fake-phone-audio");
        t.setDaemon(true);
        t.start();
    }

    void close() {
        streaming = false;
        try { if (sock != null) sock.close(); } catch (IOException ignored) { }
        tls.close();
    }
}
