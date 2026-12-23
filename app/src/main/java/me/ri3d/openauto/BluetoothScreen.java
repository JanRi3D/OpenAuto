package me.ri3d.openauto;

import android.app.Activity;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.provider.Settings;
import android.widget.Toast;

import me.ri3d.openauto.ui.Dialogs;

/** System screens used when pairing a phone. An adapter may exist without these screens. */
public enum BluetoothScreen {
    DISCOVERABLE(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE),
    ENABLE(BluetoothAdapter.ACTION_REQUEST_ENABLE),
    SETTINGS(Settings.ACTION_BLUETOOTH_SETTINGS);

    private final String action;

    BluetoothScreen(String action) { this.action = action; }

    public void open(Activity activity) {
        if (this != SETTINGS && !Perms.hasBluetooth(activity)) {
            Perms.requestBluetooth(activity);
            return;
        }
        BluetoothScreen opened = launch(request -> {
            Intent intent = new Intent(request);
            if (BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE.equals(request)) {
                intent.putExtra(BluetoothAdapter.EXTRA_DISCOVERABLE_DURATION, 120);
            }
            activity.startActivity(intent);
        });
        if (opened == null) {
            Dialogs.info(activity, activity.getString(R.string.setup_pair), activity.getString(R.string.bt_pair_manually));
        } else if (opened != this) {
            int help = this == ENABLE ? R.string.setup_enable_bt_help : R.string.setup_pair_help;
            Toast.makeText(activity, help, Toast.LENGTH_LONG).show();
        }
    }

    interface Starter { void start(String action); }

    BluetoothScreen launch(Starter starter) {
        try {
            starter.start(action);
            return this;
        } catch (RuntimeException unavailable) {
            // Some radios only supply the Bluetooth settings page or a separate pairing app.
            return this == SETTINGS ? null : SETTINGS.launch(starter);
        }
    }
}
