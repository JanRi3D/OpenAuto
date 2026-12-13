package me.ri3d.openauto.settings;

import android.app.Dialog;
import android.content.Context;
import android.os.Bundle;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.View;
import android.view.ViewGroup;
import android.view.Window;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.TextView;

import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Ui;

/** A local confirmation step for head units without a usable software keyboard. */
public final class ExpertCodeDialog extends Dialog {
    private final Runnable onAccepted;
    private final StringBuilder digits = new StringBuilder(4);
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
        getWindow().setBackgroundDrawableResource(android.R.color.transparent);
        setContentView(R.layout.expert_code);
        setTitle(R.string.expert_title);
        setCanceledOnTouchOutside(true);
        DisplayMetrics display = c.getResources().getDisplayMetrics();
        getWindow().setLayout(Math.min(Ui.dp(c, 690), display.widthPixels - Ui.dp(c, 24)),
                ViewGroup.LayoutParams.WRAP_CONTENT);
        prompt = (TextView) findViewById(R.id.code_prompt);
        dots = (LinearLayout) findViewById(R.id.code_dots);
        for (int i = 0; i < 4; i++) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(Ui.dp(c, 14), Ui.dp(c, 14));
            lp.rightMargin = Ui.dp(c, 12);
            dots.addView(new View(c), lp);
        }
        render(false);
        LinearLayout keypad = (LinearLayout) findViewById(R.id.keypad);
        for (int i = 0; i < 4; i++) {
            LinearLayout row = new LinearLayout(c);
            row.setBaselineAligned(false);
            keypad.addView(row);
            for (int j = 0; j < 3; j++) {
                int number = i * 3 + j + 1;
                View key;
                if (number == 10 || number == 12) {
                    boolean erase = number == 12;
                    IconView icon = new IconView(c, null);
                    icon.setIcon(erase ? IconView.ERASE : IconView.CLOSE);
                    icon.setColor(c.getResources().getColor(R.color.muted));
                    FrameLayout button = new FrameLayout(c);
                    int size = Ui.dp(c, 24);
                    button.addView(icon, new FrameLayout.LayoutParams(size, size, Gravity.CENTER));
                    button.setContentDescription(c.getText(erase ? R.string.expert_delete : R.string.cancel));
                    button.setOnClickListener(v -> {
                        if (erase) backspace();
                        else cancel();
                    });
                    key = button;
                } else {
                    int digit = number == 11 ? 0 : number;
                    TextView text = Rows.text(c, String.valueOf(digit), Fonts.SEMIBOLD, R.dimen.row_title, R.color.fg);
                    text.setGravity(Gravity.CENTER);
                    text.setOnClickListener(v -> enter(digit));
                    key = text;
                }
                key.setFocusable(true);
                key.setBackgroundResource(R.drawable.bg_expert_button);
                int height = c.getResources().getDimensionPixelSize(R.dimen.seg_h);
                LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, height, 1);
                int gap = Ui.dp(c, 4);
                lp.setMargins(gap, gap, gap, gap);
                row.addView(key, lp);
            }
        }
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

    private void backspace() {
        if (digits.length() > 0) digits.setLength(digits.length() - 1);
        render(false);
    }

    private void render(boolean error) {
        int color = getContext().getResources().getColor(error ? R.color.danger : R.color.accent);
        prompt.setTextColor(color);
        prompt.setText(error ? R.string.expert_wrong : R.string.expert_code);
        dots.setContentDescription(getContext().getString(R.string.expert_digits, digits.length()));
        for (int i = 0; i < dots.getChildCount(); i++) {
            Ui.dot(dots.getChildAt(i), color, i < digits.length() ? color : 0);
        }
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (code == KeyEvent.KEYCODE_DEL) {
            backspace();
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
