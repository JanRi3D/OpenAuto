package me.ri3d.openauto;

import android.app.Activity;
import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.os.Bundle;

/** Android's USB chooser grants access and starts this activity even if OpenAuto was closed. */
public final class UsbAttachActivity extends Activity {
    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        Intent intent = getIntent();
        if (state == null && UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            UsbDevice phone = ConnectionManager.get(this).autoStartPhone(intent);
            if (phone != null) {
                startActivity(new Intent(this, LauncherActivity.class)
                        .setAction(UsbManager.ACTION_USB_DEVICE_ATTACHED)
                        .putExtra(UsbManager.EXTRA_DEVICE, phone)
                        .addFlags(Intent.FLAG_ACTIVITY_NEW_TASK));
            }
        }
        finish();
    }

    /** Opting out also removes OpenAuto from Android's USB chooser. Manual USB still works. */
    static void setEnabled(Context context, boolean enabled) {
        ComponentName component = new ComponentName(context, UsbAttachActivity.class);
        PackageManager pm = context.getPackageManager();
        int state = enabled ? PackageManager.COMPONENT_ENABLED_STATE_DEFAULT
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED;
        if (pm.getComponentEnabledSetting(component) != state) {
            pm.setComponentEnabledSetting(component, state, PackageManager.DONT_KILL_APP);
        }
    }
}
