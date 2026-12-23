package me.ri3d.openauto.settings;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.text.TextPaint;
import android.text.TextUtils;
import android.widget.LinearLayout;
import android.widget.SeekBar;

import me.ri3d.openauto.ConnectionManager;
import me.ri3d.openauto.R;
import me.ri3d.openauto.media.AudioMix;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.ui.Ui;

/** The four levels of the audio mixer. Changes are audible at once and saved when the finger lifts. */
public final class Faders extends LinearLayout implements SeekBar.OnSeekBarChangeListener {
    private static final int STEP = 5;
    private static final int[] LABELS = {R.string.mix_music, R.string.mix_speech, R.string.mix_system, R.string.mix_prompt};
    private final Fader[] levels = new Fader[LABELS.length];
    private final ConnectionManager cm;
    private boolean dragging;

    public Faders(Context context) {
        super(context);
        setOrientation(VERTICAL);
        cm = ConnectionManager.get(context);
        for (int i = 0; i < levels.length; i++) {
            levels[i] = new Fader(context, context.getString(LABELS[i]));
            LayoutParams lp = new LayoutParams(LayoutParams.MATCH_PARENT, getResources().getDimensionPixelSize(R.dimen.fader_h));
            if (i > 0) lp.topMargin = getResources().getDimensionPixelSize(R.dimen.scene_gap);
            addView(levels[i], lp);
        }
        display(cm.prefs().audioMix());
        for (Fader level : levels) level.setOnSeekBarChangeListener(this);
    }

    public void reset() {
        display(AudioMix.DEFAULT);
        apply(true);
    }

    private void display(AudioMix mix) {
        levels[0].setProgress(mix.music / STEP);
        levels[1].setProgress(mix.speech / STEP);
        levels[2].setProgress(mix.system / STEP);
        levels[3].setProgress(mix.duringPrompts / STEP);
    }

    private void apply(boolean persist) {
        AudioMix mix = new AudioMix(levels[0].getProgress() * STEP, levels[1].getProgress() * STEP,
                levels[2].getProgress() * STEP, levels[3].getProgress() * STEP);
        cm.applyMix(mix);
        if (persist) cm.prefs().saveMix(mix);
    }

    @Override public void onProgressChanged(SeekBar bar, int progress, boolean fromUser) {
        if (fromUser) apply(!dragging);
    }
    @Override public void onStartTrackingTouch(SeekBar bar) { dragging = true; }
    @Override public void onStopTrackingTouch(SeekBar bar) {
        dragging = false;
        apply(true);
    }

    @Override protected void onDetachedFromWindow() {
        if (dragging) onStopTrackingTouch(null);
        super.onDetachedFromWindow();
    }

    /** A SeekBar for its touch, key and accessibility handling, drawn as one large bar with its name inside. */
    @SuppressLint("ViewConstructor")
    private static final class Fader extends SeekBar {
        private final String name;
        private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
        private final TextPaint text = new TextPaint(Paint.ANTI_ALIAS_FLAG);
        private final RectF bar = new RectF();

        Fader(Context context, String name) {
            super(context);
            this.name = name;
            setContentDescription(name);
            setMax(100 / STEP);
            setKeyProgressIncrement(1);
            setPadding(0, 0, 0, 0);
            setThumb(null);
            setProgressDrawable(null);
            setBackground(null);
            setFocusable(true);
            text.setTypeface(Fonts.get(context, Fonts.SEMIBOLD));
            text.setTextSize(getResources().getDimension(R.dimen.fader_text));
            text.setColor(Skin.NIGHT.fg);
        }

        @Override protected synchronized void onMeasure(int widthSpec, int heightSpec) {
            setMeasuredDimension(MeasureSpec.getSize(widthSpec), MeasureSpec.getSize(heightSpec));
        }

        @Override protected synchronized void onDraw(Canvas c) {
            float w = getWidth(), h = getHeight(), line = Ui.dp(getContext(), 1.5f), radius = getResources().getDimension(R.dimen.seg_radius);
            float x = w * getProgress() / getMax(), level = h / 9;
            bar.set(line / 2, line / 2, w - line / 2, h - line / 2);
            paint.setStyle(Paint.Style.FILL);
            paint.setColor(Skin.NIGHT.ground);
            c.drawRoundRect(bar, radius, radius, paint);
            // Clipping to the rounded shape itself would need Android 4.3.
            c.save();
            c.clipRect(0, 0, x, h);
            paint.setColor(getResources().getColor(R.color.fader));
            c.drawRoundRect(bar, radius, radius, paint);
            c.clipRect(0, h - level, x, h);
            paint.setColor(Skin.NIGHT.fg);
            c.drawRoundRect(bar, radius, radius, paint);
            c.restore();
            if (getProgress() > 0) { // a tab to grab, clear of the rounded corners
                float wide = h * .19f, right = Math.max(radius / 2 + wide, Math.min(x, w - radius / 3));
                c.save();
                c.clipRect(right - wide, h * .62f, right, h - level / 2);
                bar.set(right - wide, h * .62f, right, h * 1.2f);
                c.drawRoundRect(bar, wide / 2, wide / 2, paint);
                c.restore();
                bar.set(line / 2, line / 2, w - line / 2, h - line / 2);
            }
            paint.setStyle(Paint.Style.STROKE);
            paint.setStrokeWidth(isFocused() ? line * 2 : line);
            paint.setColor(isFocused() ? Skin.NIGHT.fg : Skin.NIGHT.edge);
            c.drawRoundRect(bar, radius, radius, paint);

            String percent = getResources().getString(R.string.mix_percent, getProgress() * STEP);
            float pad = h / 3, base = (h - level - text.descent() - text.ascent()) / 2, share = text.measureText(percent);
            c.drawText(percent, w - pad - share, base, text);
            c.drawText(TextUtils.ellipsize(name, text, w - 3 * pad - share, TextUtils.TruncateAt.END).toString(), pad, base, text);
        }
    }
}
