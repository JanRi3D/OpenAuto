package me.ri3d.openauto.aa;

import static org.junit.Assert.assertEquals;
import static org.junit.Assert.assertFalse;
import static org.junit.Assert.assertTrue;

import org.junit.Test;

import java.io.DataInputStream;
import java.io.InputStream;
import java.net.InetAddress;
import java.net.ServerSocket;
import java.net.Socket;
import java.util.ArrayList;
import java.util.Collections;
import java.util.List;
import java.util.concurrent.CountDownLatch;
import java.util.concurrent.TimeUnit;

import me.ri3d.openauto.proto.ProtoWriter;
import me.ri3d.openauto.proto.ProtoReader;
import me.ri3d.openauto.transport.TcpTransport;

/**
 * Drives a complete Session against {@link FakePhone}. It checks OUR side of the protocol: message
 * order, encodings, acks, encryption boundaries. It cannot prove what Google's app does.
 */
public class FakePhoneTest {

    static final class StubMedia implements Media {
        volatile int videoW, videoH, videoFps;
        volatile long videoBytes, videoFrames;
        final List<String> audioOpens = Collections.synchronizedList(new ArrayList<>());
        final List<Boolean> musicDucking = Collections.synchronizedList(new ArrayList<>());
        volatile long mediaAudioBytes;
        volatile boolean micOpened;
        volatile boolean aacStarted;

        final VideoOut video = new VideoOut() {
            public boolean open(int width, int height, int fps) { videoW = width; videoH = height; videoFps = fps; return true; }
            public void write(byte[] data, int off, int len, long ptsUs) { videoFrames++; videoBytes += len; }
            public void close() { }
        };

        public VideoOut video() { return video; }

        public AudioOut audio(final int channelId) {
            return new AudioOut() {
                public boolean startAac(Runnable failed) {
                    if (channelId != Wire.CH_MEDIA_AUDIO) throw new AssertionError("only music uses AAC");
                    return aacStarted = true;
                }
                public boolean open(int sampleRate, int channels) { audioOpens.add(channelId + ":" + sampleRate + "x" + channels); return true; }
                public void write(byte[] data, int off, int len) { if (channelId == Wire.CH_MEDIA_AUDIO) mediaAudioBytes += len; }
                public void stop() { }
                public void close() { }
                public void setDucked(boolean ducked) {
                    if (channelId != Wire.CH_MEDIA_AUDIO) throw new AssertionError("only music should duck");
                    musicDucking.add(ducked);
                }
            };
        }

        public MicIn mic() {
            return new MicIn() {
                public boolean open(int sampleRate, final Listener listener) {
                    micOpened = true;
                    new Thread(() -> {
                        try { Thread.sleep(30); } catch (InterruptedException ignored) { }
                        listener.onMicData(new byte[320], 320, 123456789L);
                    }).start();
                    return true;
                }
                public void close() { }
            };
        }
    }

    @Test public void delayedRepliesAllowSteadyWifiButStillBoundOutstandingWork() {
        Session.Config cfg = new Session.Config();
        cfg.wifi = true;
        checkCadence(cfg.videoWindow(), 1_000_000_000L / 30);
        cfg.fpsEnum = Wire.FPS_60;
        checkCadence(cfg.videoWindow(), 1_000_000_000L / 60);
        checkCadence(cfg.audioWindow(), 512_000_000_000L / 48000);
    }

    private static void checkCadence(int limit, long periodNs) {
        FakePhone.Window window = new FakePhone.Window();
        window.limit = limit;
        for (int i = 0; i < 120; i++) {
            long now = i * periodNs;
            assertFalse("sender stalled at packet " + i, window.full(i, now));
            window.acknowledge(now + 150_000_000L);
        }
        // Even a long stall can never make the sender run beyond the negotiated limit.
        assertTrue(window.full(120 + limit, 200 * periodNs));
    }

    @Test(timeout = 20000)
    public void usbSurfaceAtDiscoveryAndSilentVideoStartRecoverWithoutReconnecting() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            FakePhone phone = new FakePhone(creds, server,
                    Collections.singletonList(new byte[]{0, 0, 1, 0x65, 1}), false);
            phone.silentVideoStarts = 1;
            new Thread(phone, "fake-usb-phone").start();
            StubMedia media = new StubMedia();
            CountDownLatch started = new CountDownLatch(1);
            Session.Config config = new Session.Config();
            config.wifi = false;
            Session session = new Session(TcpTransport.connect("127.0.0.1", server.getLocalPort(), 2000),
                    creds, config, media, new Session.Listener() {
                public void onLog(Session s, String line) { }
                public void onState(Session s, Session.State state, String detail) {
                    if (state == Session.State.READY) {
                        // USB permission closes and the surface attaches before video setup.
                        try { s.video.setFocus(true); }
                        catch (java.io.IOException e) { throw new AssertionError(e); }
                    }
                    if (state == Session.State.PROJECTING) started.countDown();
                }
            });
            try {
                session.start();
                assertTrue(started.await(8, TimeUnit.SECONDS));
                assertTrue(phone.firstVideoFocus.await(2, TimeUnit.SECONDS));
                assertTrue(phone.audioAcked.await(2, TimeUnit.SECONDS));
                assertTrue(phone.events.toString(),
                        phone.events.indexOf("video-configured") < phone.events.indexOf("video-focused"));
                assertEquals(2, phone.videoWindow.limit);
                assertEquals(0, media.videoFrames);
                session.video.needKeyframe();
                assertTrue(phone.mediaAcked.await(3, TimeUnit.SECONDS));
                assertTrue(media.videoFrames > 0);
                assertEquals(1, session.video.keyframeRequests);
                assertEquals(Session.State.PROJECTING, session.state());
            } finally {
                session.close("test done");
                phone.close();
            }
        }
    }

    @Test(timeout = 30000)
    public void fullStartupVideoAudioMicAndShutdown() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        FakePhone phone = new FakePhone(creds, server, null, false);
        Thread pt = new Thread(phone, "fake-phone");
        pt.start();

        StubMedia media = new StubMedia();
        final List<Session.State> states = Collections.synchronizedList(new ArrayList<>());
        final CountDownLatch projecting = new CountDownLatch(1), closed = new CountDownLatch(1), routed = new CountDownLatch(1);
        final String[] closeReason = new String[1], turn = new String[1];
        Session.Config cfg = new Session.Config();
        cfg.wifi = true;
        cfg.pingIntervalMs = 200;
        Session.Listener l = new Session.Listener() {
            public void onState(Session s, Session.State state, String detail) {
                states.add(state);
                if (state == Session.State.PROJECTING) projecting.countDown();
                if (state == Session.State.CLOSED) { closeReason[0] = detail; closed.countDown(); }
            }
            public void onLog(Session s, String line) { }
            public void onNavigation(Session s) {
                NavChannel n = s.nav;
                if (n.meters < 0) return; // distance follows the turn
                turn[0] = n.status + " " + n.road + " dir " + n.direction + " type " + n.maneuver + " png " + n.image.length
                        + " " + n.meters + " m " + n.seconds + " s " + n.displayMillis + " unit " + n.unit;
                routed.countDown();
            }
        };
        Session session = new Session(TcpTransport.connect("127.0.0.1", server.getLocalPort(), 2000), creds, cfg, media, l);
        session.start();

        assertTrue("video START never arrived", projecting.await(15, TimeUnit.SECONDS));
        assertTrue("video media not acked", phone.mediaAcked.await(5, TimeUnit.SECONDS));
        assertTrue("media audio not acked", phone.audioAcked.await(5, TimeUnit.SECONDS));
        assertTrue("mic data not received by phone", phone.micData.await(5, TimeUnit.SECONDS));
        assertTrue("input binding not answered", phone.bound.await(5, TimeUnit.SECONDS));
        assertTrue("sensor events missing", phone.sensors.await(5, TimeUnit.SECONDS));
        assertFalse(phone.gpsOffered);
        assertFalse(session.sensor.wantsGps());
        assertTrue("no ping sent", phone.pinged.await(5, TimeUnit.SECONDS));
        assertTrue("navigation events missing", routed.await(5, TimeUnit.SECONDS));
        assertEquals(Wire.NAV_ACTIVE + " Hauptstraße dir 1 type 4 png 4 352 m 25 s 350000 unit 1", turn[0]);

        session.input.touch(Wire.TOUCH_PRESS, 100, 200);
        session.input.touch(Wire.TOUCH_RELEASE, 100, 200);

        phone.send(0, false, Wire.AUDIO_FOCUS_REQUEST, FakePhone.proto(new ProtoWriter().uint(1, Wire.AUDIO_FOCUS_GAIN)), true);
        assertTrue("no audio focus response", phone.focusResp.await(5, TimeUnit.SECONDS));
        phone.send(0, false, Wire.AUDIO_FOCUS_REQUEST, FakePhone.proto(new ProtoWriter().uint(1, Wire.AUDIO_FOCUS_GAIN_NAVI)), true);
        phone.send(0, false, Wire.AUDIO_FOCUS_REQUEST, FakePhone.proto(new ProtoWriter().uint(1, Wire.AUDIO_FOCUS_GAIN)), true);
        phone.send(0, false, Wire.SHUTDOWN_REQUEST, FakePhone.proto(new ProtoWriter().uint(1, 1)), true);
        assertTrue("shutdown not acknowledged", phone.shutdownAcked.await(5, TimeUnit.SECONDS));
        assertTrue("session did not close", closed.await(5, TimeUnit.SECONDS));

        if (phone.error != null) throw phone.error;
        assertEquals("the phone ended the session", closeReason[0]);
        assertEquals(800, media.videoW);
        assertEquals(480, media.videoH);
        assertEquals(1, media.videoFrames);
        assertEquals(100_000, media.videoBytes);
        assertEquals(3840, media.mediaAudioBytes);
        assertEquals(java.util.Arrays.asList(false, true, false), media.musicDucking);
        assertEquals(103840L, session.stats.bytes());
        assertTrue(session.phoneEnded());
        checkCadence(phone.videoWindow.limit, 1_000_000_000L / 30);
        checkCadence(phone.audioWindow.limit, 512_000_000_000L / 48000);
        assertTrue(media.micOpened);
        assertTrue(media.audioOpens.toString(), media.audioOpens.contains("4:48000x2"));
        assertTrue(phone.events.toString(), phone.events.contains("video-focused"));
        assertTrue(phone.events.toString(), phone.events.contains("touch"));
        assertEquals(Session.State.VERSION, states.get(0));
        assertTrue(states.indexOf(Session.State.HANDSHAKE) < states.indexOf(Session.State.DISCOVERY));
        assertTrue(states.indexOf(Session.State.DISCOVERY) < states.indexOf(Session.State.READY));
        assertTrue(states.indexOf(Session.State.READY) < states.indexOf(Session.State.PROJECTING));
        assertEquals("Test Fake Phone", session.phoneBrand + " " + session.phoneName);
        assertEquals("{2=OpenAuto, 3=Universal, 7=OpenAuto, 8=OpenAuto receiver}", phone.identity.toString());
        phone.close();
        server.close();
        pt.join(2000);
    }

    @Test(timeout = 15000)
    public void youTubeOptionReportsTheDesktopHeadUnit() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            FakePhone phone = new FakePhone(creds, server, null, false);
            new Thread(phone, "fake-phone").start();
            Session.Config cfg = new Session.Config();
            cfg.desktopHeadUnit = true;
            Session session = new Session(TcpTransport.connect("127.0.0.1", server.getLocalPort(), 2000),
                    creds, cfg, new StubMedia(), new Session.Listener() {
                        public void onState(Session s, Session.State st, String detail) {}
                        public void onLog(Session s, String line) {}
                    });
            try {
                session.start();
                assertTrue(phone.sensors.await(5, TimeUnit.SECONDS));
                assertEquals("{2=Google, 3=Desktop Head Unit, 7=Google, 8=Desktop Head Unit, 14=OpenAuto}", phone.identity.toString());
            } finally {
                session.close("test done");
                phone.close();
            }
        }
    }

    @Test(timeout = 15000)
    public void gpsRequiresSubscriptionAndOmitsCoordinatesFromProtocolTrace() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            FakePhone phone = new FakePhone(creds, server, null, false);
            new Thread(phone, "fake-phone").start();
            Session.Config cfg = new Session.Config();
            cfg.gps = cfg.trace = true;
            CountDownLatch requested = new CountDownLatch(1);
            List<String> log = Collections.synchronizedList(new ArrayList<>());
            Session session = new Session(TcpTransport.connect("127.0.0.1", server.getLocalPort(), 2000),
                    creds, cfg, new StubMedia(), new Session.Listener() {
                        public void onState(Session s, Session.State st, String detail) {}
                        public void onLog(Session s, String line) {
                            log.add(line);
                            if (s.sensor.wantsGps()) requested.countDown();
                        }
                    });
            try {
                session.start();
                assertTrue(phone.sensors.await(5, TimeUnit.SECONDS));
                assertTrue(phone.gpsOffered);
                GpsFix fix = GpsFix.create(1700000000123L, 1, -12.3, 10.1, 5, 3, 0, 12);
                assertFalse(session.sensor.wantsGps());
                assertFalse(session.sensor.sendGps(fix));
                phone.subscribeGps();
                assertTrue(requested.await(3, TimeUnit.SECONDS));
                assertTrue(session.sensor.sendGps(fix));
                assertTrue(phone.gotFix.await(3, TimeUnit.SECONDS));
                assertFalse(log.toString().contains("tx sensor 0x8003"));
                session.close("test stop");
                assertFalse(session.sensor.wantsGps());
                assertFalse(session.sensor.sendGps(fix));
            } finally {
                session.close("test done");
                phone.close();
            }
        }
    }

    @Test(timeout = 15000)
    public void rotaryAndPinchReachPhoneWithDirectionIndexAndOriginalPointerIds() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            FakePhone phone = new FakePhone(creds, server, null, false);
            new Thread(phone, "fake-phone").start();
            Session session = new Session(TcpTransport.connect("127.0.0.1", server.getLocalPort(), 2000),
                    creds, new Session.Config(), new StubMedia(), new Session.Listener() {
                        public void onState(Session s, Session.State st, String detail) {}
                        public void onLog(Session s, String line) {}
                    });
            try {
                session.start();
                assertTrue(phone.bound.await(5, TimeUnit.SECONDS));
                assertTrue(phone.inputCodes.containsAll(java.util.Arrays.asList(19, 20, 21, 22, 23, 65536)));
                session.input.scroll(-2);
                ProtoReader step = event(phone, 6).nextField(1).message(new ProtoReader());
                assertEquals(65536, step.nextField(1).int32());
                assertEquals(-2, step.nextField(2).int32());
                session.input.scroll(1);
                ProtoReader other = event(phone, 6).nextField(1).message(new ProtoReader());
                assertEquals(65536, other.nextField(1).int32());
                assertEquals(1, other.nextField(2).int32());
                session.input.touchMany(5, 1, new int[]{3, 101, 202, 7, 404, 303});
                ProtoReader down = event(phone, 3);
                pointer(down, 3, 101, 202);
                pointer(down, 7, 404, 303);
                assertEquals(1, down.nextField(2).int32());
                assertEquals(5, down.nextField(3).int32());
                session.input.touchMany(6, 0, new int[]{3, 99, 202, 7, 440, 310});
                ProtoReader up = event(phone, 3);
                pointer(up, 3, 99, 202);
                pointer(up, 7, 440, 310);
                assertEquals(0, up.nextField(2).int32());
                assertEquals(6, up.nextField(3).int32());
                session.input.touch(1, 440, 310, 7);
                pointer(event(phone, 3), 7, 440, 310);
                session.input.touchMany(Wire.TOUCH_CANCEL, 0, new int[]{3, 99, 202, 7, 440, 310});
                ProtoReader cancelled = event(phone, 3);
                pointer(cancelled, 3, 99, 202);
                pointer(cancelled, 7, 440, 310);
                assertEquals(0, cancelled.nextField(2).int32());
                assertEquals(3, cancelled.nextField(3).int32());
            } finally {
                session.close("test done");
                phone.close();
            }
        }
    }

    private static ProtoReader event(FakePhone phone, int field) throws Exception {
        byte[] data = phone.inputPackets.poll(2, TimeUnit.SECONDS);
        assertTrue("missing input event", data != null);
        ProtoReader packet = new ProtoReader(data, 0, data.length);
        assertTrue(packet.nextField(1).int64() > 0);
        return packet.nextField(field).message(new ProtoReader());
    }

    private static void pointer(ProtoReader touch, int id, int x, int y) {
        ProtoReader p = touch.nextField(1).message(new ProtoReader());
        assertEquals(x, p.nextField(1).int32());
        assertEquals(y, p.nextField(2).int32());
        assertEquals(id, p.nextField(3).int32());
    }

    @Test(timeout = 15000)
    public void wifiMusicAacSetupKeepsConfigurationOutOfAudioAndCredits() throws Exception {
        checkAacSetup(false);
    }

    @Test(timeout = 15000)
    public void incompatibleAacConfigAsksForPcmWithoutPlayingNoise() throws Exception {
        checkAacSetup(true);
    }

    private void checkAacSetup(boolean badConfig) throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        try (ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"))) {
            FakePhone phone = new FakePhone(creds, server, null, false);
            phone.badAacConfig = badConfig;
            new Thread(phone, "fake-phone").start();
            Session.Config cfg = new Session.Config();
            cfg.wifi = cfg.aac = true;
            cfg.pingIntervalMs = 180;
            StubMedia media = new StubMedia();
            Session session = new Session(TcpTransport.connect("127.0.0.1", server.getLocalPort(), 2000),
                    creds, cfg, media, new Session.Listener() {
                        public void onState(Session s, Session.State state, String d) {}
                        public void onLog(Session s, String line) {}
                    });
            try {
                session.start();
                if (badConfig) {
                    assertTrue(phone.finished.await(5, TimeUnit.SECONDS));
                } else {
                    assertTrue(phone.audioAcked.await(5, TimeUnit.SECONDS));
                    assertTrue(phone.pinged.await(7, TimeUnit.SECONDS));
                }
                assertEquals(badConfig, session.needsPcm());
                assertEquals(2, phone.musicCodec);
                assertTrue(media.aacStarted);
                assertEquals(badConfig ? 0 : 3840, media.mediaAudioBytes);
                assertEquals(badConfig ? 0 : 1, phone.audioAcks);
            } finally {
                session.close("test done");
                phone.close();
            }
        }
    }

    @Test(timeout = 15000)
    public void headUnitInitiatedShutdownIsAnsweredAndClosed() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        ServerSocket server = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        FakePhone phone = new FakePhone(creds, server, null, false);
        new Thread(phone, "fake-phone").start();
        final CountDownLatch ready = new CountDownLatch(1), closed = new CountDownLatch(1);
        final String[] reason = new String[1];
        Session.Listener l = new Session.Listener() {
            public void onState(Session s, Session.State state, String detail) {
                if (state == Session.State.READY) ready.countDown();
                if (state == Session.State.CLOSED) { reason[0] = detail; closed.countDown(); }
            }
            public void onLog(Session s, String line) { }
        };
        Session session = new Session(TcpTransport.connect("127.0.0.1", server.getLocalPort(), 2000), creds, new Session.Config(), new StubMedia(), l);
        session.start();
        assertTrue(ready.await(10, TimeUnit.SECONDS));
        assertTrue(phone.mediaAcked.await(5, TimeUnit.SECONDS));
        assertTrue(phone.audioAcked.await(5, TimeUnit.SECONDS));
        assertEquals(2, phone.videoWindow.limit);
        assertEquals(1, phone.audioWindow.limit);
        assertEquals(1, phone.musicCodec);
        session.requestShutdown("stopped by test");
        assertTrue(closed.await(5, TimeUnit.SECONDS));
        assertEquals("stopped by test", reason[0]);
        assertTrue(phone.events.toString(), phone.events.contains("head unit requested shutdown"));
        phone.close();
        server.close();
    }

    @Test(timeout = 15000)
    public void versionMismatchClosesCleanly() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        final CountDownLatch closed = new CountDownLatch(1);
        final String[] reason = new String[1];
        Session.Listener l = new Session.Listener() {
            public void onState(Session s, Session.State state, String detail) { if (state == Session.State.CLOSED) { reason[0] = detail; closed.countDown(); } }
            public void onLog(Session s, String line) { }
        };
        Session session = new Session(TcpTransport.connect("127.0.0.1", ss.getLocalPort(), 2000), creds, new Session.Config(), new StubMedia(), l);
        session.start();
        Socket s = ss.accept();
        InputStream in = s.getInputStream();
        byte[] req = new byte[10];
        new DataInputStream(in).readFully(req);
        assertEquals(Wire.VERSION_REQUEST, req[5]);
        s.getOutputStream().write(new byte[]{0, 3, 0, 8, 0, 2, 0, 1, 0, 1, (byte) 0xFF, (byte) 0xFF});
        s.getOutputStream().flush();
        assertTrue(closed.await(5, TimeUnit.SECONDS));
        assertTrue(reason[0], reason[0].contains("version mismatch"));
        s.close();
        ss.close();
    }

    @Test(timeout = 15000)
    public void silentPhoneTimesOutWithAnActionableReason() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        final CountDownLatch closed = new CountDownLatch(1);
        final String[] reason = new String[1];
        Session.Listener l = new Session.Listener() {
            public void onState(Session s, Session.State state, String detail) { if (state == Session.State.CLOSED) { reason[0] = detail; closed.countDown(); } }
            public void onLog(Session s, String line) { }
        };
        Session.Config cfg = new Session.Config();
        cfg.handshakeTimeoutMs = 600;
        Session session = new Session(TcpTransport.connect("127.0.0.1", ss.getLocalPort(), 2000), creds, cfg, new StubMedia(), l);
        long t0 = System.currentTimeMillis();
        session.start();
        Socket s = ss.accept(); // accepts, reads nothing, answers nothing: what the real phone did
        assertTrue("no timeout", closed.await(5, TimeUnit.SECONDS));
        assertTrue(System.currentTimeMillis() - t0 < 3000);
        assertTrue(reason[0], reason[0].contains("did not answer") && reason[0].contains("head unit server"));
        s.close();
        ss.close();
    }

    @Test(timeout = 15000)
    public void truncatedFrameFromPhoneEndsSessionWithoutHanging() throws Exception {
        TlsCredentials creds = LoopbackTlsServer.testCredentials();
        ServerSocket ss = new ServerSocket(0, 1, InetAddress.getByName("127.0.0.1"));
        final CountDownLatch closed = new CountDownLatch(1);
        Session.Listener l = new Session.Listener() {
            public void onState(Session s, Session.State state, String detail) { if (state == Session.State.CLOSED) closed.countDown(); }
            public void onLog(Session s, String line) { }
        };
        Session session = new Session(TcpTransport.connect("127.0.0.1", ss.getLocalPort(), 2000), creds, new Session.Config(), new StubMedia(), l);
        session.start();
        Socket s = ss.accept();
        new DataInputStream(s.getInputStream()).readFully(new byte[10]);
        s.getOutputStream().write(new byte[]{0, 3, 0, 8, 0, 2, 0, 1});
        s.getOutputStream().flush();
        s.close();
        assertTrue(closed.await(5, TimeUnit.SECONDS));
        assertTrue(session.isClosed());
        ss.close();
    }
}
