package me.ri3d.openauto.aa;

import java.io.IOException;

import me.ri3d.openauto.proto.ProtoWriter;

/** Input channel (1): touch and button events to the phone, binding request from it. */
public final class InputChannel extends Channel {
    /** Button codes we declare; the phone binds the subset it wants. */
    static final int[] KEYCODES = {Wire.BTN_BACK, Wire.BTN_HOME, Wire.BTN_MICROPHONE_1, Wire.BTN_TOGGLE_PLAY,
            Wire.BTN_NEXT, Wire.BTN_PREV, Wire.BTN_PLAY, Wire.BTN_PAUSE, Wire.BTN_UP, Wire.BTN_DOWN,
            Wire.BTN_LEFT, Wire.BTN_RIGHT, Wire.BTN_ENTER, Wire.BTN_CALL, Wire.BTN_END_CALL, Wire.SCROLL_WHEEL};

    private final ProtoWriter w = new ProtoWriter(64);
    private final ProtoWriter wheel = new ProtoWriter(16), relative = new ProtoWriter(24);
    private final ProtoWriter touch = new ProtoWriter(32), loc = new ProtoWriter(16), btn = new ProtoWriter(16), btns = new ProtoWriter(24);
    private volatile boolean bound;

    InputChannel(Session s) {
        super(s, Wire.CH_INPUT);
    }

    @Override
    void describe(ProtoWriter d) {
        ProtoWriter ic = new ProtoWriter(48);
        for (int k : KEYCODES) ic.uint(1, k);
        // Touch area = the content area. With margins a real phone takes touch coordinates relative to
        // the content area, 1:1 in video pixels (measured); it accepted both this
        // declaration and the full frame size.
        ic.message(2, new ProtoWriter(8).uint(1, VideoGeometry.contentWidth(s.cfg)).uint(2, VideoGeometry.contentHeight(s.cfg)));
        d.message(4, ic);
    }

    @Override
    protected void handle(int msgId, byte[] data, int off, int len) throws IOException {
        if (msgId == Wire.BINDING_REQUEST) {
            // The input writers belong to the sender thread. Binding runs on the reader.
            s.send(id, false, Wire.BINDING_RESPONSE, new ProtoWriter(4).uint(1, Wire.STATUS_OK));
            bound = true;
            s.log("input: bound");
        } else {
            s.log("input: unhandled message 0x" + Integer.toHexString(msgId));
        }
    }

    /**
     * Single-pointer touch in content-area pixel coordinates (see {@link VideoGeometry}). {@code action}
     * is a press, release, drag or cancel. Writes to the transport: never call it
     * on the Android UI thread (NetworkOnMainThreadException on modern Android).
     */
    public void touch(int action, int x, int y) {
        touch(action, x, y, 0);
    }

    public void touch(int action, int x, int y, int pointerId) {
        touch.reset();
        pointer(pointerId, x, y);
        sendTouch(action, 0);
    }

    /** Each triple is a stable pointer id and its content-space x/y coordinates. */
    public void touchMany(int action, int index, int[] contacts) {
        touch.reset();
        for (int i = 0; i < contacts.length; i += 3) pointer(contacts[i], contacts[i + 1], contacts[i + 2]);
        sendTouch(action, index);
    }

    private void pointer(int pointerId, int x, int y) {
        loc.reset().uint(1, Math.max(0, x)).uint(2, Math.max(0, y)).uint(3, pointerId);
        touch.message(1, loc);
    }

    private void sendTouch(int action, int index) {
        touch.uint(2, index).uint(3, action);
        w.reset().uint(1, s.nowUs()).message(3, touch);
        trySend();
    }

    public void scroll(int delta) {
        if (delta == 0) return;
        wheel.reset().uint(1, Wire.SCROLL_WHEEL).int32(2, delta);
        relative.reset().message(1, wheel);
        w.reset().uint(1, s.nowUs()).message(6, relative);
        trySend();
    }

    public void button(int code, boolean pressed) {
        btn.reset().uint(1, code).bool(2, pressed).uint(3, 0).bool(4, false);
        btns.reset().message(1, btn);
        w.reset().uint(1, s.nowUs()).message(4, btns);
        trySend();
    }

    private synchronized void trySend() {
        try {
            s.send(id, false, Wire.INPUT_EVENT, w);
        } catch (IOException e) {
            s.close("input send failed: " + e.getMessage());
        }
    }

    public boolean isBound() {
        return bound;
    }
}
