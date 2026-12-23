package me.ri3d.openauto.settings;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import me.ri3d.openauto.Perms;

/** Snapshot of the system pairings. */
public final class PairedPhones {
    private final Map<String, String> labels = new LinkedHashMap<>();

    @SuppressLint("MissingPermission")
    public PairedPhones(Context context) {
        if (!Perms.hasBluetooth(context)) return;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) return;
            Set<BluetoothDevice> paired = adapter.getBondedDevices();
            if (paired == null) return;
            for (BluetoothDevice device : paired) {
                String address = device.getAddress();
                String name = device.getName();
                labels.put(address, name == null || name.trim().isEmpty() ? address : name);
            }
        } catch (RuntimeException ignored) {
            // Access or adapter state can change while the system is returning the list.
        }
    }

    public boolean isEmpty() { return labels.isEmpty(); }
    public boolean contains(String address) { return labels.containsKey(address); }

    public java.util.Collection<String> names() { return labels.values(); }
    public String[] addresses() { return labels.keySet().toArray(new String[0]); }

    /** The phone's own name, or its address while Bluetooth is off. */
    public String label(String address) {
        String label = labels.get(address);
        return label == null ? address : label;
    }
}
