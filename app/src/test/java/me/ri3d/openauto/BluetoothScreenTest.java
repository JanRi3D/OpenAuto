package me.ri3d.openauto;

import android.bluetooth.BluetoothAdapter;
import android.provider.Settings;

import org.junit.Test;

import java.util.ArrayList;
import java.util.Arrays;
import java.util.Collections;
import java.util.List;

import static me.ri3d.openauto.BluetoothScreen.*;
import static org.junit.Assert.*;

public class BluetoothScreenTest {
    private final List<String> attempts = new ArrayList<>();

    @Test public void supportedDialogIsTheOnlyScreenOpened() {
        assertSame(DISCOVERABLE, DISCOVERABLE.launch(attempts::add));
        assertEquals(Collections.singletonList(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE), attempts);
    }

    @Test public void radioWithoutDiscoverableDialogOpensBluetoothSettings() {
        assertSame(SETTINGS, DISCOVERABLE.launch(action -> {
            attempts.add(action);
            if (BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE.equals(action)) {
                throw new RuntimeException("No Activity found to handle Intent");
            }
        }));
        assertEquals(Arrays.asList(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE,
                Settings.ACTION_BLUETOOTH_SETTINGS), attempts);
    }

    @Test public void blockedEnableDialogAlsoUsesSettings() {
        assertSame(SETTINGS, ENABLE.launch(action -> {
            attempts.add(action);
            if (BluetoothAdapter.ACTION_REQUEST_ENABLE.equals(action)) throw new SecurityException();
        }));
        assertEquals(Arrays.asList(BluetoothAdapter.ACTION_REQUEST_ENABLE,
                Settings.ACTION_BLUETOOTH_SETTINGS), attempts);
    }

    @Test public void missingBothScreensLeavesManualInstructionsToTheCaller() {
        assertNull(DISCOVERABLE.launch(action -> {
            attempts.add(action);
            throw new SecurityException("Only the manufacturer can open this screen");
        }));
        assertEquals(Arrays.asList(BluetoothAdapter.ACTION_REQUEST_DISCOVERABLE,
                Settings.ACTION_BLUETOOTH_SETTINGS), attempts);
    }

    @Test public void unavailableSettingsAreNotRetried() {
        assertNull(SETTINGS.launch(action -> {
            attempts.add(action);
            throw new RuntimeException("No handler");
        }));
        assertEquals(Collections.singletonList(Settings.ACTION_BLUETOOTH_SETTINGS), attempts);
    }
}
