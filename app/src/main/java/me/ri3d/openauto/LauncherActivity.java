package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.content.res.Resources;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbManager;
import android.net.wifi.SupplicantState;
import android.net.wifi.WifiInfo;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.os.SystemClock;
import android.view.View;
import android.widget.TextView;

import me.ri3d.openauto.carplay.CarPlayActivity;
import me.ri3d.openauto.carplay.CarPlayManager;
import me.ri3d.openauto.settings.DashboardStyle;
import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.transport.UsbKinds;
import me.ri3d.openauto.ui.ClockView;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.Ui;
import me.ri3d.openauto.wireless.AutomaticSetup;
import me.ri3d.openauto.wireless.ManualAddress;
import me.ri3d.openauto.wireless.ManualLaunch;
import me.ri3d.openauto.wireless.Startup;

/** Dashboard with one launch target per connection mode. */
public class LauncherActivity extends LocalizedActivity implements ConnectionManager.Listener, CarPlayManager.Listener {
    private View wireless, wired, carPlayTile, self;
    private View minimize;
    private View statusBox, statusDot;
    private TextView statusText;
    private TextView videoSummary, audioSummary, bluetoothSummary;
    private ConnectionManager cm;
    private Prefs prefs;
    private TextView launchCancel;
    private ManualLaunch pending;
    private final Runnable countdown = this::launchTick;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_launcher);
        Insets.systemBars(getWindow());
        Insets.fit(findViewById(R.id.root));
        cm = ConnectionManager.get(this);
        prefs = new Prefs(this);
        wireless = findViewById(R.id.tile_wireless);
        wired = findViewById(R.id.tile_wired);
        carPlayTile = findViewById(R.id.tile_carplay);
        self = findViewById(R.id.tile_self);
        statusBox = findViewById(R.id.status_box);
        statusDot = findViewById(R.id.status_dot);
        statusText = (TextView) findViewById(R.id.status_text);
        launchCancel = (TextView) findViewById(R.id.launch_cancel);
        launchCancel.setOnClickListener(v -> cancelLaunch());
        minimize = findViewById(R.id.minimize);

        ((ClockView) findViewById(R.id.clock)).setDateView((TextView) findViewById(R.id.date));
        setMode(wireless, IconView.WIFI, R.string.wireless);
        setMode(wired, IconView.USB, R.string.wired);
        setMode(carPlayTile, IconView.DASHBOARD, R.string.cp_title);
        setMode(self, IconView.SELF, R.string.self_mode);
        if (Build.VERSION.SDK_INT < SelfMode.MIN_SDK_FOR_AA) self.setVisibility(View.GONE);
        videoSummary = shortcut(R.id.quick_video, IconView.MONITOR, R.string.cat_video, SettingsActivity.VIDEO);
        audioSummary = shortcut(R.id.quick_audio, IconView.SPEAKER, R.string.cat_audio, SettingsActivity.AUDIO);
        bluetoothSummary = shortcut(R.id.quick_bluetooth, IconView.BLUETOOTH, R.string.cat_bluetooth, SettingsActivity.BLUETOOTH);

        findViewById(R.id.tile_settings).setOnClickListener(v -> startActivity(new Intent(this, SettingsActivity.class)));
        statusBox.setOnClickListener(v -> Dialogs.info(this, getString(R.string.status_error), cm.detail()));
        self.setOnClickListener(v -> onSelfMode());
        carPlayTile.setOnClickListener(v -> openCarPlay());
        wireless.setOnClickListener(v -> onWireless());
        wireless.setOnLongClickListener(v -> {
            cancelLaunch();
            if (ProjectionOwner.blocksAndroidAuto()) { openCarPlay(); return true; }
            PhonePicker.show(this, true);
            return true;
        });
        wired.setOnClickListener(v -> onWired(null));
        minimize.setOnClickListener(v -> onMinimize());
        Intent launch = getIntent();
        if (savedInstanceState == null && !cm.isBusy() && !ProjectionOwner.blocksAndroidAuto() && prefs.shouldShowSetup()
                && !UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(launch.getAction())
                && !launch.hasExtra("connect_ip") && !launch.hasExtra("dump_threads")) {
            SetupActivity.open(this, SetupActivity.Page.WELCOME);
        }
        if (savedInstanceState == null) {
            prepareLaunch(launch);
            handleUsbIntent(launch);
        }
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
                || cm.isBusy() || prefs.shouldShowSetup()
                || !Startup.canConnect(prefs.connectOnLaunch(), prefs.wirelessAuto(), prefs.manualIp(), prefs.manualPort())) return;
        pending = new ManualLaunch(SystemClock.elapsedRealtime());
    }

    @Override protected void onResume() {
        super.onResume();
        if (pending != null) launchCancel.post(countdown);
    }

    @Override protected void onPause() {
        cancelLaunch();
        super.onPause();
    }

    private void cancelLaunch() {
        if (pending == null) return;
        pending = null;
        launchCancel.removeCallbacks(countdown);
        launchCancel.setVisibility(View.GONE);
        statusDot.setVisibility(View.VISIBLE);
        statusText.setVisibility(View.VISIBLE);
    }

    private void launchTick() {
        if (pending == null) return;
        if (cm.isBusy() || !Startup.canConnect(prefs.connectOnLaunch(), prefs.wirelessAuto(), prefs.manualIp(), prefs.manualPort())) {
            cancelLaunch();
            return;
        }
        int step = pending.tick(SystemClock.elapsedRealtime(), hasWindowFocus() && (prefs.wirelessAuto() || wifiReady()));
        if (step == ManualLaunch.STOP || step == ManualLaunch.CONNECT) {
            cancelLaunch();
            if (step == ManualLaunch.CONNECT && cm.findWiredPhone() == null) onWireless();
            return;
        }
        statusDot.setVisibility(View.GONE);
        statusText.setVisibility(View.GONE);
        launchCancel.setText(step == ManualLaunch.WAITING ? getString(R.string.launch_wait)
                : getString(R.string.launch_countdown, step));
        launchCancel.setVisibility(View.VISIBLE);
        launchCancel.postDelayed(countdown, 500);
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
        if (hasFocus) {
            Insets.systemBars(getWindow());
            bluetoothSummary.setText(bluetoothStatus());
        }
    }

    @Override
    protected void onStart() {
        super.onStart();
        ((ClockView) findViewById(R.id.clock)).refresh();
        String action = prefs.minimize();
        minimize.setVisibility("off".equals(action) ? View.GONE : View.VISIBLE);
        minimize.setContentDescription(getString("close".equals(action) ? R.string.minimize_close : R.string.minimize));
        ((IconView) minimize.findViewById(R.id.minimize_icon)).setIcon("close".equals(action) ? IconView.CLOSE : IconView.MINIMIZE);
        videoSummary.setText(getString(R.string.video_summary, prefs.res(), prefs.fps()));
        audioSummary.setText(prefs.audioMedia()
                ? (prefs.audioSpeech() ? R.string.audio_both : R.string.audio_media_only)
                : (prefs.audioSpeech() ? R.string.audio_voice_only : R.string.off));
        cm.addListener(this);
        CarPlayManager.get(this).addListener(this);
    }

    @Override
    protected void onStop() {
        CarPlayManager.get(this).removeListener(this);
        cm.removeListener(this);
        super.onStop();
    }

    @Override
    public void onConnectionChanged(ConnectionManager m) {
        render();
    }

    @Override public void onCarPlayChanged() { render(); }

    // ---- actions ---------------------------------------------------------------------------------

    private void onWired(UsbDevice device) {
        cancelLaunch();
        if (ProjectionOwner.blocksAndroidAuto()) { openCarPlay(); return; }
        if (!cm.usbHostAvailable()) {
            Dialogs.info(this, getString(R.string.wired), getString(R.string.wired_no_host_help),
                    R.string.setup_wireless, (d, w) -> SetupActivity.open(this, SetupActivity.Page.WIRELESS));
            return;
        }
        if (cm.isBusy()) {
            ProjectionActivity.open(this);
            return;
        }
        cm.clearError();
        if (device == null) device = cm.findWiredPhone();
        if (device != null && UsbKinds.isCarPlayPhone(device)) {
            CarPlayActivity.open(this, device);
            return;
        }
        cm.connectUsb(device);
        if (cm.phase() == ConnectionManager.Phase.ERROR) {
            Dialogs.info(this, getString(R.string.wired), cm.detail());
            return;
        }
        ProjectionActivity.open(this);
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
            cm.clearError();
            cm.startWireless();
        } else {
            if (!manualReady()) {
                SetupActivity.open(this, SetupActivity.Page.WIRELESS);
                return;
            }
            cm.clearError();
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

    private void onSelfMode() {
        cancelLaunch();
        if (ProjectionOwner.blocksAndroidAuto()) { openCarPlay(); return; }
        if (cm.isBusy()) {
            ProjectionActivity.open(this);
            return;
        }
        String reason = SelfMode.unavailableReason(this);
        if (reason != null) {
            Dialogs.info(this, getString(R.string.self_title), reason);
            return;
        }
        Intent aa = SelfMode.openAndroidAuto(this);
        Dialogs.builder(this, R.string.self_title).setMessage(R.string.self_howto)
                .setNegativeButton(R.string.cancel, null)
                .setNeutralButton(R.string.self_open_aa, (d, w) -> { if (aa != null) startActivity(aa); })
                .setPositiveButton(R.string.connect, (d, w) -> {
                    cm.clearError();
                    cm.connectTcp("127.0.0.1", SelfMode.HEAD_UNIT_SERVER_PORT);
                    ProjectionActivity.open(this);
                }).show();
    }

    private void openSettings(int category) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_CATEGORY, category));
    }

    // ---- rendering -----------------------------------------------------------------------------

    private TextView shortcut(int id, int icon, int title, int category) {
        View row = findViewById(id);
        ((IconView) row.findViewById(R.id.icon)).setIcon(icon);
        ((TextView) row.findViewById(R.id.label)).setText(title);
        row.setOnClickListener(v -> openSettings(category));
        return (TextView) row.findViewById(R.id.value);
    }

    @SuppressLint("MissingPermission") // Perms.hasBluetooth() checked before reading adapter state
    private int bluetoothStatus() {
        try {
            BluetoothAdapter adapter = BluetoothAdapter.getDefaultAdapter();
            if (adapter == null) return R.string.bt_unavailable;
            if (!Perms.hasBluetooth(this)) return R.string.bt_allow;
            return adapter.isEnabled() ? R.string.on : R.string.off;
        } catch (RuntimeException e) {
            return R.string.unknown;
        }
    }

    private void render() {
        int accent = DashboardStyle.accent(prefs.raw().getInt(Prefs.ACCENT, 0));
        for (int id : new int[]{R.id.quick_video, R.id.quick_audio, R.id.quick_bluetooth}) {
            ((IconView) findViewById(id).findViewById(R.id.icon)).setColor(accent);
        }
        boolean usbHost = cm.usbHostAvailable();
        UsbDevice wiredPhone = usbHost ? cm.findWiredPhone() : null;
        boolean phoneOnUsb = wiredPhone != null;
        boolean carPlay = ProjectionOwner.CARPLAY.active();
        if (phoneOnUsb || cm.isBusy() || carPlay) cancelLaunch();
        String wifiHint;
        if (prefs.wirelessAuto()) {
            wifiHint = getString(AutomaticSetup.check(this) == AutomaticSetup.READY
                    ? R.string.wireless_auto_waiting : R.string.setup_resume);
        } else {
            wifiHint = manualReady() ? getString(R.string.wireless_tap_manual, prefs.manualIp())
                    : getString(R.string.wireless_setup_first);
        }
        int usbHint = !usbHost ? R.string.wired_no_host : !phoneOnUsb ? R.string.wired_plug_in
                : UsbKinds.isCarPlayPhone(wiredPhone) ? R.string.wired_iphone : R.string.wired_found;

        // A live session takes precedence over another phone on the USB port.
        View primary = phoneOnUsb ? wired : wireless;
        if (cm.isBusy()) primary = cm.isUsb() ? wired : cm.isSelfMode() ? self : wireless;
        if (carPlay) primary = carPlayTile;
        styleMode(wireless, primary, wifiHint);
        styleMode(wired, primary, getString(usbHint));
        styleMode(carPlayTile, primary, getString(carPlay ? R.string.cp_return : R.string.cp_hint));
        styleMode(self, primary, getString(R.string.self_mode_sub));

        int label;
        int indicator = R.color.accent;
        boolean details = false;
        switch (cm.phase()) {
            case PROJECTING:
            case READY:
                label = R.string.status_connected;
                indicator = R.color.connected;
                break;
            case ERROR:
                details = cm.detail() != null;
                label = details ? R.string.status_error_details : R.string.status_error;
                indicator = R.color.danger;
                break;
            case RECONNECTING:
                label = R.string.status_reconnecting;
                break;
            case IDLE:
                label = phoneOnUsb ? R.string.status_phone_usb : R.string.status_no_phone;
                indicator = phoneOnUsb ? R.color.connected : R.color.muted;
                break;
            default:
                label = R.string.status_connecting;
        }
        if (carPlay) {
            label = R.string.cp_notification;
            indicator = R.color.accent;
            details = false;
        }
        statusBox.setClickable(details);
        statusBox.setFocusable(details);
        String phone = cm.isConnected() && cm.session() != null ? cm.session().phoneLabel() : "";
        statusText.setText(phone.isEmpty() ? getString(label) : getString(R.string.connected_to, phone));
        statusText.setTextColor(getResources().getColor(indicator == R.color.connected ? R.color.fg : indicator));
        int color = getResources().getColor(indicator);
        Ui.dot(statusDot, color, indicator == R.color.muted ? 0 : color);
    }

    private void setMode(View tile, int icon, int title) {
        ((IconView) tile.findViewById(R.id.icon)).setIcon(icon);
        ((TextView) tile.findViewById(R.id.title)).setText(title);
    }

    private void styleMode(View tile, View primary, String hint) {
        boolean accent = tile == primary;
        if (accent && cm.isBusy()) {
            hint = getString(cm.isConnected() ? R.string.status_return
                    : cm.phase() == ConnectionManager.Phase.WIRELESS_WAITING ? R.string.wireless_waiting
                    : R.string.status_connecting);
        }
        Resources r = getResources();
        int fg = r.getColor(accent ? R.color.on_accent : R.color.fg);
        int sub = r.getColor(accent ? R.color.on_accent_sub : R.color.muted);
        int palette = prefs.raw().getInt(Prefs.ACCENT, 0);
        if (accent && palette > 0) DashboardStyle.apply(tile, palette);
        else tile.setBackgroundResource(accent ? R.drawable.bg_tile_accent : R.drawable.bg_tile);
        ((IconView) tile.findViewById(R.id.icon)).setColor(accent ? fg : DashboardStyle.accent(palette));
        ((IconView) tile.findViewById(R.id.arrow)).setColor(sub);
        ((TextView) tile.findViewById(R.id.title)).setTextColor(fg);
        TextView status = (TextView) tile.findViewById(R.id.status);
        status.setText(hint);
        status.setTextColor(sub);
    }
}
