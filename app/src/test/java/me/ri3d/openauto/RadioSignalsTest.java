package me.ri3d.openauto;

import android.app.Activity;
import android.app.Application;
import android.app.Dialog;
import android.content.Intent;
import android.os.Handler;
import android.os.Looper;
import android.os.SystemClock;
import android.view.KeyEvent;

import org.junit.After;
import org.junit.Before;
import org.junit.Test;
import org.junit.runner.RunWith;
import org.robolectric.Robolectric;
import org.robolectric.RobolectricTestRunner;
import org.robolectric.RuntimeEnvironment;
import org.robolectric.annotation.Config;
import org.robolectric.shadows.ShadowDialog;
import org.robolectric.util.ReflectionHelpers;

import java.util.Collections;
import java.util.concurrent.TimeUnit;

import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.input.RadioKeys;
import me.ri3d.openauto.settings.AmbientLight;
import me.ri3d.openauto.settings.ButtonMapping;
import me.ri3d.openauto.settings.Prefs;

import static org.junit.Assert.*;
import static org.robolectric.Shadows.shadowOf;

/** Broadcasts of a radio's own software: the ignition opens OpenAuto, buttons can be learned. */
@RunWith(RobolectricTestRunner.class)
@Config(sdk = 28)
public class RadioSignalsTest {
    private static final String ACC = "com.fyt.boot.ACCON", KEY = "com.microntek.irkeyDown";
    private Application app;
    private Prefs prefs;

    @Before public void setUp() {
        app = RuntimeEnvironment.getApplication();
        prefs = new Prefs(app);
        prefs.reset();
        prefs.finishSetup();
        ReflectionHelpers.setStaticField(StartupReceiver.class, "lastStart", -30000L);
        SystemClock.setCurrentTimeMillis(60000);
        shadowOf(app).clearNextStartedActivities();
    }

    /** The next test class has an app of its own, but may share these statics. */
    @After public void forgetTheApp() {
        AmbientLight.stop();
        ConnectionManager manager = ReflectionHelpers.getStaticField(ConnectionManager.class, "instance");
        if (manager == null) return;
        ReflectionHelpers.<Handler>getField(manager, "sender").getLooper().quit();
        ReflectionHelpers.setStaticField(ConnectionManager.class, "instance", null);
    }

    private Intent started() {
        shadowOf(Looper.getMainLooper()).idle();
        return shadowOf(app).getNextStartedActivity();
    }

    private void send(String action) { app.sendBroadcast(new Intent(action)); }

    @Test public void ignitionOpensOpenAutoOnceAndOnlyWhenAsked() {
        send(ACC);
        assertNull(started());
        prefs.put(Prefs.BOOT, true);
        send(ACC);
        Intent opened = started();
        assertNotNull(opened);
        assertEquals(LauncherActivity.class.getName(), opened.getComponent().getClassName());
        SystemClock.setCurrentTimeMillis(60000 + 20000);
        send("android.intent.action.QUICKBOOT_POWERON"); // the same start of the car
        assertNull(started());
        SystemClock.setCurrentTimeMillis(60000 + 31000);
        send("android.intent.action.QUICKBOOT_POWERON");
        assertNotNull(started());
    }

    @Test public void otherBroadcastsDoNothing() {
        prefs.put(Prefs.BOOT, true);
        new StartupReceiver().onReceive(app, new Intent("com.fyt.boot.ACCOFF"));
        new StartupReceiver().onReceive(app, new Intent());
        assertNull(started());
    }

    private Dialog learn(Activity host) {
        Dialog dialog = new ButtonMapping(host, prefs, () -> { }).listen();
        shadowOf(Looper.getMainLooper()).idle();
        return dialog;
    }

    private void press(int code) {
        app.sendBroadcast(new Intent(KEY).putExtra("keyCode", code));
        shadowOf(Looper.getMainLooper()).idle();
    }

    @Test public void aRadioButtonIsLearnedFromItsFirstMessage() {
        Dialog dialog = learn(Robolectric.buildActivity(Activity.class).setup().get());
        press(22);
        press(23); // a release with a number of its own
        assertTrue(dialog.isShowing());
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
        assertFalse(dialog.isShowing());
        Dialog choice = ShadowDialog.getLatestDialog();
        assertNotSame(dialog, choice);
        assertTrue(choice.isShowing());
    }

    @Test public void anAndroidKeyWinsOverTheMessageOfTheSamePress() {
        Dialog dialog = learn(Robolectric.buildActivity(Activity.class).setup().get());
        press(22);
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_DOWN, KeyEvent.KEYCODE_MEDIA_NEXT));
        shadowOf(Looper.getMainLooper()).idleFor(500, TimeUnit.MILLISECONDS);
        assertTrue("still waiting for the release", dialog.isShowing());
        dialog.dispatchKeyEvent(new KeyEvent(KeyEvent.ACTION_UP, KeyEvent.KEYCODE_MEDIA_NEXT));
        assertFalse(dialog.isShowing());
    }

    @Test public void nobodyListensAfterTheDialog() {
        int before = shadowOf(app).getRegisteredReceivers().size();
        Dialog dialog = learn(Robolectric.buildActivity(Activity.class).setup().get());
        assertEquals(before + 1, shadowOf(app).getRegisteredReceivers().size());
        dialog.dismiss();
        shadowOf(Looper.getMainLooper()).idle();
        assertEquals(before, shadowOf(app).getRegisteredReceivers().size());
        RadioKeys keys = new RadioKeys(app, id -> fail(id));
        keys.close();
        keys.close();
        press(22);
    }

    @Test public void learnedButtonsAreKeptApartFromAndroidKeys() {
        String id = KEY + " keyCode=22";
        prefs.mapRadioKey(id, Wire.BTN_CALL);
        assertEquals(Wire.BTN_CALL, prefs.radioKey(id));
        assertEquals(Collections.singleton(id), prefs.radioKeys());
        assertTrue(prefs.mappedButtons().isEmpty());
        prefs.mapRadioKey(id, 0);
        assertTrue(prefs.radioKeys().isEmpty());
    }

    @Test public void theSettingsPagesOpenInEveryNightMode() {
        prefs.put(Prefs.WIRELESS_AUTO, true);
        prefs.mapRadioKey(KEY + " keyCode=22", Wire.BTN_NEXT);
        for (int page : new int[]{SettingsActivity.GENERAL, SettingsActivity.INPUT, SettingsActivity.WIRELESS}) open(page);
        for (String mode : new String[]{"day", "night", "auto", "sunset", "system", "sensor", "unknown"}) {
            prefs.put(Prefs.NIGHT, mode);
            open(SettingsActivity.VIDEO);
        }
    }

    private void open(int page) {
        Robolectric.buildActivity(SettingsActivity.class, new Intent().putExtra(SettingsActivity.EXTRA_CATEGORY, page))
                .setup().pause().stop().destroy();
    }
}
