package com.adayo.proxy.keydispatcher.aidl;

import com.adayo.proxy.keydispatcher.aidl.IKeyDispatcherCallback;

// Only transaction 1 of the HM4Q02D service. Do not unregister its shared listener or inject keys.
interface IKeyDispatcherService {
    boolean registerKeyDispatcherCallback(IKeyDispatcherCallback callback);
}
