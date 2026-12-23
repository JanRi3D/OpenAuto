package me.ri3d.openauto.ui;

import android.app.Dialog;
import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.text.TextUtils;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;

import me.ri3d.openauto.R;

/** Questions and choices in the settings colours, with buttons large enough for a moving car. */
public final class Dialogs {
    /** Button looks: alternative, recommended and harmless, destructive, the user's colour. */
    public static final int PLAIN = 0, SAFE = 1, DANGER = 2, MAIN = 3;

    public interface Pick { void pick(int index); }

    private Dialogs() {}

    public static Box box(Context c, int title) { return box(c, c.getText(title)); }
    public static Box box(Context c, CharSequence title) { return new Box(c, title); }

    public static void info(Context c, CharSequence title, CharSequence message) {
        box(c, title).text(message).button(R.string.ok, SAFE, null).show();
    }

    public static BarlowText label(Context c, CharSequence text, int font, int size, int color) {
        BarlowText view = new BarlowText(c);
        view.setFont(font);
        view.setTextSize(TypedValue.COMPLEX_UNIT_PX, c.getResources().getDimension(size));
        view.setTextColor(color);
        view.setText(text);
        return view;
    }

    public static Headline button(Context c, CharSequence label, int style, int textSize, int radius) {
        Headline view = new Headline(c, c.getResources().getDimension(textSize));
        view.setFont(Fonts.SEMIBOLD);
        view.setText(label);
        view.setGravity(Gravity.CENTER);
        view.setIncludeFontPadding(false);
        int pad = Ui.dp(c, 12);
        view.setPadding(pad, 0, pad, 0);
        Skin night = Skin.NIGHT;
        view.setTextColor(style == SAFE ? night.sky : style == DANGER ? c.getResources().getColor(R.color.danger)
                : style == MAIN ? Skin.onAccent(Skin.accentIndex(c)) : night.fg);
        view.setBackground(style == MAIN ? night.main(c, radius) : style == SAFE ? night.filled(c, radius)
                : style == DANGER ? night.outlined(c, radius) : night.card(c, radius));
        view.setFocusable(true);
        return view;
    }

    /** Half round tab at the lower edge that opens the sheet, and closes it from its top edge. */
    public static View handle(Context c, int icon, int label, View.OnClickListener tap) {
        FrameLayout handle = new FrameLayout(c);
        android.content.res.Resources r = c.getResources();
        int width = r.getDimensionPixelSize(R.dimen.handle_w), height = r.getDimensionPixelSize(R.dimen.handle_h);
        GradientDrawable shape = new GradientDrawable();
        shape.setColor(Skin.NIGHT.accent(Skin.accentIndex(c)));
        float radius = height;
        shape.setCornerRadii(new float[]{radius, radius, radius, radius, 0, 0, 0, 0});
        handle.setBackground(shape);
        int side = r.getDimensionPixelSize(R.dimen.scene_button_icon);
        FrameLayout.LayoutParams symbol = new FrameLayout.LayoutParams(side, side, Gravity.CENTER);
        symbol.topMargin = height / 12;
        handle.addView(new IconView(c, icon, Skin.onAccent(Skin.accentIndex(c)), 2.4f), symbol);
        handle.setContentDescription(c.getString(label));
        handle.setOnClickListener(tap);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, height);
        lp.leftMargin = r.getDimensionPixelSize(R.dimen.scene_left);
        handle.setLayoutParams(lp);
        return handle;
    }

    public static final class Box extends Dialog {
        private final LinearLayout root, body, buttons;
        private TextView message;
        private boolean wide;

        private Box(Context c, CharSequence title) {
            super(c, R.style.OpenAutoDialog);
            requestWindowFeature(Window.FEATURE_NO_TITLE);
            setTitle(title); // read out when the dialog opens
            setCanceledOnTouchOutside(true);
            root = new LinearLayout(c);
            root.setOrientation(LinearLayout.VERTICAL);
            int pad = px(R.dimen.box_pad);
            root.setPadding(pad, pad, pad, pad);
            root.setBackground(Skin.shape(Skin.NIGHT.sky, Skin.NIGHT.edge, Ui.dp(c, 1.5f), px(R.dimen.box_radius)));
            root.addView(label(title, Fonts.SEMIBOLD, R.dimen.box_title, Skin.NIGHT.fg));
            body = new LinearLayout(c);
            body.setOrientation(LinearLayout.VERTICAL);
            ScrollView scroll = new ScrollView(c);
            scroll.addView(body);
            // A weight on content of its own height: only shrinks, so the buttons stay on screen.
            root.addView(scroll, new LinearLayout.LayoutParams(-1, -2, 1));
            buttons = new LinearLayout(c);
            root.addView(buttons, new LinearLayout.LayoutParams(-1, -2));
        }

        /** For more than two columns of answers. */
        public Box wide() {
            wide = true;
            return this;
        }

        public Box text(CharSequence text) {
            if (message == null) {
                message = label(text, Fonts.MEDIUM, R.dimen.box_text, getContext().getResources().getColor(R.color.soft));
                view(message);
            } else message.setText(text);
            return this;
        }

        public Box view(View view) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = px(R.dimen.box_pad) / 2;
            body.addView(view, lp);
            return this;
        }

        /** The box waits for something other than a tap. */
        public Box waiting(CharSequence text) {
            TextView box = label(text, Fonts.SEMIBOLD, R.dimen.box_button_text, Skin.NIGHT.fg);
            box.setGravity(Gravity.CENTER);
            box.setMinimumHeight(px(R.dimen.box_button_h) * 3 / 2);
            Skin.dash(box, Skin.NIGHT.muted, 2, R.dimen.scene_option_radius);
            return view(box);
        }

        /** Every possible answer is a button. A tap answers and closes. */
        public Box choices(CharSequence[] labels, CharSequence[] notes, int selected, int columns, Pick pick) {
            LinearLayout grid = new LinearLayout(getContext());
            grid.setOrientation(LinearLayout.VERTICAL);
            int gap = px(R.dimen.scene_gap);
            for (int first = 0; first < labels.length; first += columns) {
                LinearLayout row = new LinearLayout(getContext());
                row.setBaselineAligned(false);
                for (int i = first; i < first + columns; i++) {
                    View cell = i < labels.length ? choice(labels[i], notes == null ? null : notes[i], i == selected) : new View(getContext());
                    if (i < labels.length) {
                        int index = i;
                        cell.setOnClickListener(v -> {
                            dismiss();
                            pick.pick(index);
                        });
                    }
                    LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -1, 1);
                    if (i > first) lp.leftMargin = gap;
                    row.addView(cell, lp);
                }
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
                if (first > 0) lp.topMargin = gap;
                grid.addView(row, lp);
            }
            return view(grid);
        }

        private View choice(CharSequence label, CharSequence note, boolean on) {
            LinearLayout cell = new LinearLayout(getContext());
            cell.setOrientation(LinearLayout.VERTICAL);
            cell.setGravity(Gravity.CENTER_VERTICAL);
            int pad = px(R.dimen.scene_option_pad), thin = pad / 2;
            cell.setPadding(pad, thin, thin, thin);
            cell.setMinimumHeight(px(R.dimen.box_button_h));
            cell.setBackground(on ? Skin.NIGHT.filled(getContext(), R.dimen.scene_option_radius)
                    : Skin.NIGHT.card(getContext(), R.dimen.scene_option_radius));
            TextView name = label(label, Fonts.SEMIBOLD, R.dimen.box_button_text, on ? Skin.NIGHT.sky : Skin.NIGHT.fg);
            name.setMaxLines(2);
            name.setEllipsize(TextUtils.TruncateAt.END);
            cell.addView(name);
            if (note != null) {
                TextView detail = label(note, Fonts.MEDIUM, R.dimen.row_note, on ? Skin.NIGHT.edge : Skin.NIGHT.muted);
                detail.setPadding(0, Ui.dp(getContext(), 3), 0, 0);
                cell.addView(detail);
            }
            cell.setFocusable(true);
            cell.setSelected(on);
            return cell;
        }

        /** Closes the dialog, then runs the action. */
        public Box button(int label, int style, Runnable tap) {
            add(label, style, () -> {
                dismiss();
                if (tap != null) tap.run();
            });
            return this;
        }

        /** Leaves closing to the caller. */
        public TextView add(int label, int style, Runnable tap) {
            TextView button = Dialogs.button(getContext(), getContext().getText(label), style,
                    R.dimen.box_button_text, R.dimen.scene_option_radius);
            button.setMinimumWidth(100000);
            button.setOnClickListener(v -> tap.run());
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, px(R.dimen.box_button_h), 1);
            lp.topMargin = px(R.dimen.box_pad) * 3 / 4;
            if (buttons.getChildCount() > 0) lp.leftMargin = px(R.dimen.scene_gap);
            buttons.addView(button, lp);
            return button;
        }

        @Override protected void onStart() {
            super.onStart();
            Context c = getContext();
            setContentView(root); // first: it resets the size
            int room = c.getResources().getDisplayMetrics().widthPixels - Ui.dp(c, 40);
            getWindow().setBackgroundDrawableResource(android.R.color.transparent);
            getWindow().setLayout(Math.min(room, wide ? px(R.dimen.box_w) * 3 / 2 : px(R.dimen.box_w)), ViewGroup.LayoutParams.WRAP_CONTENT);
            Insets.systemBars(getWindow());
        }

        private int px(int dimen) { return getContext().getResources().getDimensionPixelSize(dimen); }

        private BarlowText label(CharSequence text, int font, int size, int color) {
            return Dialogs.label(getContext(), text, font, size, color);
        }
    }
}
