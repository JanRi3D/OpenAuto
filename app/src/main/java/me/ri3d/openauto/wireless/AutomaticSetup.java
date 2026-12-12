package me.ri3d.openauto.wireless;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.content.Context;
import android.os.Build;
import android.provider.Settings;

import me.ri3d.openauto.Perms;
import me.ri3d.openauto.diag.DeviceInfo;

/** Passive checks only. The setup page handles each user action, then checks again. */
public enum AutomaticSetup {
    NO_BLUETOOTH, NO_HOTSPOT, ALLOW_BLUETOOTH, ENABLE_BLUETOOTH,
    ALLOW_HOTSPOT, ENABLE_LOCATION, READY;

    @SuppressLint("MissingPermission") // Check the runtime grants before reading the adapter.
    public static AutomaticSetup check(Context context) {
        if (!DeviceInfo.hasBluetooth()) return NO_BLUETOOTH;
        boolean direct = new me.ri3d.openauto.settings.Prefs(context).direct();
        if (direct ? !DirectGroup.supported(context) : !Hotspot.supported(context)) return NO_HOTSPOT;
        if (!Perms.hasBluetooth(context)) return ALLOW_BLUETOOTH;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) return NO_BLUETOOTH;
            if (!adapter.isEnabled()) return ENABLE_BLUETOOTH;
        } catch (RuntimeException e) {
            return NO_BLUETOOTH;
        }
        if (!Perms.hasHotspot(context)) return ALLOW_HOTSPOT;
        if (Build.VERSION.SDK_INT >= (direct ? 23 : 26) && Build.VERSION.SDK_INT < 33
                && Settings.Secure.getInt(context.getContentResolver(), Settings.Secure.LOCATION_MODE, -1)
                == Settings.Secure.LOCATION_MODE_OFF) return ENABLE_LOCATION;
        return READY;
    }
}
