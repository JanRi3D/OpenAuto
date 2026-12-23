package me.ri3d.openauto.wireless;

import android.content.Context;
import android.net.nsd.NsdManager;
import android.net.nsd.NsdServiceInfo;
import android.os.Build;
import android.os.Handler;
import android.os.Looper;

import java.util.ArrayDeque;
import java.util.LinkedHashMap;
import java.util.Map;
import java.util.Random;

/** One foreground, time-limited DNS-SD browse or advertisement. Does not connect to a phone. */
@SuppressWarnings("deprecation") // resolveService is the API 16 path
public final class PhoneSearch {
    public interface Listener {
        void found(String name, String host, int port);
        void lost(String name);
        void advertised(String name);
        void ended(boolean error);
    }

    private static final String TYPE = "_openauto._tcp.";
    /**
     * Android 4.1 and 4.2 hand out the manager before their search service has registered this app. A request
     * that arrives in between crashes the service and all of Android with it.
     */
    private static final int REGISTRATION_MS = Build.VERSION.SDK_INT < 18 ? 1000 : 0;
    private final Context app;
    private NsdManager nsd;
    private final Handler ui = new Handler(Looper.getMainLooper());
    private final ArrayDeque<NsdServiceInfo> pending = new ArrayDeque<>();
    private final Map<String, NsdServiceInfo> visible = new LinkedHashMap<>();
    private Listener listener;
    private boolean advertising, browsing, resolving;

    public PhoneSearch(Context context, Listener l) {
        app = context.getApplicationContext();
        listener = l;
    }

    public void start(boolean share, int port) {
        ui.postDelayed(() -> end(false), 60000);
        try {
            nsd = (NsdManager) app.getSystemService(Context.NSD_SERVICE);
            if (nsd == null) { end(true); return; }
        } catch (RuntimeException unavailable) {
            end(true);
            return;
        }
        ui.postDelayed(() -> request(share, port), REGISTRATION_MS);
    }

    private void request(boolean share, int port) {
        try {
            if (share) {
                NsdServiceInfo info = new NsdServiceInfo();
                info.setServiceType(TYPE);
                info.setServiceName("OpenAuto " + (1000 + new Random().nextInt(9000)));
                info.setPort(port);
                nsd.registerService(info, NsdManager.PROTOCOL_DNS_SD, registration);
                advertising = true;
            } else {
                nsd.discoverServices(TYPE, NsdManager.PROTOCOL_DNS_SD, discovery);
                browsing = true;
            }
        } catch (RuntimeException unavailable) {
            end(true);
        }
    }

    private void end(boolean error) {
        Listener l = listener;
        close();
        if (l != null) l.ended(error);
    }

    public void close() {
        listener = null;
        ui.removeCallbacksAndMessages(null);
        pending.clear();
        visible.clear();
        try {
            if (browsing) nsd.stopServiceDiscovery(discovery);
            if (advertising) nsd.unregisterService(registration);
        } catch (RuntimeException ignored) { }
        advertising = browsing = false;
    }

    private final NsdManager.RegistrationListener registration = new NsdManager.RegistrationListener() {
        @Override public void onServiceRegistered(NsdServiceInfo info) {
            ui.post(() -> { if (listener != null) listener.advertised(info.getServiceName()); });
        }
        @Override public void onRegistrationFailed(NsdServiceInfo info, int code) { ui.post(() -> end(true)); }
        @Override public void onServiceUnregistered(NsdServiceInfo info) {}
        @Override public void onUnregistrationFailed(NsdServiceInfo info, int code) {}
    };

    private final NsdManager.DiscoveryListener discovery = new NsdManager.DiscoveryListener() {
        @Override public void onDiscoveryStarted(String type) {}
        @Override public void onDiscoveryStopped(String type) {}
        @Override public void onStartDiscoveryFailed(String type, int code) { ui.post(() -> end(true)); }
        @Override public void onStopDiscoveryFailed(String type, int code) {}
        @Override public void onServiceFound(NsdServiceInfo info) {
            ui.post(() -> {
                String name = info.getServiceName();
                if (listener == null || name == null || !name.startsWith("OpenAuto ")
                        || visible.containsKey(name) || visible.size() >= 12) return;
                visible.put(name, info);
                pending.addLast(info);
                resolveNext();
            });
        }
        @Override public void onServiceLost(NsdServiceInfo info) {
            ui.post(() -> {
                if (listener == null) return;
                String name = info.getServiceName();
                pending.remove(visible.remove(name));
                listener.lost(name);
            });
        }
    };

    // Older Android versions accept only one outstanding resolution at a time.
    private void resolveNext() {
        if (listener == null || resolving || pending.isEmpty()) return;
        NsdServiceInfo candidate = pending.removeFirst();
        resolving = true;
        try {
            nsd.resolveService(candidate, new NsdManager.ResolveListener() {
                @Override public void onServiceResolved(NsdServiceInfo info) {
                    ui.post(() -> {
                        String name = candidate.getServiceName();
                        if (listener != null && visible.get(name) == candidate) {
                            String address = Discovery.address(info.getHost(), info.getPort());
                            if (address != null) listener.found(name, address, info.getPort());
                        }
                        resolving = false;
                        resolveNext();
                    });
                }
                @Override public void onResolveFailed(NsdServiceInfo info, int code) {
                    ui.post(() -> { resolving = false; resolveNext(); });
                }
            });
        } catch (RuntimeException unavailable) { end(true); }
    }
}
