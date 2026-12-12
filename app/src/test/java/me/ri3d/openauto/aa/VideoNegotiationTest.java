package me.ri3d.openauto.aa;

import me.ri3d.openauto.proto.ProtoReader;
import me.ri3d.openauto.proto.ProtoWriter;
import org.junit.Test;
import static org.junit.Assert.*;

public class VideoNegotiationTest {
    @Test public void advertisesHevcOnlyWhenRequested() throws Exception {
        for (boolean hevc : new boolean[]{true, false}) {
            Session.Config c = new Session.Config();
            c.hevc = hevc;
            ProtoWriter w = new ProtoWriter(64);
            VideoChannel.describeVideo(w, c);
            ProtoReader r = new ProtoReader();
            r.reset(w.buffer(), 0, w.size());
            int codec = 3;
            while (r.next()) {
                if (r.field() == 10) codec = r.int32(); else r.skip();
            }
            assertEquals(hevc ? 7 : 3, codec);
        }
    }
}
