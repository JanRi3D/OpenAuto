package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.util.Log;

import java.net.InetAddress;

import me.ri3d.openauto.aa.GpsFix;
import me.ri3d.openauto.aa.Session;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.media.RadioAudio;

/** Foreground only. Each registration and queued fix belongs to one projection session. */
final class RadioGps {
    private final Context app;
    private final Handler sender;
    private final Prefs prefs;
    private final LocationManager manager;
    private volatile Watch active;
    private Session failed;

    private final RadioAudio audio;

    RadioGps(Context app, Handler sender, Prefs prefs, RadioAudio audio) {
        this.audio = audio;
        this.app = app;
        this.sender = sender;
        this.prefs = prefs;
        manager = service(app);
    }

    private static LocationManager service(Context context) {
        try {
            return (LocationManager) context.getSystemService(Context.LOCATION_SERVICE);
        } catch (RuntimeException unavailable) {
            return null;
        }
    }

    static boolean supported(Context context) {
        LocationManager m = service(context);
        try {
            return m != null && m.getAllProviders().contains(LocationManager.GPS_PROVIDER);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    static boolean enabled(Context context) {
        LocationManager m = service(context);
        try {
            return m != null && m.isProviderEnabled(LocationManager.GPS_PROVIDER);
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    static boolean savedEndpoint(String host, int port, String saved, int savedPort) {
        return host != null && !host.isEmpty() && host.equalsIgnoreCase(saved) && port == savedPort;
    }

    static boolean externalPeer(InetAddress peer, InetAddress local) {
        return peer != null && local != null && !peer.isLoopbackAddress()
                && !peer.isAnyLocalAddress() && !peer.equals(local);
    }

    @SuppressLint("MissingPermission") // Perms.hasGps checks precise access. Old firmware can still refuse updates.
    void update(Session session) {
        if (session == null || !session.sensor.wantsGps() || !prefs.radioGps() || !Perms.hasGps(app)) {
            stop();
            return;
        }
        if (manager == null || session == failed || (active != null && active.session == session)) return;
        stop();
        Watch watch = new Watch(session);
        active = watch;
        try {
            manager.requestLocationUpdates(LocationManager.GPS_PROVIDER, 1000, 0, watch, Looper.getMainLooper());
        } catch (RuntimeException unavailable) {
            stop();
            failed = session;
            Log.w("RadioGps", "GPS unavailable for this session");
        }
    }

    @SuppressLint("MissingPermission") // Always try to release the listener, even if permission changed.
    void stop() {
        failed = null;
        Watch previous = active;
        active = null;
        if (previous != null) {
            audio.speed(-1);
            try { manager.removeUpdates(previous); } catch (RuntimeException ignored) { }
        }
    }

    private final class Watch implements LocationListener {
        final Session session;
        Watch(Session session) { this.session = session; }

        @Override public void onLocationChanged(Location location) {
            if (active != this || !session.sensor.wantsGps()) return;
            long received = SystemClock.elapsedRealtime();
            long age = Build.VERSION.SDK_INT >= 17 && location.getElapsedRealtimeNanos() > 0
                    ? received - location.getElapsedRealtimeNanos() / 1_000_000L
                    : System.currentTimeMillis() - location.getTime();
            GpsFix fix = GpsFix.create(location.getTime(), age, location.getLatitude(), location.getLongitude(),
                    location.hasAccuracy() ? location.getAccuracy() : Double.NaN,
                    location.hasAltitude() ? location.getAltitude() : Double.NaN,
                    location.hasSpeed() ? location.getSpeed() : Double.NaN,
                    location.hasBearing() ? location.getBearing() : Double.NaN);
            if (fix == null) return;
            if (prefs.raw().getBoolean(Prefs.SPEED, false)) audio.speed(location.hasSpeed() ? location.getSpeed() : -1);
            sender.post(() -> {
                if (active == this && prefs.radioGps() && Perms.hasGps(app)
                        && age + SystemClock.elapsedRealtime() - received <= 10000) session.sensor.sendGps(fix);
            });
        }

        @Override public void onProviderDisabled(String provider) {}
        @Override public void onProviderEnabled(String provider) {}
        @Override public void onStatusChanged(String provider, int status, Bundle extras) {}
    }
}
