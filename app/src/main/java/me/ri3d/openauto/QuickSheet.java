package me.ri3d.openauto;

import android.app.Dialog;
import android.view.Gravity;
import android.view.View;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;

import java.util.List;

import me.ri3d.openauto.settings.Faders;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.ui.BarlowText;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.Headline;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.ui.Ui;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Volume and shortcuts over the lower half of the projection. The map stays visible above. */
final class QuickSheet extends Dialog {
    private static final int COLUMNS = 4;
    private final ProjectionActivity host;
    private final ConnectionManager cm;
    private final LinearLayout sheet;
    private final Skin skin = Skin.NIGHT;
    private LinearLayout row; // row of tiles being filled
    private int used;         // its columns

    QuickSheet(ProjectionActivity host) {
        super(host, R.style.OpenAutoDialog);
        this.host = host;
        cm = ConnectionManager.get(host);
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setTitle(R.string.quick_title);
        LinearLayout root = new LinearLayout(host);
        root.setOrientation(LinearLayout.VERTICAL);
        root.setOnClickListener(v -> dismiss());
        root.setFocusable(false);
        root.addView(Dialogs.handle(host, IconView.CHEVRON_DOWN, R.string.quick_close, v -> dismiss()));
        sheet = new LinearLayout(host);
        sheet.setBackgroundColor(skin.ground);
        sheet.setClickable(true);
        sheet.setFocusable(false); // clickable implies it since Android 8
        int side = px(R.dimen.scene_left), pad = px(R.dimen.scene_button_radius) * 2;
        sheet.setPadding(side, pad, side, pad);
        root.addView(sheet, new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT));
        setContentView(root);
        Insets.fit(root);
        controls();
    }

    @Override protected void onStart() {
        super.onStart();
        Window window = getWindow();
        window.setBackgroundDrawableResource(android.R.color.transparent);
        window.setLayout(MATCH_PARENT, WRAP_CONTENT);
        window.setGravity(Gravity.BOTTOM);
        window.setDimAmount(0);
        Insets.systemBars(window);
    }

    private void controls() {
        sheet.removeAllViews();
        sheet.setOrientation(LinearLayout.HORIZONTAL);
        Faders faders = new Faders(host);
        LinearLayout.LayoutParams left = new LinearLayout.LayoutParams(0, WRAP_CONTENT, 44);
        left.rightMargin = px(R.dimen.scene_side_left);
        sheet.addView(faders, left);
        LinearLayout tiles = new LinearLayout(host);
        tiles.setOrientation(LinearLayout.VERTICAL);
        sheet.addView(tiles, new LinearLayout.LayoutParams(0, MATCH_PARENT, 56));
        row = null;
        boolean pip = ProjectionActivity.supportsPip(host);
        tile(tiles, 1, IconView.MOON, R.string.dim_screen, host.dimmed(), () -> toggle(ProjectionActivity.DIM));
        if (pip) tile(tiles, 1, IconView.PIP, R.string.pip_label, false, () -> leave(() -> host.runShortcut(ProjectionActivity.PIP)));
        tile(tiles, 1, IconView.FULLSCREEN, R.string.quick_full, host.barsHidden(), () -> toggle(ProjectionActivity.FULL));
        tile(tiles, 1, IconView.ACTIVITY, R.string.quick_live, cm.prefs().overlay(), () -> toggle(ProjectionActivity.STATS));
        tile(tiles, 1, IconView.PHONE, R.string.switch_phone, false, this::phones);
        tile(tiles, 2, IconView.DASHBOARD, R.string.to_dashboard, false, () -> leave(host::finish));
        tile(tiles, pip ? 1 : 2, IconView.CLOSE, R.string.disconnect_aa, false, () -> leave(() -> {
            cm.stop();
            host.finish();
        }));
    }

    private void toggle(int shortcut) {
        host.runShortcut(shortcut);
        Insets.systemBars(getWindow(), host.barsHidden() ? "notch" : "normal");
        controls();
    }

    private void leave(Runnable then) {
        dismiss();
        then.run();
    }

    private void tile(LinearLayout parent, int columns, int icon, int label, boolean on, Runnable tap) {
        if (row == null || used + columns > COLUMNS) {
            row = new LinearLayout(host);
            used = 0;
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, 0, 1);
            if (parent.getChildCount() > 0) lp.topMargin = px(R.dimen.scene_gap);
            parent.addView(row, lp);
        }
        LinearLayout tile = card(icon, host.getString(label), null, on, tap);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, MATCH_PARENT, columns);
        if (used > 0) lp.leftMargin = px(R.dimen.scene_gap);
        row.addView(tile, lp);
        used += columns;
    }

    private LinearLayout card(int icon, CharSequence label, CharSequence note, boolean on, Runnable tap) {
        LinearLayout tile = new LinearLayout(host);
        tile.setOrientation(LinearLayout.VERTICAL);
        int pad = px(R.dimen.scene_gap);
        tile.setPadding(pad, pad, pad, pad);
        int color = on ? skin.sky : skin.fg;
        tile.setBackground(on ? skin.filled(host, R.dimen.seg_radius) : skin.card(host, R.dimen.seg_radius));
        int side = px(R.dimen.scene_button_icon) * 5 / 4;
        tile.addView(new IconView(host, icon, color, 1.9f), side, side);
        tile.addView(new View(host), new LinearLayout.LayoutParams(1, 0, 1));
        Headline text = new Headline(host, host.getResources().getDimension(R.dimen.row_note) * 1.1f);
        text.setFont(Fonts.SEMIBOLD);
        text.setTextColor(color);
        text.setIncludeFontPadding(false);
        text.setText(label);
        text.wrapEarly();
        tile.addView(text);
        if (note != null) {
            BarlowText detail = Dialogs.label(host, note, Fonts.MEDIUM, R.dimen.row_note, skin.muted);
            detail.setSingleLine(true);
            detail.setEllipsize(android.text.TextUtils.TruncateAt.END);
            tile.addView(detail);
        }
        tile.setFocusable(true);
        tile.setSelected(on);
        tile.setOnClickListener(v -> tap.run());
        return tile;
    }

    /** The other phones, in the same place. */
    private void phones() {
        int height = sheet.getHeight() - sheet.getPaddingTop() - sheet.getPaddingBottom();
        sheet.removeAllViews();
        sheet.setOrientation(LinearLayout.VERTICAL);
        LinearLayout head = new LinearLayout(host);
        head.setGravity(Gravity.CENTER_VERTICAL);
        LinearLayout lines = new LinearLayout(host);
        lines.setOrientation(LinearLayout.VERTICAL);
        String name = cm.phoneTitle(host);
        lines.addView(Dialogs.label(host, host.getString(R.string.switch_phone), Fonts.SEMIBOLD, R.dimen.scene_option_title, skin.fg));
        lines.addView(Dialogs.label(host, host.getString(R.string.switch_hint, name), Fonts.MEDIUM, R.dimen.row_note, skin.muted));
        head.addView(lines, new LinearLayout.LayoutParams(0, WRAP_CONTENT, 1));
        View stay = Dialogs.button(host, host.getString(R.string.switch_stay, name), Dialogs.PLAIN, R.dimen.head_button_text, R.dimen.seg_radius);
        stay.setOnClickListener(v -> controls());
        head.addView(stay, new LinearLayout.LayoutParams(WRAP_CONTENT, px(R.dimen.head_button_h)));
        sheet.addView(head);

        LinearLayout cards = new LinearLayout(host);
        List<PhoneChoices.Choice> all = PhoneChoices.list(host);
        int gap = px(R.dimen.scene_gap), room = sheet.getWidth() - sheet.getPaddingLeft() - sheet.getPaddingRight();
        int shown = 1;
        for (PhoneChoices.Choice choice : all) if (!choice.selected) shown++;
        int width = Math.max((room - gap * (shown - 1)) / shown, room / 4);
        for (PhoneChoices.Choice choice : all) {
            if (!choice.selected) addPhone(cards, width, gap, card(choice.icon, choice.title, choice.note, false,
                    () -> leave(() -> PhoneChoices.connect(host, choice))));
        }
        addPhone(cards, width, gap, card(IconView.PLUS, host.getString(R.string.phone_another),
                host.getString(R.string.phone_another_note), false, () -> leave(() -> {
                    cm.stop();
                    SetupActivity.open(host, SetupActivity.Page.WIRELESS);
                    host.finish();
                })));
        android.widget.HorizontalScrollView scroll = new android.widget.HorizontalScrollView(host);
        scroll.setHorizontalScrollBarEnabled(false);
        scroll.addView(cards, new FrameLayout.LayoutParams(WRAP_CONTENT, MATCH_PARENT));
        int top = Ui.dp(host, 12);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, height - px(R.dimen.head_button_h) - top);
        lp.topMargin = top;
        sheet.addView(scroll, lp);
    }

    private void addPhone(LinearLayout cards, int width, int gap, View card) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(width, MATCH_PARENT);
        if (cards.getChildCount() > 0) lp.leftMargin = gap;
        cards.addView(card, lp);
    }

    private int px(int dimen) { return host.getResources().getDimensionPixelSize(dimen); }
}
