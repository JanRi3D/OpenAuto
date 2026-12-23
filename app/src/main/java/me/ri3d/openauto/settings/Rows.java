package me.ri3d.openauto.settings;

import android.content.Context;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.BarlowText;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.ui.Ui;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Settings rows: a label with an optional note on the left and one control on the right. */
public final class Rows {
    public interface OnChoice { void onChoice(int index); }
    public interface OnStep { void onStep(int value); }

    private Rows() {}

    static int px(Context c, int dimen) {
        return c.getResources().getDimensionPixelSize(dimen);
    }

    /** Moves a wide control below its label only when the label would become unreadable beside it. */
    private static final class SettingRow extends LinearLayout {
        SettingRow(Context context) { super(context); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            // The icon of a link and the mark in front of a file always fit.
            if (getChildCount() == 2 && getChildAt(0) instanceof LinearLayout && !(getChildAt(1) instanceof IconView)) {
                View control = getChildAt(1);
                int width = MeasureSpec.getSize(widthSpec) - getPaddingLeft() - getPaddingRight(), wide;
                if (control instanceof Choices) wide = ((Choices) control).fit(width);
                else {
                    int natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                    control.measure(natural, natural);
                    wide = control.getMeasuredWidth();
                }
                int gap = px(getContext(), R.dimen.scene_gap);
                boolean stack = crowded(width - wide - gap);
                if (stack != (getOrientation() == VERTICAL)) {
                    setOrientation(stack ? VERTICAL : HORIZONTAL);
                    setGravity(stack ? Gravity.LEFT : Gravity.CENTER_VERTICAL);
                    LayoutParams text = (LayoutParams) getChildAt(0).getLayoutParams();
                    text.width = stack ? MATCH_PARENT : 0;
                    text.weight = stack ? 0 : 1;
                    text.rightMargin = stack ? 0 : gap;
                    text.bottomMargin = stack ? gap : 0;
                }
            }
            super.onMeasure(widthSpec, heightSpec);
        }

        private boolean crowded(int width) {
            LinearLayout lines = (LinearLayout) getChildAt(0);
            for (int i = 0; i < lines.getChildCount(); i++) {
                TextView line = (TextView) lines.getChildAt(i);
                for (String word : line.getText().toString().split(" ")) {
                    if (line.getPaint().measureText(word) > width) return true;
                }
                line.measure(MeasureSpec.makeMeasureSpec(width, MeasureSpec.AT_MOST),
                        MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
                if (line.getLineCount() > (i == 0 ? 2 : 3)) return true;
            }
            return false;
        }
    }

    /** A row shell. The control is child index 1. */
    public static LinearLayout row(Context c, CharSequence title, CharSequence desc) {
        LinearLayout row = new SettingRow(c);
        addLabel(row, title, desc);
        return row;
    }

    static void addLabel(LinearLayout row, CharSequence title, CharSequence desc) {
        Context c = row.getContext();
        row.setTag(title.toString()); // SettingsActivity finds the focused row again after a rebuild
        row.setBaselineAligned(false);
        row.setGravity(Gravity.CENTER_VERTICAL);
        row.setMinimumHeight(px(c, R.dimen.row_h));
        int pad = px(c, R.dimen.row_pad);
        row.setPadding(pad, pad, pad, pad);

        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1);
        lp.rightMargin = px(c, R.dimen.scene_gap);
        row.addView(text, lp);
        text.addView(text(c, title, Fonts.SEMIBOLD, R.dimen.row_title, Skin.NIGHT.fg));
        if (desc != null) note(row, desc, Skin.NIGHT.muted);
    }

    /** Another line below the label. */
    public static BarlowText note(LinearLayout row, CharSequence note, int color) {
        BarlowText line = text(row.getContext(), note, Fonts.REGULAR, R.dimen.row_note, color);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        lp.topMargin = Ui.dp(row.getContext(), 2);
        ((LinearLayout) row.getChildAt(0)).addView(line, lp);
        return line;
    }

    public static BarlowText text(Context c, CharSequence s, int font, int size, int color) {
        BarlowText text = Dialogs.label(c, s, font, size, color);
        text.setIncludeFontPadding(false);
        text.setLineSpacing(0, 1.08f);
        return text;
    }

    private static LinearLayout group(LinearLayout group) {
        Context c = group.getContext();
        group.setGravity(Gravity.CENTER_VERTICAL);
        group.setBackground(Skin.shape(Skin.NIGHT.ground, Skin.NIGHT.edge, Ui.dp(c, 1.5f), px(c, R.dimen.group_radius)));
        int pad = Ui.dp(c, 4);
        group.setPadding(pad, pad, pad, pad);
        return group;
    }

    /** Segments too wide even for a line of their own become a column of full-width buttons. */
    private static final class Choices extends LinearLayout {
        private int horizontalWidth;

        Choices(Context c) { super(c); }

        int fit(int available) {
            // Labels are fixed for the lifetime of this row. Remember their original width on resize.
            if (horizontalWidth == 0) {
                int natural = MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED);
                measure(natural, natural);
                horizontalWidth = getMeasuredWidth();
            }
            boolean column = horizontalWidth > available;
            if (column != (getOrientation() == VERTICAL)) {
                setOrientation(column ? VERTICAL : HORIZONTAL);
                getLayoutParams().width = column ? MATCH_PARENT : WRAP_CONTENT;
                for (int i = 0; i < getChildCount(); i++) {
                    getChildAt(i).getLayoutParams().width = column ? MATCH_PARENT : WRAP_CONTENT;
                }
            }
            return column ? available : horizontalWidth;
        }
    }

    /**
     * Segmented choice. {@code disabledReason[i]} non-null disables option i and shows the reason
     * as a note when it is tapped.
     */
    public static LinearLayout choice(Context c, CharSequence title, CharSequence desc, CharSequence[] labels,
                                      int selected, String[] disabledReason, OnChoice changed) {
        LinearLayout row = row(c, title, desc), group = group(new Choices(c));
        BarlowText[] reason = new BarlowText[1];
        for (int i = 0; i < labels.length; i++) {
            int index = i, pad = px(c, R.dimen.seg_pad), height = px(c, R.dimen.seg_h);
            BarlowText option = text(c, labels[i], Fonts.SEMIBOLD, R.dimen.seg_text, Skin.NIGHT.fg);
            option.setGravity(Gravity.CENTER);
            option.setMinWidth(height);
            option.setMinHeight(height);
            option.setPadding(pad, 0, pad, 0);
            option.setFocusable(true);
            String why = disabledReason == null ? null : disabledReason[i];
            if (why != null) option.setAlpha(.5f);
            option.setOnClickListener(v -> {
                if (why != null) {
                    if (reason[0] == null) reason[0] = note(row, "", Skin.NIGHT.fg);
                    reason[0].setText(why);
                    return;
                }
                select(group, index);
                changed.onChoice(index);
            });
            group.addView(option, new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        }
        select(group, selected);
        row.addView(group, new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        return row;
    }

    private static void select(LinearLayout group, int index) {
        for (int i = 0; i < group.getChildCount(); i++) {
            BarlowText option = (BarlowText) group.getChildAt(i);
            boolean on = i == index;
            option.setSelected(on);
            option.setBackground(on ? Skin.NIGHT.filled(group.getContext(), R.dimen.seg_radius)
                    : Skin.NIGHT.bare(group.getContext(), R.dimen.seg_radius));
            option.setTextColor(on ? Skin.NIGHT.ground : Skin.NIGHT.fg);
        }
    }

    public static LinearLayout toggle(Context c, CharSequence title, CharSequence desc, boolean on,
                                      String disabledReason, OnChoice changed) {
        return new SettingSwitch(c, title, desc, on, false, disabledReason, changed);
    }

    /** One of several rows of which exactly one is on. The caller rebuilds the page after a change. */
    public static LinearLayout radio(Context c, CharSequence title, CharSequence desc, boolean on, Runnable picked) {
        return new SettingSwitch(c, title, desc, on, true, null, i -> picked.run());
    }

    public static LinearLayout stepper(Context c, CharSequence title, CharSequence desc, int min, int max,
                                       int step, int value, OnStep changed) {
        return stepper(c, title, desc, min, max, step, value, "", changed);
    }

    /** {@code unit} follows the number. */
    public static LinearLayout stepper(Context c, CharSequence title, CharSequence desc, int min, int max,
                                       int step, int value, String unit, OnStep changed) {
        LinearLayout row = row(c, title, desc), group = group(new LinearLayout(c));
        BarlowText number = text(c, value + unit, Fonts.SEMIBOLD, R.dimen.seg_text, Skin.NIGHT.fg);
        number.setGravity(Gravity.CENTER);
        number.setMinWidth(px(c, R.dimen.step_w));
        int[] current = {value};
        for (int direction = -1; direction <= 1; direction += 2) {
            int by = direction * step;
            FrameLayout button = new FrameLayout(c);
            button.setBackground(Skin.NIGHT.key(c, R.dimen.seg_radius));
            int side = px(c, R.dimen.scene_button_icon);
            button.addView(new IconView(c, by < 0 ? IconView.MINUS : IconView.PLUS, Skin.NIGHT.fg, 2.4f),
                    new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
            button.setFocusable(true);
            button.setContentDescription(title + (by < 0 ? " −" : " +"));
            button.setOnClickListener(v -> {
                int next = Math.max(min, Math.min(max, current[0] + by));
                if (next == current[0]) return;
                current[0] = next;
                String shown = next + unit;
                number.setText(shown);
                changed.onStep(next);
            });
            if (by > 0) group.addView(number);
            group.addView(button, px(c, R.dimen.step_w), px(c, R.dimen.seg_h));
        }
        row.addView(group, new LinearLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        return row;
    }

    /** Opens something: the whole row is the button. */
    public static LinearLayout action(Context c, CharSequence title, CharSequence desc, View.OnClickListener tap) {
        return action(c, title, desc, IconView.CHEVRON, tap);
    }

    public static LinearLayout action(Context c, CharSequence title, CharSequence desc, int icon, View.OnClickListener tap) {
        LinearLayout row = row(c, title, desc);
        row.setBackground(Skin.NIGHT.bare(c, R.dimen.nav_radius));
        row.setFocusable(true);
        row.setOnClickListener(tap);
        int side = px(c, R.dimen.nav_icon);
        row.addView(new IconView(c, icon, Skin.NIGHT.muted, 2.2f), side, side);
        return row;
    }

    /** Read-only line of the Diagnostics table. */
    public static LinearLayout info(Context c, CharSequence label, CharSequence value) {
        LinearLayout row = new LinearLayout(c);
        row.setBaselineAligned(false);
        int pad = px(c, R.dimen.row_pad);
        row.setPadding(pad, pad * 3 / 4, pad, pad * 3 / 4);
        LinearLayout.LayoutParams name = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 38);
        name.rightMargin = pad;
        row.addView(text(c, label, Fonts.MEDIUM, R.dimen.info_text, Skin.NIGHT.muted), name);
        row.addView(text(c, value, Fonts.SEMIBOLD, R.dimen.info_text, Skin.NIGHT.fg), new LinearLayout.LayoutParams(0, WRAP_CONTENT, 62));
        return row;
    }
}
