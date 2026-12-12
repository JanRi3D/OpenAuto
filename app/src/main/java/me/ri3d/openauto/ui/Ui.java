package me.ri3d.openauto.ui;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.view.View;

/** Density-aware view helpers. */
public final class Ui {
    private Ui() {}

    public static int dp(Context ctx, float dp) {
        return Math.round(dp * ctx.getResources().getDisplayMetrics().density);
    }

    /** Status dot: a 2dp ring with an optional fill (transparent = idle, filled = active). */
    public static void dot(View v, int ring, int fill) {
        GradientDrawable d = new GradientDrawable();
        d.setShape(GradientDrawable.OVAL);
        d.setStroke(dp(v.getContext(), 2), ring);
        d.setColor(fill);
        v.setBackground(d);
    }
}
