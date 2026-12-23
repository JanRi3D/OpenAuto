package me.ri3d.openauto.ui;

import android.content.Context;
import android.graphics.drawable.Drawable;
import android.graphics.drawable.GradientDrawable;
import android.graphics.drawable.StateListDrawable;

import java.util.Calendar;

import me.ri3d.openauto.R;
import me.ri3d.openauto.settings.NightMode;
import me.ri3d.openauto.settings.Prefs;

/**
 * Colours of the landscape pages, one set per time of day. Settings, dialogs and the controls over the
 * projection always use the night colours, which colors.xml repeats for XML.
 */
public final class Skin {
    public static final Skin DAWN = new Skin(true, 0xFFCDCFE6, 0xFFFFF0E4, 0xFFB0B3D6, 0xFF979CC6, 0xFFE4E5F3,
            0xFFE6E7F2, 0xFF1B1D33, 0xFF474A6A, 0xFFFBFBFE, 0xFFB9BCD6);
    public static final Skin DAY = new Skin(true, 0xFFC5DEE2, 0xFFFFFBE6, 0xFFA3CBC1, 0xFF80B3A5, 0xFFE3EFEA,
            0xFFE2EBE8, 0xFF0E2526, 0xFF3B5553, 0xFFFBFDFC, 0xFFAFC4BE);
    public static final Skin DUSK = new Skin(false, 0xFF55374F, 0xFFFFD9B0, 0xFF754A64, 0xFF3E2639, 0xFF93657E,
            0xFF22151F, 0xFFFFF3EA, 0xFFDCC3CC, 0xFF3A2735, 0xFF5F4358);
    public static final Skin NIGHT = new Skin(false, 0xFF15302F, 0xFFE4EDDD, 0xFF21484A, 0xFF112726, 0xFF3E6A67,
            0xFF0B1B1C, 0xFFF2F6F1, 0xFFA9C2BD, 0xFF1A3231, 0xFF335552);

    // Amber, mint, sky blue: on dark skies, on light skies, text on top.
    private static final int[][] ACCENTS = {
            {0xFFFFB063, 0xFFFF8F45, 0xFF1C1712},
            {0xFF96EBD7, 0xFF51C9AC, 0xFF0D211C},
            {0xFFACD8FF, 0xFF66B8FF, 0xFF0D1B29}};

    public final boolean light;
    public final int sky, orb, hill, near, road, ground, fg, muted, well, edge;

    private Skin(boolean light, int sky, int orb, int hill, int near, int road, int ground,
                 int fg, int muted, int well, int edge) {
        this.light = light;
        this.sky = sky;
        this.orb = orb;
        this.hill = hill;
        this.near = near;
        this.road = road;
        this.ground = ground;
        this.fg = fg;
        this.muted = muted;
        this.well = well;
        this.edge = edge;
    }

    /** Settings › Dashboard › Theme. On Auto the pages match the colours of Android Auto itself. */
    public static Skin current(Context c) {
        Prefs prefs = new Prefs(c);
        String mode = mode(prefs.theme(), prefs.night());
        return pick(mode, NightMode.now(c, mode), Calendar.getInstance().get(Calendar.HOUR_OF_DAY));
    }

    static String mode(String theme, String night) {
        return "light".equals(theme) ? "day" : "dark".equals(theme) ? "night" : night;
    }

    static Skin pick(String mode, boolean night, int hour) {
        if (night) return NIGHT;
        if (NightMode.DAY.equals(mode) || NightMode.SYSTEM.equals(mode) && (hour >= 20 || hour < 7)) return DAY; // fixed, or a radio that says "light" at night
        return hour < 9 ? DAWN : hour < 18 ? DAY : DUSK;
    }

    public int accent(int index) { return ACCENTS[index][light ? 1 : 0]; }
    public static int onAccent(int index) { return ACCENTS[index][2]; }

    public static int accentIndex(Context c) {
        return Math.max(0, Math.min(ACCENTS.length - 1, new Prefs(c).raw().getInt(Prefs.ACCENT, 0)));
    }

    /** Everything that can be tapped except the one main button. */
    public Drawable card(Context c, int radius) {
        float r = c.getResources().getDimension(radius);
        int line = Ui.dp(c, 1.5f);
        return states(shape(well, edge, line, r), shape(mix(well, fg, .16f), fg, line, r),
                shape(mix(well, fg, .08f), fg, Ui.dp(c, 3), r));
    }

    /** A card with a stronger outline: the selected one of several. */
    public Drawable chosen(Context c, int radius) {
        float r = c.getResources().getDimension(radius);
        return states(shape(well, fg, Ui.dp(c, 2), r), shape(mix(well, fg, .16f), fg, Ui.dp(c, 2), r), shape(well, fg, Ui.dp(c, 4), r));
    }

    /** A small button inside a frame of its own. */
    public Drawable key(Context c, int radius) {
        float r = c.getResources().getDimension(radius);
        return states(shape(mix(well, fg, .05f), 0, 0, r), shape(mix(well, fg, .22f), 0, 0, r), shape(mix(well, fg, .05f), fg, Ui.dp(c, 3), r));
    }

    /** Chosen, or the harmless answer to a question. */
    public Drawable filled(Context c, int radius) {
        float r = c.getResources().getDimension(radius);
        return states(shape(fg, 0, 0, r), shape(mix(fg, sky, .2f), 0, 0, r), shape(fg, accent(accentIndex(c)), Ui.dp(c, 4), r));
    }

    /** Deletes something. */
    public Drawable outlined(Context c, int radius) {
        float r = c.getResources().getDimension(radius);
        int red = c.getResources().getColor(R.color.danger_line), line = Ui.dp(c, 2);
        return states(shape(sky, red, line, r), shape(mix(sky, red, .25f), red, line, r), shape(sky, red, line * 2, r));
    }

    /** The one button in the user's colour. */
    public Drawable main(Context c, int radius) {
        float r = c.getResources().getDimension(radius);
        int color = accent(accentIndex(c));
        return states(shape(color, 0, 0, r), shape(mix(color, 0xFF000000, .14f), 0, 0, r),
                shape(color, fg, Ui.dp(c, 4), r));
    }

    /** No fill until it has the focus: Back in a page header. */
    public Drawable bare(Context c, int radius) {
        float r = c.getResources().getDimension(radius);
        return states(shape(0, 0, 0, r), shape(mix(sky, fg, .14f), 0, 0, r), shape(0, fg, Ui.dp(c, 3), r));
    }

    private static Drawable states(Drawable normal, Drawable pressed, Drawable focused) {
        StateListDrawable states = new StateListDrawable();
        states.addState(new int[]{android.R.attr.state_pressed}, pressed);
        states.addState(new int[]{android.R.attr.state_focused}, focused);
        states.addState(new int[0], normal);
        return states;
    }

    /** Dashed outline: something is awaited here. */
    public static void dash(android.view.View box, int color, float width, int radius) {
        GradientDrawable outline = shape(0, 0, 0, box.getResources().getDimension(radius));
        int line = Ui.dp(box.getContext(), width);
        outline.setStroke(line, color, line * 4, line * 4);
        box.setBackground(outline);
        // Before Android 9 the hardware renderer draws dashed outlines as solid lines.
        if (android.os.Build.VERSION.SDK_INT < 28) box.setLayerType(android.view.View.LAYER_TYPE_SOFTWARE, null);
    }

    public static GradientDrawable shape(int fill, int edge, int line, float radius) {
        GradientDrawable d = new GradientDrawable();
        d.setColor(fill);
        d.setCornerRadius(radius);
        if (line > 0) d.setStroke(line, edge);
        return d;
    }

    static int mix(int from, int to, float share) {
        int out = 0;
        for (int shift = 0; shift <= 24; shift += 8) {
            int a = from >>> shift & 0xFF, b = to >>> shift & 0xFF;
            out |= Math.round(a + (b - a) * share) << shift;
        }
        return out;
    }
}
