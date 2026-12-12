package me.ri3d.openauto.aa;

import java.io.IOException;

import me.ri3d.openauto.proto.ProtoReader;
import me.ri3d.openauto.proto.ProtoWriter;

/** PCM audio or optional AAC-LC for Wi-Fi music. Speech and system remain 16 kHz mono. */
public final class AudioChannel extends Channel {
    private final Media.AudioOut out;
    private final int audioType, sampleRate, channels;
    private final ProtoWriter w = new ProtoWriter(64);
    private final ProtoReader r = new ProtoReader();
    private int session = -1;
    private boolean decodingAac;
    public volatile long packets;

    AudioChannel(Session s, int channelId, int audioType, int sampleRate, int channels, Media.AudioOut out) {
        super(s, channelId);
        this.audioType = audioType;
        this.sampleRate = sampleRate;
        this.channels = channels;
        this.out = out;
    }

    @Override
    void describe(ProtoWriter d) {
        ProtoWriter cfg = new ProtoWriter(16).uint(1, sampleRate).uint(2, 16).uint(3, channels);
        ProtoWriter av = new ProtoWriter(48).uint(1, codec()).uint(2, audioType).message(3, cfg).bool(5, true);
        d.message(3, av);
    }

    private int codec() {
        return id == Wire.CH_MEDIA_AUDIO && s.cfg.wifi && s.cfg.aac ? Wire.STREAM_AAC_LC : Wire.STREAM_AUDIO;
    }

    @Override
    protected boolean onOpen() {
        decodingAac = false;
        return out.open(sampleRate, channels);
    }

    @Override
    protected void handle(int msgId, byte[] data, int off, int len) throws IOException {
        switch (msgId) {
            case Wire.AV_SETUP_REQUEST:
                // Only interpret the codec field on a channel that actually offered AAC.
                // Older peers can send a config index or omit this field.
                if (codec() == Wire.STREAM_AAC_LC) {
                    int selected = 0;
                    r.reset(data, off, len);
                    while (r.next()) {
                        if (r.field() == 1) selected = r.int32(); else r.skip();
                    }
                    if (selected == 0 || selected == Wire.STREAM_AAC_LC) {
                        if (!decodingAac && !out.startAac(s::aacFailed)) { s.aacFailed(); return; }
                        decodingAac = true;
                    } else if (selected != Wire.STREAM_AUDIO || decodingAac) {
                        s.aacFailed();
                        return;
                    }
                }
                s.log(Wire.channelName(id) + (decodingAac ? ": AAC-LC" : ": PCM"));
                w.reset().uint(1, Wire.AV_SETUP_OK).uint(2, s.cfg.audioWindow()).uint(3, 0);
                s.send(id, false, Wire.AV_SETUP_RESPONSE, w);
                break;
            case Wire.AV_START:
                r.reset(data, off, len);
                while (r.next()) {
                    if (r.field() == 1) session = r.int32(); else r.skip();
                }
                break;
            case Wire.AV_STOP:
                if (id == Wire.CH_MEDIA_AUDIO) s.stats.audio.pause();
                session = -1;
                out.stop();
                break;
            case Wire.AV_MEDIA_WITH_TIMESTAMP:
                if (len < 8) throw new IOException("audio media shorter than its timestamp");
                deliver(data, off + 8, len - 8);
                break;
            case Wire.AV_MEDIA:
                // AAC codec configuration carries no timestamp or data credit. The decoder is
                // preconfigured for the only format we offer, AAC-LC, 48 kHz, stereo.
                if (decodingAac) {
                    if (len < 2 || data[off] != 0x11 || (data[off + 1] & 0xff) != 0x90) s.aacFailed();
                    break;
                }
                deliver(data, off, len);
                break;
            default:
                s.log(Wire.channelName(id) + ": unhandled message 0x" + Integer.toHexString(msgId));
        }
    }

    private void deliver(byte[] data, int off, int len) throws IOException {
        s.stats.receive(id, len, Session.monotonicMs());
        packets++;
        out.write(data, off, len);
        w.reset().uint(1, session).uint(2, 1);
        s.send(id, false, Wire.AV_MEDIA_ACK, w);
    }

    public void setDucked(boolean ducked) {
        out.setDucked(ducked);
    }

    @Override
    void close() {
        out.close();
    }
}
