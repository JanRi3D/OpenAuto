package me.ri3d.openauto.ui;

import android.animation.ValueAnimator;
import android.app.Activity;
import android.content.Context;
import android.content.res.Resources;
import android.graphics.Canvas;
import android.graphics.Matrix;
import android.graphics.Paint;
import android.graphics.Path;
import android.util.AttributeSet;
import android.view.Gravity;
import android.view.View;
import android.view.ViewGroup;
import android.view.animation.DecelerateInterpolator;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import me.ri3d.openauto.R;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/**
 * One page for the dashboard, connecting and setup. The left half says where you stand and holds the only
 * coloured button, always in the same place. The sun (or moon) rises as a connection comes up.
 */
public final class ScenePage extends LinearLayout {
    /** Height of the sun: resting, and up when a phone is connected. In units of the 800 by 448 drawing. */
    public static final float LOW = 0, HIGH = 150;
    /** Keys beside the 0 of the keypad. */
    public static final int SPECIAL = 10, ERASE = 11;
    private static final float WIDTH = 800, HEIGHT = 448, SUN_X = 626, SUN_Y = 316, SUN_RADIUS = 78;
    private static final float[] STARS = {560, 52, 2.5f, 632, 104, 2, 704, 48, 3, 752, 136, 2, 540, 168, 2, 676, 176, 2.5f, 770, 84, 2};

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path hill = new Path(), near = new Path(), road = new Path();
    private final Matrix toPixels = new Matrix();
    private float scale, shiftX, shiftY; // drawing units to pixels
    private float height;
    private ValueAnimator rising;
    private Skin skin = Skin.NIGHT;
    private String shown;

    private View column, sky, side;
    private FrameLayout slot;
    private LinearLayout buttons, list;
    private View firstChoice;
    private boolean spaced; // options after space() or compact() keep their own height
    private boolean plain;  // no landscape behind a page that needs the room
    private View over;

    public ScenePage(Context context, AttributeSet attrs) {
        super(context, attrs);
        setWillNotDraw(false);
        setClickable(true); // over the projection: touches stay here
        setFocusable(false); // clickable implies it since Android 8
        setSoundEffectsEnabled(false);
    }

    /** Replaces the activity's content with an empty page. */
    public static ScenePage create(Activity activity) {
        activity.setContentView(R.layout.scene_page);
        Insets.systemBars(activity.getWindow());
        ScenePage page = (ScenePage) ((ViewGroup) activity.findViewById(android.R.id.content)).getChildAt(0);
        Insets.fit(page);
        return page;
    }

    @Override protected void onFinishInflate() {
        super.onFinishInflate();
        column = findViewById(R.id.scene_column);
        sky = findViewById(R.id.scene_sky);
        side = findViewById(R.id.scene_side);
        slot = (FrameLayout) findViewById(R.id.scene_slot);
        buttons = (LinearLayout) findViewById(R.id.scene_buttons);
        list = (LinearLayout) findViewById(R.id.scene_list);
        clock().setDateView((TextView) findViewById(R.id.scene_date));
        // The sun takes the right third of the sky.
        ((Headline) findViewById(R.id.scene_name)).setReach(.68f);
        ((Headline) findViewById(R.id.scene_name)).setBelow(findViewById(R.id.scene_below));
        setSkin(skin);
    }

    public Skin skin() { return skin; }
    public ClockView clock() { return (ClockView) findViewById(R.id.scene_clock); }

    /** Buttons and options keep the colours they were built with, so call this before adding any. */
    public void setSkin(Skin skin) {
        this.skin = skin;
        text(R.id.scene_clock).setTextColor(skin.fg);
        text(R.id.scene_title).setTextColor(skin.fg);
        text(R.id.scene_name).setTextColor(skin.fg);
        text(R.id.scene_below).setTextColor(skin.fg);
        text(R.id.scene_date).setTextColor(skin.muted);
        text(R.id.scene_above).setTextColor(skin.muted);
        ((IconView) findViewById(R.id.scene_back_icon)).setColor(skin.fg);
        findViewById(R.id.scene_back).setBackground(skin.bare(getContext(), R.dimen.scene_button_radius));
        invalidate();
    }

    /**
     * Start of a page. Returns false when exactly this page is on screen already: state changes arrive
     * several times a second, and rebuilding would lose the focus of a rotary dial.
     */
    public boolean begin(Object... state) {
        StringBuilder key = new StringBuilder();
        key.append(System.identityHashCode(skin)).append('|').append(new me.ri3d.openauto.settings.Prefs(getContext())
                .raw().getInt(me.ri3d.openauto.settings.Prefs.ACCENT, 0));
        for (Object part : state) key.append('|').append(part);
        if (key.toString().equals(shown)) return false;
        shown = key.toString();
        boolean hadFocus = !isInTouchMode() && findFocus() != null;
        slot.removeAllViews();
        buttons.removeAllViews();
        list.removeAllViews();
        buttons.setVisibility(VISIBLE);
        side.setPadding(side.getPaddingLeft(), px(R.dimen.scene_top), side.getPaddingRight(), 0);
        if (over != null) ((ViewGroup) over.getParent()).removeView(over);
        over = null;
        plain = false;
        Headline name = (Headline) findViewById(R.id.scene_name);
        name.setReach(.68f);
        name.setCursor(0);
        name.setOnClickListener(null);
        name.setClickable(false);
        text(R.id.scene_above).setTextColor(skin.muted);
        invalidate();
        findViewById(R.id.scene_scroll).scrollTo(0, 0);
        firstChoice = null;
        spaced = false;
        if (hadFocus) post(() -> { if (firstChoice != null && findFocus() == null) firstChoice.requestFocus(); });
        return true;
    }

    /** The next {@link #begin} builds the page again, whatever its state. */
    public void forget() { shown = null; }

    // ---- left ------------------------------------------------------------------------------------

    /** Time and date, or the way back with the page's title. */
    public void header(CharSequence title, OnClickListener back) {
        boolean clock = title == null;
        View wayBack = findViewById(R.id.scene_back);
        findViewById(R.id.scene_logo).setVisibility(back == null ? VISIBLE : GONE);
        findViewById(R.id.scene_clock).setVisibility(clock ? VISIBLE : GONE);
        findViewById(R.id.scene_date).setVisibility(clock ? VISIBLE : GONE);
        findViewById(R.id.scene_back_icon).setVisibility(back == null ? GONE : VISIBLE);
        wayBack.setVisibility(clock ? GONE : VISIBLE);
        wayBack.setOnClickListener(back);
        wayBack.setClickable(back != null);
        wayBack.setFocusable(back != null);
        wayBack.setContentDescription(back == null ? title : getContext().getString(R.string.back));
        text(R.id.scene_title).setText(title);
    }

    /** Small line, name in large letters, small line. The outer two may be null. */
    public void hero(CharSequence above, CharSequence name, CharSequence below) {
        set(R.id.scene_above, above);
        set(R.id.scene_name, name);
        set(R.id.scene_below, below);
    }

    /** A headline of up to two short lines sits higher than a phone's name. */
    public void heroInMiddle(boolean middle) {
        ((LinearLayout) findViewById(R.id.scene_hero)).setGravity(middle ? Gravity.CENTER_VERTICAL : Gravity.BOTTOM);
    }

    /** Anything above the headline, over the full width and on a plain sky. */
    public void over(View view) {
        plain = true;
        Shrinking scroll = new Shrinking(getContext());
        scroll.setFillViewport(true);
        scroll.addView(view);
        over = scroll;
        ((Headline) findViewById(R.id.scene_name)).setReach(1);
        ((LinearLayout) findViewById(R.id.scene_hero)).addView(over, 0, new LayoutParams(MATCH_PARENT, 0, 1));
        invalidate();
    }

    /** For low displays and long translations: text gets smaller before it has to scroll. */
    private static final class Shrinking extends android.widget.ScrollView {
        private static final float SMALLEST = .72f, STEP = .04f;
        private float scale = 1;

        Shrinking(Context context) { super(context); }

        @Override protected void onMeasure(int widthSpec, int heightSpec) {
            super.onMeasure(widthSpec, heightSpec);
            while (getMeasuredHeight() > 0 && getChildAt(0).getMeasuredHeight() > getMeasuredHeight() && scale - STEP > SMALLEST) {
                shrink(getChildAt(0), (scale - STEP) / scale);
                scale -= STEP;
                super.onMeasure(widthSpec, heightSpec);
            }
        }

        private static void shrink(View view, float by) {
            if (view instanceof TextView) {
                TextView text = (TextView) view;
                text.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, text.getTextSize() * by);
            } else if (view instanceof ViewGroup) {
                for (int i = 0; i < ((ViewGroup) view).getChildCount(); i++) shrink(((ViewGroup) view).getChildAt(i), by);
            }
        }
    }

    /** A picture in place of the headline, centred and never scrolled: it may be a video surface. */
    public void stage(View view) {
        plain = true;
        FrameLayout box = new FrameLayout(getContext());
        box.addView(view, new FrameLayout.LayoutParams(WRAP_CONTENT, WRAP_CONTENT, Gravity.CENTER));
        over = box;
        ((LinearLayout) findViewById(R.id.scene_hero)).addView(over, 0, new LayoutParams(MATCH_PARENT, 0, 1));
        invalidate();
    }

    /** Clears the buttons and the right side, but keeps the headline or the picture. */
    public void refill() {
        slot.removeAllViews();
        buttons.removeAllViews();
        list.removeAllViews();
        spaced = false;
    }

    /** The large line shows something being typed. A tap on it may offer another way to enter it. */
    public void typing(OnClickListener tap) {
        Headline name = (Headline) findViewById(R.id.scene_name);
        name.setCursor(skin.accent(Skin.accentIndex(getContext())));
        name.setOnClickListener(tap);
    }

    /** Marks the line above the headline as a mistake to correct. */
    public void wrong(boolean wrong) {
        text(R.id.scene_above).setTextColor(!wrong ? skin.muted : skin.light ? 0xFFA3261B : getResources().getColor(R.color.danger));
    }

    /** The one coloured button. */
    public View main(int icon, CharSequence label, CharSequence note, OnClickListener tap) {
        int ink = Skin.onAccent(Skin.accentIndex(getContext()));
        boolean low = slot.getChildCount() > 0; // below the shortcuts
        View button = big(icon, label, note, ink, ink, px(R.dimen.scene_main_text) * (low ? .8f : 1));
        button.setBackground(skin.main(getContext(), R.dimen.scene_main_radius));
        button.setOnClickListener(tap);
        button.setFocusable(true);
        FrameLayout.LayoutParams lp = new FrameLayout.LayoutParams(MATCH_PARENT, MATCH_PARENT);
        if (low) lp.topMargin = slot.getChildAt(0).getLayoutParams().height + px(R.dimen.scene_gap);
        slot.addView(button, lp);
        firstChoice = button;
        return button;
    }

    /** Replaces whatever is in the main button's place with a quiet line in a frame. */
    public void status(CharSequence text) {
        slot.removeAllViews();
        View box = big(-1, text, null, skin.muted, skin.muted, px(R.dimen.scene_below) * 1.1f);
        box.setBackground(Skin.shape(0, skin.edge, Ui.dp(getContext(), 1.5f), px(R.dimen.scene_main_radius)));
        slot.addView(box);
    }

    /** In the main button's place, but not a recommendation. */
    public View quiet(CharSequence label, CharSequence note, OnClickListener tap) {
        View button = big(-1, label, note, skin.fg, skin.muted, px(R.dimen.scene_main_text) * .84f);
        button.setBackground(skin.card(getContext(), R.dimen.scene_main_radius));
        button.setOnClickListener(tap);
        button.setFocusable(true);
        slot.addView(button);
        firstChoice = button;
        return button;
    }

    /** Small buttons above the main one, which gets lower. Call this before {@link #main}. */
    public void shortcuts(CharSequence[] labels, Dialogs.Pick pick) {
        LinearLayout row = new LinearLayout(getContext());
        for (int i = 0; i < labels.length; i++) {
            int index = i;
            TextView button = smallButton(labels[i], R.dimen.scene_option_note, v -> pick.pick(index));
            LayoutParams lp = new LayoutParams(0, MATCH_PARENT, 1);
            if (i > 0) lp.leftMargin = px(R.dimen.scene_gap);
            row.addView(button, lp);
        }
        slot.addView(row, new FrameLayout.LayoutParams(MATCH_PARENT, px(R.dimen.scene_small_h) * 9 / 10));
    }

    /** In the main button's place while there is nothing to press: OpenAuto is waiting for something. */
    public void waiting(CharSequence label, CharSequence note) {
        View box = big(-1, label, note, skin.fg, skin.muted, px(R.dimen.scene_main_text) * .66f);
        Skin.dash(box, Skin.mix(skin.ground, skin.fg, .45f), 2.5f, R.dimen.scene_main_radius);
        slot.addView(box);
    }

    /** Progress in the main button's place, with a sentence on what to do meanwhile. */
    public void progress(int step, int steps, CharSequence hint) {
        LinearLayout box = new LinearLayout(getContext());
        box.setOrientation(VERTICAL);
        box.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout bars = new LinearLayout(getContext());
        int thick = px(R.dimen.scene_mark) / 2;
        for (int i = 0; i < steps; i++) {
            View bar = new View(getContext());
            boolean reached = i <= step;
            bar.setBackground(Skin.shape(reached ? skin.accent(Skin.accentIndex(getContext())) : skin.well,
                    skin.edge, reached ? 0 : Ui.dp(getContext(), 1.5f), thick / 2f));
            LayoutParams lp = new LayoutParams(0, thick, 1);
            if (i > 0) lp.leftMargin = px(R.dimen.scene_gap);
            bars.addView(bar, lp);
        }
        box.addView(bars, new LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        TextView text = label(hint, Fonts.MEDIUM, R.dimen.scene_below, skin.fg);
        text.setPadding(0, thick, 0, 0);
        box.addView(text);
        slot.addView(box);
    }

    private View big(int icon, CharSequence label, CharSequence note, int color, int noteColor, float size) {
        LinearLayout box = new LinearLayout(getContext());
        box.setGravity(Gravity.CENTER);
        int pad = px(R.dimen.scene_option_pad);
        box.setPadding(pad, 0, pad, 0);
        if (icon >= 0) {
            int side = px(R.dimen.scene_main_icon);
            LayoutParams lp = new LayoutParams(side, side);
            lp.rightMargin = px(R.dimen.scene_option_gap);
            box.addView(new IconView(getContext(), icon, color, 2.1f), lp);
        }
        LinearLayout lines = new LinearLayout(getContext());
        lines.setOrientation(VERTICAL);
        Headline title = new Headline(getContext(), note == null ? size : size * .84f);
        title.setFont(Fonts.SEMIBOLD);
        title.setTextColor(color);
        title.setIncludeFontPadding(false);
        title.setText(label);
        if (icon < 0) title.setGravity(Gravity.CENTER);
        lines.addView(title, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        if (note != null) {
            TextView second = label(note, Fonts.MEDIUM, R.dimen.scene_main_sub, noteColor);
            second.setIncludeFontPadding(false);
            second.setSingleLine(true);
            second.setEllipsize(android.text.TextUtils.TruncateAt.END);
            second.setPadding(0, Ui.dp(getContext(), 4), 0, 0);
            lines.addView(second, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        }
        box.addView(lines, new LayoutParams(WRAP_CONTENT, WRAP_CONTENT));
        return box;
    }

    // ---- right -----------------------------------------------------------------------------------

    /** One of the small buttons at the top right. An icon is optional. */
    public View button(int icon, int label, OnClickListener tap) {
        LinearLayout button = new LinearLayout(getContext());
        button.setGravity(Gravity.CENTER);
        button.setBackground(skin.card(getContext(), R.dimen.scene_button_radius));
        button.setFocusable(true);
        button.setOnClickListener(tap);
        button.setContentDescription(getContext().getString(label));
        if (icon >= 0) {
            int side = px(R.dimen.scene_button_icon);
            LayoutParams lp = new LayoutParams(side, side);
            lp.rightMargin = px(R.dimen.scene_gap);
            button.addView(new IconView(getContext(), icon, skin.fg, 2.1f), lp);
        }
        Headline text = new Headline(getContext(), px(R.dimen.scene_button_text));
        text.setFont(Fonts.SEMIBOLD);
        text.setTextColor(skin.fg);
        text.setIncludeFontPadding(false);
        text.setText(label);
        button.addView(text);
        int pad = px(R.dimen.scene_gap);
        button.setPadding(pad, 0, pad, 0);
        LayoutParams lp = new LayoutParams(0, MATCH_PARENT, 1);
        if (buttons.getChildCount() > 0) lp.leftMargin = px(R.dimen.scene_gap);
        buttons.addView(button, lp);
        button.setTag(text.getPaint().measureText(text.getText().toString()) + pad * 2 + (icon < 0 ? 0 : px(R.dimen.scene_button_icon) + pad));
        shareButtons();
        return button;
    }

    /** The same width for all, unless a label needs more. Then each gets what fits its label. */
    private void shareButtons() {
        int count = buttons.getChildCount();
        float share = (px(R.dimen.scene_side) - px(R.dimen.scene_side_left) - px(R.dimen.scene_side_right)
                - (count - 1) * px(R.dimen.scene_gap)) / (float) count;
        boolean tight = false;
        for (int i = 0; i < count; i++) tight |= (Float) buttons.getChildAt(i).getTag() > share;
        for (int i = 0; i < count; i++) {
            View button = buttons.getChildAt(i);
            ((LayoutParams) button.getLayoutParams()).weight = tight ? (Float) button.getTag() : 1;
        }
    }

    public void heading(CharSequence text) {
        TextView view = label(text, Fonts.MEDIUM, R.dimen.scene_heading, skin.muted);
        add(view, WRAP_CONTENT, 0);
    }

    /** Something else to do. Options share the height that is left. */
    public View option(int icon, CharSequence title, CharSequence note, OnClickListener tap) {
        LinearLayout card = card(icon, title, note, tap);
        if (firstChoice == null) firstChoice = card;
        add(card);
        return card;
    }

    private void add(LinearLayout card) {
        if (spaced) {
            card.setMinimumHeight(px(R.dimen.scene_option_min) * 7 / 6);
            add(card, WRAP_CONTENT, 0);
        } else add(card, 0, 1);
    }

    private LinearLayout card(int icon, CharSequence title, CharSequence note, OnClickListener tap) {
        LinearLayout card = new LinearLayout(getContext()) {
            @Override protected void onMeasure(int widthSpec, int heightSpec) {
                int most = px(R.dimen.scene_option_max);
                if (MeasureSpec.getMode(heightSpec) == MeasureSpec.EXACTLY && MeasureSpec.getSize(heightSpec) > most) {
                    heightSpec = MeasureSpec.makeMeasureSpec(most, MeasureSpec.EXACTLY);
                }
                super.onMeasure(widthSpec, heightSpec);
            }
        };
        card.setGravity(Gravity.CENTER_VERTICAL);
        card.setMinimumHeight(px(R.dimen.scene_option_min));
        int pad = px(R.dimen.scene_option_pad), small = px(R.dimen.scene_gap) / 2;
        card.setPadding(pad, small, pad / 2, small);
        card.setBackground(skin.card(getContext(), R.dimen.scene_option_radius));
        if (icon >= 0) {
            int side = px(R.dimen.scene_option_icon);
            LayoutParams lp = new LayoutParams(side, side);
            lp.rightMargin = px(R.dimen.scene_option_gap);
            card.addView(new IconView(getContext(), icon, skin.fg, 1.9f), lp);
        }
        LinearLayout lines = new LinearLayout(getContext());
        lines.setOrientation(VERTICAL);
        TextView name = label(title, Fonts.SEMIBOLD, R.dimen.scene_option_title, skin.fg);
        name.setIncludeFontPadding(false);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lines.addView(name);
        if (note != null && note.length() > 0) {
            TextView detail = label(note, Fonts.MEDIUM, R.dimen.scene_option_note, skin.muted);
            detail.setIncludeFontPadding(false);
            detail.setPadding(0, Ui.dp(getContext(), 3), 0, 0);
            detail.setMaxLines(2);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            lines.addView(detail);
        }
        card.addView(lines, new LayoutParams(0, WRAP_CONTENT, 1));
        card.setFocusable(true);
        card.setOnClickListener(tap);
        return card;
    }

    /** A button without an icon: leave, go back, an unlikely alternative. */
    public TextView small(int label, OnClickListener tap) {
        TextView button = smallButton(getContext().getText(label), R.dimen.scene_small_text, tap);
        if (firstChoice == null) firstChoice = button;
        add(button, px(R.dimen.scene_small_h), 0);
        return button;
    }

    private TextView smallButton(CharSequence label, int size, OnClickListener tap) {
        Headline button = new Headline(getContext(), px(size));
        button.setFont(Fonts.SEMIBOLD);
        button.setTextColor(skin.fg);
        button.setText(label);
        button.setGravity(Gravity.CENTER);
        button.setMinimumWidth(100000); // fills the column although Headline measures its text
        int pad = px(R.dimen.scene_gap);
        button.setPadding(pad, 0, pad, 0);
        button.setBackground(skin.card(getContext(), R.dimen.scene_option_radius));
        button.setFocusable(true);
        button.setOnClickListener(tap);
        return button;
    }

    /** One of several answers. The caller rebuilds the page after a tap. */
    public void radio(CharSequence title, CharSequence note, boolean on, OnClickListener tap) {
        LinearLayout card = choice(-1, title, note, on, tap);
        if (firstChoice == null) firstChoice = card;
        add(card);
    }

    /** The same card, for a list the caller places itself. */
    public LinearLayout choice(int icon, CharSequence title, CharSequence note, boolean on, OnClickListener tap) {
        LinearLayout card = card(icon, title, note, tap);
        if (on) card.setBackground(skin.chosen(getContext(), R.dimen.scene_option_radius));
        card.setSelected(on);
        int side = px(R.dimen.scene_option_icon) * 7 / 8;
        FrameLayout ring = new FrameLayout(getContext());
        ring.setBackground(Skin.shape(0, on ? skin.fg : skin.muted, Ui.dp(getContext(), 2), side / 2f));
        if (on) {
            View dot = new View(getContext());
            dot.setBackground(Skin.shape(skin.fg, 0, 0, side / 4f));
            ring.addView(dot, new FrameLayout.LayoutParams(side / 2, side / 2, Gravity.CENTER));
        }
        LayoutParams lp = new LayoutParams(side, side);
        lp.leftMargin = lp.rightMargin = px(R.dimen.scene_gap);
        card.addView(ring, lp);
        return card;
    }

    /** A measured value. The best one is framed. */
    public void result(CharSequence title, CharSequence value, boolean best) {
        LinearLayout card = card(-1, title, null, null);
        card.setFocusable(false);
        card.setClickable(false);
        add(card);
        if (best) card.setBackground(skin.chosen(getContext(), R.dimen.scene_option_radius));
        TextView text = label(value, Fonts.MEDIUM, R.dimen.scene_option_note, skin.muted);
        LayoutParams lp = new LayoutParams(WRAP_CONTENT, WRAP_CONTENT);
        lp.rightMargin = px(R.dimen.scene_gap);
        card.addView(text, lp);
    }

    /** Options after this keep their own height instead of sharing the column. */
    public void compact() { spaced = true; }

    /** A labelled text field for the few things that cannot be chosen. */
    public android.widget.EditText field(CharSequence name, CharSequence value) {
        note(name);
        android.widget.EditText field = new android.widget.EditText(getContext());
        field.setTypeface(Fonts.get(getContext(), Fonts.MEDIUM));
        field.setTextSize(android.util.TypedValue.COMPLEX_UNIT_PX, px(R.dimen.scene_option_title));
        field.setTextColor(skin.fg);
        field.setSingleLine(true);
        field.setSelectAllOnFocus(true);
        field.setText(value);
        field.setContentDescription(name);
        field.setBackground(skin.card(getContext(), R.dimen.scene_option_radius));
        int pad = px(R.dimen.scene_option_pad);
        field.setPadding(pad, 0, pad, 0);
        add(field, px(R.dimen.scene_small_h), 0);
        return field;
    }

    /** Digits over the whole right side. The picked index is the digit, {@link #SPECIAL} or {@link #ERASE}. */
    public void keypad(CharSequence special, Dialogs.Pick pick) {
        buttons.setVisibility(GONE);
        int gap = px(R.dimen.scene_gap);
        side.setPadding(side.getPaddingLeft(), px(R.dimen.scene_top) / 2, side.getPaddingRight(), 0);
        for (int row = 0; row < 4; row++) {
            LinearLayout keys = new LinearLayout(getContext());
            for (int i = 1; i <= 3; i++) {
                int number = row * 3 + i, value = number < 10 ? number : number == 10 ? SPECIAL : number == 11 ? 0 : ERASE;
                View key;
                if (value == ERASE) {
                    FrameLayout box = new FrameLayout(getContext());
                    int side = px(R.dimen.scene_keypad);
                    box.addView(new IconView(getContext(), IconView.ERASE, skin.fg, 1.8f), new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
                    box.setContentDescription(getContext().getText(R.string.guide_erase));
                    key = box;
                } else {
                    boolean word = value == SPECIAL && special.length() > 1;
                    TextView text = label(value == SPECIAL ? special : String.valueOf(value), word ? Fonts.SEMIBOLD : Fonts.MEDIUM,
                            word ? R.dimen.scene_option_note : R.dimen.scene_keypad, skin.fg);
                    text.setGravity(Gravity.CENTER);
                    text.setIncludeFontPadding(false);
                    key = text;
                }
                key.setBackground(skin.card(getContext(), R.dimen.scene_option_radius));
                key.setFocusable(true);
                key.setOnClickListener(v -> pick.pick(value));
                if (value == 5) firstChoice = key;
                LayoutParams lp = new LayoutParams(0, MATCH_PARENT, 1);
                if (i > 1) lp.leftMargin = gap;
                keys.addView(key, lp);
            }
            keys.setMinimumHeight(px(R.dimen.seg_h));
            add(keys, 0, 1);
        }
    }

    /** Pushes what follows to the lower edge. */
    public void space() {
        add(new View(getContext()), 0, 1);
        spaced = true;
    }

    /** What to do in a full sentence, where {@link #note} would be too quiet. */
    public void text(CharSequence text) {
        add(label(text, Fonts.MEDIUM, R.dimen.scene_step_text, skin.fg), WRAP_CONTENT, 0);
    }

    /** What is playing. Without artwork the names use the full width. */
    public void song(android.graphics.Bitmap art, CharSequence title, CharSequence artist) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        if (art != null) {
            android.widget.ImageView cover = new android.widget.ImageView(getContext());
            cover.setImageBitmap(art);
            cover.setScaleType(android.widget.ImageView.ScaleType.CENTER_CROP);
            int side = px(R.dimen.scene_option_min) * 5 / 4;
            LayoutParams lp = new LayoutParams(side, side);
            lp.rightMargin = px(R.dimen.scene_option_gap);
            row.addView(cover, lp);
        }
        LinearLayout lines = new LinearLayout(getContext());
        lines.setOrientation(VERTICAL);
        TextView name = label(title, Fonts.SEMIBOLD, R.dimen.scene_option_title, skin.fg);
        name.setMaxLines(2);
        name.setEllipsize(android.text.TextUtils.TruncateAt.END);
        lines.addView(name);
        if (artist != null && artist.length() > 0) {
            TextView by = label(artist, Fonts.MEDIUM, R.dimen.scene_option_note, skin.muted);
            by.setSingleLine(true);
            by.setEllipsize(android.text.TextUtils.TruncateAt.END);
            lines.addView(by);
        }
        row.addView(lines, new LayoutParams(0, WRAP_CONTENT, 1));
        add(row, WRAP_CONTENT, 0);
    }

    /** Icon buttons side by side. */
    public void controls(int[] icons, int[] labels, Dialogs.Pick pick) {
        LinearLayout row = new LinearLayout(getContext());
        for (int i = 0; i < icons.length; i++) {
            int index = i, side = px(R.dimen.scene_option_icon);
            FrameLayout key = new FrameLayout(getContext());
            key.setBackground(skin.card(getContext(), R.dimen.scene_option_radius));
            key.setContentDescription(getContext().getString(labels[i]));
            key.setFocusable(true);
            key.setOnClickListener(v -> pick.pick(index));
            key.addView(new IconView(getContext(), icons[i], skin.fg, 2.2f), new FrameLayout.LayoutParams(side, side, Gravity.CENTER));
            LayoutParams lp = new LayoutParams(0, MATCH_PARENT, 1);
            if (i > 0) lp.leftMargin = px(R.dimen.scene_gap);
            row.addView(key, lp);
        }
        add(row, px(R.dimen.scene_option_min) * 7 / 6, 0);
    }

    public TextView note(CharSequence text) {
        TextView view = label(text, Fonts.MEDIUM, R.dimen.scene_option_note, skin.muted);
        add(view, WRAP_CONTENT, 0);
        return view;
    }

    /** What to check or do, in order. Steps before {@code done} get a check mark instead of their number. */
    public void steps(int done, CharSequence... steps) {
        for (int i = 0; i < steps.length; i++) row(i < done ? IconView.CHECK : -1, i + 1, steps[i], true, i < done);
    }

    /** Stages of a connection: finished, running and still to come. */
    public void stages(int current, CharSequence... stages) {
        for (int i = 0; i < stages.length; i++) {
            row(i < current ? IconView.CHECK : i == current ? IconView.DOTS : IconView.DOT, 0, stages[i], i <= current, false);
        }
    }

    /** One finished check with its result. */
    public void check(boolean good, CharSequence text) {
        row(good ? IconView.CHECK : IconView.CLOSE, 1, text, true, good);
    }

    private void row(int icon, int number, CharSequence text, boolean strong, boolean filled) {
        LinearLayout row = new LinearLayout(getContext());
        row.setGravity(Gravity.CENTER_VERTICAL);
        int side = px(R.dimen.scene_mark), pad = px(R.dimen.scene_gap) / 2;
        FrameLayout mark = new FrameLayout(getContext());
        int ink = filled ? skin.ground : strong ? skin.fg : skin.muted;
        if (number > 0) mark.setBackground(Skin.shape(filled ? skin.fg : 0, skin.fg, Ui.dp(getContext(), 1.5f), side / 2f));
        View symbol;
        if (icon >= 0) {
            symbol = new IconView(getContext(), icon, ink, 2.8f);
        } else {
            TextView digit = label(String.valueOf(number), Fonts.SEMIBOLD, R.dimen.scene_step_text, ink);
            digit.setIncludeFontPadding(false);
            digit.setGravity(Gravity.CENTER);
            symbol = digit;
        }
        int inner = icon >= 0 ? side * 6 / 10 : MATCH_PARENT;
        mark.addView(symbol, new FrameLayout.LayoutParams(inner, inner, Gravity.CENTER));
        LayoutParams lp = new LayoutParams(side, side);
        lp.rightMargin = px(R.dimen.scene_option_gap);
        row.addView(mark, lp);
        TextView line = label(text, strong ? Fonts.SEMIBOLD : Fonts.MEDIUM, R.dimen.scene_step_text, strong ? skin.fg : skin.muted);
        if (number > 0) ((BarlowText) line).setFont(Fonts.MEDIUM);
        row.addView(line, new LayoutParams(0, WRAP_CONTENT, 1));
        row.setPadding(0, pad, 0, pad);
        add(row, WRAP_CONTENT, 0);
    }

    /** Any other view. A height of 0 with a weight shares what is left. */
    public void add(View view, int height, float weight) {
        LayoutParams lp = new LayoutParams(MATCH_PARENT, height, weight);
        if (list.getChildCount() > 0) lp.topMargin = px(R.dimen.scene_gap);
        list.addView(view, lp);
    }

    public BarlowText label(CharSequence text, int font, int size, int color) {
        return Dialogs.label(getContext(), text, font, size, color);
    }

    private int px(int dimen) { return getResources().getDimensionPixelSize(dimen); }
    private TextView text(int id) { return (TextView) findViewById(id); }

    private void set(int id, CharSequence text) {
        text(id).setText(text);
        text(id).setVisibility(text == null ? GONE : VISIBLE);
    }

    // ---- landscape -------------------------------------------------------------------------------

    /** Moves the sun, slowly if the page is already visible. */
    public void rise(float to) {
        if (rising != null) rising.cancel();
        if (!isShown() || getWidth() == 0) {
            height = to;
            invalidate();
            return;
        }
        if (height == to) return;
        rising = ValueAnimator.ofFloat(height, to).setDuration(900);
        rising.setInterpolator(new DecelerateInterpolator(1.8f));
        rising.addUpdateListener(a -> {
            height = (Float) a.getAnimatedValue();
            invalidate();
        });
        rising.start();
    }

    @Override protected void onDetachedFromWindow() {
        if (rising != null) rising.cancel();
        super.onDetachedFromWindow();
    }

    @Override protected void onLayout(boolean changed, int l, int t, int r, int b) {
        super.onLayout(changed, l, t, r, b);
        // Cover the sky and stand on the horizon. Paths are built in pixels: before Android 9 the
        // hardware renderer rasterises a path first and scales the result.
        float width = column.getRight(), horizon = column.getTop() + sky.getBottom();
        float next = Math.max(width / WIDTH, horizon / HEIGHT);
        float x = (width - WIDTH * next) / 2, y = horizon - HEIGHT * next;
        if (next == scale && x == shiftX && y == shiftY) return;
        scale = next;
        shiftX = x;
        shiftY = y;
        toPixels.setScale(next, next);
        toPixels.postTranslate(x, y);
        hill.reset();
        hill.moveTo(330, 448);
        hill.cubicTo(450, 430, 500, 330, 590, 322);
        hill.cubicTo(680, 314, 720, 352, 800, 286);
        hill.lineTo(800, 448);
        hill.close();
        hill.transform(toPixels);
        near.reset();
        near.moveTo(430, 448);
        near.cubicTo(540, 440, 600, 384, 690, 380);
        near.cubicTo(780, 376, 770, 392, 800, 384);
        near.lineTo(800, 448);
        near.close();
        near.transform(toPixels);
        road.reset();
        road.moveTo(508, 448);
        road.cubicTo(590, 424, 694, 428, 696, 409);
        road.cubicTo(698, 396, 660, 397, 672, 381);
        road.lineTo(679, 380.5f);
        road.cubicTo(672, 392, 738, 391, 737, 411);
        road.cubicTo(736, 432, 680, 432, 656, 448);
        road.close();
        road.transform(toPixels);
    }

    @Override protected void onDraw(Canvas c) {
        c.drawColor(skin.ground);
        float width = column.getRight(), horizon = column.getTop() + sky.getBottom();
        paint.setColor(skin.sky);
        c.drawRect(0, 0, width, horizon, paint);
        if (plain) return;
        c.save();
        c.clipRect(0, 0, width, horizon);
        paint.setColor(skin.orb);
        if (skin == Skin.NIGHT) {
            paint.setAlpha(178);
            for (int i = 0; i < STARS.length; i += 3) {
                c.drawCircle(shiftX + STARS[i] * scale, shiftY + STARS[i + 1] * scale, STARS[i + 2] * scale, paint);
            }
            paint.setAlpha(255);
        }
        c.drawCircle(shiftX + SUN_X * scale, shiftY + (SUN_Y - height) * scale, SUN_RADIUS * scale, paint);
        paint.setColor(skin.hill);
        c.drawPath(hill, paint);
        paint.setColor(skin.near);
        c.drawPath(near, paint);
        paint.setColor(skin.road);
        c.drawPath(road, paint);
        c.restore();
    }
}
