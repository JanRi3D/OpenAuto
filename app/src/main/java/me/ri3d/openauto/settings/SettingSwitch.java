package me.ri3d.openauto.settings;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.RectF;
import android.view.View;
import android.view.accessibility.AccessibilityEvent;
import android.view.accessibility.AccessibilityNodeInfo;
import android.widget.Checkable;
import android.widget.LinearLayout;
import android.widget.RadioButton;
import android.widget.Switch;

import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.Skin;

/** The whole row is one focusable switch or radio button. The indicator at its end is purely visual. */
@android.annotation.SuppressLint("ViewConstructor") // Built by Rows with its setting and callback.
final class SettingSwitch extends LinearLayout implements Checkable {
    private final View indicator;
    private final boolean radio;
    private boolean checked;
    private boolean reasonShown;

    SettingSwitch(Context c, CharSequence title, CharSequence desc, boolean on, boolean radio,
                  String disabledReason, Rows.OnChoice callback) {
        super(c);
        this.radio = radio;
        checked = on;
        setBackground(Skin.NIGHT.bare(c, R.dimen.nav_radius));
        Rows.addLabel(this, title, desc);
        setFocusable(true);
        setContentDescription(desc == null ? title : title + ". " + desc);
        indicator = new View(c) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF track = new RectF();

            @Override protected void onDraw(Canvas canvas) {
                float line = getHeight() / (radio ? 12f : 20f), radius = (getHeight() - line) / 2;
                track.set(line / 2, line / 2, getWidth() - line / 2, getHeight() - line / 2);
                paint.setColor(checked ? Skin.NIGHT.fg : getResources().getColor(R.color.rim));
                paint.setStrokeWidth(line);
                paint.setStyle(checked && !radio ? Paint.Style.FILL_AND_STROKE : Paint.Style.STROKE);
                canvas.drawRoundRect(track, radius, radius, paint);
                paint.setStyle(Paint.Style.FILL);
                float middle = getHeight() / 2f;
                if (radio) {
                    if (checked) canvas.drawCircle(middle, middle, middle * .48f, paint);
                    return;
                }
                paint.setColor(checked ? Skin.NIGHT.ground : Skin.NIGHT.muted);
                canvas.drawCircle(checked ? getWidth() - middle : middle, middle, middle * .74f, paint);
            }
        };
        int height = Rows.px(c, R.dimen.switch_h);
        addView(indicator, radio ? height * 5 / 6 : Rows.px(c, R.dimen.switch_w), radio ? height * 5 / 6 : height);
        if (disabledReason != null) indicator.setAlpha(.5f);
        setOnClickListener(v -> {
            if (disabledReason != null) {
                if (!reasonShown) Rows.note(this, disabledReason, Skin.NIGHT.fg);
                reasonShown = true;
                announceForAccessibility(disabledReason);
                return;
            }
            if (radio && checked) return;
            toggle();
            callback.onChoice(checked ? 1 : 0);
        });
    }

    @Override public boolean isChecked() { return checked; }
    @Override public void toggle() { setChecked(!checked); }
    @Override public void setChecked(boolean value) {
        checked = value;
        indicator.invalidate();
    }

    @Override public void onInitializeAccessibilityNodeInfo(AccessibilityNodeInfo info) {
        super.onInitializeAccessibilityNodeInfo(info);
        info.setClassName((radio ? RadioButton.class : Switch.class).getName());
        info.setCheckable(true);
        info.setChecked(checked);
    }

    @Override public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
        super.onInitializeAccessibilityEvent(event);
        event.setClassName((radio ? RadioButton.class : Switch.class).getName());
        event.setChecked(checked);
    }
}
