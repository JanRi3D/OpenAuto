package me.ri3d.openauto.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.graphics.Path;
import android.graphics.RectF;
import android.os.Build;
import android.util.AttributeSet;
import android.view.View;

import me.ri3d.openauto.R;

/**
 * Stroke icons drawn with Canvas on a 24x24 grid, scaled to the view.
 */
public class IconView extends View {
    public static final int WIFI = 0, USB = 1, SELF = 2, SLIDERS = 3, CHEVRON = 4, ARROW_LEFT = 5,
            MONITOR = 6, SPEAKER = 7, TARGET = 8, BLUETOOTH = 9, PLUS = 10, MINUS = 11, ACTIVITY = 12, CLOSE = 13,
            MINIMIZE = 14, ARROW_UP_RIGHT = 15, GEAR = 16, LOCK = 17, WARNING = 18,
            DASHBOARD = 19, ERASE = 20, POWER = 21, MIC = 22, PHONE = 23, PEN = 24, SEARCH = 25, CHECK = 26, DOTS = 27,
            DOT = 28, RETRY = 29, ARROW_RIGHT = 30, PLAY = 31, PAUSE = 32, PREVIOUS = 33, NEXT = 34, TOUCH = 35,
            SHARE = 36, FILE = 37, MOON = 38, PIP = 39, FULLSCREEN = 40, CHEVRON_DOWN = 41;

    private final Paint paint = new Paint(Paint.ANTI_ALIAS_FLAG);
    private final Path path = new Path();
    private final RectF rect = new RectF();
    private int icon = WIFI;
    private float strokeUnits = 2f;

    public IconView(Context context, int icon, int color, float strokeUnits) {
        this(context, null);
        this.icon = icon;
        this.strokeUnits = strokeUnits;
        paint.setColor(color);
    }

    public IconView(Context context, AttributeSet attrs) {
        super(context, attrs);
        // Older hardware renderers rasterize paths before the canvas scale,
        // enlarging a blurry 24px icon. Only rasterize these small views in software.
        if (Build.VERSION.SDK_INT < 28) setLayerType(LAYER_TYPE_SOFTWARE, null);
        int color = getResources().getColor(R.color.fg);
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.IconView);
            icon = a.getInt(R.styleable.IconView_icon, WIFI);
            color = a.getColor(R.styleable.IconView_iconColor, color);
            strokeUnits = a.getFloat(R.styleable.IconView_iconStroke, 2f);
            a.recycle();
        }
        paint.setStyle(Paint.Style.STROKE);
        paint.setStrokeCap(Paint.Cap.ROUND);
        paint.setStrokeJoin(Paint.Join.ROUND);
        paint.setColor(color);
    }

    public void setIcon(int icon) {
        this.icon = icon;
        invalidate();
    }

    public void setStroke(float units) {
        strokeUnits = units;
        invalidate();
    }

    public void setColor(int color) {
        paint.setColor(color);
        invalidate();
    }

    @Override
    protected void onDraw(Canvas c) {
        float size = Math.min(getWidth(), getHeight());
        float s = size / 24f;
        c.save();
        c.translate((getWidth() - size) / 2f, (getHeight() - size) / 2f);
        c.scale(s, s);
        paint.setStrokeWidth(strokeUnits);
        path.reset();
        switch (icon) {
            case LOCK:
                rect.set(4.5f, 10, 19.5f, 21);
                c.drawRoundRect(rect, 2.5f, 2.5f, paint);
                arc(c, 12, 7, 4.5f, 180, 180);
                c.drawLine(7.5f, 7, 7.5f, 10, paint);
                c.drawLine(16.5f, 7, 16.5f, 10, paint);
                c.drawLine(12, 14.5f, 12, 16.5f, paint);
                break;
            case WARNING:
                path.moveTo(10.3f, 4);
                path.quadTo(12, 1, 13.7f, 4);
                path.lineTo(22, 18.5f);
                path.quadTo(23, 21, 20, 21);
                path.lineTo(4, 21);
                path.quadTo(1, 21, 2, 18.5f);
                path.close();
                c.drawPath(path, paint);
                c.drawLine(12, 9, 12, 13, paint);
                c.drawPoint(12, 17, paint);
                break;
            case DASHBOARD: // sunrise
                c.drawLine(2, 17, 22, 17, paint);
                arc(c, 12, 17, 6.5f, 180, 180);
                c.drawLine(12, 4, 12, 6, paint);
                c.drawLine(4, 7.5f, 5.5f, 9, paint);
                c.drawLine(20, 7.5f, 18.5f, 9, paint);
                break;
            case PHONE:
                rect.set(6, 2, 18, 22);
                c.drawRoundRect(rect, 2, 2, paint);
                c.drawLine(10.5f, 5, 13.5f, 5, paint);
                break;
            case PEN:
                line(4, 20, 5, 15, 16, 4, 20, 8, 9, 19);
                path.close();
                line(13.5f, 6.5f, 17.5f, 10.5f);
                c.drawPath(path, paint);
                break;
            case SEARCH:
                c.drawCircle(10.5f, 10.5f, 6.5f, paint);
                c.drawLine(15.5f, 15.5f, 21, 21, paint);
                break;
            case CHECK:
                line(4, 12.5f, 9.5f, 18, 20, 7);
                c.drawPath(path, paint);
                break;
            case DOTS:
                c.drawPoint(6, 12, paint);
                c.drawPoint(18, 12, paint);
                // and the middle one
            case DOT:
                c.drawPoint(12, 12, paint);
                break;
            case RETRY:
                line(20, 5, 20, 10, 15, 10);
                c.drawPath(path, paint);
                arc(c, 12, 12, 8, -15, -330);
                break;
            case ARROW_RIGHT:
                line(4, 12, 19, 12);
                line(13, 6, 19, 12, 13, 18);
                c.drawPath(path, paint);
                break;
            case PLAY:
                line(7, 4.5f, 7, 19.5f, 19, 12);
                path.close();
                c.drawPath(path, paint);
                break;
            case PAUSE:
                c.drawLine(8.5f, 5, 8.5f, 19, paint);
                c.drawLine(15.5f, 5, 15.5f, 19, paint);
                break;
            case PREVIOUS:
                line(19, 5, 19, 19, 9, 12);
                path.close();
                line(5, 5, 5, 19);
                c.drawPath(path, paint);
                break;
            case NEXT:
                line(5, 5, 5, 19, 15, 12);
                path.close();
                line(19, 5, 19, 19);
                c.drawPath(path, paint);
                break;
            case TOUCH:
                line(9, 11, 9, 5);
                rect.set(9, 3, 13, 7);
                path.arcTo(rect, 180, 180);
                path.lineTo(13, 11);
                path.lineTo(18, 12.5f);
                path.quadTo(19.8f, 13, 19.5f, 14.8f);
                path.lineTo(18.5f, 21);
                path.lineTo(10, 21);
                path.lineTo(5.5f, 15);
                path.quadTo(4.6f, 13.3f, 6.2f, 12.4f);
                path.quadTo(7.4f, 11.9f, 9, 13.5f);
                path.close();
                c.drawPath(path, paint);
                break;
            case SHARE:
                line(12, 15, 12, 3);
                line(7.5f, 7.5f, 12, 3, 16.5f, 7.5f);
                line(5, 12, 5, 20, 19, 20, 19, 12);
                c.drawPath(path, paint);
                break;
            case FILE:
                line(6, 2, 14, 2, 18, 6, 18, 22, 6, 22);
                path.close();
                line(14, 2, 14, 6, 18, 6);
                c.drawPath(path, paint);
                break;
            case MOON:
                rect.set(3.32f, 3.68f, 20.32f, 20.68f);
                path.addArc(rect, 15.8f, 238.4f);
                rect.set(9.18f, -2.18f, 26.18f, 14.82f);
                path.addArc(rect, 74.2f, 121.6f);
                c.drawPath(path, paint);
                break;
            case PIP:
                c.drawRect(3, 5, 21, 19, paint);
                c.drawRect(12, 12, 18, 16, paint);
                break;
            case FULLSCREEN:
                line(4, 9, 4, 4, 9, 4);
                line(15, 4, 20, 4, 20, 9);
                line(20, 15, 20, 20, 15, 20);
                line(9, 20, 4, 20, 4, 15);
                c.drawPath(path, paint);
                break;
            case CHEVRON_DOWN:
                line(6, 9, 12, 15, 18, 9);
                c.drawPath(path, paint);
                break;
            case ERASE:
                path.moveTo(2, 12);
                path.lineTo(8, 5);
                path.lineTo(22, 5);
                path.lineTo(22, 19);
                path.lineTo(8, 19);
                path.close();
                c.drawPath(path, paint);
                c.drawLine(12, 10, 16, 14, paint);
                c.drawLine(12, 14, 16, 10, paint);
                break;
            case POWER:
                arc(c, 12, 12.5f, 9, -55, 290);
                c.drawLine(12, 2, 12, 11, paint);
                break;
            case MIC:
                rect.set(9, 2, 15, 15);
                c.drawRoundRect(rect, 3, 3, paint);
                arc(c, 12, 11.5f, 6.5f, 0, 180);
                c.drawLine(12, 18, 12, 22, paint);
                break;
            case WIFI:
                arc(c, 12, 19.5f, 15, 228, 84);
                arc(c, 12, 19.5f, 10.4f, 228, 84);
                arc(c, 12, 19.5f, 5.8f, 228, 84);
                paint.setStyle(Paint.Style.FILL);
                c.drawCircle(12, 19.5f, 1.45f, paint);
                paint.setStyle(Paint.Style.STROKE);
                break;
            case USB:
                path.moveTo(7, 9);
                path.lineTo(7, 2);
                path.lineTo(17, 2);
                path.lineTo(17, 9);
                path.moveTo(5, 9);
                path.lineTo(19, 9);
                path.lineTo(19, 13);
                path.quadTo(19, 18, 14, 18);
                path.lineTo(10, 18);
                path.quadTo(5, 18, 5, 13);
                path.close();
                path.moveTo(10, 5);
                path.lineTo(10, 6);
                path.moveTo(14, 5);
                path.lineTo(14, 6);
                path.moveTo(12, 18);
                path.lineTo(12, 22);
                c.drawPath(path, paint);
                break;
            case SELF:
                c.drawCircle(12, 12, 10, paint);
                c.drawCircle(12, 12.5f, 2.4f, paint);
                path.moveTo(2.2f, 10);
                path.quadTo(6, 9.6f, 9.6f, 12);
                path.moveTo(21.8f, 10);
                path.quadTo(18, 9.6f, 14.4f, 12);
                path.moveTo(12, 15);
                path.lineTo(12, 22);
                c.drawPath(path, paint);
                break;
            case GEAR:
                // Repeat a single tooth around the hub.
                for (int i = 0; i < 8; i++) {
                    double angle = i * Math.PI / 4;
                    if (i == 0) path.moveTo(19.6f, 9.65f);
                    toothPoint(angle, 7.6f, -2.35f);
                    toothPoint(angle, 10, -1.5f);
                    toothPoint(angle, 10, 1.5f);
                    toothPoint(angle, 7.6f, 2.35f);
                }
                path.close();
                c.drawPath(path, paint);
                c.drawCircle(12, 12, 3.25f, paint);
                break;
            case ARROW_UP_RIGHT:
                path.moveTo(5, 19);
                path.lineTo(18.5f, 5.5f);
                path.moveTo(6.5f, 5.5f);
                path.lineTo(18.5f, 5.5f);
                path.lineTo(18.5f, 17.5f);
                c.drawPath(path, paint);
                break;
            case SLIDERS:
                c.drawLine(4, 7, 13, 7, paint);
                c.drawLine(17, 7, 20, 7, paint);
                c.drawLine(15, 4.5f, 15, 9.5f, paint);
                c.drawLine(4, 17, 7, 17, paint);
                c.drawLine(11, 17, 20, 17, paint);
                c.drawLine(9, 14.5f, 9, 19.5f, paint);
                break;
            case CHEVRON:
                path.moveTo(9, 6);
                path.lineTo(15, 12);
                path.lineTo(9, 18);
                c.drawPath(path, paint);
                break;
            case ARROW_LEFT:
                c.drawLine(19, 12, 5, 12, paint);
                path.moveTo(12, 19);
                path.lineTo(5, 12);
                path.lineTo(12, 5);
                c.drawPath(path, paint);
                break;
            case MONITOR:
                rect.set(2, 3, 22, 17);
                c.drawRoundRect(rect, 2, 2, paint);
                c.drawLine(8, 21, 16, 21, paint);
                c.drawLine(12, 17, 12, 21, paint);
                break;
            case SPEAKER:
                path.moveTo(11, 5);
                path.lineTo(6, 9);
                path.lineTo(2, 9);
                path.lineTo(2, 15);
                path.lineTo(6, 15);
                path.lineTo(11, 19);
                path.close();
                c.drawPath(path, paint);
                arc(c, 12, 12, 5, -45, 90);
                arc(c, 12, 12, 10, -45, 90);
                break;
            case TARGET:
                c.drawCircle(12, 12, 3, paint);
                c.drawCircle(12, 12, 9, paint);
                break;
            case BLUETOOTH:
                path.moveTo(7, 7);
                path.lineTo(17, 17);
                path.lineTo(12, 22);
                path.lineTo(12, 2);
                path.lineTo(17, 7);
                path.lineTo(7, 17);
                c.drawPath(path, paint);
                break;
            case PLUS:
                c.drawLine(5, 12, 19, 12, paint);
                c.drawLine(12, 5, 12, 19, paint);
                break;
            case MINUS:
                c.drawLine(5, 12, 19, 12, paint);
                break;
            case ACTIVITY:
                path.moveTo(22, 12);
                path.lineTo(18, 12);
                path.lineTo(15, 21);
                path.lineTo(9, 3);
                path.lineTo(6, 12);
                path.lineTo(2, 12);
                c.drawPath(path, paint);
                break;
            case CLOSE:
                c.drawLine(6, 6, 18, 18, paint);
                c.drawLine(18, 6, 6, 18, paint);
                break;
            case MINIMIZE:
                c.drawLine(5, 12, 19, 12, paint);
                break;
            default:
                break;
        }
        c.restore();
    }

    /** Starts a new line through the given points. */
    private void line(float x, float y, float... rest) {
        path.moveTo(x, y);
        for (int i = 0; i < rest.length; i += 2) path.lineTo(rest[i], rest[i + 1]);
    }

    private void toothPoint(double angle, float x, float y) {
        float cos = (float) Math.cos(angle), sin = (float) Math.sin(angle);
        path.lineTo(12 + cos * x - sin * y, 12 + sin * x + cos * y);
    }

    private void arc(Canvas c, float cx, float cy, float r, float start, float sweep) {
        rect.set(cx - r, cy - r, cx + r, cy + r);
        c.drawArc(rect, start, sweep, false, paint);
    }
}
