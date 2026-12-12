package me.ri3d.openauto.settings;

import android.app.Activity;
import android.app.Dialog;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.SeekBar;
import android.widget.TextView;

import me.ri3d.openauto.ConnectionManager;
import me.ri3d.openauto.R;
import me.ri3d.openauto.media.AudioMix;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.Ui;

/** A dialog over projection keeps the video Surface alive while the user adjusts the mix. */
public final class MixerDialog extends Dialog implements SeekBar.OnSeekBarChangeListener {
    private static final int STEP = 5;
    private static final int[] LABELS = {R.string.mix_music, R.string.mix_speech,
            R.string.mix_system, R.string.mix_prompt};
    private final SeekBar[] levels = new SeekBar[LABELS.length];
    private final TextView[] values = new TextView[LABELS.length];
    private final TextView preview;
    private final ConnectionManager cm;
    private boolean dragging;

    public MixerDialog(Activity host) {
        super(host, R.style.OpenAutoDialog);
        cm = ConnectionManager.get(host);
        setOwnerActivity(host);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setContentView(R.layout.dialog_mixer);
        setCanceledOnTouchOutside(true);
        getWindow().setBackgroundDrawableResource(R.drawable.bg_panel);

        LinearLayout rows = (LinearLayout) findViewById(R.id.levels);
        preview = (TextView) findViewById(R.id.prompt_preview);
        for (int i = 0; i < LABELS.length; i++) {
            rows.addView(Rows.divider(host));
            View row = LayoutInflater.from(host).inflate(R.layout.mixer_level, rows, false);
            ((TextView) row.findViewById(R.id.mix_label)).setText(LABELS[i]);
            values[i] = (TextView) row.findViewById(R.id.mix_value);
            levels[i] = (SeekBar) row.findViewById(R.id.mix_slider);
            levels[i].setContentDescription(host.getString(LABELS[i]));
            levels[i].setKeyProgressIncrement(1);
            levels[i].setOnSeekBarChangeListener(this);
            rows.addView(row);
        }
        display(cm.prefs().audioMix());
        findViewById(R.id.mixer_reset).setOnClickListener(v -> {
            display(AudioMix.DEFAULT);
            apply(true);
        });
        findViewById(R.id.mixer_done).setOnClickListener(v -> dismiss());
    }

    @Override protected void onStart() {
        super.onStart();
        int width = getContext().getResources().getDisplayMetrics().widthPixels;
        getWindow().setLayout(Math.min(width - Ui.dp(getContext(), 32), Ui.dp(getContext(), 740)),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        Insets.systemBars(getWindow());
    }

    private void display(AudioMix mix) {
        levels[0].setProgress(mix.music / STEP);
        levels[1].setProgress(mix.speech / STEP);
        levels[2].setProgress(mix.system / STEP);
        levels[3].setProgress(mix.duringPrompts / STEP);
        updateValues(mix);
    }

    private void updateValues(AudioMix mix) {
        for (int i = 0; i < levels.length; i++) {
            values[i].setText(getContext().getString(R.string.mix_percent, level(i)));
        }
        preview.setText(getContext().getString(R.string.mix_preview,
                Math.round(mix.music * mix.duringPrompts / 100f)));
    }

    private int level(int index) {
        return levels[index].getProgress() * STEP;
    }

    private void apply(boolean persist) {
        AudioMix mix = new AudioMix(level(0), level(1), level(2), level(3));
        updateValues(mix);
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

    @Override protected void onStop() {
        if (dragging) {
            dragging = false;
            apply(true);
        }
        super.onStop();
    }
}
