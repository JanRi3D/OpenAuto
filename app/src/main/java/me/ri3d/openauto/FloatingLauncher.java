package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.Intent;
import android.graphics.PixelFormat;
import android.os.Build;
import android.provider.Settings;
import android.util.DisplayMetrics;
import android.view.Gravity;
import android.view.MotionEvent;
import android.view.ViewConfiguration;
import android.view.WindowManager;
import android.widget.ImageView;
import me.ri3d.openauto.settings.DisplayOptions;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.ui.Ui;

/** A single movable return button, owned by the connected-device service. */
final class FloatingLauncher {
    private final Context app;
    private final WindowManager wm;
    private final Prefs prefs;
    private ImageView icon;
    private float downX, downY;
    private int x, y;
    private boolean dragged;

    FloatingLauncher(Context app, Prefs prefs) {
        this.app = app;
        this.prefs = prefs;
        wm = (WindowManager) app.getSystemService(Context.WINDOW_SERVICE);
    }

    static boolean allowed(Context c) {
        return Build.VERSION.SDK_INT < 23 || Settings.canDrawOverlays(c);
    }

    void hide() {
        if (icon == null) return;
        try { wm.removeViewImmediate(icon); } catch (RuntimeException ignored) { }
        icon = null;
    }

    @SuppressWarnings("deprecation")
    @SuppressLint("ClickableViewAccessibility")
    void update(boolean visible) {
        hide();
        if (!visible || wm == null || !prefs.raw().getBoolean(Prefs.FLOAT, false) || !allowed(app)) return;
        int size = Ui.dp(app, prefs.raw().getInt(Prefs.FLOAT_SIZE, 56));
        WindowManager.LayoutParams params = new WindowManager.LayoutParams(size, size,
                Build.VERSION.SDK_INT >= 26 ? WindowManager.LayoutParams.TYPE_APPLICATION_OVERLAY
                        : WindowManager.LayoutParams.TYPE_PHONE,
                WindowManager.LayoutParams.FLAG_NOT_FOCUSABLE | WindowManager.LayoutParams.FLAG_NOT_TOUCH_MODAL,
                PixelFormat.TRANSLUCENT);
        params.gravity = Gravity.TOP | Gravity.LEFT;
        params.alpha = prefs.raw().getInt(Prefs.FLOAT_OPACITY, 90) / 100f;
        DisplayMetrics display = app.getResources().getDisplayMetrics();
        params.x = DisplayOptions.position(prefs.raw().getInt("float_x", Ui.dp(app, 8)), display.widthPixels, size);
        params.y = DisplayOptions.position(prefs.raw().getInt("float_y", display.heightPixels / 2), display.heightPixels, size);
        icon = new ImageView(app);
        icon.setImageResource(R.mipmap.ic_launcher);
        icon.setContentDescription(LocalizedActivity.strings(app).getString(R.string.status_return));
        icon.setOnClickListener(v -> {
            try { app.startActivity(new Intent(app, ProjectionActivity.class).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK)); }
            catch (RuntimeException unavailable) { hide(); }
        });
        int slop = ViewConfiguration.get(app).getScaledTouchSlop();
        icon.setOnTouchListener((v, event) -> {
            float dx = event.getRawX() - downX, dy = event.getRawY() - downY;
            switch (event.getActionMasked()) {
                case MotionEvent.ACTION_DOWN:
                    downX = event.getRawX(); downY = event.getRawY();
                    x = params.x; y = params.y;
                    dragged = false;
                    break;
                case MotionEvent.ACTION_MOVE:
                    if (!dragged && Math.abs(dx) + Math.abs(dy) < slop) break;
                    dragged = true;
                    params.x = DisplayOptions.position(x + Math.round(dx), display.widthPixels, size);
                    params.y = DisplayOptions.position(y + Math.round(dy), display.heightPixels, size);
                    try { wm.updateViewLayout(v, params); } catch (RuntimeException unavailable) { hide(); }
                    break;
                case MotionEvent.ACTION_UP:
                    if (!dragged) v.performClick();
                    else prefs.raw().edit().putInt("float_x", params.x).putInt("float_y", params.y).apply();
                    break;
                default: break;
            }
            return true;
        });
        try { wm.addView(icon, params); } catch (RuntimeException unavailable) { icon = null; }
    }
}
