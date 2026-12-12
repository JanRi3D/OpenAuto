package me.ri3d.openauto.aa;

import me.ri3d.openauto.proto.ProtoWriter;
import org.junit.Test;
import static org.junit.Assert.*;

public class StatusTest implements Session.Listener {
    private int changes;
    private boolean calling;
    private String track;
    private int state;
    private long position;
    private String logs = "";

    private Session session(boolean enabled) {
        Session.Config c = new Session.Config();
        c.calls = c.nowPlaying = enabled;
        c.trace = true;
        return new Session(null, null, c, new FakePhoneTest.StubMedia(), this);
    }

    private static void send(Session s, int channel, int type, ProtoWriter w) throws Exception {
        byte[] packet = new ProtoWriter().raw((byte) 128).raw((byte) type).raw(w.toBytes(), 0, w.size()).toBytes();
        s.onMessage(channel, false, packet, packet.length);
    }

    @Test public void decodesStatusAndTrackWithoutWritingPersonalInfoToTrace() throws Exception {
        Session s = session(true);
        send(s, 10, 3, new ProtoWriter().string(1, "Test").string(2, "Artist").string(3, "Album"));
        send(s, 10, 1, new ProtoWriter().uint(1, 2).string(2, "Music").uint(3, 73));
        assertEquals("Test/Artist/Album", track);
        assertEquals(2, state);
        assertEquals(73000L, position);
        assertFalse(logs.contains("54 65 73 74"));
    }

    @Test public void incomingThenHeldCallRemainsActiveUntilEmptyUpdate() throws Exception {
        Session s = session(true);
        send(s, 11, 1, new ProtoWriter().message(1, new ProtoWriter().uint(1, 4).string(4, "Alice")));
        assertTrue(calling);
        send(s, 11, 1, new ProtoWriter().message(1, new ProtoWriter().uint(1, 2))
                .message(1, new ProtoWriter().uint(1, 3)));
        assertTrue(calling);
        send(s, 11, 1, new ProtoWriter().uint(2, 4));
        assertFalse(calling);
        assertFalse(logs.contains("41 6c 69 63 65"));
    }

    @Test public void disabledChannelsIgnoreUnsolicitedUpdates() throws Exception {
        Session s = session(false);
        send(s, 11, 1, new ProtoWriter().message(1, new ProtoWriter().uint(1, 4)));
        send(s, 10, 3, new ProtoWriter().string(1, "Test"));
        assertEquals(0, changes);
    }

    @Override public void onLog(Session s, String line) { logs += line; }
    @Override public void onState(Session s, Session.State st, String detail) {}
    @Override public void onCall(Session s, boolean active) { changes++; calling = active; }
    @Override public void onPlayback(Session s, int st, long ms) { changes++; state = st; position = ms; }
    @Override public void onTrack(Session s, String title, String artist, String album, byte[] art) {
        changes++;
        track = title + "/" + artist + "/" + album;
    }
}
