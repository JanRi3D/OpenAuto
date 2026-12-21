package me.ri3d.openauto;

import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.app.Service;
import android.content.Context;
import android.content.Intent;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.IBinder;
import android.util.Log;

/**
 * Foreground service that exists only while a session is alive, so the process keeps its priority
 * when the projection activity is paused and the connection is not torn down by memory pressure.
 */
public class ProjectionService extends Service implements ConnectionManager.Listener,
        android.content.SharedPreferences.OnSharedPreferenceChangeListener {
    private FloatingLauncher floating;
    private ConnectionManager manager;

    @Override public void onProjectionVisibilityChanged(ConnectionManager connection) {
        onConnectionChanged(connection);
    }

    @Override public void onConnectionChanged(ConnectionManager connection) {
        floating.update(connection.isConnected() && !connection.projectionVisible());
    }

    @Override public void onSharedPreferenceChanged(android.content.SharedPreferences prefs, String key) {
        if (key == null || key.startsWith("floating_")) onConnectionChanged(manager);
    }
    private static final int NOTIFICATION_ID = 1;
    private static final String CHANNEL = "projection";
    private static final String WIFI_CLIENT = "wifi_client";
    private WifiManager.WifiLock wifiLock;

    public static void start(Context ctx, boolean wifiClient) {
        Intent i = new Intent(ctx, ProjectionService.class).putExtra(WIFI_CLIENT, wifiClient);
        if (Build.VERSION.SDK_INT >= 26) ctx.startForegroundService(i); else ctx.startService(i);
    }

    public static void stop(Context ctx) {
        ctx.stopService(new Intent(ctx, ProjectionService.class));
    }

    @Override
    public void onCreate() {
        super.onCreate();
        startForeground(NOTIFICATION_ID, buildNotification());
        manager = ConnectionManager.get(this);
        floating = new FloatingLauncher(this, manager.prefs());
        manager.prefs().raw().registerOnSharedPreferenceChangeListener(this);
        manager.addListener(this);
        onConnectionChanged(manager);
    }

    @Override
    public int onStartCommand(Intent intent, int flags, int startId) {
        setWifiActive(intent != null && intent.getBooleanExtra(WIFI_CLIENT, false));
        return START_NOT_STICKY;
    }

    /** Keep Wi-Fi power saving from batching media while the radio is a client on a shared network. */
    @SuppressWarnings("deprecation")
    private void setWifiActive(boolean active) {
        if (active == (wifiLock != null)) return;
        try {
            if (active) {
                WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
                if (wifi == null) return;
                int mode = Build.VERSION.SDK_INT >= 29 ? WifiManager.WIFI_MODE_FULL_LOW_LATENCY
                        : WifiManager.WIFI_MODE_FULL_HIGH_PERF;
                WifiManager.WifiLock lock = wifi.createWifiLock(mode, "OpenAuto:projection");
                lock.acquire();
                wifiLock = lock;
            } else {
                WifiManager.WifiLock lock = wifiLock;
                wifiLock = null;
                lock.release();
            }
        } catch (RuntimeException e) {
            // Some radios have a limited Wi-Fi service. Playback can continue without a lock.
            Log.w("Connection", "Wi-Fi lock unavailable", e);
        }
    }

    @SuppressWarnings("deprecation")
    private Notification buildNotification() {
        boolean carPlay = BuildConfig.CARPLAY && ProjectionOwner.CARPLAY.active();
        Intent open = carPlay ? new Intent().setClassName(this, ProjectionOwner.CARPLAY_ACTIVITY)
                : new Intent(this, ProjectionActivity.class);
        int piFlags = Build.VERSION.SDK_INT >= 23 ? PendingIntent.FLAG_IMMUTABLE : 0;
        PendingIntent pi = PendingIntent.getActivity(this, 0, open, piFlags);
        Notification.Builder b;
        if (Build.VERSION.SDK_INT >= 26) {
            NotificationManager nm = (NotificationManager) getSystemService(NOTIFICATION_SERVICE);
            nm.createNotificationChannel(new NotificationChannel(CHANNEL, getString(R.string.app_name), NotificationManager.IMPORTANCE_LOW));
            b = new Notification.Builder(this, CHANNEL);
        } else {
            b = new Notification.Builder(this);
        }
        b.setContentTitle(getString(R.string.app_name))
                .setContentText(LocalizedActivity.strings(this).getString(
                        carPlay ? R.string.cp_notification : R.string.notification_text))
                .setSmallIcon(R.drawable.ic_stat_openauto)
                .setContentIntent(pi)
                .setOngoing(true);
        return b.build();
    }

    @Override
    public void onDestroy() {
        manager.removeListener(this);
        manager.prefs().raw().unregisterOnSharedPreferenceChangeListener(this);
        floating.hide();
        setWifiActive(false);
        stopForeground(true);
        super.onDestroy();
    }

    @Override
    public IBinder onBind(Intent intent) {
        return null;
    }
}
