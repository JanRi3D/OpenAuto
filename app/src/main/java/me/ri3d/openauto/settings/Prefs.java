package me.ri3d.openauto.settings;

import android.content.Context;
import android.content.SharedPreferences;
import me.ri3d.openauto.wireless.SavedPhones;

import me.ri3d.openauto.media.AudioMix;

/** All persisted settings, with the defaults chosen for a low-end head unit. */
public final class Prefs {
    public static final String RES = "video_res";            // 480 | 720 | 1080
    public static final String FPS = "video_fps";            // 30 | 60
    public static final String LANGUAGE = "language", ACCENT = "accent", QUICK = "quick_menu",
            GESTURES = "edge_gestures", LEFT_SWIPE = "swipe_left", RIGHT_SWIPE = "swipe_right",
            FLOAT = "floating_button", FLOAT_SIZE = "floating_size", FLOAT_OPACITY = "floating_opacity",
            AUTO_PIP = "pip_home", CLOCK_24 = "clock_24", DIM = "night_dim";

    public static final String DPI = "video_dpi";            // 80..240
    public static final String FIT = "video_fit";            // fill | bars
    public static final String DECODER = "video_decoder";    // hw | sw
    public static final String VIDEO_OUT = "video_out";      // auto | direct | stream | gpu
    public static final String YOUTUBE = "youtube";
    public static final String NIGHT = "night_mode";         // day | night | auto (clock) | sunset | system | sensor
    public static final String NIGHT_FROM = "night_from", NIGHT_TO = "night_to"; // full hours, for the clock
    static final String PLACE = "place";                    // rough position, for sunset
    public static final String THEME = "theme";              // auto (follows NIGHT) | light | dark
    public static final String KEEP_ON = "keep_screen_on";
    public static final String RADIO_GPS = "radio_gps";
    public static final String SYSTEM_BARS = "system_bars"; // notch | status | full | normal
    public static final String MINIMIZE = "minimize";        // minimize | close | off
    public static final String AUTO_START = "auto_start";
    public static final String AUDIO_MEDIA = "audio_media";
    public static final String MIXER_BUTTON = "mixer_button"; // off | left | right
    public static final String AAC = "wireless_aac";
    public static final String ADAPTIVE_AUDIO = "adaptive_music", OVERLAY = "stats_overlay", RESUME_MUSIC = "resume_music";
    public static final String AUDIO_SPEECH = "audio_speech";
    private static final String MUSIC_LEVEL = "music_level", SPEECH_LEVEL = "speech_level",
            SYSTEM_LEVEL = "system_level", PROMPT_LEVEL = "prompt_level";
    public static final String MUSIC_STREAM = "music_stream", VOICE_STREAM = "voice_stream", ALERT_STREAM = "alert_stream",
            INPUT_SOURCE = "input_source", ECHO = "mic_echo", NOISE = "mic_noise", GAIN = "mic_gain",
            AUDIO_FOCUS = "request_focus", NOW_PLAYING = "now_playing", CALLS = "handle_calls",
            CALL_SCREEN = "call_screen", SPEED = "speed_volume";
    public static final String MIC = "mic";
    public static final String MEDIA_KEYS = "media_keys";
    public static final String ADAYO_KEYS = "adayo_track_keys";
    public static final String ROTARY = "rotary", REVERSE_WHEEL = "reverse_wheel";
    private static final String MAPPING = "input_key_", RADIO_KEY = "radio_key/";
    public static final String BACK_KEY = "back_key";        // exit | phone
    public static final String WIRELESS_AUTO = "wireless_auto", WAKE_PHONE = "wake_phone";
    private static final String SETUP_FINISHED = "setup_finished";
    public static final String AP_SSID = "ap_ssid";
    public static final String AP_PASS = "ap_pass";
    public static final String MANUAL_IP = "manual_ip";
    public static final String MANUAL_PORT = "manual_port";
    public static final String AUTO_RECONNECT = "auto_reconnect";
    public static final String CONNECT_ON_LAUNCH = "connect_on_launch";
    public static final String BT_PHONE = "bt_phone";        // MAC of the paired phone for wireless
    public static final String AREA_W = "area_w", AREA_H = "area_h"; // last measured projection stage, px
    public static final String NATIVE_TLS_PROBING = "native_tls_probing"; // set while the system OpenSSL self-test runs

    public static final int DEFAULT_RES = 480, DEFAULT_FPS = 30, DEFAULT_DPI = 140, DEFAULT_PORT = 5277;

    private final SharedPreferences sp;

    public Prefs(Context ctx) {
        sp = ctx.getApplicationContext().getSharedPreferences("openauto", Context.MODE_PRIVATE);
    }

    public int res() { return sp.getInt(RES, DEFAULT_RES); }
    public int fps() { return sp.getInt(FPS, DEFAULT_FPS); }
    public int dpi() { return sp.getInt(DPI, DEFAULT_DPI); }
    public String fit() { return sp.getString(FIT, "fill"); }
    public String decoder() { return sp.getString(DECODER, "hw"); }
    public String videoOut() { return sp.getString(VIDEO_OUT, "auto"); }
    public boolean youTube() { return sp.getBoolean(YOUTUBE, false); }
    public String night() { return sp.getString(NIGHT, "auto"); }
    public int darkFrom() { return sp.getInt(NIGHT_FROM, NightMode.DARK_FROM); }
    public int lightFrom() { return sp.getInt(NIGHT_TO, NightMode.LIGHT_FROM); }
    public String place() { return sp.getString(PLACE, null); }
    public String theme() { return sp.getString(THEME, "auto"); }
    public boolean keepScreenOn() { return sp.getBoolean(KEEP_ON, true); }
    public boolean radioGps() { return sp.getBoolean(RADIO_GPS, false); }
    public String systemBars() { return sp.getString(SYSTEM_BARS, "notch"); }
    public String minimize() { return sp.getString(MINIMIZE, "minimize"); }
    public boolean autoStart() { return sp.getBoolean(AUTO_START, true); }
    public boolean audioMedia() { return sp.getBoolean(AUDIO_MEDIA, true); }
    public String mixerButton() { return sp.getString(MIXER_BUTTON, "off"); }
    public boolean aac() { return sp.getBoolean(AAC, false); }
    public boolean adaptiveAudio() { return sp.getBoolean(ADAPTIVE_AUDIO, true); }
    public static final String HEVC = "hevc", AUTO_QUALITY = "auto_quality", PLAYBACK_REPORT = "playback_report";
    public boolean autoQuality() { return sp.getBoolean(AUTO_QUALITY, true); }
    public boolean hevc() { return sp.getBoolean(HEVC, false); }
    public boolean overlay() { return sp.getBoolean(OVERLAY, false); }
    public boolean resumeMusic() { return sp.getBoolean(RESUME_MUSIC, false); }
    public boolean audioSpeech() { return sp.getBoolean(AUDIO_SPEECH, true); }
    public AudioMix audioMix() {
        AudioMix d = AudioMix.DEFAULT;
        return new AudioMix(sp.getInt(MUSIC_LEVEL, d.music), sp.getInt(SPEECH_LEVEL, d.speech),
                sp.getInt(SYSTEM_LEVEL, d.system), sp.getInt(PROMPT_LEVEL, d.duringPrompts));
    }

    public void saveMix(AudioMix mix) {
        sp.edit().putInt(MUSIC_LEVEL, mix.music).putInt(SPEECH_LEVEL, mix.speech)
                .putInt(SYSTEM_LEVEL, mix.system).putInt(PROMPT_LEVEL, mix.duringPrompts).apply();
    }

    public boolean mic() { return sp.getBoolean(MIC, true); }
    public boolean mediaKeys() { return sp.getBoolean(MEDIA_KEYS, true); }
    public boolean adayoKeys() { return sp.getBoolean(ADAYO_KEYS, false); }
    public boolean rotary() { return sp.getBoolean(ROTARY, true); }
    public boolean reverseWheel() { return sp.getBoolean(REVERSE_WHEEL, false); }
    public int mapping(int key) { return sp.getInt(MAPPING + key, 0); }
    public void mapButton(int key, int action) {
        if (action == 0) sp.edit().remove(MAPPING + key).apply();
        else put(MAPPING + key, action);
    }

    public java.util.Set<Integer> mappedButtons() {
        java.util.Set<Integer> keys = new java.util.TreeSet<>();
        for (String name : sp.getAll().keySet()) {
            if (name.startsWith(MAPPING)) keys.add(Integer.parseInt(name.substring(MAPPING.length())));
        }
        return keys;
    }

    /** Buttons a radio reports in its own way, by the text that identifies them. */
    public int radioKey(String id) { return sp.getInt(RADIO_KEY + id, 0); }
    public void mapRadioKey(String id, int action) {
        if (action == 0) sp.edit().remove(RADIO_KEY + id).apply();
        else put(RADIO_KEY + id, action);
    }
    public java.util.Set<String> radioKeys() {
        java.util.Set<String> keys = new java.util.TreeSet<>();
        for (String name : sp.getAll().keySet()) if (name.startsWith(RADIO_KEY)) keys.add(name.substring(RADIO_KEY.length()));
        return keys;
    }
    public String backKey() { return sp.getString(BACK_KEY, "exit"); }
    public boolean wakePhone() { return sp.getBoolean(WAKE_PHONE, true); }
    public boolean wirelessAuto() { return sp.getBoolean(WIRELESS_AUTO, false); }

    /** Existing installs with settings predate the guide. Leave their startup unchanged. */
    public boolean shouldShowSetup() {
        if (sp.contains(SETUP_FINISHED)) return !sp.getBoolean(SETUP_FINISHED, false);
        return sp.getAll().isEmpty();
    }
    public void finishSetup() { sp.edit().putBoolean(SETUP_FINISHED, true).apply(); }

    public void applyVideoTrial(int height, int fps) {
        SharedPreferences.Editor change = sp.edit().putInt(RES, height).putInt(FPS, fps);
        // A first-run recommendation is independent of finishing connection setup.
        if (shouldShowSetup()) change.putBoolean(SETUP_FINISHED, false);
        change.apply();
    }

    public static final String BOOT = "launch_boot", WAKE = "launch_wake", TRIGGER_BT = "launch_bt",
            TRIGGER_WIFI = "launch_ssid", DIRECT = "wifi_direct", PREFER_5 = "prefer_5";
    public static final String RETRY_QUALITY = "retry_quality";
    private static final String RECENT = "recent_phones";

    private String recent() {
        String list = sp.getString(RECENT, "");
        return manualIp().isEmpty() ? list : SavedPhones.remember(list, manualIp(), manualPort());
    }
    public SavedPhones.Phone[] phones() { return SavedPhones.read(recent()); }
    public boolean direct() { return sp.getBoolean(DIRECT, false); }

    public void saveManual(String host, int port) {
        SharedPreferences.Editor change = sp.edit();
        change.putString(RECENT, SavedPhones.remember(recent(), host, port));
        if (wirelessAuto() || !host.equalsIgnoreCase(manualIp()) || port != manualPort()) change.remove(CONNECT_ON_LAUNCH);
        change.putString(MANUAL_IP, host).putInt(MANUAL_PORT, port)
                .putBoolean(WIRELESS_AUTO, false).putBoolean(SETUP_FINISHED, true).apply();
    }

    public void saveAutomatic(String phone) {
        sp.edit().putString(BT_PHONE, phone).putBoolean(WIRELESS_AUTO, true).remove(CONNECT_ON_LAUNCH)
                .putBoolean(SETUP_FINISHED, true).apply();
    }

    public void forgetManual() {
        SharedPreferences.Editor change = sp.edit().remove(RECENT).remove(MANUAL_IP).remove(MANUAL_PORT)
                .remove(CONNECT_ON_LAUNCH).remove(RETRY_QUALITY);
        for (String key : sp.getAll().keySet()) if (key.startsWith(NAME) && !key.equals(NAME + AUTOMATIC)) change.remove(key);
        change.apply();
    }

    private static final String NAME = "name/";
    /** Stands for "whichever paired phone comes first" where an address is expected. */
    public static final String AUTOMATIC = "automatic";

    /** What the phone at this address called itself the last time it connected, or null. */
    public String phoneName(String address) { return sp.getString(NAME + address, null); }
    public void rememberName(String address, String name) {
        if (!name.isEmpty() && !name.equals(phoneName(address))) sp.edit().putString(NAME + address, name).apply();
    }
    public boolean connectOnLaunch() { return sp.getBoolean(CONNECT_ON_LAUNCH, false); }

    public String apSsid() { return sp.getString(AP_SSID, null); }
    public String apPass() { return sp.getString(AP_PASS, null); }
    public String manualIp() { return sp.getString(MANUAL_IP, ""); }
    public int manualPort() { return sp.getInt(MANUAL_PORT, DEFAULT_PORT); }
    public boolean autoReconnect() { return sp.getBoolean(AUTO_RECONNECT, true); }
    public String btPhone() { return sp.getString(BT_PHONE, null); }
    public int areaW() { return sp.getInt(AREA_W, 0); }
    public int areaH() { return sp.getInt(AREA_H, 0); }

    public void put(String key, int v) { sp.edit().putInt(key, v).apply(); }
    public void put(String key, boolean v) { sp.edit().putBoolean(key, v).apply(); }
    public void put(String key, String v) { sp.edit().putString(key, v).apply(); }
    public void reset() { sp.edit().clear().apply(); }

    public SharedPreferences raw() { return sp; }
}
