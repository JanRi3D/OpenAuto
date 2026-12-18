package com.adayo.proxy.keydispatcher.aidl;

import android.os.Bundle;

interface IKeyDispatcherCallback {
    boolean onKeyCall(int mediaSource, int keyType, int keyState, in Bundle extras);
}
