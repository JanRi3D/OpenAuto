package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.bluetooth.BluetoothAdapter;
import android.content.ComponentName;
import android.content.Intent;
import android.content.pm.PackageManager;
import android.net.Uri;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.Gravity;
import android.view.View;
import android.widget.FrameLayout;
import android.widget.LinearLayout;
import android.widget.ScrollView;
import android.widget.TextView;
import android.widget.Toast;

import java.util.ArrayList;
import java.util.List;
import java.util.Locale;

import me.ri3d.openauto.aa.NativeTls;
import me.ri3d.openauto.carplay.CarPlayActivity;
import me.ri3d.openauto.carplay.CarPlayCheckActivity;
import me.ri3d.openauto.carplay.CarPlayIdentityStore;
import me.ri3d.openauto.carplay.CarPlayManager;
import me.ri3d.openauto.carplay.CarPlayPlaybackActivity;
import me.ri3d.openauto.carplay.IdentityImport;
import me.ri3d.openauto.diag.CryptoBench;
import me.ri3d.openauto.diag.Decoders;
import me.ri3d.openauto.diag.DeviceInfo;
import me.ri3d.openauto.settings.AmbientLight;
import me.ri3d.openauto.settings.ButtonMapping;
import me.ri3d.openauto.settings.ExpertCodeDialog;
import me.ri3d.openauto.settings.ExpertSettings;
import me.ri3d.openauto.settings.Faders;
import me.ri3d.openauto.settings.NightMode;
import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.Place;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.settings.Rows;
import me.ri3d.openauto.settings.TrackButtonDialog;
import me.ri3d.openauto.ui.BackGesture;
import me.ri3d.openauto.ui.BarlowText;
import me.ri3d.openauto.ui.ClockView;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.Preview;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.ui.Ui;
import me.ri3d.openauto.wireless.DirectGroup;
import me.ri3d.openauto.wireless.ManualLaunch;

/** Pages on the left, their rows in one or two columns on the right. Only implemented settings appear. */
public class SettingsActivity extends LocalizedActivity {
    public static final String EXTRA_CATEGORY = "category";
    public static final int GENERAL = 0, VIDEO = 1, AUDIO = 2, INPUT = 3, BLUETOOTH = 4, WIRELESS = 5, DIAGNOSTICS = 6,
            DASHBOARD = 7, CARPLAY = 8;
    // Never accepted from an intent or a saved state: these need the code.
    private static final int X_VIDEO = 9, X_SOUND = 10, X_MIC = 11, X_PAIRING = 12;
    private static final int[] PAGES = {GENERAL, DASHBOARD, VIDEO, AUDIO, INPUT, BLUETOOTH, WIRELESS, CARPLAY, DIAGNOSTICS};
    private static final int[] EXPERT_PAGES = {X_VIDEO, X_SOUND, X_MIC, X_PAIRING};
    private static final int[] LABELS = {R.string.cat_general, R.string.cat_video, R.string.cat_audio, R.string.cat_input,
            R.string.cat_bluetooth, R.string.cat_wireless, R.string.cat_diagnostics, R.string.dashboard, R.string.cat_carplay,
            R.string.cat_video, R.string.expert_sound, R.string.set_mic, R.string.expert_pairing};
    private static final int[] ICONS = {IconView.SLIDERS, IconView.MONITOR, IconView.SPEAKER, IconView.TOUCH,
            IconView.BLUETOOTH, IconView.WIFI, IconView.ACTIVITY, IconView.DASHBOARD, IconView.PHONE,
            IconView.MONITOR, IconView.SPEAKER, IconView.MIC, IconView.WIFI};
    static final int[][] RES_SIZES = {{800, 480}, {1280, 720}, {1920, 1080}};
    static final int[] RES_VALUES = {480, 720, 1080};
    private static final int REQ_NOTIFY = 6, REQ_WIFI_NAME = 7, REQ_PLACE = 8;

    private final Handler ui = new Handler();
    private LinearLayout nav, columns, column;
    private ScrollView scroll;
    private Prefs prefs;
    private IdentityImport identity;
    private TrackButtonDialog trackTest;
    private Dialog dialog; // the one that must not outlive this screen
    private int current = -1, lastCategory = GENERAL;
    private boolean expertOpen;
    private int generation; // guards async row builders against a category switch

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        Insets.systemBars(getWindow());
        Insets.fit(findViewById(R.id.root));
        prefs = new Prefs(this);
        identity = new IdentityImport(this, savedInstanceState, () -> { if (current == CARPLAY) refresh(); });
        nav = (LinearLayout) findViewById(R.id.nav);
        columns = (LinearLayout) findViewById(R.id.columns);
        scroll = (ScrollView) findViewById(R.id.scroll);
        View back = findViewById(R.id.back);
        back.setBackground(Skin.NIGHT.bare(this, R.dimen.nav_radius));
        back.setOnClickListener(v -> back());
        BackGesture.register(this, this::back);
        View lock = headButton(IconView.LOCK, R.string.expert_lock, () -> show(lastCategory));
        ((LinearLayout) findViewById(R.id.rail_foot)).addView(lock, new LinearLayout.LayoutParams(-1, px(R.dimen.head_button_h)));
        show(savedInstanceState == null ? getIntent().getIntExtra(EXTRA_CATEGORY, GENERAL)
                : savedInstanceState.getInt(EXTRA_CATEGORY, GENERAL));
    }

    @Override protected void onNewIntent(Intent intent) {
        super.onNewIntent(intent);
        setIntent(intent);
        show(intent.getIntExtra(EXTRA_CATEGORY, lastCategory));
    }

    @Override protected boolean followsSize() { return true; }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt(EXTRA_CATEGORY, lastCategory);
        identity.save(state);
        super.onSaveInstanceState(state);
    }

    @Override protected void onRestart() {
        super.onRestart();
        if (current == -1) show(lastCategory);
        else if (current != AUDIO && current != DIAGNOSTICS) refresh(); // permissions or phones may have changed meanwhile
    }

    @Override protected void onPause() {
        if (trackTest != null) {
            trackTest.dismiss();
            trackTest = null;
        }
        super.onPause();
    }

    @Override protected void onStop() {
        if (dialog != null) dialog.dismiss();
        if (expertOpen) {
            // Drop unlocked controls now, but defer decoder and diagnostic probes until visible.
            expertOpen = false;
            current = -1;
            generation++;
            columns.removeAllViews();
        }
        super.onStop();
    }

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == Perms.REQ_GPS) {
            boolean granted = Perms.hasGps(this);
            prefs.put(Prefs.RADIO_GPS, granted);
            if (!granted) Toast.makeText(this, R.string.gps_denied, Toast.LENGTH_LONG).show();
        }
        if (requestCode == REQ_PLACE) Place.refresh(this, ConnectionManager.get(this)::nightModeChanged);
        refresh();
    }

    @Override protected void onActivityResult(int requestCode, int resultCode, Intent data) {
        super.onActivityResult(requestCode, resultCode, data);
        identity.onResult(requestCode, resultCode, data);
    }

    @SuppressLint("GestureBackNavigation") // Hardware Back on older radios. BackGesture handles API 33+.
    @Override public void onBackPressed() { back(); }

    private void back() {
        if (expertOpen) show(lastCategory);
        else finish();
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        if (hasFocus) Insets.systemBars(getWindow());
    }

    // ---- frame --------------------------------------------------------------------------------

    private static boolean expert(int page) { return page >= X_VIDEO; }

    private void show(int requested) {
        // A category extra or a restored activity must never be enough to enter expert settings.
        int page = requested >= 0 && requested < LABELS.length && (expertOpen || !expert(requested)) ? requested : GENERAL;
        if (page == current) return;
        current = page;
        expertOpen = expert(page);
        if (!expertOpen) lastCategory = page;
        generation++;
        int[] pages = expertOpen ? EXPERT_PAGES : PAGES;
        if (nav.getChildCount() != pages.length) buildFrame(pages);
        ((TextView) findViewById(R.id.screen_title)).setText(LABELS[page]);
        scroll.scrollTo(0, 0);
        for (int i = 0; i < pages.length; i++) mark(nav.getChildAt(i), pages[i] == page);
        build();
    }

    /** The expert pages replace the list of pages, so that Back and Lock mean the same everywhere. */
    private void buildFrame(int[] pages) {
        boolean focused = nav.findFocus() != null || !columns.isInTouchMode();
        nav.removeAllViews();
        for (int page : pages) {
            LinearLayout item = new LinearLayout(this);
            item.setGravity(Gravity.CENTER_VERTICAL);
            item.setPadding(px(R.dimen.rail_pad), 0, 0, 0);
            int side = px(R.dimen.nav_icon);
            LinearLayout.LayoutParams icon = new LinearLayout.LayoutParams(side, side);
            icon.rightMargin = px(R.dimen.scene_option_gap);
            item.addView(new IconView(this, ICONS[page], Skin.NIGHT.muted, 1.9f), icon);
            BarlowText label = Dialogs.label(this, s(LABELS[page]), Fonts.MEDIUM, R.dimen.nav_text, Skin.NIGHT.muted);
            label.setSingleLine(true);
            label.setEllipsize(android.text.TextUtils.TruncateAt.END);
            item.addView(label);
            item.setFocusable(true);
            item.setBackground(Skin.NIGHT.bare(this, R.dimen.nav_radius)); // before it can get the focus: without one Android adds its own colour
            item.setOnClickListener(v -> show(page));
            nav.addView(item, new LinearLayout.LayoutParams(-1, px(R.dimen.nav_item_h)));
        }
        if (focused) nav.getChildAt(0).requestFocus();
        ((TextView) findViewById(R.id.rail_title)).setText(expertOpen ? R.string.expert_button : R.string.settings);
        findViewById(R.id.rail_foot).setVisibility(expertOpen ? View.VISIBLE : View.GONE);
        LinearLayout head = (LinearLayout) findViewById(R.id.head);
        if (head.getChildCount() > 1) head.removeViewAt(1);
        head.addView(expertOpen ? headButton(IconView.RETRY, R.string.expert_defaults, this::askExpertReset)
                : headButton(IconView.LOCK, R.string.expert_button, this::askCode),
                new LinearLayout.LayoutParams(-2, px(R.dimen.head_button_h)));
    }

    /** Round on the left only: the right side touches the page. */
    private android.graphics.drawable.Drawable tab(int fill, int line) {
        float round = px(R.dimen.nav_radius);
        android.graphics.drawable.GradientDrawable tab = Skin.shape(fill, Skin.NIGHT.fg, line, 0);
        tab.setCornerRadii(new float[]{round, round, 0, 0, 0, 0, round, round});
        return tab;
    }

    private void mark(View item, boolean on) {
        LinearLayout row = (LinearLayout) item;
        int fill = on ? Skin.NIGHT.sky : 0;
        android.graphics.drawable.StateListDrawable states = new android.graphics.drawable.StateListDrawable();
        states.addState(new int[]{android.R.attr.state_focused}, tab(fill, Ui.dp(this, 3)));
        // The open page's entry keeps the colour of the page, which it joins on the right.
        states.addState(new int[]{android.R.attr.state_pressed}, tab(on ? fill : Skin.NIGHT.edge, 0));
        states.addState(new int[0], tab(fill, 0));
        row.setBackground(states);
        row.setSelected(on);
        int color = on ? Skin.NIGHT.fg : Skin.NIGHT.muted;
        ((IconView) row.getChildAt(0)).setColor(color);
        BarlowText label = (BarlowText) row.getChildAt(1);
        label.setTextColor(color);
        label.setFont(on ? Fonts.SEMIBOLD : Fonts.MEDIUM);
        if (on) item.post(() -> {
            View rail = findViewById(R.id.nav_scroll);
            int y = rail.getScrollY();
            if (item.getTop() < y) rail.scrollTo(0, item.getTop());
            else if (item.getBottom() > y + rail.getHeight()) rail.scrollTo(0, item.getBottom() - rail.getHeight());
        });
    }

    private View headButton(int icon, int label, Runnable tap) {
        LinearLayout button = new LinearLayout(this);
        button.setGravity(Gravity.CENTER);
        int pad = px(R.dimen.scene_option_pad), side = px(R.dimen.scene_button_icon);
        button.setPadding(pad, 0, pad, 0);
        button.setBackground(Skin.NIGHT.card(this, R.dimen.nav_radius));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
        lp.rightMargin = px(R.dimen.scene_gap);
        button.addView(new IconView(this, icon, Skin.NIGHT.fg, 2), lp);
        button.addView(Dialogs.label(this, s(label), Fonts.SEMIBOLD, R.dimen.head_button_text, Skin.NIGHT.fg));
        button.setFocusable(true);
        button.setOnClickListener(v -> tap.run());
        return button;
    }

    private void askCode() {
        dialog = new ExpertCodeDialog(this, () -> {
            expertOpen = true;
            show(X_VIDEO);
        });
        dialog.show();
    }

    /** Builds the page again after a change. A rotary dial stays on the row it was on. */
    private void refresh() {
        if (current == -1) return;
        String row = null;
        int place = 0;
        View focus = columns.findFocus();
        for (View v = focus; v != null && v != columns; v = (View) v.getParent()) {
            if (v.getTag() instanceof String) {
                row = (String) v.getTag();
                place = v.getFocusables(View.FOCUS_DOWN).indexOf(focus);
                break;
            }
        }
        int y = scroll.getScrollY(), before = ++generation;
        build();
        View again = row == null ? null : columns.findViewWithTag(row);
        if (again != null) {
            List<View> targets = again.getFocusables(View.FOCUS_DOWN);
            if (!targets.isEmpty()) targets.get(Math.max(0, Math.min(place, targets.size() - 1))).requestFocus();
        }
        scroll.post(() -> { if (before == generation) scroll.scrollTo(0, y); });
    }

    private void build() {
        columns.removeAllViews();
        columns(1, 1);
        switch (current) {
            case GENERAL: buildGeneral(); break;
            case DASHBOARD: buildDashboard(); break;
            case VIDEO: buildVideo(); break;
            case AUDIO: buildAudio(); break;
            case INPUT: buildInput(); break;
            case BLUETOOTH: buildBluetooth(); break;
            case WIRELESS: buildWireless(); break;
            case CARPLAY: buildCarPlay(); break;
            case X_VIDEO: buildExpertVideo(); break;
            case X_SOUND: buildExpertSound(); break;
            case X_MIC: buildExpertMic(); break;
            case X_PAIRING: buildExpertPairing(); break;
            default: buildDiagnostics(); break;
        }
    }

    private boolean wide() { return getResources().getBoolean(R.bool.two_columns); }

    /** Shares of the width. On short displays everything goes into one column, in the order it is added. */
    private void columns(int left, int right) {
        columns.removeAllViews();
        for (int share : wide() && right > 0 ? new int[]{left, right} : new int[]{1}) {
            LinearLayout next = new LinearLayout(this);
            next.setOrientation(LinearLayout.VERTICAL);
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(0, -2, share);
            if (columns.getChildCount() > 0) lp.leftMargin = px(R.dimen.column_gap);
            columns.addView(next, lp);
        }
        left();
    }

    private void left() { column = (LinearLayout) columns.getChildAt(0); }
    private void right() { column = (LinearLayout) columns.getChildAt(columns.getChildCount() - 1); }

    private void section(int title) {
        BarlowText heading = Dialogs.label(this, s(title), Fonts.SEMIBOLD, R.dimen.row_head, Skin.NIGHT.muted);
        heading.setGravity(Gravity.BOTTOM);
        int pad = px(R.dimen.row_pad);
        heading.setPadding(pad, pad, pad, pad / 2);
        heading.setMinHeight(px(R.dimen.row_head_h));
        column.addView(heading);
    }

    private void add(View row) {
        View line = new View(this);
        line.setBackgroundColor(getResources().getColor(R.color.line));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, Math.max(1, Ui.dp(this, 1)));
        lp.leftMargin = lp.rightMargin = px(R.dimen.row_pad);
        column.addView(line, lp);
        column.addView(row, new LinearLayout.LayoutParams(-1, -2));
    }

    private BarlowText paragraph(CharSequence text, int color) {
        BarlowText view = Rows.text(this, text, Fonts.MEDIUM, R.dimen.row_note, color);
        int pad = px(R.dimen.row_pad);
        view.setPadding(pad, pad, pad, pad * 3 / 2);
        column.addView(view);
        return view;
    }

    private void toggle(String key, int title, int note, boolean on) {
        add(Rows.toggle(this, s(title), note == 0 ? null : s(note), on, null, i -> prefs.put(key, i == 1)));
    }

    private void toggle(String key, int title, int note) { toggle(key, title, note, prefs.raw().getBoolean(key, false)); }

    private void choice(String key, int title, int note, int[] labels, String[] values, String selected) {
        add(Rows.choice(this, s(title), note == 0 ? null : s(note), texts(labels), Math.max(0, indexOf(values, selected)), null,
                i -> prefs.put(key, values[i])));
    }

    /** Opens an Android settings page that some radios do not have. */
    private void open(String action, boolean forThisApp) {
        Intent page = new Intent(action);
        if (forThisApp) page.setData(Uri.parse("package:" + getPackageName()));
        try { startActivity(page); }
        catch (RuntimeException missing) { Toast.makeText(this, R.string.setup_settings_missing, Toast.LENGTH_LONG).show(); }
    }

    // ---- General ------------------------------------------------------------------------------

    private static final String[] BARS = {"full", "notch", "status", "normal"};
    private static final int[] BAR_LABELS = {R.string.bars_full, R.string.bars_notch, R.string.bars_status, R.string.bars_normal};
    private static final int[] BAR_NOTES = {R.string.bars_full_desc, R.string.bars_notch_desc, R.string.bars_status_desc, R.string.bars_normal_desc};

    private void buildGeneral() {
        section(R.string.group_start);
        add(Rows.toggle(this, s(R.string.set_auto_start), s(R.string.set_auto_start_desc), prefs.autoStart(), null, i -> {
            prefs.put(Prefs.AUTO_START, i == 1);
            UsbAttachActivity.setEnabled(this, prefs.autoStart());
        }));
        startSwitch(Prefs.BOOT, R.string.boot_start, R.string.boot_desc);
        startSwitch(Prefs.WAKE, R.string.wake_start, R.string.wake_desc);
        if (Build.VERSION.SDK_INT >= 29 && !android.provider.Settings.canDrawOverlays(this)) {
            add(Rows.action(this, s(R.string.start_access), s(R.string.start_desc),
                    v -> open(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true)));
        }

        section(R.string.group_driving);
        toggle(Prefs.KEEP_ON, R.string.set_keep_screen_on, R.string.set_keep_screen_on_desc, prefs.keepScreenOn());
        if (RadioGps.supported(this)) {
            boolean sharing = prefs.radioGps() && Perms.hasGps(this);
            add(Rows.toggle(this, s(R.string.radio_gps), s(R.string.radio_gps_desc), sharing, null, i -> {
                if (i == 1 && !Perms.hasGps(this)) {
                    Perms.requestGps(this);
                } else {
                    prefs.put(Prefs.RADIO_GPS, i == 1);
                    refresh();
                }
            }));
            if (sharing && !RadioGps.enabled(this)) {
                add(Rows.action(this, s(R.string.gps_off), s(R.string.gps_off_desc),
                        v -> open(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS, false)));
            }
        } else {
            add(Rows.row(this, s(R.string.radio_gps), s(R.string.gps_missing)));
        }

        right();
        section(R.string.group_radio);
        String[] languages = LANGUAGE_NAMES.clone();
        languages[0] = s(R.string.lang_default);
        int language = Math.max(0, indexOf(LANGUAGES, prefs.raw().getString(Prefs.LANGUAGE, "")));
        add(Rows.action(this, s(R.string.lang_label), languages[language], v -> Dialogs.box(this, R.string.lang_label)
                .choices(languages, null, language, 3, i -> {
                    prefs.put(Prefs.LANGUAGE, LANGUAGES[i]);
                    if (i != language) recreate();
                }).button(R.string.cancel, Dialogs.PLAIN, null).show()));
        choice(Prefs.MINIMIZE, R.string.set_minimize, 0,
                new int[]{R.string.minimize, R.string.minimize_close, R.string.minimize_off},
                new String[]{"minimize", "close", "off"}, prefs.minimize());
        int bars = Math.max(0, indexOf(BARS, prefs.systemBars()));
        add(Rows.action(this, s(R.string.set_bars), s(BAR_LABELS[bars]), v -> Dialogs.box(this, R.string.set_bars)
                .choices(texts(BAR_LABELS), texts(BAR_NOTES), bars, 2, i -> {
                    prefs.put(Prefs.SYSTEM_BARS, BARS[i]);
                    Insets.systemBars(getWindow());
                    refresh();
                }).button(R.string.cancel, Dialogs.PLAIN, null).show()));
        add(Rows.action(this, s(R.string.setup_title), s(R.string.setup_desc),
                v -> SetupActivity.open(this, SetupActivity.Page.WELCOME)));

        section(R.string.group_reset);
        if (ExpertSettings.hasOverrides(prefs)) {
            add(Rows.action(this, s(R.string.expert_changed), s(R.string.expert_changed_desc), IconView.RETRY, v -> askExpertReset()));
        }
        add(Rows.action(this, s(R.string.set_reset), s(R.string.set_reset_desc), v -> {
            dialog = Dialogs.box(this, R.string.reset_title).text(s(R.string.reset_confirm))
                    .button(R.string.reset_keep, Dialogs.SAFE, null).button(R.string.reset_all, Dialogs.DANGER, this::resetAll);
            dialog.show();
        }));
    }

    private void startSwitch(String key, int title, int note) {
        add(Rows.toggle(this, s(title), s(note), prefs.raw().getBoolean(key, false), null, i -> {
            prefs.put(key, i == 1);
            if (i == 1) requestNotifications();
        }));
    }

    private void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !android.provider.Settings.canDrawOverlays(this)
                && !Perms.has(this, "android.permission.POST_NOTIFICATIONS")) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, REQ_NOTIFY);
        }
    }

    private void resetAll() {
        if (homeEnabled()) setHome(false);
        prefs.reset();
        UsbAttachActivity.setEnabled(this, prefs.autoStart());
        ConnectionManager.get(this).applyMix(prefs.audioMix());
        Insets.systemBars(getWindow());
        Toast.makeText(this, R.string.reset_done, Toast.LENGTH_SHORT).show();
        recreate();
    }

    private void askExpertReset() {
        dialog = Dialogs.box(this, R.string.expert_defaults_title).text(s(R.string.expert_defaults_desc))
                .button(R.string.cancel, Dialogs.PLAIN, null).button(R.string.expert_defaults, Dialogs.SAFE, () -> {
                    ExpertSettings.restoreDefaults(prefs);
                    Toast.makeText(this, R.string.expert_reset_done, Toast.LENGTH_LONG).show();
                    refresh();
                });
        dialog.show();
    }

    // ---- Dashboard ----------------------------------------------------------------------------

    private ComponentName homeAlias() { return new ComponentName(this, getPackageName() + ".CarHome"); }

    private boolean homeEnabled() {
        return getPackageManager().getComponentEnabledSetting(homeAlias()) == PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    private void setHome(boolean enabled) {
        getPackageManager().setComponentEnabledSetting(homeAlias(), enabled ? PackageManager.COMPONENT_ENABLED_STATE_ENABLED
                : PackageManager.COMPONENT_ENABLED_STATE_DISABLED, PackageManager.DONT_KILL_APP);
    }

    private void buildDashboard() {
        Preview preview = wide() ? new Preview(this, false) : null;
        Runnable changed = () -> {
            if (preview != null) preview.dashboard(ClockView.now(this), ConnectionManager.get(this).savedTitle(this), s(R.string.connect));
        };
        changed.run();
        section(R.string.group_look);
        String[] themes = {"auto", "light", "dark"};
        add(Rows.choice(this, s(R.string.theme_label), s(R.string.theme_desc), texts(R.string.theme_auto, R.string.theme_light, R.string.theme_dark),
                Math.max(0, indexOf(themes, prefs.theme())), null, i -> {
                    prefs.put(Prefs.THEME, themes[i]);
                    changed.run();
                }));
        add(Rows.choice(this, s(R.string.accent_label), null, texts(R.string.accent_amber, R.string.accent_mint, R.string.accent_ice),
                Skin.accentIndex(this), null, i -> {
                    prefs.put(Prefs.ACCENT, i);
                    changed.run();
                }));
        add(Rows.toggle(this, s(R.string.clock_label), s(R.string.clock_desc), prefs.raw().getBoolean(Prefs.CLOCK_24, false), null, i -> {
            prefs.put(Prefs.CLOCK_24, i == 1);
            changed.run();
        }));
        section(R.string.group_driving);
        toggle(Prefs.QUICK, R.string.quick_button, R.string.quick_button_desc);
        toggle(Prefs.DIM, R.string.night_dim, R.string.night_dim_desc);
        add(Rows.toggle(this, s(R.string.car_home), s(R.string.home_desc), homeEnabled(), null, i -> {
            setHome(i == 1);
            refresh();
        }));
        if (homeEnabled()) add(Rows.action(this, s(R.string.pick_home), s(R.string.home_active), v -> open("android.settings.HOME_SETTINGS", false)));

        right();
        if (preview != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.topMargin = lp.leftMargin = lp.rightMargin = px(R.dimen.row_pad);
            column.addView(preview, lp);
        }
        section(R.string.group_apps);
        if (ProjectionActivity.supportsPip(this)) toggle(Prefs.AUTO_PIP, R.string.pip_label, R.string.pip_desc);
        boolean floating = prefs.raw().getBoolean(Prefs.FLOAT, false) && FloatingLauncher.allowed(this);
        add(Rows.toggle(this, s(R.string.float_label), s(R.string.float_description), floating, null, i -> {
            if (i == 1 && Build.VERSION.SDK_INT >= 23 && !FloatingLauncher.allowed(this)) {
                Toast.makeText(this, R.string.float_permission, Toast.LENGTH_LONG).show();
                open(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION, true);
            } else prefs.put(Prefs.FLOAT, i == 1);
            refresh();
        }));
        if (floating) {
            add(Rows.stepper(this, s(R.string.float_size), null, 40, 96, 8,
                    prefs.raw().getInt(Prefs.FLOAT_SIZE, 56), value -> prefs.put(Prefs.FLOAT_SIZE, value)));
            add(Rows.stepper(this, s(R.string.float_alpha), null, 30, 100, 10,
                    prefs.raw().getInt(Prefs.FLOAT_OPACITY, 90), value -> prefs.put(Prefs.FLOAT_OPACITY, value)));
        }
    }

    // ---- Video --------------------------------------------------------------------------------

    private void buildVideo() {
        columns(26, 19);
        int gen = generation;
        Preview preview = wide() ? new Preview(this, true) : null;
        TextView summary = Rows.text(this, "", Fonts.SEMIBOLD, R.dimen.row_title, Skin.NIGHT.fg);
        Runnable changed = () -> {
            int[] size = RES_SIZES[indexOf(RES_VALUES, prefs.res())];
            summary.setText(getString(R.string.video_now, size[0], size[1], prefs.fps()));
            if (preview != null) preview.map("bars".equals(prefs.fit()), NightMode.now(this));
        };
        changed.run();

        LinearLayout picture = column;
        LinearLayout placeholder = Rows.row(this, s(R.string.set_resolution), s(R.string.diag_probe_running));
        add(placeholder);
        // The decoder probe configures a real MediaCodec per size; keep it off the UI thread.
        new Thread(() -> {
            String[] reasons = new String[RES_VALUES.length];
            for (int i = 0; i < RES_VALUES.length; i++) {
                if (!Decoders.probe(RES_SIZES[i][0], RES_SIZES[i][1])) reasons[i] = getString(R.string.res_unsupported, label(i));
            }
            ui.post(() -> {
                if (gen != generation) return;
                int at = picture.indexOfChild(placeholder);
                picture.removeViewAt(at);
                picture.addView(Rows.choice(this, s(R.string.set_resolution), s(R.string.set_resolution_desc),
                        texts(R.string.res_480, R.string.res_720, R.string.res_1080), indexOf(RES_VALUES, prefs.res()), reasons, i -> {
                            prefs.put(Prefs.RES, RES_VALUES[i]);
                            changed.run();
                        }), at, new LinearLayout.LayoutParams(-1, -2));
            });
        }, "decoder-probe").start();

        add(Rows.choice(this, s(R.string.set_fps), s(R.string.set_fps_desc), texts(R.string.fps_30, R.string.fps_60),
                prefs.fps() == 60 ? 1 : 0, null, i -> {
                    prefs.put(Prefs.FPS, i == 1 ? 60 : 30);
                    changed.run();
                }));
        add(Rows.stepper(this, s(R.string.set_dpi), s(R.string.set_dpi_desc), 80, 240, 10, prefs.dpi(),
                v -> prefs.put(Prefs.DPI, v)));
        add(Rows.choice(this, s(R.string.set_fit), s(R.string.set_fit_desc), texts(R.string.fit_fill, R.string.fit_bars),
                "bars".equals(prefs.fit()) ? 1 : 0, null, i -> {
                    prefs.put(Prefs.FIT, i == 1 ? "bars" : "fill");
                    changed.run();
                }));
        nightRows(changed);

        right();
        int pad = px(R.dimen.row_pad);
        if (preview != null) {
            LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
            lp.setMargins(pad, pad, pad, pad);
            column.addView(preview, lp);
        }
        summary.setPadding(pad, pad, pad, 0);
        column.addView(summary);
        paragraph(s(R.string.video_reconnect_note), Skin.NIGHT.muted);
        add(Rows.row(this, s(R.string.video_unsure), s(R.string.video_check_desc)));
        bigButton(R.string.video_check, Dialogs.PLAIN, () -> VideoCheckActivity.open(this));
    }

    private static final String[] NIGHTS = {NightMode.DAY, NightMode.NIGHT, NightMode.CLOCK, NightMode.SUNSET, NightMode.SYSTEM, NightMode.SENSOR};
    private static final int[] NIGHT_LABELS = {R.string.night_day, R.string.night_night, R.string.night_auto,
            R.string.night_sunset, R.string.night_system, R.string.night_sensor};

    private void nightRows(Runnable changed) {
        ConnectionManager cm = ConnectionManager.get(this);
        int count = AmbientLight.supported(this) ? NIGHTS.length : NIGHTS.length - 1; // the sensor is the last one
        CharSequence[] labels = new CharSequence[count];
        for (int i = 0; i < count; i++) labels[i] = s(NIGHT_LABELS[i]);
        CharSequence[] all = {null, null, getString(R.string.night_clock_note, prefs.darkFrom(), prefs.lightFrom()),
                s(R.string.night_sunset_note), s(R.string.night_system_note), s(R.string.night_sensor_note)};
        CharSequence[] notes = java.util.Arrays.copyOf(all, count);
        int now = Math.max(0, indexOf(NIGHTS, prefs.night()));
        add(Rows.action(this, s(R.string.set_night), s(NIGHT_LABELS[now]), v -> {
            dialog = Dialogs.box(this, R.string.set_night).text(s(R.string.set_night_desc)).wide().choices(labels, notes, now, 3, i -> {
                prefs.put(Prefs.NIGHT, NIGHTS[i]);
                if (!NightMode.SENSOR.equals(NIGHTS[i])) AmbientLight.stop();
                if (NightMode.SUNSET.equals(NIGHTS[i])) findPlace();
                cm.nightModeChanged();
                refresh();
            }).button(R.string.cancel, Dialogs.PLAIN, null);
            dialog.show();
        }));
        if (NightMode.CLOCK.equals(NIGHTS[now])) {
            hour(R.string.night_start, Prefs.NIGHT_FROM, prefs.darkFrom(), changed);
            hour(R.string.day_start, Prefs.NIGHT_TO, prefs.lightFrom(), changed);
        } else if (NightMode.SUNSET.equals(NIGHTS[now]) && prefs.place() == null) {
            add(Rows.action(this, s(R.string.night_place), s(R.string.night_place_desc), v -> findPlace()));
        }
    }

    private void hour(int title, String key, int value, Runnable changed) {
        add(Rows.stepper(this, s(title), null, 0, 23, 1, value, ":00", hour -> {
            prefs.put(key, hour);
            ConnectionManager.get(this).nightModeChanged();
            changed.run();
        }));
    }

    /** For the time of sunset. The rough position is enough, but only the exact permission opens a GPS receiver. */
    private void findPlace() {
        if (Place.allowed(this)) {
            Place.refresh(this, ConnectionManager.get(this)::nightModeChanged);
            refresh();
        } else if (Build.VERSION.SDK_INT >= 23) {
            requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION}, REQ_PLACE);
        }
    }

    private void bigButton(int label, int style, Runnable tap) {
        View button = Dialogs.button(this, s(label), style, R.dimen.box_button_text, R.dimen.scene_option_radius);
        button.setMinimumWidth(100000); // fills the column although Headline measures its text
        button.setOnClickListener(v -> tap.run());
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, px(R.dimen.box_button_h));
        lp.setMargins(px(R.dimen.row_pad), px(R.dimen.row_pad), px(R.dimen.row_pad), px(R.dimen.row_pad));
        column.addView(button, lp);
    }

    private String label(int resIndex) {
        return getString(resIndex == 0 ? R.string.res_480 : resIndex == 1 ? R.string.res_720 : R.string.res_1080);
    }

    // ---- Audio --------------------------------------------------------------------------------

    private void buildAudio() {
        section(R.string.group_levels);
        Faders faders = new Faders(this);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        int pad = px(R.dimen.row_pad);
        lp.setMargins(pad, 0, pad, pad);
        column.addView(faders, lp);
        add(Rows.action(this, s(R.string.mixer_reset), s(R.string.mixer_reset_desc), IconView.RETRY, v -> faders.reset()));
        choice(Prefs.MIXER_BUTTON, R.string.mixer_button, R.string.mixer_button_desc,
                new int[]{R.string.off, R.string.action_left, R.string.action_right}, new String[]{"off", "left", "right"}, prefs.mixerButton());
        boolean mic = DeviceInfo.hasMic(this);
        add(Rows.toggle(this, s(R.string.set_mic), s(R.string.set_mic_desc), mic && prefs.mic(),
                mic ? null : s(R.string.mic_unavailable), i -> prefs.put(Prefs.MIC, i == 1)));
        if (mic && !Perms.hasMic(this)) {
            add(Rows.action(this, s(R.string.mic_permission), s(R.string.mic_permission_desc), v -> Perms.requestMic(this)));
        }

        right();
        section(R.string.group_phone_sound);
        toggle(Prefs.AUDIO_MEDIA, R.string.set_audio_media, 0, prefs.audioMedia());
        toggle(Prefs.AUDIO_SPEECH, R.string.set_audio_speech, 0, prefs.audioSpeech());
        toggle(Prefs.ADAPTIVE_AUDIO, R.string.adaptive_audio, R.string.adaptive_desc, prefs.adaptiveAudio());
        section(R.string.group_system);
        if (Build.VERSION.SDK_INT >= 21) toggle(Prefs.NOW_PLAYING, R.string.now_playing, R.string.now_playing_desc);
        boolean calls = prefs.raw().getBoolean(Prefs.CALLS, false);
        add(Rows.toggle(this, s(R.string.call_audio), s(R.string.call_audio_desc), calls, null, i -> {
            prefs.put(Prefs.CALLS, i == 1);
            refresh();
        }));
        if (calls) toggle(Prefs.CALL_SCREEN, R.string.call_screen, R.string.call_screen_desc);
        if (prefs.radioGps()) toggle(Prefs.SPEED, R.string.speed_level, R.string.speed_level_desc);
        paragraph(s(R.string.reconnect_note), Skin.NIGHT.muted);
    }

    // ---- Input --------------------------------------------------------------------------------

    private void swipe(String key, int title, int initial) {
        int count = ProjectionActivity.SHORTCUTS.length - (ProjectionActivity.supportsPip(this) ? 0 : 1);
        CharSequence[] labels = new CharSequence[count];
        for (int i = 0; i < count; i++) labels[i] = s(ProjectionActivity.SHORTCUTS[i]);
        int selected = Math.min(count - 1, prefs.raw().getInt(key, initial));
        add(Rows.action(this, s(title), labels[selected], v -> Dialogs.box(this, title).choices(labels, null, selected, 2, i -> {
            prefs.put(key, i);
            refresh();
        }).button(R.string.cancel, Dialogs.PLAIN, null).show()));
    }

    private void buildInput() {
        section(R.string.group_gestures);
        boolean gestures = prefs.raw().getBoolean(Prefs.GESTURES, false);
        add(Rows.toggle(this, s(R.string.gesture_label), s(R.string.gesture_desc), gestures, null, i -> {
            prefs.put(Prefs.GESTURES, i == 1);
            refresh();
        }));
        if (gestures) {
            swipe(Prefs.LEFT_SWIPE, R.string.swipe_l, 0);
            swipe(Prefs.RIGHT_SWIPE, R.string.swipe_r, 1);
        }
        section(R.string.group_wheel);
        add(Rows.toggle(this, s(R.string.rotary), s(R.string.rotary_desc), prefs.rotary(), null, i -> {
            prefs.put(Prefs.ROTARY, i == 1);
            refresh();
        }));
        if (prefs.rotary()) toggle(Prefs.REVERSE_WHEEL, R.string.reverse_wheel, 0, prefs.reverseWheel());

        right();
        section(R.string.group_buttons);
        toggle(Prefs.MEDIA_KEYS, R.string.set_media_keys, R.string.set_media_keys_desc, prefs.mediaKeys());
        choice(Prefs.BACK_KEY, R.string.set_back_key, 0, new int[]{R.string.back_exit, R.string.back_phone},
                new String[]{"exit", "phone"}, prefs.backKey());
        add(Rows.action(this, s(R.string.track_test), s(prefs.adayoKeys() ? R.string.track_on : R.string.track_off),
                v -> trackTest = new TrackButtonDialog(this, prefs, this::refresh)));
        section(R.string.group_own);
        ButtonMapping buttons = new ButtonMapping(this, prefs, this::refresh);
        for (int id : prefs.mappedButtons()) {
            add(Rows.action(this, buttons.keyName(id), buttons.currentAction(id), v -> buttons.choose(id)));
        }
        for (String id : prefs.radioKeys()) {
            add(Rows.action(this, buttons.radioName(id), buttons.radioAction(id), v -> buttons.choose(id)));
        }
        add(Rows.action(this, s(R.string.learn_button), s(R.string.learn_button_desc), IconView.PLUS, v -> dialog = buttons.listen()));
    }

    // ---- Bluetooth ----------------------------------------------------------------------------

    @SuppressLint("MissingPermission") // guarded by Perms.hasBluetooth() (API 31+) and SecurityException handlers
    private void buildBluetooth() {
        section(R.string.group_radio);
        if (!Perms.hasBluetooth(this)) {
            add(Rows.action(this, s(R.string.bt_permission), s(R.string.bt_permission_desc), v -> Perms.requestBluetooth(this)));
            return;
        }
        BluetoothAdapter adapter = null;
        boolean enabled = false;
        String name = null;
        try {
            adapter = BluetoothAdapter.getDefaultAdapter();
            enabled = adapter != null && adapter.isEnabled();
            name = enabled ? adapter.getName() : null;
        } catch (RuntimeException ignored) { } // some radios have a service that is not the real one
        if (adapter == null) {
            add(Rows.row(this, s(R.string.set_bt_state), s(R.string.bt_none)));
            paragraph(s(R.string.bt_own_app), Skin.NIGHT.muted);
            return;
        }
        boolean on = enabled;
        add(Rows.action(this, s(R.string.set_bt_state), on ? getString(R.string.bt_on, name == null ? Build.MODEL : name) : s(R.string.bt_off),
                v -> (on ? BluetoothScreen.SETTINGS : BluetoothScreen.ENABLE).open(this)));
        if (on) add(Rows.action(this, s(R.string.set_bt_discoverable), s(R.string.set_bt_discoverable_desc), IconView.SEARCH,
                v -> BluetoothScreen.DISCOVERABLE.open(this)));
        PairedPhones paired = new PairedPhones(this);
        section(R.string.set_bt_phone);
        phones(paired, R.string.bt_phone_any, prefs.btPhone(), address -> {
            prefs.put(Prefs.BT_PHONE, address);
            if (prefs.wirelessAuto()) prefs.put(Prefs.CONNECT_ON_LAUNCH, false);
        });
        right();
        section(R.string.trigger_bt);
        phones(paired, R.string.off, prefs.raw().getString(Prefs.TRIGGER_BT, null), address -> {
            prefs.put(Prefs.TRIGGER_BT, address);
            if (address != null) requestNotifications();
        });
        paragraph(s(R.string.bt_own_app), Skin.NIGHT.muted);
    }

    private interface Address { void set(String address); }

    private void phones(PairedPhones paired, int nobody, String selected, Address picked) {
        List<String> addresses = new ArrayList<>(java.util.Arrays.asList(paired.addresses()));
        if (selected != null && !addresses.contains(selected)) addresses.add(selected); // Bluetooth is off
        addresses.add(0, null);
        for (String address : addresses) {
            LinearLayout row = Rows.radio(this, address == null ? s(nobody) : paired.label(address), null,
                    address == null ? selected == null : address.equals(selected), () -> {
                        picked.set(address);
                        refresh();
                    });
            row.setTag(nobody + "/" + address); // the same phones appear in two lists
            add(row);
        }
    }

    // ---- Wireless -----------------------------------------------------------------------------

    private void buildWireless() {
        section(R.string.group_wifi);
        List<PhoneChoices.Choice> ways = PhoneChoices.list(this);
        int saved = prefs.phones().length;
        if (saved == 0) add(Rows.row(this, s(R.string.wifi_nothing), null));
        for (PhoneChoices.Choice way : ways) {
            add(Rows.radio(this, way.title, way.note, way.selected, () -> {
                PhoneChoices.save(this, way);
                refresh();
            }));
        }
        if (prefs.wirelessAuto() && saved == 0) {
            add(Rows.action(this, s(R.string.setup_auto_off), s(R.string.setup_auto_off_desc), IconView.CLOSE, v -> {
                prefs.put(Prefs.WIRELESS_AUTO, false);
                refresh();
            }));
        }
        section(R.string.group_phone);
        add(Rows.action(this, s(R.string.wifi_add), s(R.string.wifi_add_desc), IconView.PLUS,
                v -> SetupActivity.open(this, SetupActivity.Page.WIRELESS)));
        if (saved > 0) add(Rows.action(this, s(R.string.forget_all), s(R.string.forget_note), v -> {
            dialog = Dialogs.box(this, R.string.forget_title).text(s(R.string.forget_all_desc))
                    .button(R.string.forget_keep, Dialogs.SAFE, null).button(R.string.forget_yes, Dialogs.DANGER, () -> {
                        prefs.forgetManual();
                        refresh();
                    });
            dialog.show();
        }));

        right();
        section(R.string.group_itself);
        if (prefs.wirelessAuto() || ManualLaunch.eligible(true, false, prefs.manualIp(), prefs.manualPort())) {
            toggle(Prefs.CONNECT_ON_LAUNCH, R.string.launch_wifi, R.string.launch_desc, prefs.connectOnLaunch());
        }
        if (prefs.wirelessAuto()) toggle(Prefs.WAKE_PHONE, R.string.wake_phone, R.string.wake_phone_desc, prefs.wakePhone());
        toggle(Prefs.AUTO_RECONNECT, R.string.set_auto_reconnect, 0, prefs.autoReconnect());
        String ssid = prefs.raw().getString(Prefs.TRIGGER_WIFI, "");
        add(Rows.toggle(this, s(R.string.trigger_wifi), ssid.isEmpty() ? s(R.string.trigger_hint) : ssid, !ssid.isEmpty(), null, i -> {
            if (i == 0) prefs.put(Prefs.TRIGGER_WIFI, "");
            else rememberNetwork();
            refresh();
        }));
        section(R.string.group_weak);
        toggle(Prefs.AUTO_QUALITY, R.string.auto_quality, R.string.auto_quality_desc, prefs.autoQuality());
        toggle(Prefs.RESUME_MUSIC, R.string.resume_music, R.string.resume_desc, prefs.resumeMusic());
    }

    private void rememberNetwork() {
        if (!Perms.hasGps(this)) {
            if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{android.Manifest.permission.ACCESS_COARSE_LOCATION,
                    android.Manifest.permission.ACCESS_FINE_LOCATION}, REQ_WIFI_NAME);
            return;
        }
        String name = StartupReceiver.network(this);
        if (name.isEmpty()) {
            Toast.makeText(this, R.string.trigger_unknown, Toast.LENGTH_LONG).show();
        } else {
            prefs.put(Prefs.TRIGGER_WIFI, name);
            requestNotifications();
        }
    }

    // ---- CarPlay ------------------------------------------------------------------------------

    private void buildCarPlay() {
        boolean ready = new CarPlayIdentityStore(this).provisioned();
        section(R.string.cp_group_certificate);
        paragraph(s(ready ? R.string.cp_saved : R.string.cp_why), Skin.NIGHT.fg);
        file(R.string.cp_certificate, "certificate.p7b", ready || identity.certificateChosen());
        file(R.string.cp_key, "identity.pk8", ready);
        if (!ready && identity.message() != 0) {
            BarlowText problem = paragraph(s(identity.message()), getResources().getColor(identity.running() ? R.color.soft : R.color.danger));
            problem.announceForAccessibility(problem.getText());
        }
        if (ready) bigButton(R.string.cp_connect, Dialogs.MAIN, () -> CarPlayActivity.open(this, null));
        else if (!identity.running()) bigButton(identity.certificateChosen() ? R.string.cp_pick_key : R.string.cp_pick_certificate,
                Dialogs.MAIN, identity::pick);

        right();
        section(R.string.cp_testing);
        add(Rows.action(this, s(R.string.cp_play), s(R.string.cp_trial_hint), v -> test(CarPlayPlaybackActivity.class)));
        add(Rows.action(this, s(R.string.cp_check), s(R.string.cp_check_note), v -> test(CarPlayCheckActivity.class)));
        section(R.string.cp_group_log);
        add(Rows.action(this, s(R.string.cp_log), s(R.string.cp_log_note), v -> {
            List<String> lines = CarPlayManager.get(this).logLines();
            Dialogs.box(this, R.string.cp_log).view(log(lines, R.string.cp_empty)).button(R.string.ok, Dialogs.PLAIN, null).show();
        }));
        paragraph(s(R.string.cp_experimental), Skin.NIGHT.muted);
    }

    /** The tests use the decoder and the receiver port themselves. */
    private void test(Class<? extends Activity> screen) {
        if (CarPlayManager.get(this).getBusy() || ConnectionManager.get(this).isBusy()) {
            Dialogs.info(this, s(R.string.cp_testing), s(R.string.cp_test_busy));
        } else startActivity(new Intent(this, screen));
    }

    private void file(int title, String name, boolean done) {
        LinearLayout row = Rows.row(this, s(title), name);
        FrameLayout mark = new FrameLayout(this);
        int side = px(R.dimen.switch_h), icon = side * 11 / 20;
        mark.setBackground(Skin.shape(done ? Skin.NIGHT.fg : 0, getResources().getColor(R.color.rim), done ? 0 : Ui.dp(this, 1.5f), side / 2f));
        mark.addView(new IconView(this, done ? IconView.CHECK : IconView.FILE, done ? Skin.NIGHT.ground : Skin.NIGHT.muted, done ? 2.8f : 2),
                new FrameLayout.LayoutParams(icon, icon, Gravity.CENTER));
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(side, side);
        lp.rightMargin = px(R.dimen.scene_option_gap);
        row.addView(mark, 0, lp);
        add(row);
    }

    // ---- Expert settings ----------------------------------------------------------------------

    private static final String[] OUTPUTS = {"auto", "direct", "stream", "gpu"};

    private void buildExpertVideo() {
        columns(1, 0);
        choice(Prefs.VIDEO_OUT, R.string.set_output, R.string.set_output_desc,
                new int[]{R.string.output_auto, R.string.output_direct, R.string.output_stream, R.string.output_gpu}, OUTPUTS, prefs.videoOut());
        choice(Prefs.DECODER, R.string.set_decoder, R.string.set_decoder_desc, new int[]{R.string.decoder_hw, R.string.decoder_sw},
                new String[]{"hw", "sw"}, prefs.decoder());
        boolean hevc = Decoders.hevcAvailable();
        add(Rows.choice(this, s(R.string.wifi_codec), s(R.string.wifi_codec_desc), new CharSequence[]{"H.264", "H.265"},
                prefs.hevc() && hevc ? 1 : 0, hevc ? null : new String[]{null, s(R.string.no_hevc)}, i -> prefs.put(Prefs.HEVC, i == 1)));
        toggle(Prefs.AAC, R.string.aac_music, R.string.aac_desc, prefs.aac());
        add(Rows.toggle(this, s(R.string.youtube), s(R.string.youtube_desc), prefs.youTube(), null, i -> {
            if (i == 1) askYouTube();
            else prefs.put(Prefs.YOUTUBE, false);
        }));
    }

    /** Nothing stops a video while driving, so the switch stays off until the warning is accepted. */
    private void askYouTube() {
        dialog = Dialogs.box(this, R.string.youtube_warning_title).text(s(R.string.youtube_warning))
                .button(R.string.cancel, Dialogs.PLAIN, this::refresh)
                .button(R.string.youtube_on, Dialogs.SAFE, () -> prefs.put(Prefs.YOUTUBE, true));
        dialog.setOnCancelListener(d -> refresh());
        dialog.show();
    }

    private void stream(String key, int title) {
        int[] streams = {3, 0, 5}; // AudioManager.STREAM_MUSIC, STREAM_VOICE_CALL, STREAM_NOTIFICATION
        add(Rows.choice(this, s(title), null, texts(R.string.stream_music, R.string.stream_call, R.string.stream_alert),
                indexOf(streams, prefs.raw().getInt(key, 3)), null, i -> prefs.put(key, streams[i])));
    }

    private void buildExpertSound() {
        columns(1, 0);
        paragraph(s(R.string.expert_sound_note), Skin.NIGHT.muted);
        stream(Prefs.MUSIC_STREAM, R.string.music_output);
        stream(Prefs.VOICE_STREAM, R.string.voice_output);
        stream(Prefs.ALERT_STREAM, R.string.alert_output);
        toggle(Prefs.AUDIO_FOCUS, R.string.system_focus, R.string.system_focus_desc);
    }

    private void buildExpertMic() {
        columns(1, 0);
        if (!DeviceInfo.hasMic(this)) {
            add(Rows.row(this, s(R.string.mic_unavailable), null));
            return;
        }
        int[] inputs = {6, 1, 7}; // MediaRecorder.AudioSource.VOICE_RECOGNITION, MIC, VOICE_COMMUNICATION
        add(Rows.choice(this, s(R.string.mic_source), s(R.string.mic_source_desc),
                texts(R.string.source_speech, R.string.source_mic, R.string.source_voice),
                indexOf(inputs, prefs.raw().getInt(Prefs.INPUT_SOURCE, 6)), null, i -> prefs.put(Prefs.INPUT_SOURCE, inputs[i])));
        toggle(Prefs.ECHO, R.string.echo_cancel, 0);
        toggle(Prefs.NOISE, R.string.noise_suppress, 0);
        toggle(Prefs.GAIN, R.string.auto_gain, 0);
        paragraph(s(R.string.mic_effect_desc), Skin.NIGHT.muted);
    }

    private void buildExpertPairing() {
        columns(1, 0);
        boolean direct = DirectGroup.supported(this);
        add(Rows.choice(this, s(R.string.auto_network), s(R.string.auto_network_desc),
                new CharSequence[]{s(R.string.hosted_ap), "Wi-Fi Direct"}, prefs.direct() && direct ? 1 : 0,
                direct ? null : new String[]{null, s(R.string.direct_unavailable)}, i -> {
                    prefs.put(Prefs.DIRECT, i == 1);
                    refresh();
                }));
        if (prefs.direct() && Build.VERSION.SDK_INT >= 29) {
            toggle(Prefs.PREFER_5, R.string.prefer_5, R.string.prefer_5_desc, prefs.raw().getBoolean(Prefs.PREFER_5, true));
        }
    }

    // ---- Diagnostics --------------------------------------------------------------------------

    private View log(List<String> lines, int empty) {
        StringBuilder text = new StringBuilder();
        for (int i = Math.max(0, lines.size() - 40); i < lines.size(); i++) text.append(lines.get(i)).append('\n');
        BarlowText box = Rows.text(this, text.length() == 0 ? s(empty) : text.toString().trim(), Fonts.MEDIUM,
                R.dimen.info_text, getResources().getColor(R.color.soft));
        int pad = px(R.dimen.scene_option_pad);
        box.setPadding(pad, pad, pad, pad);
        box.setLineSpacing(0, 1.3f);
        box.setBackground(Skin.shape(Skin.NIGHT.ground, Skin.NIGHT.edge, Ui.dp(this, 1.5f), px(R.dimen.scene_option_radius)));
        return box;
    }

    private void buildDiagnostics() {
        int gen = generation;
        section(R.string.group_radio);
        for (String[] line : DeviceInfo.collect(this)) add(Rows.info(this, line[0], line[1]));
        LinearLayout probe = Rows.info(this, s(R.string.diag_probe), s(R.string.diag_probe_running));
        add(probe);
        LinearLayout crypto = Rows.info(this, s(R.string.diag_crypto), s(R.string.diag_probe_running));
        add(crypto);

        right();
        String report = prefs.raw().getString(Prefs.PLAYBACK_REPORT, "");
        section(R.string.wifi_report);
        add(report.isEmpty() ? Rows.row(this, s(R.string.report_none), s(R.string.report_none_note))
                : Rows.action(this, s(R.string.report_share), report, IconView.SHARE, v -> startActivity(Intent.createChooser(
                        new Intent(Intent.ACTION_SEND).setType("text/plain").putExtra(Intent.EXTRA_TEXT, report), s(R.string.wifi_report)))));
        toggle(Prefs.OVERLAY, R.string.overlay_title, R.string.overlay_desc, prefs.overlay());
        section(R.string.diag_log);
        LinearLayout.LayoutParams lp = new LinearLayout.LayoutParams(-1, -2);
        lp.leftMargin = lp.rightMargin = px(R.dimen.row_pad);
        column.addView(log(ConnectionManager.get(this).logLines(), R.string.diag_log_empty), lp);

        new Thread(() -> {
            double system = ConnectionManager.get(this).nativeTlsSpeed();
            double[] mbps = CryptoBench.run();
            String text = (system < 0 ? "System OpenSSL not used (" + NativeTls.status() + ")"
                    : String.format(Locale.US, "System %s: %.1f MB/s", NativeTls.status(), system))
                    + String.format(Locale.US, "; Java engine: AES-GCM %.2f MB/s, ChaCha20-Poly1305 %.2f MB/s", mbps[0], mbps[1]);
            Log.i("Connection", "crypto benchmark: " + text);
            ui.post(() -> { if (gen == generation) ((TextView) crypto.getChildAt(1)).setText(text); });
        }, "crypto-bench").start();
        new Thread(() -> {
            StringBuilder text = new StringBuilder();
            for (int i = 0; i < RES_VALUES.length; i++) {
                if (text.length() > 0) text.append(", ");
                text.append(label(i)).append(Decoders.probe(RES_SIZES[i][0], RES_SIZES[i][1]) ? " yes" : " no");
            }
            ui.post(() -> { if (gen == generation) ((TextView) probe.getChildAt(1)).setText(text); });
        }, "decoder-probe").start();
    }

    // ---- helpers ------------------------------------------------------------------------------

    private String s(int res) { return getString(res); }
    private int px(int dimen) { return getResources().getDimensionPixelSize(dimen); }

    private CharSequence[] texts(int... labels) {
        CharSequence[] texts = new CharSequence[labels.length];
        for (int i = 0; i < labels.length; i++) texts[i] = s(labels[i]);
        return texts;
    }

    private static int indexOf(int[] arr, int v) {
        for (int i = 0; i < arr.length; i++) if (arr[i] == v) return i;
        return 0;
    }

    private static int indexOf(String[] arr, String v) {
        for (int i = 0; i < arr.length; i++) if (arr[i].equals(v)) return i;
        return -1;
    }
}
