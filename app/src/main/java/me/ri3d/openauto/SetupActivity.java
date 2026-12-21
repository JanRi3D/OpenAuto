package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.net.DhcpInfo;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.Editable;
import android.text.TextWatcher;
import android.view.Gravity;
import android.view.View;
import android.view.inputmethod.InputMethodManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;

import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.settings.Rows;
import me.ri3d.openauto.ui.BackGesture;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.Ui;
import me.ri3d.openauto.wireless.AutomaticSetup;
import me.ri3d.openauto.wireless.ManualAddress;
import me.ri3d.openauto.wireless.PhoneSearch;

import static android.view.ViewGroup.LayoutParams.MATCH_PARENT;
import static android.view.ViewGroup.LayoutParams.WRAP_CONTENT;

/** Shared first-run and connection guide. Changes stay local until Save or Connect. */
public class SetupActivity extends LocalizedActivity {
    enum Page { WELCOME, WIRELESS, MANUAL, FIND, AUTOMATIC, WIRED, SELF }
    private PhoneSearch search;

    static void open(Activity from, Page page) {
        from.startActivity(new Intent(from, SetupActivity.class).putExtra("page", page.name()));
    }

    private Prefs prefs;
    private ConnectionManager cm;
    private LinearLayout intro, actions;
    private ArrayList<String> history;
    private Page page;
    private String host, port, phone;
    private EditText hostField, portField;
    private boolean denied;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        setContentView(R.layout.activity_setup);
        Insets.systemBars(getWindow());
        Insets.fit(findViewById(R.id.root));
        prefs = new Prefs(this);
        cm = ConnectionManager.get(this);
        intro = (LinearLayout) findViewById(R.id.intro);
        actions = (LinearLayout) findViewById(R.id.actions);
        findViewById(R.id.back).setOnClickListener(v -> back());
        findViewById(R.id.close).setOnClickListener(v -> closeGuide());
        BackGesture.register(this, this::back);
        history = state == null ? new ArrayList<>() : state.getStringArrayList("history");
        host = state == null ? prefs.manualIp() : state.getString("host");
        port = state == null ? String.valueOf(prefs.manualPort()) : state.getString("port");
        phone = state == null ? prefs.btPhone() : state.getString("phone");
        denied = state != null && state.getBoolean("denied");
        display(Page.valueOf(state == null ? getIntent().getStringExtra("page") : state.getString("page")));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        readFields();
        state.putStringArrayList("history", history);
        state.putString("page", page.name());
        state.putString("host", host);
        state.putString("port", port);
        state.putString("phone", phone);
        state.putBoolean("denied", denied);
        super.onSaveInstanceState(state);
    }

    @Override protected void onResume() {
        super.onResume();
        // Re-evaluate the system settings after pairing, granting access or joining Wi-Fi.
        if (page == Page.AUTOMATIC) automatic();
        if (page == Page.MANUAL) refreshGateway();
        if (page == Page.FIND && search == null) findPhone(false);
    }

    @Override protected void onStop() {
        stopSearch();
        super.onStop();
    }

    private void stopSearch() {
        if (search != null) search.close();
        search = null;
    }

    @Override public void onWindowFocusChanged(boolean focused) {
        super.onWindowFocusChanged(focused);
        if (focused) Insets.systemBars(getWindow());
    }

    @SuppressLint("GestureBackNavigation") // Hardware Back on older head units. API 33+ uses BackGesture.
    @Override public void onBackPressed() { back(); }

    private void closeGuide() {
        prefs.finishSetup();
        finish();
    }

    private void back() {
        if (history.isEmpty()) closeGuide();
        else display(Page.valueOf(history.remove(history.size() - 1)));
    }

    private void go(Page next) {
        history.add(page.name());
        display(next);
    }

    private void display(Page next) {
        stopSearch();
        readFields();
        if (hostField != null) {
            InputMethodManager keyboard = (InputMethodManager) getSystemService(INPUT_METHOD_SERVICE);
            if (keyboard != null) keyboard.hideSoftInputFromWindow(hostField.getWindowToken(), 0);
            hostField = portField = null;
        }
        page = next;
        boolean root = history.isEmpty();
        findViewById(R.id.brand).setVisibility(root ? View.VISIBLE : View.GONE);
        findViewById(R.id.back).setVisibility(root ? View.GONE : View.VISIBLE);
        ((TextView) findViewById(R.id.close)).setText(page == Page.WELCOME && prefs.shouldShowSetup()
                ? R.string.setup_skip : R.string.setup_close);
        intro.removeAllViews();
        actions.removeAllViews();
        findViewById(R.id.intro_scroll).scrollTo(0, 0);
        findViewById(R.id.actions_scroll).scrollTo(0, 0);
        switch (page) {
            case WELCOME:
                heading(R.string.app_name);
                introduction(R.string.setup_welcome, BuildConfig.CARPLAY ? R.string.cp_welcome : R.string.setup_welcome_desc);
                add(intro, button(R.string.video_check, false, v -> VideoCheckActivity.open(this)));
                if (BuildConfig.CARPLAY) {
                    option(IconView.DASHBOARD, R.string.cp_title, getString(R.string.cp_hint), true, v -> {
                        if (cm.isBusy()) {
                            Dialogs.info(this, getString(R.string.cp_title), getString(R.string.cp_aa_busy));
                            return;
                        }
                        startActivity(new Intent().setClassName(this, ProjectionOwner.CARPLAY_ACTIVITY));
                        closeGuide();
                    });
                }
                option(IconView.WIFI, R.string.wireless, getString(R.string.setup_wireless_hint),
                        !BuildConfig.CARPLAY, v -> go(Page.WIRELESS));
                option(IconView.USB, R.string.wired, getString(cm.usbHostAvailable()
                        ? R.string.setup_usb_hint : R.string.wired_no_host), false, v -> go(Page.WIRED));
                option(IconView.SELF, R.string.self_mode, getString(Build.VERSION.SDK_INT < SelfMode.MIN_SDK_FOR_AA
                        ? R.string.self_needs_android : R.string.setup_self_hint), false, v -> go(Page.SELF));
                break;
            case WIRELESS:
                heading(R.string.setup_title);
                introduction(R.string.setup_wireless_title, R.string.setup_wireless_desc);
                boolean auto = prefs.wirelessAuto() && cm.wirelessCapable();
                option(IconView.WIFI, R.string.setup_manual, getString(R.string.setup_manual_desc),
                        !auto, v -> go(Page.MANUAL));
                AutomaticSetup check = AutomaticSetup.check(this);
                option(IconView.BLUETOOTH, R.string.setup_automatic, getString(
                        check == AutomaticSetup.NO_BLUETOOTH ? R.string.wireless_auto_needs_bt :
                        check == AutomaticSetup.NO_HOTSPOT ? R.string.wireless_auto_needs_ap :
                        R.string.setup_automatic_desc), auto, v -> go(Page.AUTOMATIC));
                break;
            case MANUAL:
                manual();
                break;
            case FIND:
                findPhone(false);
                break;
            case AUTOMATIC:
                heading(R.string.setup_automatic);
                automatic();
                break;
            case WIRED:
                wired();
                break;
            case SELF:
                selfMode();
                break;
        }
    }

    private void manual() {
        heading(R.string.setup_manual);
        step(R.string.setup_network_step, R.string.setup_network_help);
        add(intro, button(R.string.setup_wifi_settings, false,
                v -> openSystem(new Intent(Settings.ACTION_WIFI_SETTINGS))));
        step(R.string.setup_server_step, R.string.setup_server_help);
        add(actions, button(R.string.find_phone, false, v -> go(Page.FIND)));
        add(actions, getLayoutInflater().inflate(R.layout.setup_manual, actions, false));
        hostField = field(R.id.manual_host, host);
        portField = field(R.id.manual_port, port);
        refreshGateway();
        saveButtons(R.string.connect, this::saveManual);
    }

    private void findPhone(boolean share) {
        stopSearch();
        heading(R.string.find_phone);
        intro.removeAllViews();
        actions.removeAllViews();
        step(R.string.search_radio, R.string.search_hint);
        step(R.string.search_phone, R.string.share_hint);
        TextView shareButton = button(share ? R.string.stop_share : R.string.share_phone, false, v -> findPhone(!share));
        add(intro, shareButton);
        TextView status = Rows.text(this, getString(share ? R.string.sharing_wait : R.string.search_wait),
                Fonts.SEMIBOLD, R.dimen.row_title, R.color.accent);
        add(actions, status);
        LinearLayout results = new LinearLayout(this);
        results.setOrientation(LinearLayout.VERTICAL);
        add(actions, results);
        add(actions, button(R.string.type_address, false, v -> back()));
        search = new PhoneSearch(this, new PhoneSearch.Listener() {
            @Override public void found(String name, String address, int number) {
                if (results.findViewWithTag(name) != null) return;
                TextView pick = button(R.string.connect, true, v -> {
                    host = address;
                    port = String.valueOf(number);
                    back();
                });
                pick.setTag(name);
                pick.setText(getString(R.string.found_endpoint, name, ManualAddress.endpoint(address, number)));
                add(results, pick);
                status.setText(R.string.choose_phone);
            }
            @Override public void lost(String name) {
                View row = results.findViewWithTag(name);
                if (row != null) results.removeView(row);
                if (results.getChildCount() == 0) status.setText(R.string.search_wait);
            }
            @Override public void advertised(String name) {
                status.setText(getString(R.string.sharing_name, name));
            }
            @Override public void ended(boolean error) {
                if (share) shareButton.setText(R.string.find_phone);
                status.setText(error ? R.string.search_error : R.string.search_expired);
                results.removeAllViews();
                add(results, button(R.string.setup_retry, true, v -> findPhone(share)));
            }
        });
        int number = ManualAddress.port(port);
        search.start(share, number < 1 ? Prefs.DEFAULT_PORT : number);
    }

    private EditText field(int id, String value) {
        EditText field = (EditText) findViewById(id);
        field.setTypeface(Fonts.get(this, Fonts.MEDIUM));
        field.setText(value);
        field.setSelectAllOnFocus(true);
        field.addTextChangedListener(new TextWatcher() {
            @Override public void beforeTextChanged(CharSequence s, int start, int count, int after) {}
            @Override public void onTextChanged(CharSequence s, int start, int before, int count) {}
            @Override public void afterTextChanged(Editable s) { message(R.string.setup_ip_help, R.color.muted); }
        });
        return field;
    }

    private void readFields() {
        if (hostField == null) return;
        host = hostField.getText().toString().trim();
        port = portField.getText().toString().trim();
    }

    @SuppressWarnings("deprecation") // Also available on API 16. The gateway is an optional shortcut.
    private void refreshGateway() {
        TextView hint = (TextView) findViewById(R.id.gateway);
        hint.setVisibility(View.GONE);
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            DhcpInfo dhcp = wifi == null ? null : wifi.getDhcpInfo();
            String gateway = dhcp == null ? null : ManualAddress.gateway(dhcp.gateway);
            if (gateway == null) return;
            hint.setText(getString(R.string.setup_gateway, gateway));
            hint.setVisibility(View.VISIBLE);
            hint.setOnClickListener(v -> {
                hostField.setText(gateway);
                hostField.setSelection(gateway.length());
            });
        } catch (RuntimeException ignored) {
            // Wi-Fi service or DHCP details may be unavailable on this radio.
        }
    }

    private void message(int text, int color) {
        TextView hint = (TextView) findViewById(R.id.field_message);
        hint.setText(text);
        hint.setTextColor(getResources().getColor(color));
    }

    private void saveManual(boolean connect) {
        readFields();
        int number = ManualAddress.port(port);
        if (!ManualAddress.validHost(host)) {
            message(R.string.setup_bad_ip, R.color.danger);
            hostField.requestFocus();
            return;
        }
        if (number < 0) {
            message(R.string.setup_bad_port, R.color.danger);
            portField.requestFocus();
            return;
        }
        prefs.saveManual(host, number);
        if (connect) project(() -> cm.connectTcp(host, number));
        else saved();
    }

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        denied = code == Perms.REQ_BT
                ? !Perms.hasBluetooth(this) || (Build.VERSION.SDK_INT >= 33 && !Perms.hasHotspot(this))
                : !Perms.hasHotspot(this);
        if (page == Page.AUTOMATIC) automatic();
    }

    private void automatic() {
        intro.removeAllViews();
        actions.removeAllViews();
        AutomaticSetup check = AutomaticSetup.check(this);
        if (check == AutomaticSetup.NO_BLUETOOTH || check == AutomaticSetup.NO_HOTSPOT) {
            introduction(R.string.setup_auto_unavailable, check == AutomaticSetup.NO_BLUETOOTH
                    ? R.string.err_bt_none : R.string.err_hotspot_unsupported);
            add(actions, button(R.string.setup_fallback, true, v -> go(Page.MANUAL)));
            add(actions, button(R.string.setup_done, false, v -> closeGuide()));
            return;
        }
        introduction(R.string.setup_auto_title, R.string.setup_experimental);
        add(intro, button(R.string.setup_fallback, false, v -> go(Page.MANUAL)));
        boolean nearby = Build.VERSION.SDK_INT >= 33;
        switch (check) {
            case ALLOW_BLUETOOTH:
                option(IconView.BLUETOOTH, nearby ? R.string.setup_nearby : R.string.bt_permission,
                        getString(nearby ? R.string.setup_nearby_help : R.string.setup_bt_help),
                        true, v -> Perms.requestPairing(this));
                permissionHelp();
                break;
            case ENABLE_BLUETOOTH:
                option(IconView.BLUETOOTH, R.string.setup_enable_bt, getString(R.string.setup_enable_bt_help),
                        true, v -> BluetoothScreen.ENABLE.open(this));
                add(actions, button(R.string.setup_pair, false,
                        v -> BluetoothScreen.SETTINGS.open(this)));
                break;
            case ALLOW_HOTSPOT:
                option(IconView.WIFI, nearby ? R.string.setup_allow_wifi : R.string.setup_allow_location,
                        getString(nearby ? R.string.setup_allow_wifi_help : R.string.setup_location_help),
                        true, v -> Perms.requestHotspot(this));
                permissionHelp();
                break;
            case ENABLE_LOCATION:
                option(IconView.GEAR, R.string.setup_enable_location, getString(R.string.setup_enable_location_help),
                        true, v -> openSystem(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
                break;
            case READY:
                PairedPhones paired = new PairedPhones(this);
                boolean missing = phone != null && !paired.contains(phone);
                option(IconView.BLUETOOTH, R.string.setup_pair, getString(R.string.setup_pair_help),
                        paired.isEmpty(), v -> BluetoothScreen.SETTINGS.open(this));
                if (missing) note(R.string.setup_pair_missing);
                if (!paired.isEmpty() || missing) {
                    option(IconView.SELF, R.string.set_bt_phone, paired.label(phone), false,
                            v -> paired.choose(this, address -> {
                                phone = address;
                                automatic();
                            }));
                }
                if (!missing) {
                    if (paired.isEmpty()) note(R.string.setup_wait_desc);
                    saveButtons(paired.isEmpty() ? R.string.setup_wait : R.string.connect, this::saveAutomatic);
                }
                break;
        }
    }

    private void permissionHelp() {
        if (!denied) return;
        note(R.string.setup_denied);
        add(actions, button(R.string.setup_permissions, false, v -> openSystem(new Intent(
                Settings.ACTION_APPLICATION_DETAILS_SETTINGS, Uri.parse("package:" + getPackageName())))));
    }

    private void saveAutomatic(boolean connect) {
        if (AutomaticSetup.check(this) != AutomaticSetup.READY) {
            automatic();
            return;
        }
        prefs.saveAutomatic(phone);
        if (connect) project(cm::startWireless);
        else saved();
    }

    private void saved() {
        Toast.makeText(this, R.string.setup_saved, Toast.LENGTH_SHORT).show();
        finish();
    }

    private void wired() {
        heading(R.string.wired);
        if (cm.usbHostAvailable()) {
            introduction(R.string.setup_usb_title, R.string.setup_usb_desc);
            note(cm.findUsbCandidate() == null ? R.string.setup_usb_wait : R.string.setup_usb_ready);
            add(actions, button(R.string.connect, true, v -> project(() -> cm.connectUsb(null))));
        } else {
            introduction(R.string.wired_no_host, R.string.wired_no_host_help);
            add(actions, button(R.string.setup_wireless, true, v -> go(Page.WIRELESS)));
        }
        add(actions, button(R.string.setup_done, false, v -> closeGuide()));
    }

    private void selfMode() {
        heading(R.string.self_mode);
        introduction(R.string.setup_self_title, R.string.setup_self_hint);
        String reason = SelfMode.unavailableReason(this);
        if (reason != null) {
            add(actions, Rows.text(this, reason, Fonts.MEDIUM, R.dimen.nav_text, R.color.fg));
        } else {
            note(R.string.setup_self_desc);
            Intent aa = SelfMode.openAndroidAuto(this);
            if (aa != null) add(actions, button(R.string.self_open_aa, false, v -> openSystem(aa)));
            add(actions, button(R.string.connect, true,
                    v -> project(() -> cm.connectTcp("127.0.0.1", SelfMode.HEAD_UNIT_SERVER_PORT))));
        }
        add(actions, button(R.string.setup_done, false, v -> closeGuide()));
    }

    private void project(Runnable start) {
        if (!cm.isBusy()) {
            cm.clearError();
            start.run();
            if (cm.phase() == ConnectionManager.Phase.ERROR) {
                Dialogs.info(this, getString(R.string.status_error), cm.detail());
                return;
            }
        }
        ProjectionActivity.open(this);
        closeGuide();
    }

    private void openSystem(Intent intent) {
        try {
            startActivity(intent);
        } catch (RuntimeException e) {
            Toast.makeText(this, R.string.setup_settings_missing, Toast.LENGTH_LONG).show();
        }
    }

    private void heading(int text) {
        ((TextView) findViewById(R.id.setup_heading)).setText(text);
    }

    private void introduction(int title, int desc) {
        add(intro, Rows.text(this, getString(title), Fonts.SEMIBOLD, R.dimen.tile_title, R.color.fg));
        add(intro, Rows.text(this, getString(desc), Fonts.REGULAR, R.dimen.nav_text, R.color.muted));
    }

    private void step(int title, int desc) {
        add(intro, Rows.text(this, getString(title), Fonts.SEMIBOLD, R.dimen.row_title, R.color.accent));
        intro.addView(Rows.text(this, getString(desc), Fonts.MEDIUM, R.dimen.status_text, R.color.segment_text));
    }

    private void note(int text) {
        add(actions, Rows.text(this, getString(text), Fonts.MEDIUM, R.dimen.nav_text, R.color.fg));
    }

    private void add(LinearLayout parent, View child) {
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(MATCH_PARENT, WRAP_CONTENT);
        if (parent.getChildCount() != 0) lp.topMargin = getResources().getDimensionPixelSize(R.dimen.gap_v);
        parent.addView(child, lp);
    }

    private void option(int icon, int title, String detail, boolean primary, View.OnClickListener tap) {
        View card = getLayoutInflater().inflate(R.layout.setup_option, actions, false);
        IconView symbol = (IconView) card.findViewById(R.id.icon);
        TextView label = (TextView) card.findViewById(R.id.title);
        TextView status = (TextView) card.findViewById(R.id.status);
        symbol.setIcon(icon);
        label.setText(title);
        status.setText(detail);
        if (primary) {
            card.setBackgroundResource(R.drawable.bg_tile_accent);
            int color = getResources().getColor(R.color.on_accent);
            symbol.setColor(color);
            ((IconView) card.findViewById(R.id.arrow)).setColor(color);
            label.setTextColor(color);
            status.setTextColor(getResources().getColor(R.color.on_accent_sub));
        }
        card.setOnClickListener(tap);
        add(actions, card);
    }

    private TextView button(int label, boolean primary, View.OnClickListener tap) {
        TextView view = Rows.text(this, getString(label), Fonts.SEMIBOLD, R.dimen.seg_text,
                primary ? R.color.on_accent : R.color.fg);
        view.setBackgroundResource(primary ? R.drawable.bg_segment_active : R.drawable.bg_stepper);
        int pad = Ui.dp(this, 8);
        view.setPadding(pad, pad, pad, pad);
        view.setGravity(Gravity.CENTER);
        view.setMinHeight(getResources().getDimensionPixelSize(R.dimen.seg_h));
        view.setFocusable(true);
        view.setOnClickListener(tap);
        return view;
    }

    private interface Save { void apply(boolean connect); }

    private void saveButtons(int connectLabel, Save save) {
        LinearLayout row = new LinearLayout(this);
        row.addView(button(R.string.setup_save, false, v -> save.apply(false)),
                new LinearLayout.LayoutParams(0, MATCH_PARENT, 1));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, MATCH_PARENT, 2);
        lp.leftMargin = getResources().getDimensionPixelSize(R.dimen.gap_h);
        row.addView(button(connectLabel, true, v -> save.apply(true)), lp);
        add(actions, row);
    }
}
