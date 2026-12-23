package me.ri3d.openauto.ui;

import android.content.Context;
import android.graphics.Canvas;
import android.graphics.Paint;
import android.os.Build;
import android.text.TextPaint;
import android.text.TextUtils;
import android.util.AttributeSet;
import android.util.TypedValue;
import android.view.View;
import android.view.ViewGroup;

/**
 * Text that gets smaller before it wraps, and wraps before it loses its end. Phone names and translations
 * vary a lot in length. {@link #setReach} keeps it clear of the sun or moon beside it.
 */
public final class Headline extends BarlowText {
    private static final float SMALLEST = .4f;
    private final float largest;
    private float reach = 1, oneLine = .62f;
    private int cursor;
    private View below;

    public Headline(Context context) { this(context, null); }

    public Headline(Context context, AttributeSet attrs) {
        super(context, attrs);
        largest = getTextSize();
        setEllipsize(TextUtils.TruncateAt.END);
        // Before Android 5 tighter lines also cut the lower ends off the last one.
        if (Build.VERSION.SDK_INT < 21) setLineSpacing(0, 1);
    }

    public Headline(Context context, float largest) {
        super(context, null);
        this.largest = largest;
        setTextSize(TypedValue.COMPLEX_UNIT_PX, largest);
        setEllipsize(TextUtils.TruncateAt.END);
    }

    /** Share of the available width that the text may use. */
    void setReach(float reach) {
        this.reach = reach;
        requestLayout();
    }

    /** Text under this one. The headline gets smaller before that is cut off. */
    void setBelow(View below) { this.below = below; }

    /** For small text, which must not shrink much before it takes a second line. */
    public void wrapEarly() { oneLine = .9f; }

    /** Draws a text cursor behind the last character. 0 hides it. */
    void setCursor(int color) {
        cursor = color;
        invalidate();
    }

    @Override protected void onDraw(Canvas c) {
        super.onDraw(c);
        if (cursor == 0) return;
        Paint paint = getPaint();
        int before = paint.getColor();
        paint.setColor(cursor);
        float x = getPaddingLeft() + paint.measureText(getText().toString()) + getTextSize() * .05f;
        float base = getBaseline(), wide = getTextSize() * .05f;
        c.drawRect(x, base - getTextSize() * .72f, x + wide, base + getTextSize() * .04f, paint);
        paint.setColor(before);
    }

    @Override protected void onTextChanged(CharSequence text, int start, int before, int after) {
        super.onTextChanged(text, start, before, after);
        requestLayout(); // TextView skips it when its width is fixed, but the size may have to change
    }

    @Override protected void onMeasure(int widthSpec, int heightSpec) {
        int width = Math.round(MeasureSpec.getSize(widthSpec) * reach);
        int room = width - getPaddingLeft() - getPaddingRight();
        if (MeasureSpec.getMode(widthSpec) != MeasureSpec.UNSPECIFIED && room > 0) {
            fit(cursor == 0 ? room : Math.round(room * .94f), heightFor(widthSpec, heightSpec));
            widthSpec = MeasureSpec.makeMeasureSpec(width, cursor == 0 ? MeasureSpec.AT_MOST : MeasureSpec.EXACTLY);
        }
        super.onMeasure(widthSpec, heightSpec);
    }

    private int heightFor(int widthSpec, int heightSpec) {
        if (below == null || below.getVisibility() == GONE || MeasureSpec.getMode(heightSpec) == MeasureSpec.UNSPECIFIED)
            return Integer.MAX_VALUE;
        below.measure(MeasureSpec.makeMeasureSpec(MeasureSpec.getSize(widthSpec), MeasureSpec.EXACTLY),
                MeasureSpec.makeMeasureSpec(0, MeasureSpec.UNSPECIFIED));
        return MeasureSpec.getSize(heightSpec) - below.getMeasuredHeight()
                - ((ViewGroup.MarginLayoutParams) below.getLayoutParams()).topMargin;
    }

    private void fit(int room, int height) {
        TextPaint paint = getPaint();
        float before = getTextSize();
        float largest = cursor == 0 ? this.largest : this.largest * .8f; // changes less while typing
        paint.setTextSize(largest);
        String[] lines = getText().toString().split("\n");
        float widest = widest(paint, lines);
        int count = lines.length;
        if (count == 1 && widest * oneLine > room) {
            // Break where the longer half is shortest. The normal line breaking then needs two lines as well.
            String text = lines[0];
            for (int at = text.indexOf(' '); at > 0; at = text.indexOf(' ', at + 1)) {
                String[] halves = {text.substring(0, at), text.substring(at + 1)};
                float width = widest(paint, halves);
                if (width >= widest) continue;
                widest = width;
                lines = halves;
            }
            count = lines.length;
        }
        float size = largest;
        if (widest > room) {
            size = Math.max(largest * SMALLEST, largest * room / widest);
            // Small letters do not shrink evenly. A pixel too much would cut the text.
            for (paint.setTextSize(size); size > largest * SMALLEST && widest(paint, lines) > room - 1; ) paint.setTextSize(--size);
        }
        paint.setTextSize(size);
        float tall = paint.getFontSpacing() * count;
        if (tall > height) size = Math.max(largest * SMALLEST, size * height / tall);
        paint.setTextSize(before);
        if (Math.abs(size - before) > .1f) setTextSize(TypedValue.COMPLEX_UNIT_PX, size);
        if (getMaxLines() != count) setMaxLines(count);
    }

    private static float widest(TextPaint paint, String... lines) {
        float width = 0;
        for (String line : lines) width = Math.max(width, paint.measureText(line));
        return width;
    }
}
