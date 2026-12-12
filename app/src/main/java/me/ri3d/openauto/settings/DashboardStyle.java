package me.ri3d.openauto.settings;

import android.content.Context;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;
import android.view.View;
import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.Ui;

public final class DashboardStyle {
    private DashboardStyle() {}
    private static final int[][] PALETTES = {
        {0xFFFFB46F, 0xFFFF8948, 0xFFE88046},
        {0xFF96EBD7, 0xFF51C9AC, 0xFF43AD92},
        {0xFFACD8FF, 0xFF66B8FF, 0xFF4A9EDD}
    };

    public static int accent(int index) {
        return PALETTES[index][0];
    }

    public static void apply(View tile, int index) {
        int[] colors = PALETTES[index];
        Context context = tile.getContext();
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, shape(context, colors[2], colors[2], false));
        states.addState(new int[]{android.R.attr.state_focused}, shape(context, colors[0], colors[1], true));
        states.addState(new int[0], shape(context, colors[0], colors[1], false));
        tile.setBackground(states);
    }

    private static GradientDrawable shape(Context c, int from, int to, boolean focus) {
        GradientDrawable bg = new GradientDrawable(GradientDrawable.Orientation.TL_BR, new int[]{from, to});
        bg.setCornerRadius(c.getResources().getDimension(R.dimen.tile_radius));
        if (focus) bg.setStroke(Ui.dp(c, 3), c.getResources().getColor(R.color.fg));
        return bg;
    }
}
