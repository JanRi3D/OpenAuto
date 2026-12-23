package me.ri3d.openauto;

import android.content.Context;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbConfiguration;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbEndpoint;
import android.hardware.usb.UsbInterface;
import android.hardware.usb.UsbManager;
import android.net.Uri;
import android.os.Handler;
import android.os.Parcelable;

import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadow.api.Shadow;
import org.robolectric.shadows.ShadowPackageManager;
import org.robolectric.shadows.ShadowUsbManager;
import org.robolectric.util.ReflectionHelpers;

import java.io.ByteArrayInputStream;
import java.security.KeyPair;
import java.security.KeyPairGenerator;
import java.security.spec.ECGenParameterSpec;

import me.ri3d.openauto.carplay.CarPlayActivity;
import me.ri3d.openauto.carplay.CarPlayIdentityStore;
import me.ri3d.openauto.carplay.auth.LocalMfiAuthenticatorTest;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.transport.UsbKinds;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;
import static org.robolectric.util.ReflectionHelpers.ClassParameter.from;
import static org.robolectric.util.ReflectionHelpers.callConstructor;
import static org.robolectric.util.ReflectionHelpers.callInstanceMethod;

/** Exercise framework USB objects, including the bulk endpoints missing from Android's XML filter. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28, manifest = Config.NONE)
public class UsbPhoneDetectionTest {
    private static final int APPLE = 0x05AC;

    @Test public void appleNeedsUsbMuxWithBothBulkDirectionsOnTheSameInterface() {
        UsbInterface ptp = iface(6, 1, 1);
        UsbInterface mux = iface(255, 254, 2, bulk(4), bulk(0x85));
        UsbDevice iphone = device("iphone", APPLE, ptp, mux);
        assertTrue(UsbKinds.isCarPlayPhone(iphone));
        assertFalse(UsbKinds.looksLikePhone(iphone));
        assertTrue(UsbKinds.isCarPlayPhone(device("other endpoints", APPLE,
                iface(255, 254, 2, bulk(3), bulk(0x84)))));
        assertFalse(UsbKinds.isCarPlayPhone(device("other vendor", 0x16C0, mux)));
        assertFalse(UsbKinds.isCarPlayPhone(device("PTP only", APPLE, ptp)));
        assertFalse(UsbKinds.isCarPlayPhone(device("empty", APPLE, iface(255, 254, 2))));
        assertFalse(UsbKinds.isCarPlayPhone(device("split", APPLE,
                iface(255, 254, 2, bulk(4)), iface(255, 254, 2, bulk(0x85)))));
        assertFalse(UsbKinds.isCarPlayPhone(device("Ethernet", APPLE, iface(255, 253, 1, bulk(4), bulk(0x85)))));
    }

    @Test public void dashboardPrefersAndroidButAutoStartHonorsTheGrantedLiveAttachment() {
        Context app = RuntimeEnvironment.getApplication();
        ShadowPackageManager packages = Shadow.extract(app.getPackageManager());
        packages.setSystemFeature(PackageManager.FEATURE_USB_HOST, true);
        ShadowUsbManager usb = Shadow.extract(app.getSystemService(Context.USB_SERVICE));
        UsbDevice iphone = device("iphone", APPLE, iface(255, 254, 2, bulk(4), bulk(0x85)));
        UsbDevice android = device("android", 0x18D1, iface(6, 1, 1));
        Intent attached = attachment(iphone);
        ConnectionManager manager = callConstructor(ConnectionManager.class, from(Context.class, app));
        try {
            assertNull(manager.findWiredPhone());
            usb.addOrUpdateUsbDevice(iphone, false);
            assertNull(manager.autoStartPhone(attached));
            assertNull(manager.findUsbCandidate());
            assertSame(iphone, manager.findWiredPhone());
            usb.addOrUpdateUsbDevice(iphone, true);
            usb.addOrUpdateUsbDevice(android, true);
            assertSame(android, manager.findWiredPhone());
            assertSame(iphone, manager.findCarPlayCandidate());
            assertSame(iphone, manager.autoStartPhone(attached));
            assertSame(android, manager.autoStartPhone(attachment(android)));
            assertNull(manager.autoStartPhone(attachment(iphone).setAction(UsbManager.ACTION_USB_DEVICE_DETACHED)));
            assertNull(manager.autoStartPhone(new Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED)));
            assertNull(manager.autoStartPhone(attachment(device("iphone", 0x18D1, iface(6, 1, 1)))));
            assertNull(manager.autoStartPhone(attachment(iphone).addFlags(Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY)));
            packages.setSystemFeature(PackageManager.FEATURE_USB_HOST, false);
            assertNull(manager.autoStartPhone(attached));
            packages.setSystemFeature(PackageManager.FEATURE_USB_HOST, true);
            new Prefs(app).raw().edit().putBoolean(Prefs.AUTO_START, false).apply();
            assertNull(manager.autoStartPhone(attached));
            new Prefs(app).raw().edit().putBoolean(Prefs.AUTO_START, true).apply();
            assertTrue(ProjectionOwner.CARPLAY.acquire());
            assertNull(manager.autoStartPhone(attached));
            ProjectionOwner.CARPLAY.release();
            assertSame(iphone, manager.autoStartPhone(attached));
            // Same address, VID and PID, but the live device lacks the endpoints in the intent.
            usb.addOrUpdateUsbDevice(device("iphone", APPLE, iface(255, 254, 2, bulk(4))), true);
            assertNull(manager.autoStartPhone(attached));
            assertNull(manager.findCarPlayCandidate());
            usb.removeUsbDevice(iphone);
            assertNull(manager.autoStartPhone(attached));
        } finally {
            ProjectionOwner.CARPLAY.release();
            app.unregisterReceiver(ReflectionHelpers.getField(manager, "usbReceiver"));
            ReflectionHelpers.<Handler>getField(manager, "sender").getLooper().quit();
        }
    }

    @Test public void grantedIphoneAttachmentOpensCarPlayWithoutStartingAndroidAuto() throws Exception {
        Context app = RuntimeEnvironment.getApplication();
        ShadowPackageManager packages = Shadow.extract(app.getPackageManager());
        packages.setSystemFeature(PackageManager.FEATURE_USB_HOST, true);
        ShadowUsbManager usb = Shadow.extract(app.getSystemService(Context.USB_SERVICE));
        UsbDevice iphone = device("iphone", APPLE, iface(255, 254, 2, bulk(4), bulk(0x85)));
        usb.addOrUpdateUsbDevice(iphone, true);
        ConnectionManager manager = ConnectionManager.get(app);
        try {
            UsbAttachActivity chooser = Robolectric.buildActivity(UsbAttachActivity.class, attachment(iphone))
                    .create().get();
            Intent forwarded = shadowOf(chooser).getNextStartedActivity();
            assertEquals(LauncherActivity.class.getName(), forwarded.getComponent().getClassName());
            // Exercise the warm-launch path without inflating the dashboard in the JVM.
            LauncherActivity launcher = Robolectric.buildActivity(LauncherActivity.class).get();
            ReflectionHelpers.setField(launcher, "cm", manager);
            launcher.onNewIntent(forwarded);
            Intent settings = shadowOf(launcher).getNextStartedActivity();
            assertEquals("Without a certificate CarPlay cannot start", SettingsActivity.class.getName(),
                    settings.getComponent().getClassName());
            assertEquals(SettingsActivity.CARPLAY, settings.getIntExtra(SettingsActivity.EXTRA_CATEGORY, -1));
            addIdentity(app);
            launcher.onNewIntent(forwarded);
            Intent receiver = shadowOf(launcher).getNextStartedActivity();
            assertEquals(CarPlayActivity.class.getName(), receiver.getComponent().getClassName());
            assertEquals(iphone.getDeviceName(), receiver.getStringExtra("wired_phone"));
            assertEquals(ConnectionManager.Phase.IDLE, manager.phase());
            assertFalse(ProjectionOwner.ANDROID_AUTO.active());
        } finally {
            app.unregisterReceiver(ReflectionHelpers.getField(manager, "usbReceiver"));
            ReflectionHelpers.<Handler>getField(manager, "sender").getLooper().quit();
            ReflectionHelpers.setStaticField(ConnectionManager.class, "instance", null);
        }
    }

    private static void addIdentity(Context app) throws Exception {
        KeyPairGenerator generator = KeyPairGenerator.getInstance("EC");
        generator.initialize(new ECGenParameterSpec("secp256r1"));
        KeyPair pair = generator.generateKeyPair();
        Uri certificate = Uri.parse("content://local.test/1"), key = Uri.parse("content://local.test/2");
        shadowOf(app.getContentResolver()).registerInputStream(certificate,
                new ByteArrayInputStream(LocalMfiAuthenticatorTest.pkcs7(
                        LocalMfiAuthenticatorTest.certificate(pair.getPublic().getEncoded()))));
        shadowOf(app.getContentResolver()).registerInputStream(key,
                new ByteArrayInputStream(pair.getPrivate().getEncoded()));
        new CarPlayIdentityStore(app).importIdentity(certificate, key);
    }

    private static Intent attachment(UsbDevice device) {
        return new Intent(UsbManager.ACTION_USB_DEVICE_ATTACHED).putExtra(UsbManager.EXTRA_DEVICE, device);
    }

    // Framework constructors and setters for these immutable descriptors are hidden on API 28.
    private static UsbDevice device(String name, int vendor, UsbInterface... interfaces) {
        UsbDevice device = callConstructor(UsbDevice.class, from(String.class, name), from(int.class, vendor),
                from(int.class, 0x12A8), from(int.class, 0), from(int.class, 0), from(int.class, 0),
                from(String.class, null), from(String.class, null), from(String.class, "1.0"), from(String.class, null));
        UsbConfiguration config = callConstructor(UsbConfiguration.class, from(int.class, 1),
                from(String.class, null), from(int.class, 128), from(int.class, 50));
        callInstanceMethod(config, "setInterfaces", from(Parcelable[].class, interfaces));
        callInstanceMethod(device, "setConfigurations", from(Parcelable[].class, new Parcelable[]{config}));
        return device;
    }

    private static UsbInterface iface(int cls, int sub, int protocol, UsbEndpoint... endpoints) {
        UsbInterface iface = callConstructor(UsbInterface.class, from(int.class, 1), from(int.class, 0),
                from(String.class, null), from(int.class, cls), from(int.class, sub), from(int.class, protocol));
        callInstanceMethod(iface, "setEndpoints", from(Parcelable[].class, endpoints));
        return iface;
    }

    private static UsbEndpoint bulk(int address) {
        return callConstructor(UsbEndpoint.class, from(int.class, address), from(int.class, 2),
                from(int.class, 512), from(int.class, 0));
    }
}
