package me.ri3d.openauto.aa;

import me.ri3d.openauto.proto.ProtoReader;
import me.ri3d.openauto.proto.ProtoWriter;

/** Optional read-only status services. Ignore contact data, unknown fields and malformed metadata. */
final class StatusChannel extends Channel {
    private final Session.Listener listener;

    StatusChannel(Session session, int id, Session.Listener listener) {
        super(session, id);
        this.listener = listener;
    }

    @Override void describe(ProtoWriter d) {
        d.message(id == Wire.CH_PHONE ? 10 : 9, new ProtoWriter(1));
    }

    @Override protected void handle(int msgId, byte[] data, int off, int len) {
        try {
            ProtoReader r = new ProtoReader(data, off, len);
            if (id == Wire.CH_PHONE) {
                if (msgId != 0x8001) return;
                boolean active = false;
                while (r.next()) {
                    if (r.field() != 1) { r.skip(); continue; }
                    ProtoReader call = r.message(new ProtoReader());
                    while (call.next()) {
                        if (call.field() != 1) { call.skip(); continue; }
                        int state = call.int32();
                        active |= state >= 1 && state <= 6 && state != 3;
                    }
                }
                listener.onCall(s, active);
            } else if (msgId == 0x8001) {
                int state = 0;
                long ms = -1;
                while (r.next()) {
                    if (r.field() == 1) state = r.int32();
                    else if (r.field() == 3) ms = (r.int32() & 0xFFFFFFFFL) * 1000;
                    else r.skip();
                }
                listener.onPlayback(s, state, ms);
            } else if (msgId == 0x8003 && len <= 1024 * 1024) {
                String title = "", artist = "", album = "";
                byte[] art = null;
                while (r.next()) {
                    switch (r.field()) {
                        case 1: title = text(r); break;
                        case 2: artist = text(r); break;
                        case 3: album = text(r); break;
                        case 4: art = r.bytes(); break;
                        default: r.skip();
                    }
                }
                listener.onTrack(s, title, artist, album, art);
            }
        } catch (ProtoReader.ProtoException malformed) {
            s.log("Ignored invalid status update");
        }
    }

    private static String text(ProtoReader r) {
        String value = r.string();
        return value.length() > 512 ? value.substring(0, 512) : value;
    }
}
