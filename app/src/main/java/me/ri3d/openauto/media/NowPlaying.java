package me.ri3d.openauto.media;

import android.content.Context;
import android.graphics.Bitmap;
import android.graphics.BitmapFactory;
import android.media.MediaMetadata;
import android.media.session.MediaSession;
import android.media.session.PlaybackState;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import me.ri3d.openauto.aa.Wire;

/** Loaded on API 21+ only. Artwork decoding is bounded and kept off the protocol and UI threads. */
@android.annotation.TargetApi(21)
@SuppressWarnings("deprecation")
public final class NowPlaying {
    public interface Controls { void send(int code); }

    private final MediaSession session;
    private final HandlerThread worker = new HandlerThread("album-art");
    private final Handler images, ui = new Handler(Looper.getMainLooper());
    private final Runnable changed;
    private int revision;
    private boolean closed;
    private String title, artist;
    private Bitmap art;
    private boolean playing;

    /** For the dashboard. All of it is only used on the main thread. */
    public String title() { return title; }
    public String artist() { return artist; }
    public Bitmap art() { return art; }
    public boolean playing() { return playing; }

    public NowPlaying(Context app, Controls controls, Runnable changed) {
        this.changed = changed;
        session = new MediaSession(app, "OpenAuto");
        session.setCallback(new MediaSession.Callback() {
            @Override public void onPlay() { controls.send(Wire.BTN_PLAY); }
            @Override public void onPause() { controls.send(Wire.BTN_PAUSE); }
            @Override public void onSkipToPrevious() { controls.send(Wire.BTN_PREV); }
            @Override public void onSkipToNext() { controls.send(Wire.BTN_NEXT); }
            @Override public void onStop() { controls.send(Wire.BTN_PAUSE); }
        }, ui);
        session.setFlags(MediaSession.FLAG_HANDLES_MEDIA_BUTTONS | MediaSession.FLAG_HANDLES_TRANSPORT_CONTROLS);
        worker.start();
        images = new Handler(worker.getLooper());
    }

    public void state(int state, long positionMs) {
        if (closed) return;
        int target = state == 2 ? PlaybackState.STATE_PLAYING : state == 3 ? PlaybackState.STATE_PAUSED
                : state == 1 ? PlaybackState.STATE_STOPPED : PlaybackState.STATE_NONE;
        session.setPlaybackState(new PlaybackState.Builder()
                .setActions(PlaybackState.ACTION_PLAY | PlaybackState.ACTION_PAUSE | PlaybackState.ACTION_PLAY_PAUSE
                        | PlaybackState.ACTION_SKIP_TO_NEXT | PlaybackState.ACTION_SKIP_TO_PREVIOUS)
                .setState(target, positionMs, state == 2 ? 1f : 0f).build());
        session.setActive(state == 2 || state == 3);
        if (playing != (state == 2)) {
            playing = state == 2;
            changed.run();
        }
    }

    public void track(String title, String artist, String album, byte[] art) {
        int id = ++revision;
        this.title = title;
        this.artist = artist;
        this.art = null;
        changed.run();
        images.removeCallbacksAndMessages(null);
        MediaMetadata.Builder metadata = new MediaMetadata.Builder().putString(MediaMetadata.METADATA_KEY_TITLE, title)
                .putString(MediaMetadata.METADATA_KEY_ARTIST, artist).putString(MediaMetadata.METADATA_KEY_ALBUM, album);
        session.setMetadata(metadata.build());
        if (art == null || art.length == 0) return;
        images.post(() -> {
            BitmapFactory.Options options = new BitmapFactory.Options();
            options.inJustDecodeBounds = true;
            BitmapFactory.decodeByteArray(art, 0, art.length, options);
            int size = Math.max(options.outWidth, options.outHeight);
            if (size <= 0 || size > 8192) return;
            options.inSampleSize = 1;
            while (size / options.inSampleSize > 256) options.inSampleSize *= 2;
            options.inJustDecodeBounds = false;
            Bitmap bitmap = BitmapFactory.decodeByteArray(art, 0, art.length, options);
            if (bitmap != null) ui.post(() -> {
                if (closed || revision != id) return;
                session.setMetadata(metadata.putBitmap(MediaMetadata.METADATA_KEY_ALBUM_ART, bitmap).build());
                this.art = bitmap;
                changed.run();
            });
        });
    }

    public void close() {
        closed = true;
        images.removeCallbacksAndMessages(null);
        worker.quit();
        session.release();
    }
}
