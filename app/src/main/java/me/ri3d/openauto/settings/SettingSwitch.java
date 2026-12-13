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
import android.widget.Switch;

import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.Ui;

/** The whole row is one focusable switch. The small trailing indicator is purely visual. */
@android.annotation.SuppressLint("ViewConstructor") // Built by Rows.toggle with its setting and callback.
final class SettingSwitch extends LinearLayout implements Checkable {
    private final View indicator;
    private boolean checked;
    private boolean reasonShown;

    SettingSwitch(Context c, CharSequence title, CharSequence desc, boolean on,
                  String disabledReason, Rows.OnChoice callback) {
        super(c);
        checked = on;
        setBackgroundResource(R.drawable.bg_row_action);
        Rows.addLabel(this, title, desc);
        setMinimumHeight(Math.max(getMinimumHeight(), Ui.dp(c, 48)));
        setFocusable(true);
        setContentDescription(desc == null ? title : title + ". " + desc);
        indicator = new View(c) {
            private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
            private final RectF track = new RectF();

            @Override protected void onDraw(Canvas canvas) {
                float radius = getHeight() / 2f;
                track.set(0, 0, getWidth(), getHeight());
                paint.setColor(getResources().getColor(checked ? R.color.accent : R.color.muted));
                if (!checked) paint.setAlpha(135);
                canvas.drawRoundRect(track, radius, radius, paint);
                paint.setColor(getResources().getColor(checked ? R.color.on_accent : R.color.fg));
                canvas.drawCircle(checked ? getWidth() - radius : radius, radius, radius * 0.8f, paint);
            }
        };
        addView(indicator, Ui.dp(c, 54), Ui.dp(c, 30));
        if (disabledReason != null) indicator.setAlpha(0.6f);
        setOnClickListener(v -> {
            if (disabledReason != null) {
                if (!reasonShown) Rows.note(this, disabledReason, R.color.accent);
                reasonShown = true;
                announceForAccessibility(disabledReason);
                return;
            }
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
        info.setClassName(Switch.class.getName());
        info.setCheckable(true);
        info.setChecked(checked);
    }

    @Override public void onInitializeAccessibilityEvent(AccessibilityEvent event) {
        super.onInitializeAccessibilityEvent(event);
        event.setClassName(Switch.class.getName());
        event.setChecked(checked);
    }
}
