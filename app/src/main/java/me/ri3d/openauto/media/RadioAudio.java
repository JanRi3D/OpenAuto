package me.ri3d.openauto.media;

import android.content.Context;
import android.content.SharedPreferences;
import android.media.AudioManager;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import me.ri3d.openauto.settings.Prefs;

/** Session-scoped Android audio focus. Never request focus or do IPC on the protocol reader. */
@SuppressWarnings("deprecation")
public final class RadioAudio implements AudioManager.OnAudioFocusChangeListener {
    private final AndroidMedia media;
    private final AudioManager manager;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private volatile long lastPacket;
    private volatile boolean pending, closed;
    private boolean held, call;
    private float focus = 1, speed = -1;

    public RadioAudio(Context app, AndroidMedia media, SharedPreferences prefs) {
        this.media = media;
        manager = (AudioManager) app.getSystemService(Context.AUDIO_SERVICE);
        media.configure(prefs.getInt(Prefs.MUSIC_STREAM, 3), prefs.getInt(Prefs.VOICE_STREAM, 3),
                prefs.getInt(Prefs.ALERT_STREAM, 3), manager != null && prefs.getBoolean(Prefs.AUDIO_FOCUS, false)
                        ? this::audioPacket : null);
        media.mic.configure(prefs.getInt(Prefs.INPUT_SOURCE, 6), prefs.getBoolean(Prefs.ECHO, false),
                prefs.getBoolean(Prefs.NOISE, false), prefs.getBoolean(Prefs.GAIN, false));
    }

    private void audioPacket() {
        lastPacket = SystemClock.elapsedRealtime();
        if (closed || pending) return;
        pending = true;
        ui.post(this::updateFocus);
    }

    private void updateFocus() {
        if (closed || call || SystemClock.elapsedRealtime() - lastPacket >= 1800) {
            abandon();
            pending = false;
            return;
        }
        try {
            if (!held) held = manager.requestAudioFocus(this, AudioManager.STREAM_MUSIC,
                    AudioManager.AUDIOFOCUS_GAIN_TRANSIENT) == AudioManager.AUDIOFOCUS_REQUEST_GRANTED;
        } catch (RuntimeException ignored) { }
        ui.postDelayed(this::updateFocus, 900);
    }

    @Override public void onAudioFocusChange(int change) {
        ui.post(() -> {
            if (closed || !held) return;
            focus = change > 0 ? 1f : change == AudioManager.AUDIOFOCUS_LOSS_TRANSIENT_CAN_DUCK ? .25f : 0f;
            media.setEnvironment(focus, call, speed);
        });
    }

    private void abandon() {
        if (held) {
            held = false;
            try { manager.abandonAudioFocus(this); } catch (RuntimeException ignored) { }
        }
        focus = 1;
        if (!closed) media.setEnvironment(focus, call, speed);
    }

    public void call(boolean active) {
        call = active;
        if (active) abandon();
        else media.setEnvironment(focus, false, speed);
    }

    public void speed(float mps) {
        speed = mps;
        media.setEnvironment(focus, call, speed);
    }

    public void close() {
        closed = true;
        ui.removeCallbacksAndMessages(null);
        abandon();
    }
}
