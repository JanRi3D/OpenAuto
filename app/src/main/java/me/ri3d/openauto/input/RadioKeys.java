package me.ri3d.openauto.input;

import android.annotation.SuppressLint;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;

import java.util.Map;
import java.util.TreeMap;

/**
 * Buttons that a radio announces to its own apps with a broadcast instead of an Android key. Every maker
 * numbers them differently, so nothing is assumed: the whole message identifies the button, and it does
 * nothing until the user has given it a job under Settings › Input. Any app can send these messages, which
 * is why only a visible projection or the learning dialog listens.
 */
public final class RadioKeys extends BroadcastReceiver {
    public interface Listener { void onKey(String id); }

    private static final String[] ACTIONS = {
            "com.microntek.irkeyDown",
            "com.nwd.action.ACTION_KEY_VALUE",
            "com.winca.service.Setting.KEY_ACTION",
            "android.intent.action.C3_HARDKEY",
            "hy.intent.action.MEDIA_BUTTON",
            "IKeyClick.KEY_CLICK",
            "com.eryanet.music.prev", "com.eryanet.music.next",
            "com.eryanet.media.playorpause", "com.eryanet.media.play", "com.eryanet.media.pause",
            "com.bz.action.phone.pickup", "com.bz.action.phone.hangup"};
    private static final int MAX_TEXT = 40, MAX_ID = 200;

    private final Context context;
    private final Listener listener;
    private final Held held = new Held();
    private boolean open = true;

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // flag passed on API 33+; older APIs have no flag parameter
    public RadioKeys(Context context, Listener listener) {
        this.context = context;
        this.listener = listener;
        IntentFilter filter = new IntentFilter();
        for (String action : ACTIONS) filter.addAction(action);
        if (Build.VERSION.SDK_INT >= 33) context.registerReceiver(this, filter, Context.RECEIVER_EXPORTED);
        else context.registerReceiver(this, filter);
    }

    public void close() {
        if (!open) return;
        open = false;
        context.unregisterReceiver(this);
    }

    @Override public void onReceive(Context c, Intent intent) {
        if (!open || intent.getAction() == null) return;
        Map<String, Object> values = new TreeMap<>();
        try {
            Bundle extras = intent.getExtras();
            if (extras != null) for (String name : extras.keySet()) values.put(name, extras.get(name));
        } catch (RuntimeException foreign) { // a class of the radio's own software
            return;
        }
        String id = identity(intent.getAction(), values);
        if (held.fresh(id, SystemClock.uptimeMillis())) listener.onKey(id);
    }

    /**
     * The message as one text, the same for every press of the same button. Long numbers and floating point
     * values are left out: they carry times and counters. A release differs from its press by some value,
     * which makes it another button that nobody has given a job.
     */
    static String identity(String action, Map<String, Object> extras) {
        StringBuilder id = new StringBuilder(action);
        for (Map.Entry<String, Object> extra : new TreeMap<>(extras).entrySet()) {
            Object value = extra.getValue();
            boolean number = value instanceof Integer || value instanceof Short || value instanceof Byte;
            boolean text = value instanceof String && ((String) value).length() <= MAX_TEXT;
            if (number || text || value instanceof Boolean) id.append(' ').append(extra.getKey()).append('=').append(value);
        }
        return id.length() <= MAX_ID ? id.toString() : id.substring(0, MAX_ID);
    }

    /** What tells the button apart: the values, or the end of the action when it has none. */
    public static String label(String id) {
        int values = id.indexOf(' ');
        return values >= 0 ? id.substring(values + 1) : id.substring(id.lastIndexOf('.') + 1);
    }

    /** A button that is held down repeats its message. */
    static final class Held {
        private static final int GAP_MS = 150;
        private String last;
        private long seen;

        boolean fresh(String id, long now) {
            boolean fresh = !id.equals(last) || now - seen >= GAP_MS;
            last = id;
            seen = now;
            return fresh;
        }
    }
}
