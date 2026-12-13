package me.ri3d.openauto;

import android.app.Application;
import android.util.Log;

import me.ri3d.openauto.settings.Prefs;

/**
 * Records memory pressure in the connection log so low-RAM behaviour on a radio can be read back in
 * Diagnostics. Nothing is cached that could be freed: fonts are the only process-wide cache and are
 * tiny; media buffers belong to the active session and die with it.
 */
public class OpenAutoApp extends Application {
    @Override public void onCreate() {
        super.onCreate();
        // Existing installs may already have turned off USB startup before the chooser was optional.
        UsbAttachActivity.setEnabled(this, new Prefs(this).autoStart());
        android.content.IntentFilter filter = new android.content.IntentFilter(android.content.Intent.ACTION_SCREEN_ON);
        if (android.os.Build.VERSION.SDK_INT >= 26) filter.addAction(android.net.wifi.WifiManager.NETWORK_STATE_CHANGED_ACTION);
        if (android.os.Build.VERSION.SDK_INT >= 33) registerReceiver(new StartupReceiver(), filter, RECEIVER_NOT_EXPORTED);
        else registerReceiver(new StartupReceiver(), filter);
    }

    @Override
    public void onTrimMemory(int level) {
        super.onTrimMemory(level);
        Log.w("Connection", "memory trim level " + level);
        if (level >= TRIM_MEMORY_RUNNING_LOW) ConnectionManager.get(this).noteMemoryPressure(level);
    }

    @Override
    public void onLowMemory() {
        super.onLowMemory();
        ConnectionManager.get(this).noteMemoryPressure(TRIM_MEMORY_COMPLETE);
    }
}
