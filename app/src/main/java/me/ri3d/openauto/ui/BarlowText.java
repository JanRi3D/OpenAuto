package me.ri3d.openauto.ui;

import android.content.Context;
import android.content.res.TypedArray;
import android.util.AttributeSet;
import android.widget.TextView;

import me.ri3d.openauto.R;

/** TextView with the app's font picked from XML ({@code app:font}). */
public class BarlowText extends TextView {
    public BarlowText(Context context) {
        this(context, null);
    }

    public BarlowText(Context context, AttributeSet attrs) {
        super(context, attrs);
        int font = Fonts.REGULAR;
        if (attrs != null) {
            TypedArray a = context.obtainStyledAttributes(attrs, R.styleable.BarlowText);
            font = a.getInt(R.styleable.BarlowText_font, Fonts.REGULAR);
            a.recycle();
        }
        setFont(font);
    }

    public void setFont(int which) {
        if (!isInEditMode()) setTypeface(Fonts.get(getContext(), which));
    }
}
