package me.ri3d.openauto.input;

import android.content.ComponentName;
import android.content.Context;
import android.content.Intent;
import android.content.ServiceConnection;
import android.os.Bundle;
import android.os.Handler;
import android.os.IBinder;
import android.os.Looper;
import android.os.RemoteException;
import android.os.SystemClock;

import com.adayo.proxy.keydispatcher.aidl.IKeyDispatcherCallback;
import com.adayo.proxy.keydispatcher.aidl.IKeyDispatcherService;

/** A foreground subscription to the factory HM4Q02D key dispatcher. All UI callbacks run on main. */
public final class AdayoKeys implements ServiceConnection {
    public interface Listener {
        void onTrack(int code);
        void onStatus(boolean available);
    }

    private static final String PACKAGE = "com.adayo.service.keydispatcher";
    private static final Handler MAIN = new Handler(Looper.getMainLooper());

    // On this firmware the unregister RPC removes the shared listener for ALL clients.
    // Reuse a single Binder per process. Android drops it on process death. Between foreground
    // subscriptions unbind normally and leave the callback inert, with no reference to the UI.
    private static final class Callback extends IKeyDispatcherCallback.Stub {
        private IBinder registered;
        volatile AdayoKeys target;

        synchronized boolean register(IBinder service) {
            if (registered == service) return true;
            try {
                if (!IKeyDispatcherService.DESCRIPTOR.equals(service.getInterfaceDescriptor())) return false;
                if (!IKeyDispatcherService.Stub.asInterface(service).registerKeyDispatcherCallback(this)) return false;
                registered = service;
                return true;
            } catch (RemoteException | RuntimeException unavailable) {
                return false;
            }
        }

        @Override public boolean onKeyCall(int source, int key, int state, Bundle extras) {
            AdayoKeys current = target;
            if (current != null && TrackButtons.isTrack(key)) {
                long now = SystemClock.uptimeMillis();
                MAIN.post(() -> {
                    if (target != current) return;
                    int code = current.buttons.adayo(key, state, now);
                    if (code != 0) current.listener.onTrack(code);
                });
            }
            return false; // never claim a key on behalf of the factory player
        }
    }

    private static final Callback CALLBACK = new Callback();
    private final Context app;
    private final Listener listener;
    private final TrackButtons buttons = new TrackButtons();
    private IBinder connecting;
    private boolean bound;

    public AdayoKeys(Context context, Listener listener) {
        app = context.getApplicationContext();
        this.listener = listener;
        Intent intent = new Intent("com.adayo.midware.service.keydispatcher")
                .setClassName(PACKAGE, PACKAGE + ".KeyDispatcherMidwareService");
        try {
            bound = app.bindService(intent, this, Context.BIND_AUTO_CREATE);
        } catch (RuntimeException unavailable) {
            bound = false;
        }
        if (!bound) {
            // Android can retain the ServiceConnection even when the bind attempt failed.
            unbind();
            listener.onStatus(false);
        }
    }

    @Override public void onServiceConnected(ComponentName name, IBinder service) {
        if (!bound) return;
        if (service == null) {
            onServiceDisconnected(name);
            return;
        }
        connecting = service;
        new Thread(() -> {
            boolean ready = CALLBACK.register(service);
            MAIN.post(() -> {
                if (connecting != service) return;
                if (ready) CALLBACK.target = this;
                listener.onStatus(ready);
            });
        }, "adayo-register").start();
    }

    @Override public void onServiceDisconnected(ComponentName name) {
        connecting = null;
        if (CALLBACK.target == this) CALLBACK.target = null;
        if (bound) listener.onStatus(false);
    }

    @Override public void onNullBinding(ComponentName name) { onServiceDisconnected(name); }
    @Override public void onBindingDied(ComponentName name) { onServiceDisconnected(name); }

    private void unbind() {
        try {
            app.unbindService(this);
        } catch (IllegalArgumentException notRegistered) {
            // No connection was retained on this version of Android.
        }
    }

    public void close() {
        if (CALLBACK.target == this) CALLBACK.target = null;
        connecting = null;
        if (bound) {
            bound = false;
            unbind();
        }
    }
}
