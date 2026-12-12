package me.ri3d.openauto.ui;

import android.app.Activity;
import android.os.Build;
import android.window.OnBackInvokedDispatcher;

/** Android 13+ delivers the Back gesture through a callback instead of a key event. */
public final class BackGesture {
    private BackGesture() {}

    public static void register(Activity activity, Runnable onBack) {
        if (Build.VERSION.SDK_INT >= 33) {
            activity.getOnBackInvokedDispatcher().registerOnBackInvokedCallback(
                    OnBackInvokedDispatcher.PRIORITY_DEFAULT, onBack::run);
        }
    }
}
