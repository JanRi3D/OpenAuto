package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.Notification;
import android.app.NotificationChannel;
import android.app.NotificationManager;
import android.app.PendingIntent;
import android.bluetooth.BluetoothDevice;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.net.NetworkInfo;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.SystemClock;
import android.provider.Settings;

import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.wireless.Startup;

/** Opt-in system events only. A trigger opens the same cancellable flow as the app icon. */
@SuppressWarnings("deprecation")
public final class StartupReceiver extends BroadcastReceiver {
    private static final int PAUSE_MS = 10000, CAR_PAUSE_MS = 30000; // one ignition can cause several signals
    private static long lastStart = -CAR_PAUSE_MS;
    private static boolean joined;

    @SuppressLint("MissingPermission")
    static String network(Context context) {
        try {
            WifiManager manager = (WifiManager) context.getApplicationContext().getSystemService(Context.WIFI_SERVICE);
            WifiInfo info = manager == null ? null : manager.getConnectionInfo();
            String ssid = info == null ? null : info.getSSID();
            if (ssid == null || ssid.equals("<unknown ssid>")) return "";
            return ssid.replaceAll("^\"|\"$", "");
        } catch (RuntimeException e) { return ""; }
    }

    @SuppressLint("MissingPermission")
    @Override public void onReceive(Context context, Intent intent) {
        Prefs prefs = new Prefs(context);
        String action = intent.getAction();
        boolean car = Intent.ACTION_BOOT_COMPLETED.equals(action) || Startup.ignitionActions().contains(action);
        if (car) {
            if (!prefs.raw().getBoolean(Prefs.BOOT, false)) return;
        } else if (Intent.ACTION_SCREEN_ON.equals(action)) {
            if (!prefs.raw().getBoolean(Prefs.WAKE, false)) return;
        } else if (BluetoothDevice.ACTION_ACL_CONNECTED.equals(action)) {
            BluetoothDevice device = intent.getParcelableExtra(BluetoothDevice.EXTRA_DEVICE);
            if (device == null || !Perms.hasBluetooth(context) ||
                    !Startup.matches(prefs.raw().getString(Prefs.TRIGGER_BT, null), device.getAddress())) return;
        } else if (WifiManager.NETWORK_STATE_CHANGED_ACTION.equals(action)) {
            String selected = prefs.raw().getString(Prefs.TRIGGER_WIFI, "");
            if (selected.isEmpty()) return;
            NetworkInfo info = intent.getParcelableExtra(WifiManager.EXTRA_NETWORK_INFO);
            if (info == null || !info.isConnected()) { joined = false; return; }
            if (joined || !Startup.onNetwork(selected, network(context))) return;
            joined = true;
        } else return;
        long now = SystemClock.elapsedRealtime();
        if (now - lastStart < (car ? CAR_PAUSE_MS : PAUSE_MS) || ProjectionOwner.blocksAndroidAuto() || ConnectionManager.get(context).isBusy()) return;
        lastStart = now;
        Intent launch = new Intent(context, LauncherActivity.class).setAction(Intent.ACTION_MAIN)
                .addCategory(Intent.CATEGORY_LAUNCHER).addFlags(Intent.FLAG_ACTIVITY_NEW_TASK);
        if (Build.VERSION.SDK_INT < 29 || Settings.canDrawOverlays(context)) {
            try { context.startActivity(launch); return; } catch (RuntimeException ignored) { }
        }
        if (Build.VERSION.SDK_INT >= 29 && (Build.VERSION.SDK_INT < 33 || Perms.has(context, "android.permission.POST_NOTIFICATIONS"))) notifyStart(context, launch);
    }

    @SuppressLint("MissingPermission")
    private static void notifyStart(Context context, Intent launch) {
        if (Build.VERSION.SDK_INT < 29) return;
        NotificationManager nm = (NotificationManager) context.getSystemService(Context.NOTIFICATION_SERVICE);
        if (nm == null) return;
        nm.createNotificationChannel(new NotificationChannel("startup", context.getString(R.string.app_name),
                NotificationManager.IMPORTANCE_DEFAULT));
        nm.notify(2, new Notification.Builder(context, "startup")
                .setSmallIcon(R.drawable.ic_stat_openauto)
                .setContentTitle(context.getString(R.string.app_name))
                .setContentText(LocalizedActivity.strings(context).getString(R.string.trigger_tap))
                .setContentIntent(PendingIntent.getActivity(context, 2, launch, PendingIntent.FLAG_IMMUTABLE))
                .setAutoCancel(true).setTimeoutAfter(60000).build());
    }
}
