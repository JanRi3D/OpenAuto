package me.ri3d.openauto.settings;

import android.Manifest;
import android.annotation.SuppressLint;
import android.content.Context;
import android.location.Location;
import android.location.LocationListener;
import android.location.LocationManager;
import android.os.Bundle;
import android.os.Looper;

import java.util.Locale;

import me.ri3d.openauto.Perms;

/**
 * Roughly where the car is, for the time of sunset. A tenth of a degree is kept: about ten kilometres,
 * or half a minute of daylight. It stays in the settings of this radio.
 */
public final class Place {
    private Place() {}

    public static boolean allowed(Context context) {
        return Perms.has(context, Manifest.permission.ACCESS_COARSE_LOCATION);
    }

    static String write(double latitude, double longitude) {
        return String.format(Locale.ROOT, "%.1f,%.1f", latitude, longitude);
    }

    /** Latitude and longitude, or null when there is nothing usable. */
    static double[] read(String saved) {
        if (saved == null) return null;
        String[] parts = saved.split(",");
        if (parts.length != 2) return null;
        try {
            double latitude = Double.parseDouble(parts[0]), longitude = Double.parseDouble(parts[1]);
            return Math.abs(latitude) <= 90 && Math.abs(longitude) <= 180 ? new double[]{latitude, longitude} : null;
        } catch (NumberFormatException damaged) {
            return null;
        }
    }

    /** Takes the newest position Android remembers. Without one, asks once and tells {@code found} later. */
    @SuppressLint("MissingPermission") // allowed() is checked; a provider that wants more throws
    @SuppressWarnings("deprecation") // the replacement needs API 30
    public static void refresh(Context context, Runnable found) {
        Context app = context.getApplicationContext();
        if (!allowed(app)) return;
        Prefs prefs = new Prefs(app);
        try {
            LocationManager manager = (LocationManager) app.getSystemService(Context.LOCATION_SERVICE);
            if (manager == null) return;
            Location newest = null;
            for (String provider : manager.getProviders(true)) {
                Location last = last(manager, provider);
                if (last != null && (newest == null || last.getTime() > newest.getTime())) newest = last;
            }
            if (newest != null) {
                save(prefs, newest);
                return;
            }
            String provider = manager.isProviderEnabled(LocationManager.NETWORK_PROVIDER)
                    ? LocationManager.NETWORK_PROVIDER : LocationManager.GPS_PROVIDER;
            manager.requestSingleUpdate(provider, new LocationListener() {
                @Override public void onLocationChanged(Location location) {
                    save(prefs, location);
                    if (found != null) found.run();
                }
                @Override public void onProviderDisabled(String name) { }
                @Override public void onProviderEnabled(String name) { }
                @Override public void onStatusChanged(String name, int status, Bundle extras) { }
            }, Looper.getMainLooper());
        } catch (RuntimeException unavailable) { // no such provider, or it wants the exact location
        }
    }

    @SuppressLint("MissingPermission")
    private static Location last(LocationManager manager, String provider) {
        try {
            return manager.getLastKnownLocation(provider);
        } catch (RuntimeException refused) {
            return null;
        }
    }

    private static void save(Prefs prefs, Location location) {
        String place = write(location.getLatitude(), location.getLongitude());
        if (!place.equals(prefs.place())) prefs.put(Prefs.PLACE, place);
    }
}
