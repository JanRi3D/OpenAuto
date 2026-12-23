package me.ri3d.openauto.settings;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.LayoutInflater;
import android.view.View;
import android.view.Window;
import android.widget.LinearLayout;
import android.widget.TextView;

import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.ScenePage;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.ui.Ui;

/** A deliberate step before the expert settings, with its own keypad: many radios have no usable keyboard. */
public final class ExpertCodeDialog extends Dialog {
    private static final int[] LEFT = {R.string.expert_left_4, R.string.expert_left_3, R.string.expert_left_2, R.string.expert_left_1};
    private final Runnable onAccepted;
    private final StringBuilder digits = new StringBuilder(4);
    private ScenePage page;
    private LinearLayout dots;
    private TextView prompt;

    public ExpertCodeDialog(Context context, Runnable onAccepted) {
        super(context, R.style.OpenAutoDialog);
        this.onAccepted = onAccepted;
    }

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Context c = getContext();
        requestWindowFeature(Window.FEATURE_NO_TITLE);
        setTitle(R.string.expert_title);
        page = (ScenePage) LayoutInflater.from(c).inflate(R.layout.scene_page, null);
        setContentView(page);
        getWindow().setLayout(-1, -1);
        Insets.systemBars(getWindow());
        Insets.fit(page);
        page.setSkin(Skin.NIGHT);

        LinearLayout text = new LinearLayout(c);
        text.setOrientation(LinearLayout.VERTICAL);
        text.setGravity(Gravity.CENTER_VERTICAL);
        text.addView(Dialogs.label(c, c.getText(R.string.expert_warning_title), Fonts.SEMIBOLD, R.dimen.box_title, Skin.NIGHT.fg));
        text.addView(Dialogs.label(c, c.getText(R.string.expert_warning), Fonts.MEDIUM, R.dimen.box_text, c.getResources().getColor(R.color.soft)));
        prompt = Dialogs.label(c, "", Fonts.MEDIUM, R.dimen.box_text, Skin.NIGHT.muted);
        int gap = c.getResources().getDimensionPixelSize(R.dimen.scene_gap);
        prompt.setPadding(0, gap * 2, 0, gap);
        text.addView(prompt);
        dots = new LinearLayout(c);
        int side = c.getResources().getDimensionPixelSize(R.dimen.scene_mark) * 3 / 4;
        for (int i = 0; i < 4; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
            lp.rightMargin = gap * 3 / 2;
            dots.addView(new View(c), lp);
        }
        text.addView(dots);
        page.hero(null, null, null);
        page.begin();
        page.header(c.getText(R.string.expert_title), v -> cancel());
        page.over(text);
        page.keypad(c.getText(R.string.cancel), key -> {
            if (key == ScenePage.SPECIAL) cancel();
            else if (key == ScenePage.ERASE) erase();
            else enter(key);
        });
        render(false);
    }

    private void enter(int digit) {
        digits.append(digit);
        if (digits.length() < 4) {
            render(false);
        } else if (ExpertSettings.acceptsCode(digits.toString())) {
            dismiss();
            onAccepted.run();
        } else {
            digits.setLength(0);
            render(true);
            prompt.announceForAccessibility(prompt.getText());
        }
    }

    private void erase() {
        if (digits.length() > 0) digits.setLength(digits.length() - 1);
        render(false);
    }

    private void render(boolean wrong) {
        Context c = getContext();
        prompt.setText(wrong ? R.string.expert_wrong : R.string.expert_code);
        prompt.setTextColor(wrong ? c.getResources().getColor(R.color.danger) : Skin.NIGHT.muted);
        dots.setContentDescription(c.getString(R.string.expert_digits, digits.length()));
        for (int i = 0; i < dots.getChildCount(); i++) {
            boolean typed = i < digits.length();
            dots.getChildAt(i).setBackground(Skin.shape(typed ? Skin.NIGHT.fg : 0, typed ? Skin.NIGHT.fg
                    : c.getResources().getColor(R.color.rim), Ui.dp(c, 2), dots.getChildAt(i).getLayoutParams().height / 2f));
        }
        page.status(c.getText(LEFT[digits.length()]));
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_DEL) {
            erase();
            return true;
        }
        char number = event.getNumber();
        if (number >= '0' && number <= '9') {
            if (event.getRepeatCount() == 0) enter(number - '0');
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @Override protected void onStop() {
        digits.setLength(0);
        super.onStop();
    }
}
