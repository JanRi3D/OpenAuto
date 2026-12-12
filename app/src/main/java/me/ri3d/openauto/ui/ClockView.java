package me.ri3d.openauto.ui;

import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.text.SpannableString;
import android.text.Spanned;
import android.text.format.DateFormat;
import android.text.style.RelativeSizeSpan;
import android.util.AttributeSet;
import android.widget.TextView;

import java.text.DateFormatSymbols;
import java.util.Date;
import java.util.Locale;
import java.text.SimpleDateFormat;
import me.ri3d.openauto.settings.Prefs;

/**
 * Clock and optional launcher date. Updated by ACTION_TIME_TICK (once a minute) instead of a
 * timer, and only while attached to a window. TextClock needs API 17; this is API 1.
 */
public class ClockView extends TextView {
    private TextView date;
    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refresh();
        }
    };

    public ClockView(Context context, AttributeSet attrs) {
        super(context, attrs);
        if (!isInEditMode()) setTypeface(Fonts.get(context, Fonts.MEDIUM));
        refresh();
    }

    public void setDateView(TextView date) {
        this.date = date;
        refresh();
    }

    public void refresh() {
        Date now = new Date();
        boolean force24 = new Prefs(getContext()).raw().getBoolean(Prefs.CLOCK_24, false);
        Locale locale = getResources().getConfiguration().locale;
        String time = force24 ? new SimpleDateFormat("HH:mm", locale).format(now) : DateFormat.getTimeFormat(getContext()).format(now);
        if (date == null) {
            setText(time);
            return;
        }
        date.setText(new SimpleDateFormat("de".equals(locale.getLanguage()) ? "EEEE, d. MMMM" : "EEEE, MMMM d", locale).format(now));
        SpannableString display = new SpannableString(time);
        if (!force24 && !DateFormat.is24HourFormat(getContext())) {
            for (String period : DateFormatSymbols.getInstance().getAmPmStrings()) {
                int start = time.indexOf(period);
                if (start >= 0 && !period.isEmpty()) {
                    int end = start + period.length();
                    if (start > 0 && Character.isSpaceChar(time.charAt(start - 1))) start--;
                    display.setSpan(new RelativeSizeSpan(.38f), start, end, Spanned.SPAN_EXCLUSIVE_EXCLUSIVE);
                    break;
                }
            }
        }
        setText(display);
    }

    @Override
    protected void onAttachedToWindow() {
        super.onAttachedToWindow();
        IntentFilter f = new IntentFilter(Intent.ACTION_TIME_TICK);
        f.addAction(Intent.ACTION_TIME_CHANGED);
        f.addAction(Intent.ACTION_TIMEZONE_CHANGED);
        getContext().registerReceiver(tick, f);
        refresh();
    }

    @Override
    protected void onDetachedFromWindow() {
        try {
            getContext().unregisterReceiver(tick);
        } catch (IllegalArgumentException ignored) {
        }
        super.onDetachedFromWindow();
    }
}
