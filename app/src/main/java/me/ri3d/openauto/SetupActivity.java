package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.hardware.usb.UsbDevice;
import android.net.DhcpInfo;
import android.net.Uri;
import android.net.wifi.WifiManager;
import android.os.Build;
import android.os.Bundle;
import android.provider.Settings;
import android.text.InputType;
import android.util.TypedValue;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.WindowManager;
import android.widget.EditText;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.LinkedHashMap;
import java.util.List;
import java.util.Map;

import me.ri3d.openauto.carplay.CarPlayActivity;
import me.ri3d.openauto.carplay.CarPlayIdentityStore;
import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.transport.UsbKinds;
import me.ri3d.openauto.ui.BackGesture;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.ScenePage;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.wireless.AutomaticSetup;
import me.ri3d.openauto.wireless.ManualAddress;
import me.ri3d.openauto.wireless.PhoneSearch;

/** Shared first-run and connection guide. The coloured button is always the next step. */
public class SetupActivity extends LocalizedActivity {
    enum Page { WELCOME, WIRELESS, MANUAL, FIND, SHARE, AUTOMATIC, WIRED, SELF }

    static void open(Activity from, Page page) {
        from.startActivity(new Intent(from, SetupActivity.class).putExtra("page", page.name()));
    }

    private static final int LONGEST = 253; // characters of a host name

    private Prefs prefs;
    private ConnectionManager cm;
    private ScenePage view;
    private ArrayList<String> history;
    private Page page;
    private String host, port, phone;
    private boolean onPort, wrong, denied;

    private PhoneSearch search;
    private final Map<String, String[]> found = new LinkedHashMap<>(); // name to address and port
    private String shared;        // name other devices see
    private boolean over, failed; // the last search
    private final Runnable watchUsb = this::wired;

    @Override protected void onCreate(Bundle state) {
        super.onCreate(state);
        view = ScenePage.create(this);
        prefs = new Prefs(this);
        cm = ConnectionManager.get(this);
        BackGesture.register(this, this::back);
        history = state == null ? new ArrayList<>() : state.getStringArrayList("history");
        host = state == null ? prefs.manualIp() : state.getString("host");
        port = state == null ? String.valueOf(prefs.manualPort()) : state.getString("port");
        phone = state == null ? prefs.btPhone() : state.getString("phone");
        denied = state != null && state.getBoolean("denied");
        page = Page.valueOf(state == null ? getIntent().getStringExtra("page") : state.getString("page"));
    }

    @Override protected boolean followsSize() { return true; }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putStringArrayList("history", history);
        state.putString("page", page.name());
        state.putString("host", host);
        state.putString("port", port);
        state.putString("phone", phone);
        state.putBoolean("denied", denied);
        super.onSaveInstanceState(state);
    }

    /** Also checks the system settings again after pairing, granting access or joining Wi-Fi. */
    @Override protected void onResume() {
        super.onResume();
        display();
    }

    @Override protected void onPause() {
        view.removeCallbacks(watchUsb);
        super.onPause();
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
        else show(Page.valueOf(history.remove(history.size() - 1)));
    }

    private void go(Page next) {
        history.add(page.name());
        show(next);
    }

    private void show(Page next) {
        stopSearch();
        page = next;
        onPort = wrong = false;
        view.forget();
        display();
    }

    private void display() {
        view.removeCallbacks(watchUsb);
        Skin now = Skin.current(this);
        now = now.light ? Skin.DAWN : now;
        if (view.skin() != now) view.setSkin(now);
        switch (page) {
            case WELCOME: welcome(); break;
            case WIRELESS: wireless(); break;
            case MANUAL: manual(); break;
            case FIND:
                if (search == null && !over) lookAround();
                findPhone();
                break;
            case SHARE:
                if (search == null) shareAddress();
                sharePhone();
                break;
            case AUTOMATIC: automatic(); break;
            case WIRED: wired(); break;
            case SELF: selfMode(); break;
        }
    }

    // ---- building blocks -------------------------------------------------------------------------

    /** Returns false if this page is on screen already. */
    private boolean begin(int title, int headline, CharSequence below, Object... state) {
        return begin(title, getText(headline), below, state);
    }

    private boolean begin(int title, CharSequence headline, CharSequence below, Object... state) {
        Object[] key = new Object[state.length + 3];
        System.arraycopy(state, 0, key, 0, state.length);
        key[state.length] = page;
        key[state.length + 1] = headline;
        key[state.length + 2] = below;
        if (!view.begin(key)) return false;
        view.heroInMiddle(true);
        view.header(getText(title), page == Page.WELCOME ? null : v -> back());
        view.hero(null, headline, below);
        view.rise(ScenePage.LOW);
        if (page != Page.WELCOME) view.button(-1, R.string.setup_close, v -> closeGuide());
        return true;
    }

    private void address(boolean main) {
        if (main) view.main(IconView.PEN, getText(R.string.guide_address), getText(R.string.guide_address_note), v -> go(Page.MANUAL));
        else view.option(IconView.PEN, getText(R.string.guide_address), getText(R.string.guide_address_note), v -> go(Page.MANUAL));
    }

    private void lookUp() {
        view.option(IconView.SEARCH, getText(R.string.guide_search), getText(R.string.guide_search_note), v -> go(Page.FIND));
    }

    private void pairing() {
        AutomaticSetup check = AutomaticSetup.check(this);
        view.option(IconView.BLUETOOTH, getText(R.string.setup_automatic), getText(
                check == AutomaticSetup.NO_BLUETOOTH ? R.string.wireless_auto_needs_bt :
                check == AutomaticSetup.NO_HOTSPOT ? R.string.wireless_auto_needs_ap : R.string.guide_auto_note), v -> go(Page.AUTOMATIC));
    }

    private void cable() {
        view.option(IconView.USB, getText(R.string.home_cable), getText(cm.usbHostAvailable()
                ? R.string.guide_usb_note : R.string.wired_no_host), v -> go(Page.WIRED));
    }

    // ---- pages -----------------------------------------------------------------------------------

    private void welcome() {
        if (!begin(R.string.app_name, R.string.guide_welcome, null)) return;
        view.button(-1, R.string.settings, v -> startActivity(new Intent(this, SettingsActivity.class)));
        view.button(-1, prefs.shouldShowSetup() ? R.string.setup_skip : R.string.setup_close, v -> closeGuide());
        view.main(IconView.WIFI, getText(R.string.guide_android), getText(R.string.guide_android_note), v -> go(Page.WIRELESS));
        view.heading(getText(R.string.guide_other));
        cable();
        if (Build.VERSION.SDK_INT >= SelfMode.MIN_SDK_FOR_AA) {
            view.option(IconView.SELF, getText(R.string.home_self), getText(R.string.guide_self_note), v -> go(Page.SELF));
        }
        view.option(IconView.PLAY, getText(R.string.guide_test), getText(R.string.guide_test_note), v -> VideoCheckActivity.open(this));
    }

    private void wireless() {
        if (!begin(R.string.guide_android, R.string.guide_wifi, null)) return;
        address(true);
        view.heading(getText(R.string.guide_find_heading));
        lookUp();
        pairing();
        cable();
    }

    private void manual() {
        String gateway = gateway();
        if (!view.begin(page, onPort, gateway)) return;
        view.header(getText(R.string.setup_manual), v -> back());
        LinearLayout steps = new LinearLayout(this);
        steps.setOrientation(LinearLayout.VERTICAL);
        for (int text : new int[]{R.string.guide_step_wifi, R.string.guide_step_server}) {
            TextView step = view.label(getText(text), Fonts.MEDIUM, R.dimen.scene_option_title, view.skin().fg);
            step.setPadding(0, getResources().getDimensionPixelSize(R.dimen.scene_gap) / 2, 0, 0);
            steps.addView(step);
        }
        view.over(steps);
        view.heroInMiddle(false);
        view.typing(onPort ? null : v -> typeName());
        view.shortcuts(new CharSequence[]{getText(R.string.guide_search_short),
                getText(gateway == null ? R.string.guide_wifi_settings : R.string.guide_gateway),
                onPort ? getText(R.string.guide_port_back) : getString(R.string.guide_port_button, port)}, i -> {
            if (i == 0) go(Page.FIND);
            else if (i == 2) {
                onPort = !onPort;
                wrong = false;
                manual();
            } else if (gateway == null) openSystem(new Intent(Settings.ACTION_WIFI_SETTINGS));
            else {
                host = gateway;
                onPort = wrong = false;
                view.forget();
                manual();
            }
        });
        view.main(-1, getText(R.string.connect), null, v -> connectManual());
        view.keypad(".", this::type);
        typed();
    }

    /** Only the typed line changes, so a rotary dial keeps its place on the keypad. */
    private void typed() {
        view.hero(getText(wrong ? onPort ? R.string.guide_bad_port : R.string.guide_bad_ip
                : onPort ? R.string.guide_port : R.string.guide_ip), onPort ? port : host, null);
        view.wrong(wrong);
    }

    private void type(int key) {
        String text = onPort ? port : host;
        if (key == ScenePage.ERASE) text = text.isEmpty() ? text : text.substring(0, text.length() - 1);
        else if (key == ScenePage.SPECIAL) text = onPort || text.length() >= LONGEST ? text : text + ".";
        else if (text.length() < (onPort ? 5 : LONGEST)) text += key;
        if (onPort) port = text;
        else host = text;
        wrong = false;
        typed();
    }

    /** Names and IPv6 addresses need the system keyboard. */
    private void typeName() {
        EditText field = new EditText(this);
        field.setTypeface(Fonts.get(this, Fonts.MEDIUM));
        field.setTextSize(TypedValue.COMPLEX_UNIT_PX, getResources().getDimension(R.dimen.box_button_text));
        field.setTextColor(Skin.NIGHT.fg);
        field.setInputType(InputType.TYPE_CLASS_TEXT | InputType.TYPE_TEXT_VARIATION_URI);
        field.setText(host);
        field.setSelectAllOnFocus(true);
        field.setGravity(Gravity.CENTER_VERTICAL);
        field.setMinHeight(getResources().getDimensionPixelSize(R.dimen.box_button_h));
        int pad = getResources().getDimensionPixelSize(R.dimen.scene_option_pad);
        field.setPadding(pad, 0, pad, 0);
        field.setBackgroundDrawable(Skin.NIGHT.card(this, R.dimen.scene_option_radius));
        Dialogs.Box box = Dialogs.box(this, R.string.guide_ip_type).view(field)
                .button(R.string.cancel, Dialogs.PLAIN, null)
                .button(R.string.ok, Dialogs.SAFE, () -> {
                    host = field.getText().toString().trim();
                    wrong = false;
                    typed();
                });
        box.show();
        box.getWindow().setSoftInputMode(WindowManager.LayoutParams.SOFT_INPUT_STATE_VISIBLE | WindowManager.LayoutParams.SOFT_INPUT_ADJUST_RESIZE);
        field.requestFocus();
    }

    @Override public boolean onKeyDown(int code, KeyEvent event) {
        if (page == Page.MANUAL) {
            char typed = event.getNumber();
            if (code == KeyEvent.KEYCODE_DEL) type(ScenePage.ERASE);
            else if (code == KeyEvent.KEYCODE_PERIOD || code == KeyEvent.KEYCODE_NUMPAD_DOT) type(ScenePage.SPECIAL);
            else if (typed >= '0' && typed <= '9') type(typed - '0');
            else return super.onKeyDown(code, event);
            return true;
        }
        return super.onKeyDown(code, event);
    }

    @SuppressWarnings("deprecation") // Also available on API 16. The gateway is an optional shortcut.
    private String gateway() {
        try {
            WifiManager wifi = (WifiManager) getApplicationContext().getSystemService(WIFI_SERVICE);
            DhcpInfo dhcp = wifi == null ? null : wifi.getDhcpInfo();
            return dhcp == null ? null : ManualAddress.gateway(dhcp.gateway);
        } catch (RuntimeException unavailable) {
            return null; // Wi-Fi service or DHCP details may be missing on this radio
        }
    }

    private void connectManual() {
        int number = ManualAddress.port(port);
        boolean badHost = !ManualAddress.validHost(host);
        if (badHost || number < 0) {
            wrong = true;
            if (onPort == badHost) { // show the field that needs correcting
                onPort = !badHost;
                manual();
            }
            typed();
            return;
        }
        connectTo(host, number);
    }

    private void connectTo(String address, int number) {
        prefs.saveManual(address, number);
        project(() -> cm.connectTcp(address, number));
    }

    // ---- search on this Wi-Fi --------------------------------------------------------------------

    private void lookAround() {
        found.clear();
        over = failed = false;
        search = new PhoneSearch(this, new PhoneSearch.Listener() {
            @Override public void found(String name, String address, int number) {
                found.put(name, new String[]{address, String.valueOf(number)});
                findPhone();
            }
            @Override public void lost(String name) {
                found.remove(name);
                findPhone();
            }
            @Override public void advertised(String name) {}
            @Override public void ended(boolean error) {
                search = null;
                over = true;
                failed = error;
                if (page == Page.FIND) findPhone();
            }
        });
        search.start(false, 0);
    }

    private void searchAgain() {
        stopSearch();
        over = false;
        display();
    }

    private void findPhone() {
        List<String> names = new ArrayList<>(found.keySet());
        if (names.isEmpty()) {
            if (!begin(R.string.guide_find_title, over ? R.string.guide_find_none : R.string.guide_find,
                    !over ? null : getText(failed ? R.string.guide_find_error : R.string.guide_find_over))) return;
            if (over) view.main(IconView.RETRY, getText(R.string.guide_find_again), null, v -> searchAgain());
            else view.waiting(getText(R.string.guide_find_wait), null);
            view.heading(getText(R.string.guide_find_heading_phone));
            view.steps(0, getText(R.string.guide_find_1), getText(R.string.guide_find_2), getText(R.string.guide_find_3));
            view.space();
            view.small(R.string.share_phone, v -> go(Page.SHARE));
            view.small(R.string.guide_address, v -> typeInstead());
            return;
        }
        String[] first = found.get(names.get(0));
        if (!begin(R.string.guide_find_title, getString(R.string.guide_found, names.get(0)), first[0], names)) return;
        view.rise(ScenePage.HIGH / 2f);
        view.main(IconView.WIFI, getText(R.string.connect), null, v -> connectTo(first[0], Integer.parseInt(first[1])));
        view.compact();
        if (names.size() > 1) view.heading(getText(R.string.guide_found_more));
        for (String name : names.subList(1, names.size())) {
            String[] other = found.get(name);
            view.option(IconView.PHONE, name, other[0], v -> connectTo(other[0], Integer.parseInt(other[1])));
        }
        view.space();
        view.small(R.string.guide_find_again, v -> searchAgain());
        view.small(R.string.guide_address, v -> typeInstead());
    }

    /** Back to the keypad if the search was opened from there. */
    private void typeInstead() {
        if (!history.isEmpty() && Page.MANUAL.name().equals(history.get(history.size() - 1))) back();
        else go(Page.MANUAL);
    }

    private void shareAddress() {
        shared = null;
        search = new PhoneSearch(this, new PhoneSearch.Listener() {
            @Override public void found(String name, String address, int number) {}
            @Override public void lost(String name) {}
            @Override public void advertised(String name) {
                shared = name;
                sharePhone();
            }
            @Override public void ended(boolean error) {
                search = null;
                found.clear();
                over = true; // the search page then offers to look again instead of starting by itself
                failed = error;
                if (page == Page.SHARE) back();
            }
        });
        int number = ManualAddress.port(port);
        search.start(true, number < 1 ? Prefs.DEFAULT_PORT : number);
    }

    private void sharePhone() {
        if (page != Page.SHARE) return;
        if (!begin(R.string.share_phone, shared == null ? getText(R.string.guide_share_start)
                : getString(R.string.guide_share, shared), shared == null ? null : getText(R.string.guide_share_below))) return;
        view.quiet(getText(R.string.stop_share), getText(R.string.guide_share_end), v -> back());
        view.heading(getText(R.string.guide_share_heading));
        view.steps(0, getText(R.string.guide_share_1), getText(R.string.guide_share_2), getText(R.string.guide_share_3));
        view.space();
        view.note(getText(R.string.guide_share_note));
    }

    // ---- automatic pairing -----------------------------------------------------------------------

    @Override public void onRequestPermissionsResult(int code, String[] permissions, int[] grants) {
        super.onRequestPermissionsResult(code, permissions, grants);
        denied = code == Perms.REQ_BT
                ? !Perms.hasBluetooth(this) || (Build.VERSION.SDK_INT >= 33 && !Perms.hasHotspot(this))
                : !Perms.hasHotspot(this);
        if (page == Page.AUTOMATIC) automatic();
    }

    private void automatic() {
        AutomaticSetup check = AutomaticSetup.check(this);
        if (check == AutomaticSetup.NO_BLUETOOTH || check == AutomaticSetup.NO_HOTSPOT) {
            if (!begin(R.string.setup_automatic, R.string.guide_no_pair, getText(check == AutomaticSetup.NO_BLUETOOTH
                    ? R.string.wireless_auto_needs_bt : R.string.wireless_auto_needs_ap))) return;
            address(true);
            view.heading(getText(R.string.guide_try));
            lookUp();
            cable();
            return;
        }
        PairedPhones paired = new PairedPhones(this);
        if (check == AutomaticSetup.READY && !paired.isEmpty()) {
            choosePhone(paired);
            return;
        }
        if (!begin(R.string.setup_automatic, R.string.guide_pair, null, check, denied)) return;
        switch (check) {
            case ALLOW_BLUETOOTH:
                step(IconView.BLUETOOTH, R.string.setup_nearby, () -> Perms.requestPairing(this));
                break;
            case ENABLE_BLUETOOTH:
                step(IconView.BLUETOOTH, R.string.setup_enable_bt, () -> BluetoothScreen.ENABLE.open(this));
                break;
            case ALLOW_HOTSPOT:
                step(IconView.WIFI, Build.VERSION.SDK_INT >= 33 ? R.string.setup_nearby : R.string.setup_allow_location,
                        () -> Perms.requestHotspot(this));
                break;
            case ENABLE_LOCATION:
                step(IconView.GEAR, R.string.setup_enable_location,
                        () -> openSystem(new Intent(Settings.ACTION_LOCATION_SOURCE_SETTINGS)));
                break;
            default:
                step(IconView.BLUETOOTH, R.string.guide_pair_open, () -> BluetoothScreen.SETTINGS.open(this));
        }
        needs(check);
        view.space();
        boolean permission = check == AutomaticSetup.ALLOW_BLUETOOTH || check == AutomaticSetup.ALLOW_HOTSPOT;
        if (denied && permission) {
            view.note(getText(R.string.setup_denied));
            view.small(R.string.setup_permissions, v -> openSystem(new Intent(Settings.ACTION_APPLICATION_DETAILS_SETTINGS,
                    Uri.parse("package:" + getPackageName()))));
        }
        if (check == AutomaticSetup.READY) view.small(R.string.guide_pair_wait, v -> connectAutomatic());
        view.small(R.string.guide_pair_type, v -> go(Page.MANUAL));
    }

    private void step(int icon, int label, Runnable tap) {
        view.main(icon, getText(label), null, v -> tap.run());
    }

    /** Which of these this Android version asks for differs. The order is the one of {@link AutomaticSetup}. */
    private void needs(AutomaticSetup check) {
        int sdk = Build.VERSION.SDK_INT;
        List<CharSequence> steps = new ArrayList<>();
        int done = 0;
        if (sdk >= 31) steps.add(getText(R.string.guide_pair_nearby));
        boolean granted = check != AutomaticSetup.ALLOW_BLUETOOTH && !(sdk >= 33 && check == AutomaticSetup.ALLOW_HOTSPOT);
        if (granted) done = steps.size();
        steps.add(getText(R.string.guide_pair_bluetooth));
        if (granted && check != AutomaticSetup.ENABLE_BLUETOOTH) done = steps.size();
        if (sdk >= (prefs.direct() ? 23 : 26) && sdk < 33) {
            steps.add(getText(R.string.guide_pair_place));
            if (check == AutomaticSetup.ENABLE_LOCATION || check == AutomaticSetup.READY) done = steps.size();
            steps.add(getText(R.string.guide_pair_location));
            if (check == AutomaticSetup.READY) done = steps.size();
        }
        steps.add(getText(R.string.guide_pair_phone));
        view.heading(getText(R.string.guide_pair_needs));
        view.steps(done, steps.toArray(new CharSequence[0]));
    }

    private void choosePhone(PairedPhones paired) {
        boolean missing = phone != null && !paired.contains(phone);
        if (missing) phone = null;
        if (!begin(R.string.setup_automatic, R.string.guide_choose, missing ? getText(R.string.setup_pair_missing) : null,
                phone, paired.names())) return;
        view.rise(ScenePage.HIGH / 3f);
        view.main(IconView.BLUETOOTH, phone == null ? getText(R.string.guide_pair_wait)
                : getString(R.string.guide_choose_main, paired.label(phone)), null, v -> connectAutomatic());
        view.heading(getText(R.string.guide_choose_heading));
        view.compact();
        view.radio(getText(R.string.phone_any), null, phone == null, v -> choose(null));
        for (String address : paired.addresses()) {
            view.radio(paired.label(address), null, address.equals(phone), v -> choose(address));
        }
        view.space();
        view.small(R.string.guide_pair_more, v -> BluetoothScreen.SETTINGS.open(this));
    }

    private void choose(String address) {
        phone = address;
        automatic();
    }

    private void connectAutomatic() {
        if (AutomaticSetup.check(this) != AutomaticSetup.READY) {
            automatic();
            return;
        }
        prefs.saveAutomatic(phone);
        project(cm::startWireless);
    }

    // ---- cable and this device -------------------------------------------------------------------

    private void wired() {
        view.removeCallbacks(watchUsb);
        if (page != Page.WIRED) return;
        if (!cm.usbHostAvailable()) {
            if (!begin(R.string.home_cable, R.string.guide_no_usb, getText(R.string.guide_no_usb_below))) return;
            view.main(IconView.WIFI, getText(R.string.link_use_wifi), null, v -> go(Page.WIRELESS));
            view.heading(getText(R.string.guide_no_usb_heading));
            address(false);
            lookUp();
            pairing();
            return;
        }
        view.postDelayed(watchUsb, 1000); // not every phone sends an attach event to a chosen app
        UsbDevice device = cm.findWiredPhone();
        boolean iPhone = device != null && UsbKinds.isCarPlayPhone(device);
        if (iPhone && !new CarPlayIdentityStore(this).provisioned()) {
            if (!begin(R.string.home_cable, R.string.guide_iphone, null, true)) return;
            view.main(-1, getText(R.string.guide_iphone_main), null, v -> {
                closeGuide();
                startActivity(new Intent(this, SettingsActivity.class)
                        .putExtra(SettingsActivity.EXTRA_CATEGORY, SettingsActivity.CARPLAY));
            });
            view.text(getText(R.string.guide_iphone_text));
        } else if (device != null) {
            if (!begin(R.string.home_cable, R.string.guide_ready, null, iPhone)) return;
            view.rise(ScenePage.HIGH / 2f);
            view.main(IconView.USB, getText(R.string.connect), getText(iPhone ? R.string.cp_title : R.string.guide_ready_usb), v -> connectWired());
            view.heading(getText(R.string.guide_ready_heading));
            view.steps(2, getText(R.string.guide_check_unlock), getText(R.string.guide_check_cable));
        } else {
            if (!begin(R.string.home_cable, R.string.guide_usb, null)) return;
            view.waiting(getText(R.string.guide_usb_wait), null);
            view.heading(getText(R.string.guide_check));
            view.steps(0, getText(R.string.guide_check_unlock), getText(R.string.guide_check_cable), getText(R.string.guide_check_ok));
        }
        view.space();
        view.small(R.string.link_use_wifi, v -> go(Page.WIRELESS));
    }

    private void connectWired() {
        UsbDevice device = cm.findWiredPhone();
        if (device != null && UsbKinds.isCarPlayPhone(device)) {
            if (CarPlayActivity.open(this, device)) closeGuide();
        } else if (device != null) {
            project(() -> cm.connectUsb(device));
        } else {
            wired();
        }
    }

    private void selfMode() {
        String reason = SelfMode.unavailableReason(this);
        if (reason != null) {
            if (!begin(R.string.home_self, R.string.guide_no_self, reason)) return;
            view.main(IconView.PHONE, getText(R.string.guide_connect_phone), null, v -> go(Page.WIRELESS));
            view.heading(getText(R.string.guide_works));
            address(false);
            lookUp();
            cable();
            return;
        }
        if (!begin(R.string.home_self, R.string.guide_self, getText(R.string.guide_self_below))) return;
        view.main(IconView.SELF, getText(R.string.guide_start), null,
                v -> project(() -> cm.connectTcp("127.0.0.1", SelfMode.HEAD_UNIT_SERVER_PORT)));
        view.heading(getText(R.string.guide_once));
        view.steps(0, getText(R.string.guide_self_1), getText(R.string.guide_self_2), getText(R.string.guide_self_3));
        view.space();
        Intent androidAuto = SelfMode.openAndroidAuto(this);
        if (androidAuto != null) view.small(R.string.self_open_aa, v -> openSystem(androidAuto));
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
}
