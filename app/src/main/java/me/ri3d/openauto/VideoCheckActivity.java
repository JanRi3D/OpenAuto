package me.ri3d.openauto;

import android.app.Activity;
import android.content.Intent;
import android.os.Bundle;
import android.os.SystemClock;
import android.util.Log;
import android.view.Gravity;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.View;
import android.widget.LinearLayout;
import android.widget.TextView;

import java.io.InputStream;
import java.util.List;
import java.util.concurrent.Semaphore;
import java.util.concurrent.TimeUnit;
import java.util.concurrent.atomic.AtomicBoolean;

import me.ri3d.openauto.aa.Media;
import me.ri3d.openauto.diag.VideoTrial;
import me.ri3d.openauto.media.VideoDecoder;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.settings.Rows;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.Ui;

/** A disposable decoder and Surface, independent of the phone's projection session. */
public final class VideoCheckActivity extends LocalizedActivity implements SurfaceHolder.Callback {
    private Thread worker;
    private TextView progress, apply;
    private LinearLayout results;
    private SurfaceView preview;
    private Prefs prefs;
    private volatile boolean cancelled;

    static void open(Activity from) {
        if (ConnectionManager.get(from).isBusy() || ProjectionOwner.blocksAndroidAuto()) {
            Dialogs.info(from, from.getString(R.string.video_check), from.getString(R.string.trial_busy));
            return;
        }
        from.startActivity(new Intent(from, VideoCheckActivity.class));
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_setup);
        Insets.systemBars(getWindow());
        Insets.fit(findViewById(R.id.root));
        prefs = new Prefs(this);
        findViewById(R.id.back).setVisibility(View.GONE);
        findViewById(R.id.brand).setVisibility(View.VISIBLE);
        ((TextView) findViewById(R.id.setup_heading)).setText(R.string.video_check);
        TextView close = (TextView) findViewById(R.id.close);
        close.setText(R.string.setup_close);
        close.setOnClickListener(v -> finish());
        LinearLayout intro = (LinearLayout) findViewById(R.id.intro);
        LinearLayout actions = (LinearLayout) findViewById(R.id.actions);
        progress = Rows.text(this, getString(R.string.trial_start), Fonts.SEMIBOLD, R.dimen.wordmark, R.color.fg);
        int pad = Ui.dp(this, 12);
        progress.setPadding(0, 0, 0, pad);
        intro.addView(progress);
        intro.addView(Rows.text(this, getString(R.string.trial_desc), Fonts.MEDIUM, R.dimen.row_desc, R.color.muted));
        preview = new SurfaceView(this);
        preview.getHolder().addCallback(this);
        int h = Math.min(Ui.dp(this, 248), getResources().getDisplayMetrics().heightPixels / 3);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(h * 16 / 9, h);
        lp.gravity = Gravity.CENTER_HORIZONTAL;
        lp.bottomMargin = pad;
        actions.addView(preview, lp);
        results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        results.setBackgroundResource(R.drawable.bg_panel);
        results.setPadding(2 * pad, pad, 2 * pad, pad);
        results.setVisibility(View.GONE);
        LinearLayout.LayoutParams panel = new LinearLayout.LayoutParams(-1, -2);
        panel.bottomMargin = pad;
        actions.addView(results, panel);
        apply = Rows.text(this, "", Fonts.SEMIBOLD, R.dimen.seg_text, R.color.on_accent);
        apply.setGravity(Gravity.CENTER);
        apply.setMinHeight(getResources().getDimensionPixelSize(R.dimen.seg_h));
        apply.setBackgroundResource(R.drawable.bg_segment_active);
        apply.setFocusable(true);
        apply.setVisibility(View.GONE);
        actions.addView(apply, new LinearLayout.LayoutParams(-1, -2));
    }

    @Override public void surfaceCreated(SurfaceHolder holder) {
        if (worker != null || cancelled) return;
        Surface surface = holder.getSurface();
        int width = getResources().getDisplayMetrics().widthPixels;
        int height = getResources().getDisplayMetrics().heightPixels;
        boolean software = "sw".equals(prefs.decoder());
        worker = new Thread(() -> {
            int[] rates = new int[VideoTrial.HEIGHTS.length];
            for (int i = 0; i < rates.length && !cancelled; i++) {
                int res = VideoTrial.HEIGHTS[i];
                runOnUiThread(() -> progress.setText(getString(R.string.trial_running, res)));
                rates[i] = test(surface, res, software);
            }
            int best = VideoTrial.recommend(width, height, rates);
            runOnUiThread(() -> {
                if (cancelled) return;
                preview.setVisibility(View.GONE);
                for (int i = 0; i < rates.length; i++) {
                    int res = VideoTrial.HEIGHTS[i];
                    addResult(res, rates[i], res == best);
                }
                results.setVisibility(View.VISIBLE);
                progress.setText(best == 0 ? getString(R.string.trial_failed) : getString(R.string.trial_done, best));
                if (best == 0) return;
                apply.setText(getString(R.string.trial_apply, best));
                apply.setVisibility(View.VISIBLE);
                apply.setOnClickListener(v -> {
                    prefs.applyVideoTrial(best);
                    finish();
                });
            });
        }, "video-check");
        worker.start();
    }

    private void addResult(int height, int fps, boolean recommended) {
        int color = recommended ? R.color.accent : R.color.fg;
        LinearLayout row = new LinearLayout(this);
        row.setMinimumHeight(getResources().getDimensionPixelSize(R.dimen.seg_h));
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.addView(Rows.text(this, getString(R.string.trial_resolution, height), Fonts.SEMIBOLD,
                R.dimen.row_title, color), new LinearLayout.LayoutParams(0, -2, 1));
        String rate = fps > 0 ? getString(R.string.trial_rate, fps) : getString(R.string.trial_unavailable);
        row.addView(Rows.text(this, rate, Fonts.MEDIUM, R.dimen.seg_text, color));
        results.addView(row, new LinearLayout.LayoutParams(-1, -2));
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
                // Bound the load on fast decoders. Feed a little above 30 fps to measure headroom.
                long wait = i * 1000L / 45 - elapsed;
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
    @Override public void surfaceDestroyed(SurfaceHolder holder) { cancel(); }

    private void cancel() {
        cancelled = true;
        if (worker != null) worker.interrupt();
    }

    @Override protected void onStop() {
        cancel();
        super.onStop();
        finish();
    }
}
