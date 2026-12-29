package me.ri3d.openauto;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.widget.FrameLayout;

import java.io.InputStream;
import java.util.Arrays;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import me.ri3d.openauto.aa.Media;
import me.ri3d.openauto.diag.VideoTrial;
import me.ri3d.openauto.media.VideoDecoder;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.ScenePage;
import me.ri3d.openauto.ui.Skin;

/** A disposable decoder and Surface, independent of the phone's projection session. */
public final class VideoCheckActivity extends LocalizedActivity implements SurfaceHolder.Callback {
    private static final int UNTESTED = -1;
    private Thread worker;
    private ScenePage page;
    private Prefs prefs;
    private int[] rates;
    private int running = -1; // index of the clip that plays
    private volatile boolean cancelled;

    static void open(Activity from) {
        if (ConnectionManager.get(from).isBusy() || ProjectionOwner.blocksAndroidAuto()) {
            Dialogs.info(from, from.getString(R.string.trial_title), from.getString(R.string.trial_busy));
            return;
        }
        from.startActivity(new Intent(from, VideoCheckActivity.class));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        page = ScenePage.create(this);
        prefs = new Prefs(this);
        Skin now = Skin.current(this);
        page.setSkin(now.light ? Skin.DAWN : now);
        reset();
        show(getText(R.string.trial_idle));
        page.main(IconView.PLAY, getText(R.string.trial_go), getText(R.string.trial_go_note), v -> start());
        clips(0, R.string.trial_note_idle);
    }

    @Override protected boolean followsSize() {
        for (int rate : rates) if (rate != UNTESTED) return false; // keeps results
        return running < 0;
    }

    private void reset() {
        rates = new int[VideoTrial.HEIGHTS.length];
        Arrays.fill(rates, UNTESTED);
        running = -1;
    }

    private void show(CharSequence headline) {
        page.forget();
        page.begin();
        page.header(getText(R.string.trial_title), v -> finish());
        page.button(-1, R.string.setup_close, v -> finish());
        page.heroInMiddle(true);
        page.hero(null, headline, null);
    }

    private void clips(int best, int note) {
        page.heading(getText(R.string.trial_heading));
        page.compact();
        for (int i = 0; i < rates.length; i++) {
            CharSequence value = i == running ? getText(R.string.trial_playing) : rates[i] == UNTESTED ? ""
                    : rates[i] == 0 ? getText(R.string.trial_unavailable) : getString(R.string.trial_rate, rates[i]);
            page.result(getString(R.string.trial_resolution, VideoTrial.HEIGHTS[i]), value, VideoTrial.HEIGHTS[i] == best);
        }
        page.note(getText(note));
        page.space();
    }

    /** The clip plays in place of the landscape. */
    private void start() {
        reset();
        running = 0;
        SurfaceView preview = new SurfaceView(this);
        // Without a measured size here, old radios would create the surface twice.
        FrameLayout box = new FrameLayout(this) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int width = MeasureSpec.getSize(widthSpec), height = MeasureSpec.getSize(heightSpec);
                int fit = height == 0 ? width : Math.min(width, height * 16 / 9);
                super.onMeasure(MeasureSpec.makeMeasureSpec(fit, MeasureSpec.EXACTLY), MeasureSpec.makeMeasureSpec(fit * 9 / 16, MeasureSpec.EXACTLY));
            }
        };
        box.addView(preview);
        show(null);
        page.stage(box);
        progress();
        preview.getHolder().addCallback(this);
    }

    private void progress() {
        page.refill();
        page.progress(running, rates.length, getText(R.string.trial_clips));
        page.button(-1, R.string.setup_close, v -> finish());
        clips(0, R.string.trial_note_idle);
    }

    private void finished(int best) {
        running = -1;
        show(best == 0 ? getText(R.string.trial_failed) : getString(R.string.trial_fits, best));
        if (best == 0) {
            page.main(IconView.RETRY, getText(R.string.setup_retry), null, v -> start());
        } else {
            int fps = VideoTrial.fps(rates[Arrays.binarySearch(VideoTrial.HEIGHTS, best)]);
            page.main(-1, getString(R.string.trial_apply, best, fps), null, v -> {
                prefs.applyVideoTrial(best, fps);
                finish();
            });
        }
        clips(best, best == 0 ? R.string.trial_note_bad : R.string.trial_note_good);
        if (best == 0) page.small(R.string.cat_diagnostics, v -> startActivity(new Intent(this, SettingsActivity.class)
                .putExtra(SettingsActivity.EXTRA_CATEGORY, SettingsActivity.DIAGNOSTICS)));
        else page.small(R.string.trial_again, v -> start());
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        if (worker != null || cancelled) return;
        Surface surface = holder.getSurface();
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        boolean software = "sw".equals(prefs.decoder());
        int[] results = new int[VideoTrial.HEIGHTS.length];
        worker = new Thread(() -> {
            for (int i = 0; i < results.length && !cancelled; i++) {
                int clip = i;
                runOnUiThread(() -> {
                    if (cancelled) return;
                    if (clip > 0) rates[clip - 1] = results[clip - 1];
                    running = clip;
                    progress();
                });
                results[i] = test(surface, VideoTrial.HEIGHTS[i], software);
            }
            int best = VideoTrial.recommend(width, height, results);
            runOnUiThread(() -> {
                if (cancelled) return;
                worker = null;
                rates = results;
                finished(best);
            });
        }, "video-check");
        worker.start();
    }

    private int test(Surface surface, int height, boolean software) {
        VideoDecoder decoder = new VideoDecoder();
        decoder.preferSoftware = software;
        Semaphore slots = new Semaphore(4);
        AtomicBoolean damaged = new AtomicBoolean();
        decoder.feedback(new Media.VideoOut.Feedback() {
            @Override public void consumed() { slots.release(); }
            @Override public void needKeyframe() { damaged.set(true); }
        });
        try (InputStream input = getAssets().open("trial/" + height + ".h264")) {
            List<byte[]> clip = VideoTrial.units(input);
            if (cancelled || !surface.isValid()) return 0;
            decoder.setSurface(surface, VideoDecoder.CROP_NONE);
            if (!decoder.open(height == 480 ? 800 : height * 16 / 9, height, 30) || decoder.error() != null) return 0;
            long start = SystemClock.elapsedRealtime();
            for (int i = 0; i < 72; i++) {
                if (cancelled || damaged.get() || !slots.tryAcquire(350, TimeUnit.MILLISECONDS)) return 0;
                long elapsed = SystemClock.elapsedRealtime() - start;
                if (elapsed > 3000) return 0;
                // Bound the load on fast decoders. Feed a little above 60 fps to measure headroom.
                long wait = i * 1000L / 75 - elapsed;
                if (wait > 0) Thread.sleep(wait);
                byte[] frame = clip.get(i % clip.size());
                decoder.write(frame, 0, frame.length, i * 33333L);
            }
            long deadline = SystemClock.elapsedRealtime() + 300;
            while (decoder.framesRendered < 70 && !cancelled && SystemClock.elapsedRealtime() < deadline) Thread.sleep(5);
            if (decoder.framesRendered < 70 || damaged.get() || decoder.error() != null) return 0;
            return (int) (decoder.framesRendered * 1000 / Math.max(1, SystemClock.elapsedRealtime() - start));
        } catch (InterruptedException stopped) {
            return 0;
        } catch (Exception e) {
            Log.w("VideoCheck", "Unable to test " + height, e);
            return 0;
        } finally {
            decoder.close();
        }
    }

    @Override public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {}
    @Override public void surfaceDestroyed(SurfaceHolder holder) {
        if (worker != null) cancel(); // not after the last clip, when the results replace the picture
    }

    private void cancel() {
        cancelled = true;
        if (worker != null) worker.interrupt();
    }

    @Override protected void onStop() {
        cancel();
        super.onStop();
        if (!isChangingConfigurations()) finish();
    }
}
