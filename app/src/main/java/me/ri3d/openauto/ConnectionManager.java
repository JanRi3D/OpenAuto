package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.PendingIntent;
import android.bluetooth.BluetoothAdapter;
import android.content.BroadcastReceiver;
import android.content.Context;
import android.content.Intent;
import android.content.IntentFilter;
import android.content.SharedPreferences;
import android.content.pm.PackageManager;
import android.hardware.usb.UsbDevice;
import android.hardware.usb.UsbDeviceConnection;
import android.hardware.usb.UsbManager;
import android.os.Build;
import android.os.Debug;
import android.os.Handler;
import android.os.HandlerThread;
import android.os.Looper;
import android.os.SystemClock;
import android.util.DisplayMetrics;
import android.util.Log;
import android.view.Surface;

import java.io.IOException;
import java.net.Socket;
import java.security.SecureRandom;
import java.util.ArrayDeque;
import java.util.ArrayList;
import java.util.List;
import java.util.Locale;
import java.util.Map;

import me.ri3d.openauto.aa.NativeTls;
import me.ri3d.openauto.aa.NavChannel;
import me.ri3d.openauto.aa.Session;
import me.ri3d.openauto.aa.TlsCredentials;
import me.ri3d.openauto.aa.VideoGeometry;
import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.diag.DeviceInfo;
import me.ri3d.openauto.input.TrackButtons;
import me.ri3d.openauto.media.AndroidMedia;
import me.ri3d.openauto.media.VideoDecoder;
import me.ri3d.openauto.media.RadioAudio;
import me.ri3d.openauto.media.NowPlaying;
import me.ri3d.openauto.media.AudioMix;
import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.settings.NightMode;
import me.ri3d.openauto.settings.Place;
import me.ri3d.openauto.transport.Aoa;
import me.ri3d.openauto.transport.TcpTransport;
import me.ri3d.openauto.transport.Transport;
import me.ri3d.openauto.transport.UsbKinds;
import me.ri3d.openauto.transport.UsbTransport;
import me.ri3d.openauto.wireless.Hotspot;
import me.ri3d.openauto.wireless.ManualAddress;
import me.ri3d.openauto.wireless.PlaybackRecovery;
import me.ri3d.openauto.wireless.PlaybackProfile;
import me.ri3d.openauto.wireless.LinkInfo;
import me.ri3d.openauto.wireless.DirectGroup;
import me.ri3d.openauto.diag.Decoders;
import me.ri3d.openauto.wireless.WirelessServer;

/**
 * App-wide owner of the single active connection attempt. Runs the USB accessory handshake, opens
 * transports, creates one {@link Session} per attempt and publishes its state on the main thread.
 * Callbacks from a session that is no longer the current one are ignored.
 */
public final class ConnectionManager implements Session.Listener {
    private static final String TAG = "Connection";
    private static final String ACTION_USB_PERMISSION = "me.ri3d.openauto.USB_PERMISSION";
    /** Next turn for dashboards (OpenDashboard); sticky, so a dashboard started later still gets it. */
    private static final String ACTION_NAV = "me.ri3d.openauto.NAV";
    private static final int SWITCH_TIMEOUT_MS = 10000;

    public enum Phase {
        IDLE, USB_PERMISSION, USB_SWITCHING, HOTSPOT, WIRELESS_WAITING, CONNECTING, VERSION,
        HANDSHAKE, DISCOVERY, READY, PROJECTING, RECONNECTING, ERROR;

        boolean waitingForWirelessPhone() { return this == HOTSPOT || this == WIRELESS_WAITING; }
    }

    public interface Listener {
        void onConnectionChanged(ConnectionManager m);
        default void onProjectionVisibilityChanged(ConnectionManager m) { }
        default void onTrackChanged(ConnectionManager m) { }
    }

    private static ConnectionManager instance;

    public static synchronized ConnectionManager get(Context ctx) {
        if (instance == null) instance = new ConnectionManager(ctx.getApplicationContext());
        return instance;
    }

    private final Context app;
    private final Handler main = new Handler(Looper.getMainLooper());
    private final Prefs prefs;
    private final UsbManager usb;
    private final List<Listener> listeners = new ArrayList<>();
    private final ArrayDeque<String> log = new ArrayDeque<>();

    private TlsCredentials creds;
    private volatile Session session;
    private AndroidMedia media;
    private Surface surface;
    private int surfaceCrop;
    private boolean nativeTlsTried;
    private Phase phase = Phase.IDLE;
    private String detail;
    private String lastError;
    private boolean usbMode;
    private boolean wirelessMode;
    private Hotspot hotspot;
    private WirelessServer wireless;
    private boolean userStopped, switchingPhone;
    private final PlaybackRecovery recovery = new PlaybackRecovery();
    private int recoveryId;
    private boolean reconnecting;
    private boolean forcePcm, forceAvc;
    private LinkInfo link;
    private String linkKey;
    private String manualHost;
    private int manualPort;
    private int tcpAttempt;
    private long switchStartedAt;
    private String permissionDevice;
    private boolean permissionAsked;
    private long permissionSince;
    private volatile boolean uiFocused = true;
    private Runnable switchTimeout, pollAccessory;

    // Everything the UI sends to the phone (touch, keys, focus, shutdown, night mode) goes through this
    // thread: a socket or USB write on the UI thread is a NetworkOnMainThreadException on modern Android.
    private static final int MSG_TOUCH = 1, MSG_BUTTON = 2, MSG_SCROLL = 3;
    private final Handler sender;
    private RadioGps gps;
    private RadioAudio radioAudio;
    private NowPlaying nowPlaying;
    private TrackButtons trackButtons = new TrackButtons();
    private boolean inCall;
    private volatile int areaW, areaH; // size of the projection stage in pixels, once known

    @SuppressLint("UnspecifiedRegisterReceiverFlag") // flag passed on API 33+; older APIs have no flag parameter
    private ConnectionManager(Context app) {
        this.app = app;
        prefs = new Prefs(app);
        HandlerThread sendThread = new HandlerThread("aa-ui-send");
        sendThread.start();
        sender = new Handler(sendThread.getLooper(), msg -> {
            Session ses = session;
            if (ses == null || msg.obj != ses || ses.isClosed() || !ses.input.isBound()) return true;
            if (msg.what == MSG_TOUCH) {
                ses.input.touch(msg.arg1 & 0xFF, msg.arg2 >>> 16, msg.arg2 & 0xFFFF, msg.arg1 >>> 8);
            } else if (msg.what == MSG_BUTTON) {
                ses.input.button(msg.arg1, true);
                ses.input.button(msg.arg1, false);
            } else if (msg.what == MSG_SCROLL) ses.input.scroll(msg.arg1);
            return true;
        });
        usb = (UsbManager) app.getSystemService(Context.USB_SERVICE);
        IntentFilter f = new IntentFilter(ACTION_USB_PERMISSION);
        f.addAction(UsbManager.ACTION_USB_DEVICE_ATTACHED);
        f.addAction(UsbManager.ACTION_USB_DEVICE_DETACHED);
        if (Build.VERSION.SDK_INT >= 33) {
            // System broadcasts and our own PendingIntent reach a non-exported receiver.
            app.registerReceiver(usbReceiver, f, Context.RECEIVER_NOT_EXPORTED);
        } else {
            app.registerReceiver(usbReceiver, f);
        }
    }

    // ---- observation ---------------------------------------------------------------------------

    public void addListener(Listener l) {
        if (!listeners.contains(l)) listeners.add(l);
    }

    public void removeListener(Listener l) {
        listeners.remove(l);
    }

    public Phase phase() { return phase; }
    public String detail() { return detail; }
    public String lastError() { return lastError; }
    public Session session() { return session; }
    public AndroidMedia media() { return media; }
    public void applyMix(AudioMix mix) {
        if (media != null) media.setMix(mix);
    }
    public boolean isBusy() { return phase != Phase.IDLE && phase != Phase.ERROR; }
    public boolean isUsb() { return usbMode; }
    /** After a drop, until the phone is back or the attempts are used up. */
    boolean isReconnecting() { return reconnecting && !isConnected(); }
    public boolean isSelfMode() { return !usbMode && !wirelessMode && "127.0.0.1".equals(manualHost); }

    public synchronized List<String> logLines() {
        return new ArrayList<>(log);
    }

    private void setPhase(Phase p, String d) {
        if (p == Phase.IDLE || p == Phase.ERROR) ProjectionOwner.ANDROID_AUTO.release();
        boolean resumed = p == Phase.PROJECTING && phase != Phase.PROJECTING;
        phase = p;
        detail = d;
        if (p == Phase.ERROR) lastError = d;
        addLog(p + (d == null ? "" : ": " + d));
        for (Listener l : new ArrayList<>(listeners)) l.onConnectionChanged(this);
        if (resumed) bringProjectionToFront();
    }

    /** Video started (first time or after a reconnect): make sure the projection screen is showing. */
    private void bringProjectionToFront() {
        // The projection activity registers this handler while visible. Relaunching its singleTask
        // instance at first video would dismiss a permission prompt that is already on top of it.
        if (leaveProjection != null) return;
        try {
            Intent i = new Intent(app, ProjectionActivity.class);
            i.addFlags(Intent.FLAG_ACTIVITY_NEW_TASK | Intent.FLAG_ACTIVITY_REORDER_TO_FRONT);
            app.startActivity(i);
        } catch (RuntimeException e) {
            addLog("could not open the projection screen: " + e.getMessage()); // Android 10+ background-start limits
        }
    }

    synchronized void addLog(String line) {
        Log.i(TAG, line);
        log.addLast(timestamp() + " " + line);
        while (log.size() > 300) log.removeFirst();
    }

    private static String timestamp() {
        long ms = System.currentTimeMillis() % 86400000L;
        return String.format(Locale.US, "%02d:%02d:%02d.%03d", ms / 3600000, (ms / 60000) % 60, (ms / 1000) % 60, ms % 1000);
    }

    // ---- USB -----------------------------------------------------------------------------------

    /**
     * A phone we might switch to accessory mode; accessory devices first. Head units have internal USB
     * devices (radio tuners, hubs), so only devices that look like a phone count (see UsbKinds).
     */
    public UsbDevice findUsbCandidate() {
        return findUsbCandidate(false);
    }

    /** Dashboard default when multiple phones are present. USB attachment uses the named device. */
    public UsbDevice findWiredPhone() {
        return findUsbCandidate(true);
    }

    private UsbDevice findUsbCandidate(boolean includeCarPlay) {
        if (usb == null) return null;
        UsbDevice android = null;
        UsbDevice iphone = null;
        for (UsbDevice d : usb.getDeviceList().values()) {
            if (Aoa.isAccessory(d)) return d;
            if (android == null && UsbKinds.looksLikePhone(d)) android = d;
            if (includeCarPlay && iphone == null && UsbKinds.isCarPlayPhone(d)) iphone = d;
        }
        return android != null ? android : iphone;
    }

    /** Descriptor discovery only. A manual connection can request permission after selection. */
    public UsbDevice findCarPlayCandidate() {
        if (usb == null) return null;
        for (UsbDevice device : usb.getDeviceList().values()) {
            if (UsbKinds.isCarPlayPhone(device)) return device;
        }
        return null;
    }

    public boolean usbHostAvailable() {
        return usb != null && app.getPackageManager().hasSystemFeature(PackageManager.FEATURE_USB_HOST);
    }

    static boolean canAutoStartUsb(Phase phase, boolean enabled, int flags) {
        // A cable takes priority while still waiting for a wireless phone. Once a connection
        // starts, its own receiver handles re-enumeration without relaunching the dashboard.
        return enabled && (flags & Intent.FLAG_ACTIVITY_LAUNCHED_FROM_HISTORY) == 0
                && (phase == Phase.IDLE || phase == Phase.ERROR || phase.waitingForWirelessPhone());
    }

    /** Recheck the device and grant as the phone may disappear between the chooser and launcher. */
    UsbDevice autoStartPhone(Intent intent) {
        if (intent == null || !UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(intent.getAction())) return null;
        if (ProjectionOwner.blocksAndroidAuto()) return null;
        if (!canAutoStartUsb(phase, prefs.autoStart(), intent.getFlags()) || !usbHostAvailable()) return null;
        Object extra = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
        if (!(extra instanceof UsbDevice)) return null;
        UsbDevice attached = (UsbDevice) extra;
        UsbDevice live = usb.getDeviceList().get(attached.getDeviceName());
        if (live == null || live.getVendorId() != attached.getVendorId() || live.getProductId() != attached.getProductId()
                || !usb.hasPermission(live)) return null;
        return UsbKinds.looksLikePhone(live) || UsbKinds.isCarPlayPhone(live) ? live : null;
    }

    private boolean beginAndroidAuto() {
        if (isBusy()) return false;
        if (ProjectionOwner.ANDROID_AUTO.acquire()) return true;
        setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.cp_busy));
        return false;
    }

    /** Starts the wired flow with the given device, or with the first candidate found. */
    public void connectUsb(UsbDevice device) {
        if (!beginAndroidAuto()) return;
        resetRecovery();
        userStopped = false;
        usbMode = true;
        wirelessMode = false;
        if (device == null) device = findUsbCandidate();
        if (device == null) {
            setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_no_usb_device));
            return;
        }
        proceedUsb(device);
    }

    private void proceedUsb(UsbDevice device) {
        main.removeCallbacks(permissionPoll);
        if (!UsbKinds.looksLikePhone(device)) {
            setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_no_usb_device));
            return;
        }
        if (!usb.hasPermission(device)) {
            awaitUsbPermission(device);
            return;
        }
        if (Aoa.isAccessory(device)) {
            openAccessory(device);
        } else {
            switchToAccessory(device);
        }
    }

    /**
     * Waits for USB permission by whichever route it arrives. A phone that re-enumerated in accessory
     * mode matches the manifest's device filter, so Android asks "open with this app?" by itself and
     * grants the permission with the answer. Our own request then only put a second dialog on screen,
     * and a real head unit sat here until the user cancelled, because the broadcast for our request never
     * came. So the permission itself is polled, and we ask only when no dialog of Android's has
     * taken the window focus from our screen.
     */
    private void awaitUsbPermission(UsbDevice device) {
        setPhase(Phase.USB_PERMISSION, device.getDeviceName());
        permissionDevice = device.getDeviceName();
        permissionAsked = false;
        permissionSince = System.currentTimeMillis();
        if (!Aoa.isAccessory(device)) requestUsbPermission(device);
        main.postDelayed(permissionPoll, 300);
    }

    private void requestUsbPermission(UsbDevice device) {
        permissionAsked = true;
        Intent i = new Intent(ACTION_USB_PERMISSION);
        i.setPackage(app.getPackageName());
        int flags = Build.VERSION.SDK_INT >= 31 ? PendingIntent.FLAG_MUTABLE : 0;
        usb.requestPermission(device, PendingIntent.getBroadcast(app, 0, i, flags));
    }

    private final Runnable permissionPoll = new Runnable() {
        @Override
        public void run() {
            if (phase != Phase.USB_PERMISSION) return;
            UsbDevice d = usb.getDeviceList().get(permissionDevice);
            if (d == null) {
                setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_usb_detached));
                return;
            }
            if (usb.hasPermission(d)) {
                proceedUsb(d);
                return;
            }
            if (!permissionAsked && uiFocused && System.currentTimeMillis() - permissionSince > 1500) requestUsbPermission(d);
            main.postDelayed(this, 300);
        }
    };

    /** Whether one of our screens has the window focus, i.e. no system dialog is in front of it. */
    public void setUiFocused(boolean focused) {
        uiFocused = focused;
    }

    private void openAccessory(UsbDevice device) {
        cancelSwitchWait();
        try {
            Transport t = UsbTransport.open(usb, device);
            startSession(t);
        } catch (IOException e) {
            setPhase(Phase.ERROR, e.getMessage());
        }
    }

    private void switchToAccessory(final UsbDevice device) {
        setPhase(Phase.USB_SWITCHING, device.getDeviceName());
        new Thread(() -> {
            String err = null;
            UsbDeviceConnection c = usb.openDevice(device);
            if (c == null) {
                err = "openDevice failed";
            } else {
                try {
                    int v = Aoa.protocolVersion(c);
                    addLog("AOA protocol " + v + " on " + device.getDeviceName());
                    Aoa.start(c);
                } catch (IOException e) {
                    err = e.getMessage();
                } finally {
                    c.close();
                }
            }
            final String error = err;
            main.post(() -> {
                if (phase != Phase.USB_SWITCHING) return;
                if (error != null) {
                    setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_aoa, error));
                    return;
                }
                // The phone now re-enumerates as 18D1:2D00/2D01; ATTACHED arrives via the receiver.
                // Poll as a fallback for devices that deliver the broadcast late or not at all.
                switchStartedAt = System.currentTimeMillis();
                pollAccessory = () -> {
                    if (phase != Phase.USB_SWITCHING) return;
                    UsbDevice acc = findUsbCandidate();
                    if (acc != null && Aoa.isAccessory(acc)) {
                        proceedUsb(acc);
                    } else if (System.currentTimeMillis() - switchStartedAt > SWITCH_TIMEOUT_MS) {
                        setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_aoa_timeout));
                    } else {
                        main.postDelayed(pollAccessory, 500);
                    }
                };
                main.postDelayed(pollAccessory, 700);
            });
        }, "aoa-switch").start();
    }

    private void cancelSwitchWait() {
        if (pollAccessory != null) main.removeCallbacks(pollAccessory);
        pollAccessory = null;
    }

    private final BroadcastReceiver usbReceiver = new BroadcastReceiver() {
        @Override
        public void onReceive(Context context, Intent intent) {
            String action = intent.getAction();
            UsbDevice device = intent.getParcelableExtra(UsbManager.EXTRA_DEVICE);
            if (ACTION_USB_PERMISSION.equals(action)) {
                boolean granted = intent.getBooleanExtra(UsbManager.EXTRA_PERMISSION_GRANTED, false);
                if (phase != Phase.USB_PERMISSION) return;
                if (!granted || device == null) {
                    setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_usb_permission));
                } else {
                    proceedUsb(device);
                }
            } else if (UsbManager.ACTION_USB_DEVICE_ATTACHED.equals(action) && device != null) {
                addLog("USB attached " + device.getDeviceName() + " " + Integer.toHexString(device.getVendorId()) + ":" + Integer.toHexString(device.getProductId()));
                if (phase == Phase.USB_SWITCHING && Aoa.isAccessory(device)) {
                    proceedUsb(device);
                } else if (phase == Phase.IDLE || phase == Phase.ERROR) {
                    for (Listener l : new ArrayList<>(listeners)) l.onConnectionChanged(ConnectionManager.this);
                }
            } else if (UsbManager.ACTION_USB_DEVICE_DETACHED.equals(action) && device != null) {
                addLog("USB detached " + device.getDeviceName());
                if (session != null && usbMode && Aoa.isAccessory(device)) {
                    session.close(LocalizedActivity.strings(app).getString(R.string.err_usb_detached));
                } else if (phase == Phase.IDLE || phase == Phase.ERROR) {
                    for (Listener l : new ArrayList<>(listeners)) l.onConnectionChanged(ConnectionManager.this);
                }
            }
        }
    };

    // ---- TCP -----------------------------------------------------------------------------------

    /** Manual Wi-Fi mode and Self Mode: connect to a phone whose head-unit server is listening. */
    public void connectTcp(final String host, final int port) {
        if (!beginAndroidAuto()) return;
        resetRecovery();
        dial(host, port);
    }

    private void dial(final String host, final int port) {
        userStopped = false;
        usbMode = false;
        wirelessMode = false;
        manualHost = host;
        manualPort = port;
        final String endpoint = ManualAddress.endpoint(host, port);
        final int attempt = ++tcpAttempt;
        setPhase(Phase.CONNECTING, endpoint);
        new Thread(() -> {
            try {
                final Transport t = TcpTransport.connect(host, port, 8000);
                main.post(() -> {
                    if (phase != Phase.CONNECTING || attempt != tcpAttempt) {
                        try { t.close(); } catch (IOException ignored) { }
                        return;
                    }
                    startSession(t);
                });
            } catch (IOException | IllegalArgumentException | SecurityException e) {
                main.post(() -> {
                    if (phase != Phase.CONNECTING || attempt != tcpAttempt) return;
                    addLog("TCP " + endpoint + ": " + e);
                    String reason = isSelfMode() ? LocalizedActivity.strings(app).getString(R.string.err_self_tcp)
                            : LocalizedActivity.strings(app).getString(R.string.err_tcp);
                    if (!reconnecting || !retryDropped(reason, false)) setPhase(Phase.ERROR, reason);
                });
            }
        }, "tcp-connect").start();
    }

    /** Retry exactly the address from the failed session, including a non-default port. */
    public void retryManual() {
        if (phase == Phase.ERROR && !usbMode && !wirelessMode && manualHost != null) {
            connectTcp(manualHost, manualPort);
        }
    }

    // ---- automatic wireless ------------------------------------------------------------------------

    /**
     * Bluetooth handshake + hotspot + TCP 5288, with the phone chosen in Settings or,
     * by default, any paired phone.
     */
    @SuppressLint("MissingPermission") // Perms.hasBluetooth() checked first
    public void startWireless() {
        if (!beginAndroidAuto()) return;
        userStopped = false;
        resetRecovery();
        usbMode = false;
        wirelessMode = true;
        if (!Perms.hasBluetooth(app)) { setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.bt_permission)); return; }
        if (prefs.direct() ? !DirectGroup.supported(app) : !Hotspot.supported(app)) { setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_hotspot_unsupported)); return; }
        if (!Perms.hasHotspot(app)) { setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_location_permission)); return; }
        // The guide asks the user to enable Bluetooth. It can still turn off between screens.
        final BluetoothAdapter bt;
        try {
            bt = BluetoothAdapter.getDefaultAdapter();
            if (bt == null) { setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_bt_none)); return; }
            if (!bt.isEnabled()) { setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_bt_off)); return; }
        } catch (SecurityException e) {
            setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.bt_permission));
            return;
        }
        setPhase(Phase.HOTSPOT, null);
        startHotspot(bt);
    }

    private void startHotspot(final BluetoothAdapter adapter) {
        final String phoneMac = prefs.btPhone();
        if (Build.VERSION.SDK_INT < 26 && (prefs.apSsid() == null || prefs.apPass() == null)) {
            SecureRandom rnd = new SecureRandom();
            prefs.put(Prefs.AP_SSID, "OPENAUTO-" + Integer.toHexString(0x1000 + rnd.nextInt(0xEFFF)).toUpperCase(Locale.ROOT));
            prefs.put(Prefs.AP_PASS, String.format(Locale.ROOT, "%016x", rnd.nextLong()));
        }
        final Hotspot h = hotspot = new Hotspot(app);
        Hotspot.Callback callback = new Hotspot.Callback() {
            @Override
            public void onStarted(String ssid, String passphrase, String bssid, String ip) {
                if (h != hotspot || phase != Phase.HOTSPOT) {
                    // Stopped before the hotspot came up. Release it now: nobody else holds it, and Android 8+
                    // refuses the next start while this app still has a local-only hotspot.
                    h.stop();
                    return;
                }
                wireless = new WirelessServer(new WirelessServer.Listener() {
                    @Override public void onLog(String line) { addLog(line); }
                    @Override public void onPhone(final Socket socket) {
                        main.post(() -> {
                            if (h != hotspot || phase != Phase.WIRELESS_WAITING) { try { socket.close(); } catch (IOException ignored) { } return; }
                            try {
                                startSession(new TcpTransport(socket, "Wi-Fi " + socket.getInetAddress().getHostAddress()));
                            } catch (IOException e) {
                                stopWireless();
                                setPhase(Phase.ERROR, e.getMessage());
                            }
                        });
                    }
                    @Override public void onFailed(final String reason) {
                        main.post(() -> {
                            if (h != hotspot || phase != Phase.WIRELESS_WAITING) return;
                            stopWireless();
                            setPhase(Phase.ERROR, reason);
                        });
                    }
                });
                try {
                    lastWifiInfo = new WirelessServer.WifiInfo(ssid, passphrase, bssid, ip,
                            WirelessServer.TCP_PORT);
                    wireless.start(adapter, lastWifiInfo, phoneMac, prefs.wakePhone());
                    setPhase(Phase.WIRELESS_WAITING, ssid);
                } catch (IOException | SecurityException e) {
                    stopWireless();
                    setPhase(Phase.ERROR, e.getMessage());
                }
            }

            @Override
            public void onFailed(String reason) {
                if (h != hotspot) return; // an earlier attempt's
                stopWireless();
                // Also while waiting: Android 8+ can withdraw a running local-only hotspot (e.g. for tethering).
                if (phase == Phase.HOTSPOT || phase == Phase.WIRELESS_WAITING) setPhase(Phase.ERROR, reason);
            }
        };
        if (prefs.direct()) h.startDirect(prefs.raw().getBoolean(Prefs.PREFER_5, true), callback);
        else h.start(prefs.apSsid(), prefs.apPass(), callback);
    }

    private void stopWireless() {
        if (wireless != null) { wireless.stop(); wireless = null; }
        if (hotspot != null) { hotspot.stop(); hotspot = null; }
    }

    public boolean wirelessCapable() {
        return DeviceInfo.hasBluetooth() && (prefs.direct() ? DirectGroup.supported(app) : Hotspot.supported(app));
    }

    // ---- session ------------------------------------------------------------------------------

    private synchronized TlsCredentials credentials() throws IOException {
        if (creds == null) {
            creds = TlsCredentials.load(app.getAssets().open("tls/headunit-cert.pem"), app.getAssets().open("tls/headunit-key.pk8.pem"));
        }
        return creds;
    }

    /**
     * Tries the device's own OpenSSL once per process; not for the UI thread. A flag on disk survives a
     * native crash inside a vendor's library, so a device that cannot do this is not tried again
     * (Settings › General › Help and reset › Reset settings clears the flag).
     */
    public synchronized void prepareNativeTls() {
        if (nativeTlsTried) return;
        nativeTlsTried = true;
        if (Build.VERSION.SDK_INT > NativeTls.MAX_SDK) {
            NativeTls.init(Build.VERSION.SDK_INT, null); // only records why it is not used
            return;
        }
        SharedPreferences sp = prefs.raw();
        if (sp.getBoolean(Prefs.NATIVE_TLS_PROBING, false)) {
            NativeTls.disable("its self-test did not finish last time");
        } else {
            try {
                sp.edit().putBoolean(Prefs.NATIVE_TLS_PROBING, true).commit();
                NativeTls.init(Build.VERSION.SDK_INT, credentials());
                sp.edit().putBoolean(Prefs.NATIVE_TLS_PROBING, false).commit();
            } catch (IOException e) {
                NativeTls.disable(e.getMessage());
            }
        }
        addLog("tls: system OpenSSL " + (NativeTls.usable() ? "in use: " : "not used: ") + NativeTls.status());
    }

    /** Throughput of the system-OpenSSL engine in MB/s for Diagnostics, or -1 when it is not in use. */
    public double nativeTlsSpeed() {
        prepareNativeTls();
        if (!NativeTls.usable()) return -1;
        try {
            return NativeTls.selfTest(credentials(), 400);
        } catch (IOException e) {
            return -1;
        }
    }

    private boolean gpsTarget(Transport t) {
        if (usbMode) return true;
        if (!(t instanceof TcpTransport)) return false;
        TcpTransport tcp = (TcpTransport) t;
        // Check the connected addresses, since a hostname can also resolve to this radio.
        if (!RadioGps.externalPeer(tcp.peerAddress(), tcp.localAddress())) return false;
        // A launch intent can supply an unsaved TCP endpoint.
        return wirelessMode || RadioGps.savedEndpoint(manualHost, manualPort, prefs.manualIp(), prefs.manualPort());
    }

    private void startSession(Transport t) {
        try {
            credentials();
        } catch (Exception e) {
            try { t.close(); } catch (IOException ignored) { }
            if (wirelessMode) stopWireless();
            setPhase(Phase.ERROR, LocalizedActivity.strings(app).getString(R.string.err_credentials, e.getMessage()));
            return;
        }
        media = new AndroidMedia(app);
        media.setMix(prefs.audioMix());
        radioAudio = new RadioAudio(app, media, prefs.raw());
        media.video.preferSoftware = "sw".equals(prefs.decoder());
        media.video.setSurface(surface, surfaceCrop);
        final Session.Config cfg = new Session.Config();
        cfg.wifi = !isUsb() && !isSelfMode();
        link = cfg.wifi && !wirelessMode ? LinkInfo.station(app) : new LinkInfo(hotspot == null ? 0 : hotspot.frequency(), 0);
        linkKey = wirelessMode ? "bt/" + prefs.btPhone() : ManualAddress.endpoint(manualHost == null ? "" : manualHost, manualPort);
        boolean degraded = linkKey.equals(prefs.raw().getString(Prefs.RETRY_QUALITY, ""));
        PlaybackProfile profile = new PlaybackProfile(prefs.res(), prefs.fps(), link.frequency, link.signal,
                cfg.wifi && prefs.autoQuality(), degraded);
        cfg.setResolution(profile.height);
        cfg.fpsEnum = profile.fps == 60 ? Wire.FPS_60 : Wire.FPS_30;
        cfg.hevc = cfg.wifi && !forceAvc && prefs.hevc() && Decoders.hevcAvailable();
        if (cfg.hevc) media.video.useHevc();
        applyVideo(cfg);
        final AndroidMedia m = media;
        m.video.setMargins(cfg.marginWidth, cfg.marginHeight);
        cfg.beforeDiscovery = () -> { // the projection stage may have been measured since
            applyVideo(cfg);
            m.video.setMargins(cfg.marginWidth, cfg.marginHeight);
        };
        cfg.prepareTls = this::prepareNativeTls;
        media.video.enablePacing(cfg.wifi);
        if (cfg.wifi) media.video.enableStallRecovery();
        if (cfg.wifi && prefs.adaptiveAudio()) media.mediaAudio.enableAdaptiveMusic();
        cfg.dpi = prefs.dpi();
        cfg.media = prefs.audioMedia();
        cfg.aac = cfg.wifi && cfg.media && (prefs.aac() || (profile.compress && Build.VERSION.SDK_INT >= 21)) && !forcePcm;
        if (cfg.wifi) addLog("Wi-Fi" + link + " · " + profile.height + "p/" + profile.fps
                + (cfg.hevc ? " HEVC" : " AVC") + (cfg.aac ? " AAC" : " PCM"));
        cfg.speech = prefs.audioSpeech();
        cfg.gps = prefs.radioGps() && Perms.hasGps(app) && gpsTarget(t) && RadioGps.supported(app);
        if (cfg.gps) gps = new RadioGps(app, sender, prefs, radioAudio);
        cfg.calls = prefs.raw().getBoolean(Prefs.CALLS, false) && !isSelfMode();
        cfg.nowPlaying = Build.VERSION.SDK_INT >= 21 && prefs.raw().getBoolean(Prefs.NOW_PLAYING, false) && !isSelfMode();
        // Always declare the microphone: a real phone closes the connection right after discovery when the
        // head unit has no audio input channel. Whether capture actually starts is decided when it asks.
        cfg.mic = true;
        media.mic.enabled = prefs.mic();
        if (NightMode.SUNSET.equals(prefs.night())) Place.refresh(app, this::nightModeChanged);
        cfg.night = isNight();
        cfg.nightSource = this::isNight;
        cfg.carSerial = Build.SERIAL == null ? "OPENAUTO" : Build.SERIAL;
        cfg.model = Build.MODEL;
        cfg.manufacturer = Build.MANUFACTURER;
        cfg.desktopHeadUnit = prefs.youTube();
        if (cfg.desktopHeadUnit) addLog("YouTube is on: shown to the phone as Desktop Head Unit");
        try { cfg.swVersion = app.getPackageManager().getPackageInfo(app.getPackageName(), 0).versionName; } catch (Exception ignored) { }
        session = new Session(t, creds, cfg, media, this);
        trackButtons = new TrackButtons();
        if (Build.VERSION.SDK_INT >= 21 && cfg.nowPlaying) {
            Session current = session;
            try { nowPlaying = new NowPlaying(app, code -> {
                if (current == session && !current.isClosed() && prefs.mediaKeys()) click(code);
            }, () -> {
                for (Listener listener : new ArrayList<>(listeners)) listener.onTrackChanged(this);
            }); } catch (RuntimeException unavailable) { addLog("System media controls unavailable"); }
        }
        publishNav(navOff()); // clears a route left behind by a session that died with the process
        ProjectionService.start(app, cfg.wifi && !wirelessMode); // a client lock has no effect on a hosted hotspot
        setPhase(Phase.CONNECTING, t.describe());
        session.start();
    }

    /** Resolution from the settings and margins that give the content area the shape of the projection stage. */
    private void applyVideo(Session.Config cfg) {
        int w = areaW, h = areaH;
        if (w <= 0 || h <= 0) {
            w = prefs.areaW();
            h = prefs.areaH();
        }
        if (w <= 0 || h <= 0) { // never measured: assume the whole display, landscape
            DisplayMetrics m = app.getResources().getDisplayMetrics();
            w = Math.max(m.widthPixels, m.heightPixels);
            h = Math.min(m.widthPixels, m.heightPixels);
        }
        // "Bars": no margins, the whole frame is shown with bars beside it instead of being cropped.
        int[] margins = "bars".equals(prefs.fit()) ? new int[]{0, 0} : VideoGeometry.margins(cfg.videoWidth, cfg.videoHeight, w, h);
        cfg.marginWidth = margins[0];
        cfg.marginHeight = margins[1];
    }

    /** The video config a session started now would use; lets the projection screen lay out before connecting. */
    public Session.Config previewConfig() {
        Session.Config cfg = new Session.Config();
        cfg.setResolution(prefs.res());
        applyVideo(cfg);
        return cfg;
    }

    /** Reported by the projection screen whenever its stage is measured. */
    public void setProjectionArea(int w, int h) {
        if (w == areaW && h == areaH) return;
        areaW = w;
        areaH = h;
        prefs.put(Prefs.AREA_W, w);
        prefs.put(Prefs.AREA_H, h);
    }

    public boolean isNight() {
        return NightMode.now(app);
    }

    /** Called when the user changes the theme setting or Android switches day/night mode. */
    public void nightModeChanged() {
        final Session ses = session;
        if (ses != null && !ses.isClosed()) sender.post(() -> ses.sensor.setNight(isNight()));
    }

    @Override
    public void onState(final Session s, final Session.State state, final String d) {
        main.post(() -> {
            if (s != session) return; // stale attempt
            switch (state) {
                case VERSION: setPhase(Phase.VERSION, null); break;
                case HANDSHAKE: setPhase(Phase.HANDSHAKE, null); break;
                case DISCOVERY: setPhase(Phase.DISCOVERY, null); break;
                case READY:
                    setPhase(Phase.READY, d);
                    if (s.config().hevc) checkFirstFrame(s);
                    break;
                case PROJECTING:
                    if (!usbMode && !isSelfMode()) prefs.rememberName(target(), s.phoneLabel());
                    setPhase(Phase.PROJECTING, s.phoneLabel());
                    if (reconnecting) {
                        reconnecting = false;
                        main.postDelayed(() -> resumeIfIdle(s), 3000);
                    }
                    main.postDelayed(() -> {
                        if (s == session && !s.isClosed()) recovery.reset();
                    }, 30000);
                    break;
                case CLOSED: onClosed(s, d); break;
                default: break;
            }
        });
    }

    private void checkFirstFrame(Session s) {
        main.postDelayed(() -> {
            if (session != s || s.isClosed() || userStopped || media.video.framesRendered != 0) return;
            if (surface == null) { checkFirstFrame(s); return; }
            sender.post(() -> s.close("H.265 produced no picture"));
        }, 12000);
    }

    /** The next connection to this phone gets a single lower-quality trial. */
    private void rememberPlayback(Session s) {
        if (!s.config().wifi || media == null) return;
        boolean troubled = PlaybackProfile.troubled(media.mediaAudio.refills, media.video.restarts, s.stats.audio.interruptions);
        if (media.video.framesRendered > 0) {
            if (troubled && prefs.autoQuality()) prefs.put(Prefs.RETRY_QUALITY, linkKey);
            else if (linkKey.equals(prefs.raw().getString(Prefs.RETRY_QUALITY, ""))) prefs.raw().edit().remove(Prefs.RETRY_QUALITY).apply();
        }
        String report = s.config().videoHeight + "p" + (s.config().hevc ? " HEVC" : " AVC") + link
                + "\n" + s.stats.summary() + "\n" + media.video.stats() + "\n" + media.mediaAudio.stats()
                + "\n" + LocalizedActivity.strings(app).getString(troubled ? (prefs.autoQuality() ? R.string.backoff_active : R.string.backoff_hint)
                        : R.string.health_stable);
        prefs.put(Prefs.PLAYBACK_REPORT, report);
    }

    private void onClosed(Session s, String reason) {
        boolean noPicture = s.config().hevc && media != null && media.video.framesRendered == 0
                && (phase == Phase.READY || phase == Phase.PROJECTING);
        if (phase == Phase.PROJECTING || noPicture) rememberPlayback(s);
        if (gps != null) { gps.stop(); gps = null; }
        if (radioAudio != null) { radioAudio.close(); radioAudio = null; }
        if (Build.VERSION.SDK_INT >= 21 && nowPlaying != null) { nowPlaying.close(); nowPlaying = null; }
        inCall = false;
        session = null;
        publishNav(navOff());
        if (media != null) {
            media.release();
            if (media.video.framesRendered > 0 || phase == Phase.PROJECTING) addLog(media.video.stats());
            if (media.mediaAudio.bytesPlayed > 0 || media.mediaAudio.writeErrors > 0) addLog(media.mediaAudio.stats());
            media = null;
        }
        ProjectionService.stop(app);
        addLog(s.stats.summary());
        boolean wasProjecting = phase == Phase.PROJECTING || phase == Phase.READY;
        if (userStopped || s.phoneEnded()) {
            resetRecovery();
            stopWireless();
            if (switchingPhone) {
                switchingPhone = false;
                phase = Phase.IDLE;
                connectSelected();
                return;
            }
            setPhase(Phase.IDLE, reason);
            return;
        }
        if (wasProjecting && s.config().wifi && prefs.resumeMusic() && s.stats.audio.bytes > 0) {
            recovery.remember(phoneKey(s), Session.monotonicMs(), s.stats.audio.lastMs);
        }
        boolean audioFailure = s.needsPcm() && s.config().aac;
        boolean fallback = audioFailure || noPicture;
        if (noPicture) {
            forceAvc = true;
            addLog("No HEVC output. Retrying once with H.264.");
        }
        if (audioFailure) {
            forcePcm = true;
            addLog("AAC decoder failed. Retrying once with PCM.");
        }
        if (fallback && !wirelessMode) {
            dial(manualHost, manualPort);
            return;
        }
        if (wirelessMode && wireless != null && (fallback || (prefs.autoReconnect() && wasProjecting))) {
            // Keep the hotspot and servers up: the phone reconnects over Wi-Fi by itself.
            addLog("wireless: session ended (" + reason + "), waiting for the phone again");
            try {
                wireless.start(BluetoothAdapter.getDefaultAdapter(), lastWifiInfo(), prefs.btPhone(), prefs.wakePhone());
                reconnecting = true;
                setPhase(Phase.WIRELESS_WAITING, reason);
                return;
            } catch (IOException | RuntimeException e) {
                addLog("wireless: restart failed: " + e);
            }
        }
        stopWireless();
        if (wirelessMode || !retryDropped(reason, wasProjecting)) setPhase(Phase.ERROR, reason);
    }

    private void resetRecovery() {
        recoveryId++;
        forcePcm = forceAvc = false;
        recovery.reset();
        reconnecting = false;
    }

    private boolean retryDropped(String reason, boolean wasConnected) {
        if (!prefs.autoReconnect() || userStopped) return false;
        long delay = recovery.retry(wasConnected);
        if (delay < 0) return false;
        int id = ++recoveryId;
        reconnecting = true;
        setPhase(Phase.RECONNECTING, reason);
        addLog("retry in " + delay + " ms");
        main.postDelayed(() -> {
            if (id != recoveryId || phase != Phase.RECONNECTING || userStopped) return;
            if (!prefs.autoReconnect()) {
                setPhase(Phase.ERROR, reason);
            } else if (usbMode) {
                UsbDevice dev = findUsbCandidate();
                if (dev == null) { setPhase(Phase.ERROR, reason); return; }
                phase = Phase.IDLE;
                proceedUsb(dev);
            } else {
                dial(manualHost, manualPort);
            }
        }, delay);
        return true;
    }

    private String phoneKey(Session s) {
        String address = wirelessMode ? prefs.btPhone() : ManualAddress.endpoint(manualHost, manualPort);
        if (address == null || address.isEmpty() || s.phoneLabel().isEmpty()) return "";
        return address + "/" + s.transportName() + "/" + s.phoneBrand + "/" + s.phoneName;
    }

    private void resumeIfIdle(Session s) {
        if (session != s || s.isClosed() || userStopped || !s.config().wifi) return;
        if (!recovery.take(phoneKey(s), Session.monotonicMs()) || !prefs.resumeMusic()
                || !s.config().media || s.stats.audio.bytes != 0 || !s.input.isBound()) return;
        sender.post(() -> {
            if (!s.isClosed() && s.stats.audio.bytes == 0) {
                s.input.button(Wire.BTN_PLAY, true);
                s.input.button(Wire.BTN_PLAY, false);
            }
        });
    }

    @Override
    public void onLog(Session s, String line) {
        addLog(line);
    }

    @Override
    public void onNavigation(final Session s) {
        NavChannel n = s.nav; // read on the reader thread, where the channel writes
        boolean on = n.status == Wire.NAV_ACTIVE || n.status == Wire.NAV_REROUTING;
        final Intent i = !on ? navOff() : new Intent(ACTION_NAV)
                .putExtra("status", n.status == Wire.NAV_REROUTING ? "rerouting" : "active")
                .putExtra("road", n.road)
                .putExtra("maneuver", n.maneuver)
                .putExtra("direction", n.direction)
                .putExtra("exit", n.exit)
                .putExtra("image", n.image)
                .putExtra("meters", n.meters)
                .putExtra("seconds", n.seconds)
                .putExtra("distance", n.displayMillis)
                .putExtra("unit", n.unit);
        main.post(() -> { if (s == session) publishNav(i); });
    }

    private static Intent navOff() {
        return new Intent(ACTION_NAV).putExtra("status", "inactive");
    }

    @SuppressWarnings("deprecation") // sticky broadcasts: the only way to hand state to a dashboard on Android 4.x
    private void publishNav(Intent i) {
        try {
            app.sendStickyBroadcast(i);
        } catch (RuntimeException ignored) { // BROADCAST_STICKY missing on a modified build: dashboards show no turns
        }
    }

    private Runnable leaveProjection;

    /** The projection screen registers how to close itself when the phone asks for native focus (its Exit entry). */
    boolean projectionVisible() { return leaveProjection != null; }

    public void setLeaveProjectionHandler(Runnable r) {
        leaveProjection = r;
        for (Listener listener : new ArrayList<>(listeners)) {
            listener.onProjectionVisibilityChanged(this);
        }
    }

    @Override public void onTrack(Session s, String title, String artist, String album, byte[] art) {
        main.post(() -> {
            if (Build.VERSION.SDK_INT >= 21 && session == s && nowPlaying != null) nowPlaying.track(title, artist, album, art);
        });
    }

    @Override public void onPlayback(Session s, int state, long positionMs) {
        main.post(() -> {
            if (Build.VERSION.SDK_INT >= 21 && session == s && nowPlaying != null) nowPlaying.state(state, positionMs);
        });
    }

    @Override public void onCall(Session s, boolean active) {
        main.post(() -> {
            if (session != s || inCall == active || radioAudio == null) return;
            inCall = active;
            radioAudio.call(active);
            media.mic.enabled = !active && prefs.mic();
            if (active) media.mic.close();
            if (active && prefs.raw().getBoolean(Prefs.CALL_SCREEN, false) && phase == Phase.PROJECTING) {
                bringProjectionToFront();
            }
        });
    }

    @Override
    public void onVideoFocusRequest(final Session s, final boolean projected) {
        main.post(() -> {
            if (s != session) return;
            if (!projected && inCall && prefs.raw().getBoolean(Prefs.CALL_SCREEN, false)) {
                if (surface != null) sender.post(() -> {
                    try { if (!s.isClosed()) s.video.setFocus(true); } catch (IOException ignored) { }
                });
                return;
            }
            if (!projected && leaveProjection != null) leaveProjection.run(); // session stays up; the launcher tile returns
            else if (projected) bringProjectionToFront();
        });
    }

    /** True while a session is up (connected or projecting), also when its screen is not showing. */
    public boolean isConnected() {
        return phase == Phase.READY || phase == Phase.PROJECTING;
    }

    private void connectSelected() {
        if (prefs.wirelessAuto()) startWireless();
        else connectTcp(prefs.manualIp(), prefs.manualPort());
    }

    void switchPhone() {
        if (session != null) {
            stop();
            switchingPhone = true; // onClosed runs on the main looper
        } else {
            if (isBusy()) stop();
            connectSelected();
        }
    }

    /** What the phone plays, while Settings › Audio shares it with the radio. Null before Android 5. */
    NowPlaying nowPlaying() { return nowPlaying; }

    /** The address this connection uses, as {@link Prefs#phoneName} knows it. */
    private String target() {
        if (!wirelessMode) return ManualAddress.endpoint(manualHost, manualPort);
        return prefs.btPhone() == null ? Prefs.AUTOMATIC : prefs.btPhone();
    }

    /** Name of the phone at the other end, or the best guess before it has introduced itself. */
    String phoneTitle(Context c) {
        Session current = session;
        if (isSelfMode()) return c.getString(R.string.home_self);
        if (current != null && !current.phoneLabel().isEmpty()) return current.phoneLabel();
        if (usbMode || (!wirelessMode && manualHost == null)) return c.getString(R.string.home_android);
        return wirelessMode ? savedTitle(c) : name(manualHost, manualPort);
    }

    /** Name of the phone the main button connects to over Wi-Fi. */
    String savedTitle(Context c) {
        if (!prefs.wirelessAuto()) return name(prefs.manualIp(), prefs.manualPort());
        String phone = prefs.btPhone();
        String name = phone == null ? prefs.phoneName(Prefs.AUTOMATIC) : new PairedPhones(c).label(phone);
        return name == null ? c.getString(R.string.home_any) : name;
    }

    /** The phone's name if it ever connected, otherwise its address. */
    String name(String host, int port) {
        String name = prefs.phoneName(ManualAddress.endpoint(host, port));
        return name != null ? name : port == Prefs.DEFAULT_PORT ? host : ManualAddress.endpoint(host, port);
    }

    /** User-initiated stop: polite shutdown request, then close. */
    public void stop() {
        switchingPhone = false;
        userStopped = true;
        resetRecovery();
        tcpAttempt++; // ignore a late result even when a new session is already connecting
        cancelSwitchWait();
        final Session ses = session;
        if (ses != null) {
            sender.post(() -> ses.requestShutdown(LocalizedActivity.strings(app).getString(R.string.stopped_by_user)));
        } else if (phase != Phase.IDLE) {
            stopWireless();
            setPhase(Phase.IDLE, null);
        }
    }

    private WirelessServer.WifiInfo lastWifiInfo;

    private WirelessServer.WifiInfo lastWifiInfo() {
        return lastWifiInfo;
    }

    public boolean isWireless() {
        return wirelessMode;
    }

    public void clearError() {
        if (phase == Phase.ERROR) setPhase(Phase.IDLE, null);
    }

    // ---- projection surface and input -------------------------------------------------------------

    /**
     * The projection Surface (null when it is destroyed). Tells the phone to stop/resume video.
     *
     * @param decoderCrop a VideoDecoder.CROP_ value: how the decoder removes the video margins when the
     *                    Surface has the content area's shape; CROP_NONE when the view does the fitting
     */
    public void setSurface(Surface s, int decoderCrop) {
        if (s == null && surface == null) return; // already withdrawn
        surface = s;
        surfaceCrop = decoderCrop;
        if (media != null) media.video.setSurface(s, decoderCrop);
        final Session ses = session;
        final boolean focused = s != null;
        if (ses != null && (ses.state() == Session.State.READY || ses.state() == Session.State.PROJECTING)) {
            sender.post(() -> {
                try {
                    ses.video.setFocus(focused);
                } catch (IOException e) {
                    addLog("focus change failed: " + e.getMessage());
                }
            });
        }
    }

    /** Request a fresh keyframe on the existing USB session. Never reopen the accessory or audio. */
    void retryUsbVideo(boolean restartDecoder) {
        final Session current = session;
        if (!usbMode || phase != Phase.PROJECTING || current == null || media == null || userStopped) return;
        final Surface output = surface;
        final VideoDecoder decoder = media.video;
        sender.post(() -> {
            if (session != current || current.isClosed() || decoder.hasPicture()) return;
            addLog("USB video: " + (restartDecoder ? "retrying decoder" : "requesting first picture")
                    + " · " + decoder.stats());
            if (decoder.prepareFirstFrameRetry(output, restartDecoder) && session == current && !current.isClosed()) {
                current.video.needKeyframe();
            }
        });
    }

    void updateGps(boolean foreground) {
        if (gps != null) gps.update(foreground && !userStopped && phase == Phase.PROJECTING ? session : null);
    }

    /** Keep single-finger drags allocation-free and tie queued input to the current session. */
    public void touch(int action, int x, int y, int pointerId) {
        sender.obtainMessage(MSG_TOUCH, action | (pointerId << 8), (x << 16) | (y & 0xFFFF), session).sendToTarget();
    }

    public void touchMany(int action, int index, int[] contacts) {
        Session target = session;
        sender.post(() -> {
            if (target != null && target == session && !target.isClosed() && target.input.isBound()) {
                target.input.touchMany(action, index, contacts);
            }
        });
    }

    public void click(int code) {
        click(code, false);
    }

    void click(int code, boolean fromRadio) {
        if ((prefs.adayoKeys() || !prefs.radioKeys().isEmpty()) && !trackButtons.accept(code, fromRadio, SystemClock.uptimeMillis())) return;
        sender.obtainMessage(MSG_BUTTON, code, 0, session).sendToTarget();
    }

    public void scroll(int delta) {
        if (delta != 0) sender.obtainMessage(MSG_SCROLL, delta, 0, session).sendToTarget();
    }

    public Prefs prefs() {
        return prefs;
    }

    /** Memory pressure from the Application: logged with the current media counters for later diagnosis. */
    public void noteMemoryPressure(int level) {
        Runtime rt = Runtime.getRuntime();
        String media = this.media == null ? "" : ", " + this.media.video.stats();
        addLog("memory pressure level " + level + ": java heap " + (rt.totalMemory() - rt.freeMemory()) / 1024 + " KiB used of "
                + rt.maxMemory() / 1024 + " KiB max, native " + Debug.getNativeHeapAllocatedSize() / 1024 + " KiB" + media);
    }

    /** Developer aid: every thread's stack to logcat (tag Connection), for stalls that leave no exception. */
    public static void dumpThreads() {
        for (Map.Entry<Thread, StackTraceElement[]> e : Thread.getAllStackTraces().entrySet()) {
            StringBuilder sb = new StringBuilder("thread \"").append(e.getKey().getName()).append("\" ").append(e.getKey().getState());
            for (StackTraceElement el : e.getValue()) sb.append("\n    at ").append(el);
            Log.i(TAG, sb.toString());
        }
    }
}
