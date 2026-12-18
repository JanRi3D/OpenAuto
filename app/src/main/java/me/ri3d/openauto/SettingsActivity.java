package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.AlertDialog;
import android.bluetooth.BluetoothAdapter;
import android.content.Intent;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.util.Log;
import android.view.Gravity;
import android.view.LayoutInflater;
import android.view.View;
import android.view.ViewGroup;
import android.widget.LinearLayout;
import android.widget.TextView;
import android.widget.Toast;

import java.util.List;
import java.util.Locale;

import me.ri3d.openauto.aa.NativeTls;
import me.ri3d.openauto.diag.CryptoBench;
import me.ri3d.openauto.diag.Decoders;
import me.ri3d.openauto.diag.DeviceInfo;
import me.ri3d.openauto.settings.PairedPhones;
import me.ri3d.openauto.settings.ButtonMapping;
import me.ri3d.openauto.settings.ExpertCodeDialog;
import me.ri3d.openauto.settings.ExpertSettings;
import me.ri3d.openauto.settings.MixerDialog;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.settings.Rows;
import me.ri3d.openauto.settings.TrackButtonDialog;
import me.ri3d.openauto.ui.BarlowText;
import me.ri3d.openauto.ui.BackGesture;
import me.ri3d.openauto.ui.ClockView;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.Fonts;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.ui.Insets;
import me.ri3d.openauto.ui.Ui;
import me.ri3d.openauto.wireless.ManualAddress;
import me.ri3d.openauto.wireless.ManualLaunch;
import me.ri3d.openauto.wireless.DirectGroup;

/** Left navigation + right content panel. Rows are built from the implemented settings only. */
public class SettingsActivity extends LocalizedActivity {
    public static final String EXTRA_CATEGORY = "category";
    static final int GENERAL = 0, VIDEO = 1, AUDIO = 2, INPUT = 3, BLUETOOTH = 4, WIRELESS = 5, DIAGNOSTICS = 6, DASHBOARD = 7;
    private static final int EXPERT = 8;
    private static final int[] NAVIGATION = {GENERAL, DASHBOARD, VIDEO, AUDIO, INPUT, BLUETOOTH, WIRELESS, DIAGNOSTICS};
    private static final int[] LABELS = {R.string.cat_general, R.string.cat_video, R.string.cat_audio, R.string.cat_input,
            R.string.cat_bluetooth, R.string.cat_wireless, R.string.cat_diagnostics, R.string.dashboard};
    private static final int[] ICONS = {IconView.SLIDERS, IconView.MONITOR, IconView.SPEAKER, IconView.TARGET,
            IconView.BLUETOOTH, IconView.WIFI, IconView.ACTIVITY, IconView.DASHBOARD};
    static final int[][] RES_SIZES = {{800, 480}, {1280, 720}, {1920, 1080}};
    static final int[] RES_VALUES = {480, 720, 1080};

    private LinearLayout nav, rows, group;
    private Prefs prefs;
    private MixerDialog mixer;
    private TrackButtonDialog trackTest;
    private int current = -1;
    private int lastCategory = GENERAL;
    private boolean expertOpen;
    private ExpertCodeDialog codeDialog;
    private AlertDialog resetDialog;
    private int generation; // guards async row builders against a category switch
    private final Handler ui = new Handler();

    @Override
    public void onRequestPermissionsResult(int requestCode, String[] permissions, int[] grantResults) {
        super.onRequestPermissionsResult(requestCode, permissions, grantResults);
        if (requestCode == Perms.REQ_GPS) {
            boolean granted = Perms.hasGps(this);
            prefs.put(Prefs.RADIO_GPS, granted);
            if (!granted) Toast.makeText(this, R.string.gps_denied, Toast.LENGTH_LONG).show();
        }
        refresh();
    }

    @Override protected void onPause() {
        if (trackTest != null) {
            trackTest.dismiss();
            trackTest = null;
        }
        super.onPause();
    }

    @Override protected void onStop() {
        if (mixer != null) mixer.dismiss();
        if (codeDialog != null) codeDialog.dismiss();
        if (resetDialog != null) resetDialog.dismiss();
        if (expertOpen) {
            // Drop unlocked controls now, but defer decoder and diagnostic probes until visible.
            expertOpen = false;
            current = -1;
            generation++;
            rows.removeAllViews();
            group = null;
        }
        super.onStop();
    }

    @Override protected void onRestart() {
        super.onRestart();
        if (current == -1) show(lastCategory);
        else if (current == DASHBOARD || current == WIRELESS || current == BLUETOOTH || current == VIDEO || current == GENERAL) refresh();
    }

    private void refresh() {
        int category = current;
        View scroll = findViewById(R.id.scroll);
        int position = scroll.getScrollY();
        current = -1;
        show(category);
        int gen = generation;
        scroll.post(() -> {
            if (gen == generation) scroll.scrollTo(0, position);
        });
    }

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        setContentView(R.layout.activity_settings);
        Insets.systemBars(getWindow());
        Insets.fit(findViewById(R.id.root));
        prefs = new Prefs(this);
        nav = (LinearLayout) findViewById(R.id.nav);
        rows = (LinearLayout) findViewById(R.id.rows);
        findViewById(R.id.back).setOnClickListener(v -> back());
        BackGesture.register(this, this::back);
        findViewById(R.id.expert_button).setOnClickListener(v -> {
            if (expertOpen) {
                show(lastCategory);
            } else {
                codeDialog = new ExpertCodeDialog(this, () -> {
                    expertOpen = true;
                    show(EXPERT);
                });
                codeDialog.show();
            }
        });
        if (getResources().getConfiguration().screenWidthDp < 640) {
            findViewById(R.id.settings_clock).setVisibility(View.GONE);
        }

        LayoutInflater inf = LayoutInflater.from(this);
        for (int i = 0; i < NAVIGATION.length; i++) {
            final int idx = NAVIGATION[i];
            View item = inf.inflate(R.layout.nav_item, nav, false);
            ((IconView) item.findViewById(R.id.icon)).setIcon(ICONS[idx]);
            ((TextView) item.findViewById(R.id.label)).setText(LABELS[idx]);
            item.setOnClickListener(v -> show(idx));
            LinearLayout.LayoutParams lp = (LinearLayout.LayoutParams) item.getLayoutParams();
            if (i > 0) lp.topMargin = getResources().getDimensionPixelSize(R.dimen.nav_gap);
            nav.addView(item, lp);
        }
        show(savedInstanceState == null ? getIntent().getIntExtra(EXTRA_CATEGORY, GENERAL)
                : savedInstanceState.getInt(EXTRA_CATEGORY, GENERAL));
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putInt(EXTRA_CATEGORY, lastCategory);
        super.onSaveInstanceState(state);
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

    private void show(int requested) {
        // A category extra or a restored activity must never be enough to enter expert settings.
        int cat = requested == EXPERT && expertOpen ? EXPERT
                : requested >= 0 && requested < LABELS.length ? requested : GENERAL;
        if (cat == current) return;
        current = cat;
        if (cat != EXPERT) {
            expertOpen = false;
            lastCategory = cat;
        }
        generation++;
        ((TextView) findViewById(R.id.screen_title)).setText(expertOpen ? R.string.expert_title : LABELS[cat]);
        ((TextView) findViewById(R.id.expert_label)).setText(expertOpen ? R.string.expert_lock : R.string.expert_button);
        findViewById(R.id.scroll).scrollTo(0, 0);
        for (int i = 0; i < nav.getChildCount(); i++) {
            View item = nav.getChildAt(i);
            boolean on = NAVIGATION[i] == cat;
            item.setSelected(on);
            item.setBackgroundResource(on ? R.drawable.bg_segment_active : R.drawable.bg_nav);
            int color = getResources().getColor(on ? R.color.on_accent : R.color.muted);
            ((IconView) item.findViewById(R.id.icon)).setColor(color);
            BarlowText label = (BarlowText) item.findViewById(R.id.label);
            label.setTextColor(color);
            label.setFont(on ? Fonts.SEMIBOLD : Fonts.MEDIUM);
            if (on) item.post(() -> {
                View scroll = findViewById(R.id.nav_scroll);
                int y = scroll.getScrollY();
                if (item.getTop() < y) scroll.scrollTo(0, item.getTop());
                else if (item.getBottom() > y + scroll.getHeight()) scroll.scrollTo(0, item.getBottom() - scroll.getHeight());
            });
        }
        rows.removeAllViews();
        group = null;
        switch (cat) {
            case EXPERT: buildExpert(); break;
            case GENERAL: buildGeneral(); break;
            case DASHBOARD: buildDashboard(); break;
            case VIDEO: buildVideo(); break;
            case AUDIO: buildAudio(); break;
            case INPUT: buildInput(); break;
            case BLUETOOTH: buildBluetooth(); break;
            case WIRELESS: buildWireless(); break;
            default: buildDiagnostics(); break;
        }
    }

    private void section(int icon, int title) {
        LinearLayout heading = new LinearLayout(this);
        heading.setGravity(Gravity.CENTER_VERTICAL);
        int gap = getResources().getDimensionPixelSize(R.dimen.settings_pad);
        heading.setPadding(Ui.dp(this, 3), rows.getChildCount() == 0 ? 0 : gap + gap / 2, 0, gap / 2 + Ui.dp(this, 3));
        IconView symbol = new IconView(this, null);
        symbol.setIcon(icon);
        symbol.setColor(getResources().getColor(R.color.accent));
        int size = getResources().getDimensionPixelSize(R.dimen.settings_clock);
        heading.addView(symbol, size, size);
        BarlowText text = Rows.text(this, s(title).toUpperCase(getResources().getConfiguration().locale),
                Fonts.SEMIBOLD, R.dimen.settings_heading, R.color.accent);
        text.setPadding(Ui.dp(this, 8), 0, 0, 0);
        heading.addView(text);
        rows.addView(heading);
        group = new LinearLayout(this);
        group.setOrientation(LinearLayout.VERTICAL);
        group.setBackgroundResource(R.drawable.bg_settings_group);
        int pad = getResources().getDimensionPixelSize(R.dimen.panel_pad);
        group.setPadding(pad, 0, pad, 0);
        rows.addView(group);
    }

    private void add(View row) {
        if (group.getChildCount() > 0) group.addView(Rows.divider(this));
        group.addView(row, new LinearLayout.LayoutParams(ViewGroup.LayoutParams.MATCH_PARENT, ViewGroup.LayoutParams.WRAP_CONTENT));
    }

    private LinearLayout reconnectNote(LinearLayout row) {
        if (!expertOpen) Rows.note(row, getString(R.string.reconnect_note), R.color.muted);
        return row;
    }

    // ---- General ------------------------------------------------------------------------------

    private static final String[] BARS = {"notch", "status", "full", "normal"};
    private static final int[] BAR_LABELS = {R.string.bars_notch, R.string.bars_status, R.string.bars_full, R.string.bars_normal};

    private void buildGeneral() {
        section(IconView.POWER, R.string.group_start);
        add(Rows.toggle(this, s(R.string.set_auto_start), s(R.string.set_auto_start_desc), prefs.autoStart(), null, i -> {
            prefs.put(Prefs.AUTO_START, i == 1);
            UsbAttachActivity.setEnabled(this, prefs.autoStart());
        }));
        add(Rows.toggle(this, s(R.string.boot_start), s(R.string.boot_desc), prefs.raw().getBoolean(Prefs.BOOT, false),
                null, i -> setTrigger(Prefs.BOOT, i == 1)));
        add(Rows.toggle(this, s(R.string.wake_start), s(R.string.wake_desc), prefs.raw().getBoolean(Prefs.WAKE, false),
                null, i -> setTrigger(Prefs.WAKE, i == 1)));
        if (Build.VERSION.SDK_INT >= 29 && !android.provider.Settings.canDrawOverlays(this)) {
            add(Rows.action(this, s(R.string.start_access), s(R.string.start_desc), v -> {
                try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                        android.net.Uri.parse("package:" + getPackageName()))); }
                catch (RuntimeException missing) { Toast.makeText(this, R.string.setup_settings_missing, Toast.LENGTH_LONG).show(); }
            }));
        }

        section(IconView.SLIDERS, R.string.group_preferences);
        String[] languages = {"", "en", "de"};
        add(Rows.choice(this, s(R.string.lang_label), null,
                new String[]{s(R.string.lang_default), "English", "Deutsch"},
                Math.max(0, indexOf(languages, prefs.raw().getString(Prefs.LANGUAGE, ""))), null, i -> {
                    prefs.put(Prefs.LANGUAGE, languages[i]);
                    recreate();
                }));
        add(Rows.action(this, s(R.string.setup_title), s(R.string.setup_desc),
                v -> SetupActivity.open(this, SetupActivity.Page.WELCOME)));
        add(Rows.toggle(this, s(R.string.set_keep_screen_on), s(R.string.set_keep_screen_on_desc), prefs.keepScreenOn(), null,
                i -> prefs.put(Prefs.KEEP_ON, i == 1)));
        boolean available = RadioGps.supported(this);
        boolean sharing = available && prefs.radioGps() && Perms.hasGps(this);
        if (available) {
            add(reconnectNote(Rows.toggle(this, s(R.string.radio_gps), s(R.string.radio_gps_desc), sharing, null, i -> {
                if (i == 1 && !Perms.hasGps(this)) {
                    Perms.requestGps(this);
                } else {
                    prefs.put(Prefs.RADIO_GPS, i == 1);
                    refresh();
                }
            })));
            if (sharing && !RadioGps.enabled(this)) {
                add(Rows.action(this, s(R.string.gps_off), s(R.string.gps_off_desc), v -> {
                    try { startActivity(new Intent(android.provider.Settings.ACTION_LOCATION_SOURCE_SETTINGS)); }
                    catch (RuntimeException missing) { Toast.makeText(this, R.string.setup_settings_missing, Toast.LENGTH_LONG).show(); }
                }));
            }
        } else {
            add(Rows.row(this, s(R.string.radio_gps), s(R.string.gps_missing)));
        }
        section(IconView.MONITOR, R.string.group_display);
        int bars = Math.max(0, indexOf(BARS, prefs.systemBars()));
        LinearLayout barsRow = Rows.action(this, s(R.string.set_bars), s(BAR_LABELS[bars]), v -> pickBars(bars));
        Rows.note(barsRow, s(Build.VERSION.SDK_INT >= 19 ? R.string.bars_note : R.string.bars_old_android), R.color.muted);
        add(barsRow);
        String[] minimize = {"minimize", "close", "off"};
        add(Rows.choice(this, s(R.string.set_minimize), s(R.string.set_minimize_desc),
                new CharSequence[]{s(R.string.minimize), s(R.string.minimize_close), s(R.string.minimize_off)},
                Math.max(0, indexOf(minimize, prefs.minimize())), null, i -> prefs.put(Prefs.MINIMIZE, minimize[i])));
        section(IconView.ACTIVITY, R.string.group_support);
        add(Rows.action(this, s(R.string.set_diagnostics), s(R.string.set_diagnostics_desc), v -> show(DIAGNOSTICS)));
        if (ExpertSettings.hasOverrides(prefs)) addExpertReset();
        add(Rows.action(this, s(R.string.set_reset), s(R.string.set_reset_desc), v ->
                resetDialog = Dialogs.builder(this, R.string.set_reset).setMessage(R.string.reset_confirm)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.set_reset, (dialog, which) -> resetAll()).show()));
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

    private android.content.ComponentName homeAlias() {
        return new android.content.ComponentName(this, getPackageName() + ".CarHome");
    }

    private boolean homeEnabled() {
        return getPackageManager().getComponentEnabledSetting(homeAlias()) ==
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED;
    }

    private void setHome(boolean enabled) {
        getPackageManager().setComponentEnabledSetting(homeAlias(), enabled ?
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_ENABLED :
                android.content.pm.PackageManager.COMPONENT_ENABLED_STATE_DISABLED,
                android.content.pm.PackageManager.DONT_KILL_APP);
    }

    private void displaySwitch(String key, int title, int description) {
        add(Rows.toggle(this, s(title), s(description), prefs.raw().getBoolean(key, false), null, i -> {
            prefs.put(key, i == 1);
            if (Prefs.CLOCK_24.equals(key)) ((ClockView) findViewById(R.id.settings_clock)).refresh();
        }));
    }

    private void buildDashboard() {
        section(IconView.DASHBOARD, R.string.group_look);
        add(Rows.choice(this, s(R.string.accent_label), null,
                new String[]{s(R.string.accent_amber), s(R.string.accent_mint), s(R.string.accent_ice)},
                prefs.raw().getInt(Prefs.ACCENT, 0), null, i -> prefs.put(Prefs.ACCENT, i)));
        displaySwitch(Prefs.CLOCK_24, R.string.clock_label, R.string.clock_desc);
        section(IconView.TARGET, R.string.group_shortcuts);
        displaySwitch(Prefs.QUICK, R.string.quick_button, R.string.quick_button_desc);
        displaySwitch(Prefs.DIM, R.string.night_dim, R.string.night_dim_desc);
        if (ProjectionActivity.supportsPip(this)) displaySwitch(Prefs.AUTO_PIP, R.string.pip_label, R.string.pip_desc);
        boolean floating = prefs.raw().getBoolean(Prefs.FLOAT, false);
        add(Rows.toggle(this, s(R.string.float_label), s(R.string.float_description), floating && FloatingLauncher.allowed(this),
                null, i -> {
                    if (i == 1 && Build.VERSION.SDK_INT >= 23 && !FloatingLauncher.allowed(this)) {
                        Toast.makeText(this, R.string.float_permission, Toast.LENGTH_LONG).show();
                        try { startActivity(new Intent(android.provider.Settings.ACTION_MANAGE_OVERLAY_PERMISSION,
                                android.net.Uri.parse("package:" + getPackageName()))); }
                        catch (RuntimeException missing) { Toast.makeText(this, R.string.setup_settings_missing, Toast.LENGTH_LONG).show(); }
                    } else prefs.put(Prefs.FLOAT, i == 1);
                    refresh();
                }));
        if (floating) {
            add(Rows.stepper(this, s(R.string.float_size), s(R.string.float_size_desc), 40, 96, 8,
                    prefs.raw().getInt(Prefs.FLOAT_SIZE, 56), value -> prefs.put(Prefs.FLOAT_SIZE, value)));
            add(Rows.stepper(this, s(R.string.float_alpha), s(R.string.float_alpha_desc), 30, 100, 10,
                    prefs.raw().getInt(Prefs.FLOAT_OPACITY, 90), value -> prefs.put(Prefs.FLOAT_OPACITY, value)));
        }
        section(IconView.SELF, R.string.group_system);
        add(Rows.toggle(this, s(R.string.car_home), s(R.string.home_desc), homeEnabled(), null, i -> {
            setHome(i == 1);
            refresh();
        }));
        if (homeEnabled()) add(Rows.action(this, s(R.string.pick_home), s(R.string.home_active), v -> {
            try { startActivity(new Intent("android.settings.HOME_SETTINGS")); }
            catch (RuntimeException missing) { Toast.makeText(this, R.string.setup_settings_missing, Toast.LENGTH_LONG).show(); }
        }));
    }

    private void swipe(String key, int title, int initial) {
        int count = ProjectionActivity.SHORTCUTS.length - (ProjectionActivity.supportsPip(this) ? 0 : 1);
        String[] labels = new String[count];
        for (int i = 0; i < count; i++) labels[i] = s(ProjectionActivity.SHORTCUTS[i]);
        int selected = Math.min(count - 1, prefs.raw().getInt(key, initial));
        add(Rows.action(this, s(title), labels[selected], v -> Dialogs.builder(this, title)
                .setItems(labels, (dialog, index) -> {
                    prefs.put(key, index);
                    refresh();
                }).show()));
    }

    private void setTrigger(String key, boolean value) {
        prefs.put(key, value);
        if (value) requestNotifications();
    }

    private void requestNotifications() {
        if (Build.VERSION.SDK_INT >= 33 && !android.provider.Settings.canDrawOverlays(this)
                && !Perms.has(this, "android.permission.POST_NOTIFICATIONS")) {
            requestPermissions(new String[]{"android.permission.POST_NOTIFICATIONS"}, 6);
        }
    }

    private void pickBars(int selected) {
        CharSequence[] labels = new CharSequence[BARS.length];
        for (int i = 0; i < labels.length; i++) labels[i] = s(BAR_LABELS[i]);
        Dialogs.builder(this, R.string.set_bars).setSingleChoiceItems(labels, selected, (d, w) -> {
            d.dismiss();
            prefs.put(Prefs.SYSTEM_BARS, BARS[w]);
            Insets.systemBars(getWindow());
            refresh();
        }).show();
    }

    // ---- Video --------------------------------------------------------------------------------

    private static final String[] OUTPUTS = {"auto", "direct", "stream", "gpu"};

    private void buildVideo() {
        final int gen = generation;
        section(IconView.MONITOR, R.string.group_projection);
        BarlowText note = Rows.text(this, s(R.string.video_reconnect_note), Fonts.MEDIUM, R.dimen.row_desc, R.color.segment_text);
        int pad = getResources().getDimensionPixelSize(R.dimen.gap_h);
        note.setPadding(0, pad, 0, pad);
        group.addView(note);
        final LinearLayout picture = group;
        final LinearLayout placeholder = Rows.row(this, s(R.string.set_resolution), s(R.string.diag_probe_running));
        add(placeholder);
        // The decoder probe configures a real MediaCodec per size; keep it off the UI thread.
        new Thread(() -> {
            final String[] reasons = new String[RES_VALUES.length];
            for (int i = 0; i < RES_VALUES.length; i++) {
                if (!Decoders.probe(RES_SIZES[i][0], RES_SIZES[i][1])) {
                    reasons[i] = getString(R.string.res_unsupported, label(i));
                }
            }
            ui.post(() -> {
                if (gen != generation) return;
                int sel = indexOf(RES_VALUES, prefs.res());
                LinearLayout row = Rows.choice(this, s(R.string.set_resolution), s(R.string.set_resolution_desc),
                        new CharSequence[]{s(R.string.res_480), s(R.string.res_720), s(R.string.res_1080)}, sel, reasons,
                        i -> prefs.put(Prefs.RES, RES_VALUES[i]));
                int at = picture.indexOfChild(placeholder);
                picture.removeViewAt(at);
                picture.addView(row, at, placeholder.getLayoutParams());
            });
        }, "decoder-probe").start();

        add(Rows.choice(this, s(R.string.set_fps), s(R.string.set_fps_desc),
                new CharSequence[]{s(R.string.fps_30), s(R.string.fps_60)}, prefs.fps() == 60 ? 1 : 0, null,
                i -> prefs.put(Prefs.FPS, i == 1 ? 60 : 30)));
        add(Rows.stepper(this, s(R.string.set_dpi), s(R.string.set_dpi_desc), 80, 240, 10, prefs.dpi(),
                v -> prefs.put(Prefs.DPI, v)));
        add(Rows.choice(this, s(R.string.set_fit), s(R.string.set_fit_desc),
                new CharSequence[]{s(R.string.fit_fill), s(R.string.fit_bars)}, "bars".equals(prefs.fit()) ? 1 : 0, null,
                i -> prefs.put(Prefs.FIT, i == 1 ? "bars" : "fill")));
        section(IconView.DASHBOARD, R.string.group_look);
        String[] nights = {"day", "night", "auto", "system"};
        LinearLayout night = Rows.choice(this, s(R.string.set_night), s(R.string.set_night_desc),
                new CharSequence[]{s(R.string.night_day), s(R.string.night_night), s(R.string.night_auto), s(R.string.night_system)},
                Math.max(0, indexOf(nights, prefs.night())), null, i -> {
                    prefs.put(Prefs.NIGHT, nights[i]);
                    ConnectionManager.get(this).nightModeChanged();
                });
        Rows.note(night, s(R.string.night_auto_desc), R.color.muted);
        add(night);
        section(IconView.ACTIVITY, R.string.group_test);
        add(Rows.action(this, s(R.string.video_check), s(R.string.video_check_desc), v -> VideoCheckActivity.open(this)));
    }

    private String label(int resIndex) {
        return getString(resIndex == 0 ? R.string.res_480 : resIndex == 1 ? R.string.res_720 : R.string.res_1080);
    }

    // ---- Audio --------------------------------------------------------------------------------

    private void stream(String key, int title) {
        int[] streams = {3, 0, 5};
        add(reconnectNote(Rows.choice(this, s(title), s(R.string.output_stream_desc),
                new CharSequence[]{s(R.string.stream_music), s(R.string.stream_call), s(R.string.stream_alert)},
                Math.max(0, indexOf(streams, prefs.raw().getInt(key, 3))), null, i -> prefs.put(key, streams[i]))));
    }

    private void soundSwitch(String key, int title, int desc) {
        add(reconnectNote(Rows.toggle(this, s(title), s(desc), prefs.raw().getBoolean(key, false), null, i -> {
            prefs.put(key, i == 1);
            if (Prefs.CALLS.equals(key)) refresh();
        })));
    }

    private void buildAudio() {
        section(IconView.SLIDERS, R.string.group_levels);
        add(Rows.action(this, s(R.string.mixer), s(R.string.mixer_desc), v -> {
            mixer = new MixerDialog(this);
            mixer.show();
        }));
        String[] edges = {"off", "left", "right"};
        add(Rows.choice(this, s(R.string.mixer_button), s(R.string.mixer_button_desc),
                new CharSequence[]{s(R.string.off), s(R.string.action_left), s(R.string.action_right)},
                Math.max(0, indexOf(edges, prefs.mixerButton())), null, i -> prefs.put(Prefs.MIXER_BUTTON, edges[i])));
        section(IconView.SPEAKER, R.string.group_sound);
        add(Rows.toggle(this, s(R.string.set_audio_media), s(R.string.set_audio_media_desc), prefs.audioMedia(), null,
                i -> prefs.put(Prefs.AUDIO_MEDIA, i == 1)));
        add(reconnectNote(Rows.toggle(this, s(R.string.adaptive_audio), s(R.string.adaptive_desc), prefs.adaptiveAudio(),
                null, i -> prefs.put(Prefs.ADAPTIVE_AUDIO, i == 1))));
        add(Rows.toggle(this, s(R.string.set_audio_speech), s(R.string.set_audio_speech_desc), prefs.audioSpeech(), null,
                i -> prefs.put(Prefs.AUDIO_SPEECH, i == 1)));
        section(IconView.SELF, R.string.group_system);
        if (Build.VERSION.SDK_INT >= 21) soundSwitch(Prefs.NOW_PLAYING, R.string.now_playing, R.string.now_playing_desc);
        soundSwitch(Prefs.CALLS, R.string.call_audio, R.string.call_audio_desc);
        if (prefs.raw().getBoolean(Prefs.CALLS, false)) soundSwitch(Prefs.CALL_SCREEN, R.string.call_screen, R.string.call_screen_desc);
        if (prefs.radioGps()) soundSwitch(Prefs.SPEED, R.string.speed_level, R.string.speed_level_desc);
        section(IconView.MIC, R.string.group_input);
        boolean mic = DeviceInfo.hasMic(this);
        add(reconnectNote(Rows.toggle(this, s(R.string.set_mic), s(R.string.set_mic_desc), mic && prefs.mic(),
                mic ? null : getString(R.string.mic_unavailable), i -> prefs.put(Prefs.MIC, i == 1))));
        if (mic && !Perms.hasMic(this)) {
            add(Rows.action(this, s(R.string.mic_permission), s(R.string.mic_permission_desc), v -> Perms.requestMic(this)));
        }
    }

    // ---- Input --------------------------------------------------------------------------------

    private void buildInput() {
        section(IconView.TARGET, R.string.group_gestures);
        boolean gestures = prefs.raw().getBoolean(Prefs.GESTURES, false);
        add(Rows.toggle(this, s(R.string.gesture_label), s(R.string.gesture_desc), gestures, null, i -> {
            prefs.put(Prefs.GESTURES, i == 1);
            refresh();
        }));
        if (gestures) {
            swipe(Prefs.LEFT_SWIPE, R.string.swipe_l, 0);
            swipe(Prefs.RIGHT_SWIPE, R.string.swipe_r, 1);
        }
        section(IconView.SLIDERS, R.string.group_buttons);
        add(Rows.toggle(this, s(R.string.set_media_keys), s(R.string.set_media_keys_desc), prefs.mediaKeys(), null,
                i -> prefs.put(Prefs.MEDIA_KEYS, i == 1)));
        add(Rows.action(this, s(R.string.track_test), s(prefs.adayoKeys() ? R.string.track_on : R.string.track_off),
                v -> trackTest = new TrackButtonDialog(this, prefs, this::refresh)));
        add(Rows.choice(this, s(R.string.set_back_key), s(R.string.set_back_key_desc),
                new CharSequence[]{s(R.string.back_exit), s(R.string.back_phone)}, "phone".equals(prefs.backKey()) ? 1 : 0, null,
                i -> prefs.put(Prefs.BACK_KEY, i == 1 ? "phone" : "exit")));
        ButtonMapping buttons = new ButtonMapping(this, prefs, this::refresh);
        add(Rows.action(this, s(R.string.learn_button), s(R.string.learn_button_desc), v -> buttons.listen()));
        for (int id : prefs.mappedButtons()) {
            add(Rows.action(this, buttons.keyName(id), buttons.currentAction(id), v -> buttons.choose(id)));
        }
        section(IconView.SELF, R.string.group_wheel);
        add(Rows.toggle(this, s(R.string.rotary), s(R.string.rotary_desc), prefs.rotary(), null, i -> {
            prefs.put(Prefs.ROTARY, i == 1);
            refresh();
        }));
        if (prefs.rotary()) {
            add(Rows.toggle(this, s(R.string.reverse_wheel), s(R.string.reverse_wheel_desc), prefs.reverseWheel(),
                    null, i -> prefs.put(Prefs.REVERSE_WHEEL, i == 1)));
        }
    }

    // ---- Bluetooth ----------------------------------------------------------------------------

    @SuppressLint("MissingPermission") // guarded by Perms.hasBluetooth() (API 31+) and SecurityException handlers
    private void buildBluetooth() {
        section(IconView.BLUETOOTH, R.string.group_pair);
        if (!Perms.hasBluetooth(this)) {
            add(Rows.action(this, s(R.string.bt_permission), s(R.string.bt_permission_desc), v -> Perms.requestBluetooth(this)));
            return;
        }
        BluetoothAdapter bt = null;
        try {
            bt = BluetoothAdapter.getDefaultAdapter();
        } catch (RuntimeException ignored) {
        }
        String state;
        if (bt == null) {
            state = getString(R.string.bt_none);
        } else if (!bt.isEnabled()) {
            state = getString(R.string.bt_off);
        } else {
            String name = null;
            try { name = bt.getName(); } catch (SecurityException ignored) { }
            state = getString(R.string.bt_on, name == null ? "" : name);
        }
        LinearLayout stateRow = Rows.row(this, s(R.string.set_bt_state), s(R.string.set_bt_state_desc));
        stateRow.addView(Rows.text(this, state, Fonts.MEDIUM, R.dimen.row_desc, R.color.segment_text));
        add(stateRow);
        if (bt == null) return;
        add(Rows.action(this, s(R.string.set_bt_discoverable), s(R.string.set_bt_discoverable_desc),
                v -> BluetoothScreen.DISCOVERABLE.open(this)));
        section(IconView.SELF, R.string.group_phone);
        PairedPhones paired = new PairedPhones(this);
        String trigger = prefs.raw().getString(Prefs.TRIGGER_BT, null);
        add(Rows.action(this, s(R.string.trigger_bt), trigger == null ? s(R.string.trigger_disabled) : paired.label(trigger),
                v -> paired.chooseTrigger(this, address -> {
                    prefs.put(Prefs.TRIGGER_BT, address);
                    if (address != null) requestNotifications();
                    refresh();
                })));
        add(Rows.action(this, s(R.string.set_bt_phone), paired.label(prefs.btPhone()),
                v -> paired.choose(this, address -> {
                    prefs.put(Prefs.BT_PHONE, address);
                    if (prefs.wirelessAuto()) prefs.put(Prefs.CONNECT_ON_LAUNCH, false);
                    refresh();
                })));
    }

    // ---- Wireless -----------------------------------------------------------------------------

    private void buildWireless() {
        section(IconView.WIFI, R.string.group_wifi);
        boolean automatic = prefs.wirelessAuto();
        String host = prefs.manualIp();
        String address = host.isEmpty() ? "" : ManualAddress.endpoint(host, prefs.manualPort());
        String mode = automatic ? getString(R.string.setup_using_auto, new PairedPhones(this).label(prefs.btPhone()))
                : address.isEmpty() ? s(R.string.setup_choose) : getString(R.string.setup_using_manual, address);
        add(Rows.action(this, s(R.string.setup_wireless), mode,
                v -> SetupActivity.open(this, SetupActivity.Page.WIRELESS)));
        add(Rows.action(this, s(R.string.setup_manual), address.isEmpty() ? s(R.string.setup_manual_desc) : address,
                v -> SetupActivity.open(this, SetupActivity.Page.MANUAL)));
        if (prefs.phones().length > 0) add(Rows.action(this, s(R.string.recent_phones), s(R.string.recent_desc),
                v -> PhonePicker.show(this, false)));
        if (automatic || ManualLaunch.eligible(true, false, host, prefs.manualPort())) {
            add(Rows.toggle(this, s(R.string.launch_wifi), automatic ? s(R.string.launch_auto_desc) : getString(R.string.launch_desc, address),
                    prefs.connectOnLaunch(), null, i -> prefs.put(Prefs.CONNECT_ON_LAUNCH, i == 1)));
        }
        add(Rows.action(this, s(R.string.setup_automatic), s(R.string.setup_automatic_desc),
                v -> SetupActivity.open(this, SetupActivity.Page.AUTOMATIC)));
        section(IconView.POWER, R.string.group_start);
        String ssid = prefs.raw().getString(Prefs.TRIGGER_WIFI, "");
        add(Rows.toggle(this, s(R.string.trigger_wifi), ssid.isEmpty() ? s(R.string.trigger_hint) : ssid,
                !ssid.isEmpty(), null, i -> {
                    if (i == 0) prefs.put(Prefs.TRIGGER_WIFI, "");
                    else if (!Perms.hasGps(this)) {
                        if (Build.VERSION.SDK_INT >= 23) requestPermissions(new String[]{
                                android.Manifest.permission.ACCESS_COARSE_LOCATION, android.Manifest.permission.ACCESS_FINE_LOCATION}, 7);
                    } else {
                        String name = StartupReceiver.network(this);
                        if (name.isEmpty()) Toast.makeText(this, R.string.trigger_unknown, Toast.LENGTH_LONG).show();
                        else { prefs.put(Prefs.TRIGGER_WIFI, name); requestNotifications(); }
                    }
                    refresh();
                }));
        add(Rows.toggle(this, s(R.string.set_auto_reconnect), s(R.string.set_auto_reconnect_desc), prefs.autoReconnect(), null,
                i -> prefs.put(Prefs.AUTO_RECONNECT, i == 1)));
        section(IconView.SPEAKER, R.string.group_sound);
        add(Rows.toggle(this, s(R.string.auto_quality), s(R.string.auto_quality_desc), prefs.autoQuality(),
                null, i -> prefs.put(Prefs.AUTO_QUALITY, i == 1)));
        add(Rows.toggle(this, s(R.string.resume_music), s(R.string.resume_desc), prefs.resumeMusic(),
                null, i -> prefs.put(Prefs.RESUME_MUSIC, i == 1)));
        if (automatic || !address.isEmpty()) section(IconView.SELF, R.string.group_phone);
        if (automatic) {
            add(Rows.action(this, s(R.string.setup_auto_off), s(R.string.setup_auto_off_desc), v -> {
                prefs.put(Prefs.WIRELESS_AUTO, false);
                refresh();
            }));
        }
        if (!address.isEmpty()) {
            add(Rows.action(this, s(R.string.forget_all), address, v ->
                    Dialogs.builder(this, R.string.forget_all).setMessage(R.string.forget_all_desc)
                            .setNegativeButton(R.string.cancel, null)
                            .setPositiveButton(R.string.forget_all, (d, w) -> {
                                prefs.forgetManual();
                                refresh();
                            }).show()));
        }
    }

    // ---- Expert settings ----------------------------------------------------------------------

    private void buildExpert() {
        section(IconView.WARNING, R.string.expert_warning_title);
        BarlowText notice = Rows.text(this, s(R.string.expert_notice), Fonts.MEDIUM, R.dimen.row_desc, R.color.fg);
        int pad = getResources().getDimensionPixelSize(R.dimen.settings_pad);
        notice.setPadding(0, pad, 0, pad);
        add(notice);
        addExpertReset();

        section(IconView.MONITOR, R.string.group_image);
        add(Rows.choice(this, s(R.string.set_output), s(R.string.set_output_desc),
                new CharSequence[]{s(R.string.output_auto), s(R.string.output_direct), s(R.string.output_stream), s(R.string.output_gpu)},
                Math.max(0, indexOf(OUTPUTS, prefs.videoOut())), null, i -> prefs.put(Prefs.VIDEO_OUT, OUTPUTS[i])));
        add(Rows.choice(this, s(R.string.set_decoder), s(R.string.set_decoder_desc),
                new CharSequence[]{s(R.string.decoder_hw), s(R.string.decoder_sw)}, "sw".equals(prefs.decoder()) ? 1 : 0, null,
                i -> prefs.put(Prefs.DECODER, i == 1 ? "sw" : "hw")));
        boolean hevc = Decoders.hevcAvailable();
        add(Rows.choice(this, s(R.string.wifi_codec), s(R.string.wifi_codec_desc),
                new CharSequence[]{"H.264", "H.265"}, prefs.hevc() && hevc ? 1 : 0,
                hevc ? null : new String[]{null, s(R.string.no_hevc)}, i -> prefs.put(Prefs.HEVC, i == 1)));
        add(reconnectNote(Rows.toggle(this, s(R.string.aac_music), s(R.string.aac_desc), prefs.aac(),
                null, i -> prefs.put(Prefs.AAC, i == 1))));

        section(IconView.SPEAKER, R.string.group_route);
        stream(Prefs.MUSIC_STREAM, R.string.music_output);
        stream(Prefs.VOICE_STREAM, R.string.voice_output);
        stream(Prefs.ALERT_STREAM, R.string.alert_output);
        soundSwitch(Prefs.AUDIO_FOCUS, R.string.system_focus, R.string.system_focus_desc);

        if (DeviceInfo.hasMic(this)) {
            section(IconView.MIC, R.string.group_capture);
            int[] inputs = {6, 1, 7};
            add(reconnectNote(Rows.choice(this, s(R.string.mic_source), s(R.string.mic_source_desc),
                    new CharSequence[]{s(R.string.source_speech), s(R.string.source_mic), s(R.string.source_voice)},
                    Math.max(0, indexOf(inputs, prefs.raw().getInt(Prefs.INPUT_SOURCE, 6))), null,
                    i -> prefs.put(Prefs.INPUT_SOURCE, inputs[i]))));
            soundSwitch(Prefs.ECHO, R.string.echo_cancel, R.string.mic_effect_desc);
            soundSwitch(Prefs.NOISE, R.string.noise_suppress, R.string.mic_effect_desc);
            soundSwitch(Prefs.GAIN, R.string.auto_gain, R.string.mic_effect_desc);
        }

        section(IconView.WIFI, R.string.group_protocol);
        boolean direct = DirectGroup.supported(this);
        add(Rows.choice(this, s(R.string.auto_network), s(R.string.auto_network_desc),
                new CharSequence[]{s(R.string.hosted_ap), "Wi-Fi Direct"}, prefs.direct() && direct ? 1 : 0,
                direct ? null : new String[]{null, s(R.string.direct_unavailable)}, i -> {
                    prefs.put(Prefs.DIRECT, i == 1);
                    refresh();
                }));
        if (prefs.direct() && Build.VERSION.SDK_INT >= 29) {
            add(Rows.toggle(this, s(R.string.prefer_5), s(R.string.prefer_5_desc),
                    prefs.raw().getBoolean(Prefs.PREFER_5, true), null, i -> prefs.put(Prefs.PREFER_5, i == 1)));
        }
    }

    private void addExpertReset() {
        add(Rows.action(this, s(R.string.expert_defaults), s(R.string.expert_defaults_desc), v ->
                resetDialog = Dialogs.builder(this, R.string.expert_defaults).setMessage(R.string.expert_defaults_desc)
                        .setNegativeButton(R.string.cancel, null)
                        .setPositiveButton(R.string.expert_defaults, (dialog, which) -> {
                            ExpertSettings.restoreDefaults(prefs);
                            Toast.makeText(this, R.string.expert_reset_done, Toast.LENGTH_LONG).show();
                            refresh();
                        }).show()));
    }

    // ---- Diagnostics --------------------------------------------------------------------------

    private void buildDiagnostics() {
        section(IconView.ACTIVITY, R.string.group_stats);
        add(Rows.toggle(this, s(R.string.overlay_title), s(R.string.overlay_desc), prefs.overlay(),
                null, i -> prefs.put(Prefs.OVERLAY, i == 1)));
        final int gen = generation;
        String report = prefs.raw().getString(Prefs.PLAYBACK_REPORT, "");
        if (!report.isEmpty()) add(Rows.action(this, s(R.string.wifi_report), report, v ->
                startActivity(Intent.createChooser(new Intent(Intent.ACTION_SEND).setType("text/plain")
                        .putExtra(Intent.EXTRA_TEXT, report), s(R.string.wifi_report)))));
        section(IconView.MONITOR, R.string.group_device);
        for (String[] kv : DeviceInfo.collect(this)) add(Rows.info(this, kv[0], kv[1]));
        section(IconView.SLIDERS, R.string.group_checks);
        final LinearLayout probe = Rows.info(this, s(R.string.diag_probe), s(R.string.diag_probe_running));
        add(probe);
        List<String> lines = ConnectionManager.get(this).logLines();
        StringBuilder logText = new StringBuilder();
        for (int i = Math.max(0, lines.size() - 40); i < lines.size(); i++) logText.append(lines.get(i)).append((char) 10);
        LinearLayout logRow = Rows.info(this, s(R.string.diag_log), logText.length() == 0 ? s(R.string.diag_log_empty) : logText.toString().trim());
        ((TextView) logRow.getChildAt(1)).setGravity(Gravity.LEFT);
        add(logRow);
        final LinearLayout crypto = Rows.info(this, s(R.string.diag_crypto), s(R.string.diag_probe_running));
        add(crypto);
        new Thread(() -> {
            double system = ConnectionManager.get(this).nativeTlsSpeed();
            double[] mbps = CryptoBench.run();
            final String text = (system < 0 ? "System OpenSSL not used (" + NativeTls.status() + ")"
                    : String.format(Locale.US, "System %s: %.1f MB/s", NativeTls.status(), system))
                    + String.format(Locale.US, "; Java engine: AES-GCM %.2f MB/s, ChaCha20-Poly1305 %.2f MB/s", mbps[0], mbps[1]);
            Log.i("Connection", "crypto benchmark: " + text);
            ui.post(() -> {
                if (gen != generation) return;
                ((TextView) crypto.getChildAt(1)).setText(text);
            });
        }, "crypto-bench").start();
        new Thread(() -> {
            StringBuilder sb = new StringBuilder();
            for (int i = 0; i < RES_VALUES.length; i++) {
                boolean ok = Decoders.probe(RES_SIZES[i][0], RES_SIZES[i][1]);
                if (sb.length() > 0) sb.append(", ");
                sb.append(label(i)).append(ok ? " yes" : " no");
            }
            final String text = sb.toString();
            ui.post(() -> {
                if (gen != generation) return;
                ((TextView) probe.getChildAt(1)).setText(text);
            });
        }, "decoder-probe").start();
    }

    // ---- helpers ------------------------------------------------------------------------------

    private String s(int res) {
        return getString(res);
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
