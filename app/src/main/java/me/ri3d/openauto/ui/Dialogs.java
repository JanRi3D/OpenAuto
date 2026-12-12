package me.ri3d.openauto.ui;

import android.app.AlertDialog;
import android.content.Context;
import android.content.DialogInterface;
import android.util.TypedValue;

import me.ri3d.openauto.R;

/** Keep the platform's button order, keyboard handling and scrollable lists. */
public final class Dialogs {
    private Dialogs() {}

    public static AlertDialog.Builder builder(Context ctx, int title) {
        return builder(ctx, ctx.getText(title));
    }

    private static AlertDialog.Builder builder(Context ctx, CharSequence title) {
        BarlowText heading = new BarlowText(ctx);
        heading.setText(title);
        heading.setFont(Fonts.SEMIBOLD);
        heading.setTextColor(ctx.getResources().getColor(R.color.fg));
        heading.setTextSize(TypedValue.COMPLEX_UNIT_PX, ctx.getResources().getDimension(R.dimen.row_title));
        int pad = Ui.dp(ctx, 22);
        heading.setPadding(pad, Ui.dp(ctx, 16), pad, pad / 2);
        return new AlertDialog.Builder(ctx, R.style.OpenAutoDialog).setCustomTitle(heading);
    }

    public static void info(Context ctx, CharSequence title, CharSequence message) {
        builder(ctx, title).setMessage(message)
                .setPositiveButton(R.string.ok, null).show();
    }

    public static void info(Context ctx, CharSequence title, CharSequence message, int actionLabel,
                            DialogInterface.OnClickListener action) {
        builder(ctx, title).setMessage(message)
                .setNegativeButton(R.string.ok, null)
                .setPositiveButton(actionLabel, action).show();
    }
}
