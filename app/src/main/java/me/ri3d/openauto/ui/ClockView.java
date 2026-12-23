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
    private Runnable onMinute;
    private final BroadcastReceiver tick = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            refresh();
            if (onMinute != null) onMinute.run();
        }
    };

    public ClockView(Context context, AttributeSet attrs) {
        super(context, attrs);
        if (!isInEditMode()) setTypeface(Fonts.get(context, Fonts.MEDIUM));
        refresh();
    }

    public void setDateView(TextView date) {
        this.date = date;
        date.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> showDate(new Date()));
        refresh();
    }

    public void setOnMinute(Runnable run) { onMinute = run; }

    /** The time the way the user reads it. */
    public static String now(Context c) {
        boolean force24 = new Prefs(c).raw().getBoolean(Prefs.CLOCK_24, false);
        Date now = new Date();
        return force24 ? new SimpleDateFormat("HH:mm", c.getResources().getConfiguration().locale).format(now)
                : DateFormat.getTimeFormat(c).format(now);
    }

    public void refresh() {
        Date now = new Date();
        boolean force24 = new Prefs(getContext()).raw().getBoolean(Prefs.CLOCK_24, false);
        String time = now(getContext());
        if (date == null) {
            setText(time);
            return;
        }
        showDate(now);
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

    /** Ways to write the date, longest first. Android 4.1 cannot be asked for them. */
    static String[] datePatterns(String language) {
        switch (language) {
            case "en": return new String[]{"EEEE, MMMM d", "EEEE, MMM d", "EEE, MMM d"};
            case "de": return new String[]{"EEEE, d. MMMM", "EEEE, d. MMM", "EEE, d. MMM"};
            case "es":
            case "pt": return new String[]{"EEEE, d 'de' MMMM", "EEEE, d 'de' MMM", "EEE, d 'de' MMM"};
            case "pl": return new String[]{"EEEE, d MMMM", "EEEE, d MMM", "EEE, d MMM"};
            default: return new String[]{"EEEE d MMMM", "EEEE d MMM", "EEE d MMM"};
        }
    }

    /** The longest way to write the date that fits beside the time. */
    private void showDate(Date now) {
        Locale locale = getResources().getConfiguration().locale;
        int room = date.getWidth() - date.getPaddingLeft() - date.getPaddingRight();
        String text = "";
        for (String pattern : datePatterns(locale.getLanguage())) {
            text = new SimpleDateFormat(pattern, locale).format(now);
            text = text.substring(0, 1).toUpperCase(locale) + text.substring(1); // it stands alone
            if (date.getWidth() == 0 || date.getPaint().measureText(text) <= room) break; // 0: not laid out yet
        }
        if (!text.contentEquals(date.getText())) date.setText(text);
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
