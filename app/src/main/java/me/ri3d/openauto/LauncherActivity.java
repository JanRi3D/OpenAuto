package me.ri3d.openauto;

import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;

import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.carplay.CarPlayActivity;
import me.ri3d.openauto.carplay.CarPlayIdentityStore;
import me.ri3d.openauto.carplay.CarPlayManager;
import me.ri3d.openauto.media.NowPlaying;
import me.ri3d.openauto.settings.MixerDialog;
import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.transport.UsbKinds;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.ScenePage;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.wireless.AutomaticSetup;
import me.ri3d.openauto.wireless.ManualAddress;
import me.ri3d.openauto.wireless.ManualLaunch;
import me.ri3d.openauto.wireless.Startup;

/** Dashboard. The coloured button always connects or returns to the phone that makes sense right now. */
public class LauncherActivity extends LocalizedActivity implements ConnectionManager.Listener, CarPlayManager.Listener {
    private static final String LAUNCHING = "launching";
    private ScenePage page;
    private ConnectionManager cm;
    private Prefs prefs;
    private ManualLaunch pending;
    private int countdown; // seconds, or ManualLaunch.WAITING
    private final Runnable tick = this::launchTick;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        page = ScenePage.create(this);
        cm = ConnectionManager.get(this);
        prefs = new Prefs(this);
        page.clock().setOnMinute(this::render); // the colours follow the time of day
        Intent launch = getIntent();
        if (savedInstanceState == null && !cm.isBusy() && !ProjectionOwner.blocksAndroidAuto() && prefs.shouldShowSetup()
                && !UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(launch.getAction())
                && !launch.hasExtra("connect_ip") && !launch.hasExtra("dump_threads")) {
            SetupActivity.open(this, SetupActivity.Page.WELCOME);
        }
        if (savedInstanceState == null || savedInstanceState.getBoolean(LAUNCHING)) prepareLaunch(launch);
        if (savedInstanceState == null) handleUsbIntent(launch);
    }

    @Override
    protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        prepareLaunch(intent);
        handleUsbIntent(intent);
    }

    /** Only an explicit launcher start can schedule a connection. Returning from a child screen cannot. */
    private void prepareLaunch(Intent intent) {
        cancelLaunch();
        if (ProjectionOwner.blocksAndroidAuto()) return;
        boolean home = intent.hasCategory(Intent.CATEGORY_HOME);
        if (home && cm.isConnected()) {
            ProjectionActivity.open(this);
            return;
        }
        if (!Intent.ACTION_MAIN.equals(intent.getAction()) || (!home && !intent.hasCategory(Intent.CATEGORY_LAUNCHER))
                || (intent.getFlags() & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) != 0
                || intent.hasExtra("connect_ip") || intent.hasExtra("dump_threads")
                || cm.isBusy() || prefs.shouldShowSetup() || !canLaunch()) return;
        pending = new ManualLaunch(SystemClock.elapsedRealtime());
        countdown = ManualLaunch.WAITING;
    }

    private boolean canLaunch() {
        return Startup.canConnect(prefs.connectOnLaunch(), prefs.wirelessAuto(), prefs.manualIp(), prefs.manualPort());
    }

    @Override protected void onResume() {
        super.onResume();
        if (pending != null) page.post(tick);
    }

    @Override protected void onPause() {
        page.removeCallbacks(tick);
        if (!isChangingConfigurations()) cancelLaunch(); // otherwise the new instance starts it again
        super.onPause();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean(LAUNCHING, pending != null);
        super.onSaveInstanceState(state);
    }

    @Override protected boolean followsSize() { return true; }

    private void cancelLaunch() {
        if (pending == null) return;
        pending = null;
        page.removeCallbacks(tick);
        render();
    }

    private void launchTick() {
        if (pending == null) return;
        if (cm.isBusy() || !canLaunch()) {
            cancelLaunch();
            return;
        }
        int step = pending.tick(SystemClock.elapsedRealtime(), hasWindowFocus() && (prefs.wirelessAuto() || wifiReady()));
        if (step == ManualLaunch.STOP || step == ManualLaunch.CONNECT) {
            cancelLaunch();
            if (step == ManualLaunch.CONNECT && wiredPhone() == null) onWireless();
            return;
        }
        countdown = step;
        render();
        page.postDelayed(tick, 500);
    }

    @SuppressWarnings("deprecation") // Also works on legacy radios. No SSID or location access needed.
    private boolean wifiReady() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            WifiInfo info = wifi == null ? null : wifi.getConnectionInfo();
            return info != null && info.getSupplicantState() == SupplicantState.COMPLETED;
        } catch (RuntimeException unavailable) {
            return false;
        }
    }

    /**
     * Launched by UsbAttachActivity for a newly attached phone, or started with
     * {@code --es connect_ip <ip> [--ei connect_port <port>]} (adb/test automation) to connect over TCP.
     */
    private void handleUsbIntent(Intent intent) {
        if (intent == null) return;
        if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) {
            UsbDevice device = cm.autoStartPhone(intent);
            if (device != null) {
                if (cm.phase().waitingForWirelessPhone()) cm.stop();
                onWired(device);
            }
            return;
        }
        if (intent.getBooleanExtra("dump_threads", false)) {
            intent.removeExtra("dump_threads");
            ConnectionManager.dumpThreads();
        }
        String ip = intent.getStringExtra("connect_ip");
        if (ip != null && !cm.isBusy() && !ProjectionOwner.blocksAndroidAuto()) {
            intent.removeExtra("connect_ip");
            cm.clearError();
            cm.connectTcp(ip, intent.getIntExtra("connect_port", Prefs.DEFAULT_PORT));
            ProjectionActivity.open(this);
        }
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        cm.setUiFocused(hasFocus); // a system dialog (USB permission) in front of us takes the focus
        if (hasFocus) Insets.systemBars(getWindow());
    }

    @Override
    protected void onStart() {
        super.onStart();
        cm.addListener(this);
        CarPlayManager.get(this).addListener(this);
        page.clock().refresh();
    }

    @Override
    protected void onStop() {
        CarPlayManager.get(this).removeListener(this);
        cm.removeListener(this);
        super.onStop();
    }

    @Override public void onConnectionChanged(ConnectionManager m) { render(); }
    @Override public void onTrackChanged(ConnectionManager m) { render(); }
    @Override public void onCarPlayChanged() { render(); }

    // ---- actions ---------------------------------------------------------------------------------

    /** An iPhone needs a certificate. Without one it is none of the dashboard's business. */
    private UsbDevice wiredPhone() {
        UsbDevice device = cm.usbHostAvailable() ? cm.findWiredPhone() : null;
        return device != null && UsbKinds.isCarPlayPhone(device) && !canCarPlay() ? null : device;
    }

    private boolean canCarPlay() { return new CarPlayIdentityStore(this).provisioned(); }

    private void onWired(UsbDevice device) {
        cancelLaunch();
        if (ProjectionOwner.blocksAndroidAuto()) { openCarPlay(); return; }
        if (cm.isBusy()) {
            ProjectionActivity.open(this);
            return;
        }
        if (device == null) device = wiredPhone();
        if (device == null) {
            SetupActivity.open(this, SetupActivity.Page.WIRED);
        } else if (!UsbKinds.isCarPlayPhone(device)) {
            cm.connectUsb(device);
            ProjectionActivity.open(this);
        } else if (canCarPlay()) {
            cm.clearError();
            CarPlayActivity.open(this, device);
        } else {
            openSettings(SettingsActivity.CARPLAY);
        }
    }

    private boolean manualReady() {
        return ManualAddress.validHost(prefs.manualIp()) && prefs.manualPort() >= 1 && prefs.manualPort() <= 65535;
    }

    private void onWireless() {
        cancelLaunch();
        if (ProjectionOwner.blocksAndroidAuto()) { openCarPlay(); return; }
        if (cm.isBusy()) {
            ProjectionActivity.open(this);
            return;
        }
        if (prefs.wirelessAuto()) {
            String savedPhone = prefs.btPhone();
            if (AutomaticSetup.check(this) != AutomaticSetup.READY ||
                    (savedPhone != null && !new PairedPhones(this).contains(savedPhone))) {
                SetupActivity.open(this, SetupActivity.Page.AUTOMATIC);
                return;
            }
            cm.startWireless();
        } else {
            if (!manualReady()) {
                SetupActivity.open(this, SetupActivity.Page.WIRELESS);
                return;
            }
            cm.connectTcp(prefs.manualIp(), prefs.manualPort());
        }
        ProjectionActivity.open(this);
    }

    /** Header button, Settings › General › Minimize button: leave the session running, or end it and close (or hidden). */
    private void onMinimize() {
        if ("close".equals(prefs.minimize())) {
            CarPlayManager.get(this).stop();
            cm.stop();
            if (Build.VERSION.SDK_INT >= 21) finishAndRemoveTask(); else finish();
        } else {
            moveTaskToBack(true);
        }
    }

    private void openCarPlay() {
        cancelLaunch();
        CarPlayActivity.open(this, null);
    }

    private void openSettings(int category) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_CATEGORY, category));
    }

    // ---- rendering -----------------------------------------------------------------------------

    private void render() {
        boolean carPlay = ProjectionOwner.CARPLAY.active();
        UsbDevice usb = carPlay || cm.isBusy() ? null : wiredPhone();
        if (pending != null && (usb != null || carPlay || cm.isBusy())) {
            cancelLaunch(); // renders again
            return;
        }
        Skin skin = Skin.current(this);
        if (page.skin() != skin) page.setSkin(skin);
        if (carPlay) carPlayRunning();
        else if (cm.isBusy()) running();
        else ready(usb);
    }

    private void header() {
        page.header(null, null);
        page.button(IconView.SLIDERS, R.string.settings, v -> openSettings(SettingsActivity.GENERAL));
        if ("off".equals(prefs.minimize())) return;
        boolean close = "close".equals(prefs.minimize());
        page.button(close ? IconView.CLOSE : IconView.MINIMIZE, close ? R.string.minimize_close : R.string.minimize,
                v -> onMinimize());
    }

    private void ready(UsbDevice usb) {
        boolean iPhone = usb != null && UsbKinds.isCarPlayPhone(usb);
        boolean wireless = prefs.wirelessAuto() || manualReady();
        boolean failed = cm.phase() == ConnectionManager.Phase.ERROR;
        String saved = wireless ? cm.savedTitle(this) : null;
        if (usb != null) {
            page.hero(getString(R.string.home_usb), getString(iPhone ? R.string.home_iphone : R.string.home_android), null);
        } else if (!wireless) {
            page.hero(null, getString(R.string.home_none), getString(R.string.home_none_hint));
        } else {
            String above = getString(pending == null ? (failed ? R.string.link_failed : R.string.home_last)
                    : R.string.home_wait_wifi);
            if (pending != null && countdown > 0) {
                above = countdown == 1 ? getString(R.string.home_countdown_one) : getString(R.string.home_countdown, countdown);
            }
            page.hero(above, saved, null);
        }
        page.rise(ScenePage.LOW);
        boolean certificate = canCarPlay();
        if (!page.begin("ready", usb == null ? "" : usb.getDeviceName(), saved, failed, pending != null, certificate, prefs.minimize())) return;
        header();

        View main;
        if (usb != null) {
            main = page.main(IconView.USB, getString(iPhone ? R.string.wired_iphone : R.string.wired_found), null, v -> onWired(usb));
        } else if (wireless) {
            main = page.main(failed ? IconView.RETRY : prefs.wirelessAuto() ? IconView.BLUETOOTH : IconView.WIFI, getString(
                    failed ? R.string.link_retry : pending == null ? R.string.connect : R.string.home_now), null, v -> onWireless());
        } else {
            main = page.main(IconView.PLUS, getString(R.string.home_setup), null,
                    v -> SetupActivity.open(this, SetupActivity.Page.WIRELESS));
        }
        main.setOnLongClickListener(v -> {
            cancelLaunch();
            PhoneChoices.ask(this);
            return true;
        });

        if (pending != null) page.option(IconView.CLOSE, getString(R.string.home_stop), null, v -> cancelLaunch());
        page.heading(getString(R.string.home_other));
        if (usb != null && wireless) {
            page.option(IconView.WIFI, saved, getString(R.string.home_over_wifi), v -> onWireless());
        }
        if (usb == null) {
            boolean host = cm.usbHostAvailable();
            page.option(IconView.USB, getString(R.string.home_cable),
                    getString(host ? R.string.home_cable_note : R.string.home_cable_none), v -> onWired(null));
        }
        if (certificate && !iPhone) {
            page.option(IconView.PHONE, getString(R.string.home_iphone), getString(R.string.home_iphone_note), v -> openCarPlay());
        }
        if (pending == null && Build.VERSION.SDK_INT >= SelfMode.MIN_SDK_FOR_AA) {
            page.option(IconView.SELF, getString(R.string.home_self), getString(R.string.home_self_note), v -> {
                cancelLaunch();
                SetupActivity.open(this, SetupActivity.Page.SELF);
            });
        }
        if (wireless) page.option(IconView.PLUS, getString(R.string.home_new), getString(R.string.home_new_note), v -> {
            cancelLaunch();
            SetupActivity.open(this, SetupActivity.Page.WELCOME);
        });
    }

    /** Connected, or on the way there while the user came back here. */
    private void running() {
        boolean connected = cm.isConnected();
        String name = cm.phoneTitle(this);
        page.hero(getString(connected ? R.string.status_connected : R.string.link_to), name, getString(
                cm.isUsb() ? R.string.home_via_usb : cm.isSelfMode() ? R.string.home_via_self : R.string.home_via_wifi));
        page.rise(connected ? ScenePage.HIGH : ScenePage.HIGH / 3f);
        NowPlaying track = connected ? cm.nowPlaying() : null;
        boolean song = track != null && track.title() != null && !track.title().isEmpty();
        boolean playing = track != null && track.playing();
        if (!page.begin("running", connected, name, song ? track.title() + "/" + track.artist() : "",
                song && track.art() != null, playing, prefs.minimize())) return;
        header();
        page.main(IconView.ARROW_RIGHT, getString(R.string.status_return), null, v -> ProjectionActivity.open(this));
        if (connected) {
            if (song) page.song(track.art(), track.title(), track.artist());
            page.controls(new int[]{IconView.PREVIOUS, playing ? IconView.PAUSE : IconView.PLAY, IconView.NEXT},
                    new int[]{R.string.track_previous, R.string.track_toggle, R.string.track_next},
                    i -> cm.click(i == 0 ? Wire.BTN_PREV : i == 1 ? Wire.BTN_TOGGLE_PLAY : Wire.BTN_NEXT));
        }
        page.space();
        if (connected) page.option(IconView.SPEAKER, getString(R.string.mixer), null, v -> new MixerDialog(this).show());
        page.option(IconView.CLOSE, connected ? getString(R.string.home_disconnect, name) : getString(R.string.cancel), null, v -> cm.stop());
    }

    private void carPlayRunning() {
        boolean projecting = CarPlayManager.get(this).getProjecting();
        page.hero(getString(projecting ? R.string.status_connected : R.string.link_to), getString(R.string.home_iphone),
                getString(R.string.cp_title));
        page.rise(projecting ? ScenePage.HIGH : ScenePage.HIGH / 3f);
        if (!page.begin("carplay", prefs.minimize())) return;
        header();
        page.main(IconView.ARROW_RIGHT, getString(R.string.cp_return), null, v -> openCarPlay());
        page.space();
        page.option(IconView.CLOSE, getString(R.string.home_disconnect, getString(R.string.home_iphone)), null,
                v -> CarPlayManager.get(this).stop());
    }
}
