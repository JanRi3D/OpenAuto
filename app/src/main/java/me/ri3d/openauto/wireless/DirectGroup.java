package me.ri3d.openauto.wireless;

import android.annotation.SuppressLint;
import android.content.Context;
import android.content.pm.PackageManager;
import android.net.wifi.p2p.WifiP2pConfig;
import android.net.wifi.p2p.WifiP2pManager;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;
import java.util.UUID;
import me.ri3d.openauto.LocalizedActivity;
import me.ri3d.openauto.R;

/** Temporary group owned by this radio. All callbacks run on the main looper. */
@SuppressLint("MissingPermission") // AutomaticSetup checks fine location or Nearby Wi-Fi first.
public final class DirectGroup {
    private final Context app;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final Hotspot.Callback callback;
    private WifiP2pManager manager;
    private WifiP2pManager.Channel channel;
    private boolean stopped, creating, created, ready;
    private String network;
    int frequency;

    DirectGroup(Context app, Hotspot.Callback callback) {
        this.app = app;
        this.callback = callback;
    }

    public static boolean supported(Context context) {
        return context.getPackageManager().hasSystemFeature(PackageManager.FEATURE_WIFI_DIRECT);
    }

    void start(boolean prefer5) {
        try {
            manager = (WifiP2pManager) app.getSystemService(Context.WIFI_P2P_SERVICE);
            if (manager == null) { fail(); return; }
            channel = manager.initialize(app, Looper.getMainLooper(), this::fail);
            if (channel == null) { fail(); return; }
            ui.postDelayed(() -> { if (!ready) fail(); }, 18000);
            manager.requestGroupInfo(channel, group -> {
                if (stopped) return;
                if (group != null) fail(); // never seize another app's group
                else create(prefer5 && Build.VERSION.SDK_INT >= 29);
            });
        } catch (RuntimeException e) { fail(); }
    }

    private void create(boolean five) {
        creating = true;
        WifiP2pManager.ActionListener action = new WifiP2pManager.ActionListener() {
            @Override public void onSuccess() {
                creating = false;
                created = true;
                if (stopped) remove();
                else inspect();
            }
            @Override public void onFailure(int reason) {
                creating = false;
                if (stopped) close();
                else if (five) create(false);
                else fail();
            }
        };
        try {
            if (five && Build.VERSION.SDK_INT >= 29) {
                String random = UUID.randomUUID().toString();
                WifiP2pConfig config = new WifiP2pConfig.Builder()
                        .setNetworkName("DIRECT-" + random.substring(0, 2) + "-OpenAuto")
                        .setPassphrase(random.substring(3, 23))
                        .setGroupOperatingBand(WifiP2pConfig.GROUP_OWNER_BAND_5GHZ).build();
                manager.createGroup(channel, config, action);
            } else manager.createGroup(channel, action);
        } catch (RuntimeException e) { action.onFailure(-1); }
    }

    private void inspect() {
        if (stopped) return;
        try {
            manager.requestGroupInfo(channel, group -> {
                if (stopped) return;
                if (group == null && !ready) { ui.postDelayed(this::inspect, 400); return; }
                if (group == null || !group.isGroupOwner() || (ready && !network.equals(group.getNetworkName()))) {
                    created = false;
                    fail();
                    return;
                }
                if (ready) { ui.postDelayed(this::inspect, 5000); return; }
                try {
                    manager.requestConnectionInfo(channel, info -> {
                        if (stopped) return;
                        String ip = info != null && info.groupOwnerAddress != null ? info.groupOwnerAddress.getHostAddress() : null;
                        if (!Startup.directReady(info != null && info.isGroupOwner, group.getNetworkName(), group.getPassphrase(), ip)) {
                            ui.postDelayed(this::inspect, 400);
                            return;
                        }
                        ready = true;
                        network = group.getNetworkName();
                        if (Build.VERSION.SDK_INT >= 29) frequency = group.getFrequency();
                        ui.postDelayed(this::inspect, 5000);
                        callback.onStarted(network, group.getPassphrase(), Hotspot.macOf(ip), ip);
                    });
                } catch (RuntimeException e) { fail(); }
            });
        } catch (RuntimeException e) { fail(); }
    }

    private void fail() {
        if (!stopped) callback.onFailed(LocalizedActivity.strings(app).getString(R.string.direct_failed));
    }

    void stop() {
        if (stopped) return;
        stopped = true;
        ui.removeCallbacksAndMessages(null);
        if (created) remove();
        else if (!creating) close();
        else ui.postDelayed(this::close, 5000);
    }

    private void remove() {
        created = false;
        try {
            manager.removeGroup(channel, new WifiP2pManager.ActionListener() {
                @Override public void onSuccess() { close(); }
                @Override public void onFailure(int reason) { close(); }
            });
        } catch (RuntimeException ignored) { close(); }
    }

    private void close() {
        ui.removeCallbacksAndMessages(null);
        if (channel != null && Build.VERSION.SDK_INT >= 27) {
            try { channel.close(); } catch (RuntimeException ignored) { }
        }
    }
}
