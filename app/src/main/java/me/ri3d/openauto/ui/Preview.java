package me.ri3d.openauto.ui;

import android.annotation.SuppressLint;
import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Color;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.view.View;

/** Small drawing beside the settings that change how things look: the dashboard, or a map as the phone sends it. */
@SuppressLint("ViewConstructor")
public final class Preview extends View {
    private static final float WIDTH = 444, HEIGHT = 206; // drawing units
    private final boolean map;
    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final RectF box = new RectF();
    private final Path path = new Path();
    private String clock = "", name = "", button = "";
    private boolean bars, night;

    public Preview(Context c, boolean map) {
        super(c);
        this.map = map;
        setLayerType(LAYER_TYPE_SOFTWARE, null); // clips to round corners, which old hardware renderers cannot
        paint.setTypeface(Fonts.get(c, Fonts.SEMIBOLD));
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
    }

    public void dashboard(String clock, String name, String button) {
        this.clock = clock;
        this.name = name;
        this.button = button;
        invalidate();
    }

    public void map(boolean bars, boolean night) {
        this.bars = bars;
        this.night = night;
        invalidate();
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = MeasureSpec.getSize(widthSpec);
        setMeasuredDimension(width, Math.round(width * HEIGHT / WIDTH));
    }

    @Override protected void onDraw(Canvas c) {
        c.scale(getWidth() / WIDTH, getHeight() / HEIGHT);
        box.set(1, 1, WIDTH - 1, HEIGHT - 1);
        path.reset();
        path.addRoundRect(box, 20, 20, Path.Direction.CW);
        c.save();
        c.clipPath(path);
        if (map) drawMap(c); else drawDashboard(c);
        c.restore();
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(2);
        paint.setColor(Skin.NIGHT.edge);
        c.drawRoundRect(box, 20, 20, paint);
    }

    private void card(Canvas c, float l, float t, float r, float b, float radius, int color) {
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(color);
        box.set(l, t, r, b);
        c.drawRoundRect(box, radius, radius, paint);
        box.set(1, 1, WIDTH - 1, HEIGHT - 1);
    }

    private void drawDashboard(Canvas c) {
        Skin s = Skin.current(getContext());
        int accent = Skin.accentIndex(getContext());
        c.drawColor(s.ground);
        c.save();
        c.clipRect(0, 0, 278, 132);
        c.drawColor(s.sky);
        paint.setStyle(Paint.Style.FILL);
        paint.setColor(s.orb);
        c.drawCircle(218, 80, 26, paint);
        path.reset();
        path.moveTo(115, 132);
        path.cubicTo(157, 124, 174, 88, 205, 84);
        path.cubicTo(236, 80, 250, 96, 278, 72);
        path.lineTo(278, 132);
        path.close();
        paint.setColor(s.hill);
        c.drawPath(path, paint);
        c.restore();
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setColor(s.fg);
        paint.setTextSize(19);
        c.drawText(clock, 20, 32, paint);
        paint.setTextSize(Math.min(34, 34 * 190 / Math.max(1, measure(34, name))));
        c.drawText(name, 20, 112, paint);
        card(c, 20, 144, 258, 192, 14, s.accent(accent));
        paint.setColor(Skin.onAccent(accent));
        paint.setTextAlign(Paint.Align.CENTER);
        paint.setTextSize(23);
        c.drawText(button, 139, 176, paint);
        float[] edges = {14, 38, 46, 92, 100, 146, 154, 192};
        for (int i = 0; i < edges.length; i += 2) card(c, 292, edges[i], 430, edges[i + 1], 10, s.well);
    }

    private float measure(float size, String text) {
        paint.setTextSize(size);
        return paint.measureText(text);
    }

    private void drawMap(Canvas c) {
        c.drawColor(Color.BLACK);
        c.save();
        if (bars) c.clipRect(52, 0, WIDTH - 52, HEIGHT);
        c.drawColor(night ? 0xFF20262A : 0xFFE9ECEA);
        paint.setStyle(Paint.Style.STROKE);
        paint.setColor(night ? 0xFF434B50 : 0xFFFFFFFF);
        paint.setStrokeWidth(7);
        float[] roads = {-10, 60, 120, 88, 120, 88, 300, 40, 300, 40, 460, 70, 120, 88, 96, 216, 300, 40, 330, 216,
                -10, 150, 210, 130, 210, 130, 460, 176, 200, -10, 210, 130};
        c.drawLines(roads, paint);
        paint.setColor(0xFF5AA5F5);
        paint.setStrokeWidth(8);
        path.reset();
        path.moveTo(222, 216);
        path.lineTo(210, 130);
        path.lineTo(205, 66);
        path.lineTo(300, 40);
        path.lineTo(460, 70);
        c.drawPath(path, paint);
        int panel = night ? 0xFF11171A : 0xFFFFFFFF, ink = night ? 0xFFF2F6F1 : 0xFF20262A;
        float left = bars ? 64 : 14;
        card(c, left, 14, left + 118, 56, 12, panel);
        paint.setColor(ink);
        paint.setTextAlign(Paint.Align.LEFT);
        paint.setTextSize(20);
        c.drawText("300 m", left + 44, 42, paint);
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeWidth(3);
        path.reset();
        path.moveTo(left + 18, 45);
        path.lineTo(left + 18, 31);
        path.lineTo(left + 32, 31);
        path.moveTo(left + 27, 25);
        path.lineTo(left + 33, 31);
        path.lineTo(left + 27, 37);
        c.drawPath(path, paint);
        card(c, left, 150, left + 150, 192, 12, panel);
        card(c, left + 10, 159, left + 34, 183, 6, 0xFF5AA5F5);
        card(c, left + 46, 163, left + 134, 168, 2.5f, ink);
        card(c, left + 46, 174, left + 106, 179, 2.5f, night ? 0xFF6E787D : 0xFF9AA5A2);
        c.restore();
    }
}
