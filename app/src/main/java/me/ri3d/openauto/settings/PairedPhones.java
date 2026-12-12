package me.ri3d.openauto.settings;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.bluetooth.BluetoothDevice;
import android.content.Context;

import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Set;

import me.ri3d.openauto.Perms;
import me.ri3d.openauto.R;
import me.ri3d.openauto.ui.Dialogs;

/** Snapshot of the system pairings. A null selection lets any paired phone connect. */
public final class PairedPhones {
    public interface OnSelection { void select(String address); }

    private final Map<String, String> labels = new LinkedHashMap<>();
    private final String any;

    @SuppressLint("MissingPermission")
    public PairedPhones(Context context) {
        any = context.getString(R.string.bt_phone_any);
        if (!Perms.hasBluetooth(context)) return;
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null || !adapter.isEnabled()) return;
            Set<BluetoothDevice> paired = adapter.getBondedDevices();
            if (paired == null) return;
            for (BluetoothDevice device : paired) {
                String address = device.getAddress();
                String name = device.getName();
                labels.put(address, name == null ? address : name + " · " + address);
            }
        } catch (RuntimeException ignored) {
            // Access or adapter state can change while the system is returning the list.
        }
    }

    public boolean isEmpty() { return labels.isEmpty(); }
    public boolean contains(String address) { return labels.containsKey(address); }

    public String label(String address) {
        if (address == null) return any;
        String label = labels.get(address);
        return label == null ? address : label;
    }

    public void choose(Activity activity, OnSelection listener) {
        select(activity, any, listener);
    }
    public void chooseTrigger(Activity activity, OnSelection listener) {
        select(activity, activity.getString(R.string.trigger_disabled), listener);
    }
    private void select(Activity activity, String first, OnSelection listener) {
        String[] addresses = labels.keySet().toArray(new String[0]);
        String[] choices = new String[addresses.length + 1];
        choices[0] = first;
        for (int i = 0; i < addresses.length; i++) choices[i + 1] = label(addresses[i]);
        Dialogs.builder(activity, R.string.bt_pick_title).setItems(choices,
                (d, index) -> listener.select(index == 0 ? null : addresses[index - 1])).show();
    }
}
