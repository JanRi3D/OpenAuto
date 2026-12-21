package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.os.Build;
import android.os.Bundle;
import android.os.Handler;
import android.view.Gravity;
import android.view.KeyEvent;
import android.view.MotionEvent;
import android.view.Surface;
import android.view.SurfaceHolder;
import android.view.SurfaceView;
import android.view.TextureView;
import android.view.View;
import android.view.WindowManager;
import android.widget.FrameLayout;
import android.widget.TextView;
import android.widget.Toast;

import me.ri3d.openauto.aa.Session;
import me.ri3d.openauto.aa.StreamStats;
import me.ri3d.openauto.aa.VideoGeometry;
import me.ri3d.openauto.aa.Wire;
import me.ri3d.openauto.diag.Decoders;
import me.ri3d.openauto.input.AdayoKeys;
import me.ri3d.openauto.input.Controls;
import me.ri3d.openauto.input.EdgeGesture;
import me.ri3d.openauto.settings.DisplayOptions;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.media.VideoDecoder;
import me.ri3d.openauto.media.UsbVideoStartup;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.settings.MixerDialog;
import me.ri3d.openauto.ui.BackGesture;
import me.ri3d.openauto.ui.Insets;

/**
 * Full-screen stage for the phone's video plus a small status line while connecting. The video
 * keeps its aspect ratio: the phone is told to render a content area shaped like this stage
 * (video margins), and the video view shows exactly that area. Touch is converted to content
 * coordinates. The optional performance overlay leaves touch handling to the projection.
 */
public class ProjectionActivity extends LocalizedActivity implements ConnectionManager.Listener {
    private ConnectionManager cm;
    private FrameLayout stage;
    private View videoView;      // SurfaceView, or TextureView when this app crops the margins itself
    private Surface shown;       // the video view's surface while it exists
    private int decoderCrop;     // VideoDecoder.CROP_*: how the decoder removes the margins for a SurfaceView
    private boolean started;
    private boolean resumed;
    private TextView status;
    private boolean askedForMic;
    private final Handler ui = new Handler();
    private final UsbVideoStartup usbVideo = new UsbVideoStartup();
    private VideoDecoder usbDecoder;
    private boolean usbHelp;
    private final Runnable statsTick = this::updateStatus;
    private StreamStats measured;
    private StreamStats.Meter meter;
    private long nextSignal, lastCpu, cpuAt;
    private String signal = "";
    private final int[] point = new int[2];
    private Controls.Wheel wheel = new Controls.Wheel();
    private AdayoKeys adayo;
    private Session gestureSession;
    private MixerDialog mixer;
    private View mixerButton;
    private boolean showMixerButton, gestures, small, enteringPip, systemPip;
    private Boolean dimOverride;
    private final EdgeGesture edge = new EdgeGesture();
    private android.app.AlertDialog quick;
    private String bars;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cm = ConnectionManager.get(this);
        if (cm.prefs().keepScreenOn()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_projection);
        Insets.systemBars(getWindow());
        Insets.fit(findViewById(R.id.root)); // keeps video and controls clear of visible bars and, by default, a camera cutout
        stage = (FrameLayout) findViewById(R.id.stage);
        mixerButton = findViewById(R.id.mixer_button);
        mixerButton.setOnClickListener(v -> openMixer());
        mixerButton.setOnLongClickListener(v -> { quickSettings(); return true; });
        findViewById(R.id.quick_button).setOnClickListener(v -> quickSettings());
        status = (TextView) findViewById(R.id.status);
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) ui.post(this::onStageSized); // adds a view: not during layout
        });
        findViewById(R.id.close).setOnClickListener(v -> {
            cm.stop();
            finish();
        });
        findViewById(R.id.fix_wireless).setOnClickListener(v -> {
            if (cm.isUsb()) {
                startActivity(new Intent(this, SettingsActivity.class)
                        .putExtra(SettingsActivity.EXTRA_CATEGORY, SettingsActivity.DIAGNOSTICS));
                return;
            }
            cm.stop();
            SetupActivity.open(this, SetupActivity.Page.WIRELESS);
            finish();
        });
        findViewById(R.id.wireless_action).setOnClickListener(v -> {
            if (cm.isUsb()) {
                usbVideo.reset();
                if (shown == null || !shown.isValid()) {
                    videoView = null;
                    layoutVideo();
                } else {
                    cm.retryUsbVideo(usbDecoder != null && usbDecoder.error() != null);
                }
                updateStatus();
            } else if (cm.phase() == ConnectionManager.Phase.WIRELESS_WAITING) {
                BluetoothScreen.SETTINGS.open(this);
            } else if (cm.isWireless()) {
                cm.stop();
                SetupActivity.open(this, SetupActivity.Page.MANUAL);
                finish();
            } else {
                cm.retryManual();
            }
        });
        BackGesture.register(this, this::onBack);
        askedForMic = savedInstanceState != null && savedInstanceState.getBoolean("askedForMic");
    }

    @Override public void onConfigurationChanged(Configuration config) {
        super.onConfigurationChanged(config);
        cm.nightModeChanged();
    }

    @Override protected void onSaveInstanceState(Bundle state) {
        state.putBoolean("askedForMic", askedForMic);
        super.onSaveInstanceState(state);
    }

    @Override
    public void onWindowFocusChanged(boolean hasFocus) {
        super.onWindowFocusChanged(hasFocus);
        cm.setUiFocused(hasFocus);
        if (hasFocus && !small) Insets.systemBars(getWindow(), bars == null ? cm.prefs().systemBars() : bars);
    }

    @Override
    protected void onStart() {
        super.onStart();
        started = true;
        gestures = cm.prefs().raw().getBoolean(Prefs.GESTURES, false);
        String edge = cm.prefs().mixerButton();
        showMixerButton = !"off".equals(edge);
        FrameLayout.LayoutParams button = (FrameLayout.LayoutParams) mixerButton.getLayoutParams();
        button.gravity = Gravity.CENTER_VERTICAL | ("left".equals(edge) ? Gravity.LEFT : Gravity.RIGHT);
        mixerButton.setLayoutParams(button);
        if (shown != null) cm.setSurface(shown, decoderCrop); // a TextureView keeps its surface while stopped
        cm.addListener(this);
        cm.setLeaveProjectionHandler(this::finish);
        onConnectionChanged(cm);
    }

    @Override protected void onResume() {
        super.onResume();
        resumed = true;
        updateTrackButtons();
        cm.updateGps(true);
    }

    @Override protected void onPause() {
        resumed = false;
        updateTrackButtons();
        usbVideo.reset();
        cm.updateGps(false);
        super.onPause();
    }

    @Override
    protected void onStop() {
        started = false;
        if (quick != null) quick.dismiss();
        if (mixer != null) mixer.dismiss();
        if (shown != null) cm.setSurface(null, VideoDecoder.CROP_NONE); // not visible: give up video focus, like a SurfaceView does
        cm.setLeaveProjectionHandler(null);
        cm.removeListener(this);
        ui.removeCallbacks(statsTick);
        super.onStop();
    }

    // ---- video placement -------------------------------------------------------------------------

    private void onStageSized() {
        if (stage.getWidth() <= 0 || stage.getHeight() <= 0) return;
        if (!small && !enteringPip) cm.setProjectionArea(stage.getWidth(), stage.getHeight());
        layoutVideo();
    }

    /**
     * Creates or resizes the video view for the current (or upcoming) video config. The view always has
     * the content area's shape and lies inside the stage. With margins only the content area may be
     * visible: either a SurfaceView shows what the decoder outputs after cropping the margins
     * (VideoDecoder), or a TextureView draws the whole frame enlarged so that the margins fall outside
     * it. Choose the output under Settings › Expert › Video output.
     */
    private void layoutVideo() {
        int w = stage.getWidth(), h = stage.getHeight();
        if (w <= 0 || h <= 0) return;
        if (Build.VERSION.SDK_INT >= 31 && !small && supportsPip(this)) {
            boolean auto = cm.phase() == ConnectionManager.Phase.PROJECTING && cm.prefs().raw().getBoolean(Prefs.AUTO_PIP, false);
            android.graphics.Rect bounds = new android.graphics.Rect();
            stage.getGlobalVisibleRect(bounds);
            try {
                setPictureInPictureParams(new android.app.PictureInPictureParams.Builder()
                        .setAutoEnterEnabled(auto)
                        .setSourceRectHint(bounds)
                        .setAspectRatio(new android.util.Rational(Math.round(DisplayOptions.pipRatio(w, h) * 1000), 1000))
                        .build());
                systemPip = auto;
            } catch (RuntimeException unavailable) { systemPip = false; }
        }
        Session s = cm.session();
        Session.Config c = s != null ? s.config() : cm.previewConfig();
        boolean cropped = c.marginWidth != 0 || c.marginHeight != 0;
        int[] size = VideoGeometry.fit(c, w, h);
        // "Direct": a SurfaceView, the fast path on old hardware (overlay), with the margins cropped by
        // the codec's scaling mode, or through the stream itself ("Direct 2"). "Compatible": a
        // TextureView that this app crops and draws itself: always the right picture, but a real
        // Android 4.2 head unit managed only 16 fps that way. Neither Direct variant is honoured
        // everywhere (see VideoDecoder), so "Auto" takes Direct only where it matters and is likely to
        // work: old Android with a hardware decoder.
        boolean plain = !cropped && size[0] == w && size[1] == h;
        String output = cm.prefs().videoOut();
        if ("auto".equals(output)) {
            boolean oldWithHardwareDecoder = Build.VERSION.SDK_INT < 21 && !"sw".equals(cm.prefs().decoder())
                    && Decoders.hasHardware();
            output = oldWithHardwareDecoder ? "direct" : "gpu";
        }
        boolean texture = !plain && "gpu".equals(output) && stage.isHardwareAccelerated();
        int crop = !cropped || texture ? VideoDecoder.CROP_NONE : "stream".equals(output) ? VideoDecoder.CROP_STREAM : VideoDecoder.CROP_SCALE;
        if (crop != decoderCrop) {
            decoderCrop = crop;
            if (shown != null && started) cm.setSurface(shown, crop);
        }
        if (videoView == null || texture != (videoView instanceof TextureView)) {
            stage.removeAllViews(); // the old view reports its surface as destroyed
            videoView = texture ? textureView() : surfaceView();
            videoView.setOnTouchListener(this::onSurfaceTouch);
            stage.addView(videoView, new FrameLayout.LayoutParams(size[0], size[1], Gravity.CENTER));
            cm.addLog("video output: " + (texture ? "TextureView" : crop == VideoDecoder.CROP_STREAM ? "SurfaceView, stream crop"
                    : crop == VideoDecoder.CROP_SCALE ? "SurfaceView, scaling-mode crop" : "SurfaceView")
                    + " " + size[0] + "x" + size[1] + " in " + w + "x" + h);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoView.getLayoutParams();
        if (lp.width != size[0] || lp.height != size[1]) {
            lp.width = size[0];
            lp.height = size[1];
            videoView.setLayoutParams(lp);
        }
        if (texture) {
            // The frame is stretched over the view; enlarge it about the centre until only the content is inside.
            Matrix m = new Matrix();
            m.setScale(c.videoWidth / (float) VideoGeometry.contentWidth(c), c.videoHeight / (float) VideoGeometry.contentHeight(c),
                    size[0] / 2f, size[1] / 2f);
            ((TextureView) videoView).setTransform(m);
        }
    }

    // ---- surface -------------------------------------------------------------------------------

    private SurfaceView surfaceView() {
        SurfaceView v = new SurfaceView(this);
        v.getHolder().addCallback(new SurfaceHolder.Callback() {
            @Override
            public void surfaceCreated(SurfaceHolder holder) {
            }

            @Override
            public void surfaceChanged(SurfaceHolder holder, int format, int width, int height) {
                show(holder.getSurface());
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                hide(holder.getSurface());
            }
        });
        return v;
    }

    private TextureView textureView() {
        TextureView v = new TextureView(this);
        v.setSurfaceTextureListener(new TextureView.SurfaceTextureListener() {
            private Surface surface;

            @Override
            public void onSurfaceTextureAvailable(SurfaceTexture st, int width, int height) {
                surface = new Surface(st);
                show(surface);
            }

            @Override
            public void onSurfaceTextureSizeChanged(SurfaceTexture st, int width, int height) {
            }

            @Override
            public boolean onSurfaceTextureDestroyed(SurfaceTexture st) {
                hide(surface); // stops the decoder before its output goes away
                if (surface != null) surface.release();
                return true;
            }

            @Override
            public void onSurfaceTextureUpdated(SurfaceTexture st) {
            }
        });
        return v;
    }

    private void show(Surface s) {
        shown = s;
        if (started) cm.setSurface(s, decoderCrop);
    }

    /** A replaced view reports late; only the surface in use may be withdrawn. */
    private void hide(Surface s) {
        if (shown != s) return;
        shown = null;
        cm.setSurface(null, VideoDecoder.CROP_NONE);
    }

    // ---- input ---------------------------------------------------------------------------------

    /** Events arrive relative to the SurfaceView, which shows exactly the phone's content area. */
    private boolean onSurfaceTouch(View v, MotionEvent e) {
        Session s = cm.session();
        if (s == null) return false;
        int action = e.getActionMasked();
        if (action == MotionEvent.ACTION_DOWN) gestureSession = s;
        if (gestureSession != s) return true;
        if (gestures) {
            float density = getResources().getDisplayMetrics().density;
            int result = edge.event(action, e.getPointerCount(), e.getX() / density, e.getY() / density,
                    (e.getPointerCount() > 1 ? e.getX(1) : 0) / density, v.getWidth() / density, e.getEventTime());
            if (result != EdgeGesture.PASS) {
                if (result == EdgeGesture.CAPTURE) {
                    VideoGeometry.toContent(s.config(), v.getWidth(), v.getHeight(), e.getX(), e.getY(), point);
                    cm.touch(MotionEvent.ACTION_CANCEL, point[0], point[1], e.getPointerId(0));
                } else if (result == EdgeGesture.LEFT || result == EdgeGesture.RIGHT) {
                    boolean left = result == EdgeGesture.LEFT;
                    int choice = cm.prefs().raw().getInt(left ? Prefs.LEFT_SWIPE : Prefs.RIGHT_SWIPE, left ? 0 : 1);
                    ui.post(() -> { if (started && cm.session() == s) runShortcut(choice); });
                }
                if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) gestureSession = null;
                return true;
            }
        }
        if (action == MotionEvent.ACTION_UP || action == MotionEvent.ACTION_CANCEL) gestureSession = null;
        // Android and the projection protocol use the same masked action and pointer index.
        if (action > Wire.TOUCH_POINTER_UP || action == MotionEvent.ACTION_OUTSIDE) return true;
        int count = e.getPointerCount();
        if (count == 1) {
            VideoGeometry.toContent(s.config(), v.getWidth(), v.getHeight(), e.getX(), e.getY(), point);
            cm.touch(action, point[0], point[1], e.getPointerId(0));
        } else {
            int[] contacts = new int[count * 3];
            for (int i = 0; i < count; i++) {
                VideoGeometry.toContent(s.config(), v.getWidth(), v.getHeight(), e.getX(i), e.getY(i), point);
                contacts[i * 3] = e.getPointerId(i);
                contacts[i * 3 + 1] = point[0];
                contacts[i * 3 + 2] = point[1];
            }
            cm.touchMany(action, e.getActionIndex(), contacts);
        }
        return true;
    }

    static boolean supportsPip(android.content.Context c) {
        return Build.VERSION.SDK_INT >= 26 && c.getPackageManager().hasSystemFeature("android.software.picture_in_picture");
    }

    private void showPip() {
        if (Build.VERSION.SDK_INT >= 26 && supportsPip(this) && !small && cm.isConnected()) {
            float ratio = DisplayOptions.pipRatio(stage.getWidth(), stage.getHeight());
            try {
                enteringPip = true;
                if (enterPictureInPictureMode(new android.app.PictureInPictureParams.Builder()
                        .setAspectRatio(new android.util.Rational(Math.round(ratio * 1000), 1000)).build())) return;
            } catch (RuntimeException unavailable) { cm.addLog("PiP unavailable"); }
            enteringPip = false;
        }
        Toast.makeText(this, R.string.pip_error, Toast.LENGTH_SHORT).show();
    }

    @Override public void onPictureInPictureModeChanged(boolean active, Configuration newConfig) {
        if (Build.VERSION.SDK_INT >= 26) super.onPictureInPictureModeChanged(active, newConfig);
        small = active;
        enteringPip = false;
        if (!active) Insets.systemBars(getWindow(), bars == null ? cm.prefs().systemBars() : bars);
        if (started) updateStatus();
    }

    @Override protected void onUserLeaveHint() {
        super.onUserLeaveHint();
        if (resumed && !systemPip && !small && !isFinishing() && cm.phase() == ConnectionManager.Phase.PROJECTING
                && cm.prefs().raw().getBoolean(Prefs.AUTO_PIP, false) && supportsPip(this)) showPip();
    }

    private boolean dimmed() {
        return dimOverride != null ? dimOverride : cm.prefs().raw().getBoolean(Prefs.DIM, false) && cm.isNight();
    }

    private void updateBrightness() {
        float target = !small && dimmed() ? .12f : WindowManager.LayoutParams.BRIGHTNESS_OVERRIDE_NONE;
        WindowManager.LayoutParams params = getWindow().getAttributes();
        if (params.screenBrightness == target) return;
        params.screenBrightness = target;
        getWindow().setAttributes(params);
    }

    static final int[] SHORTCUTS = {R.string.quick_title, R.string.mixer, R.string.dim_screen,
            R.string.toggle_full, R.string.quick_stats, R.string.pip_label};

    private void runShortcut(int choice) {
        switch (choice) {
            case 1: openMixer(); break;
            case 2: dimOverride = !dimmed(); updateBrightness(); break;
            case 3:
                String previous = bars == null ? cm.prefs().systemBars() : bars;
                bars = "full".equals(previous) || "notch".equals(previous) ? "normal" : "notch";
                Insets.systemBars(getWindow(), bars);
                break;
            case 4: cm.prefs().put(Prefs.OVERLAY, !cm.prefs().overlay()); updateStatus(); break;
            case 5: showPip(); break;
            default: quickSettings();
        }
    }

    private void quickSettings() {
        if (small || !cm.isConnected() || (quick != null && quick.isShowing())) return;
        java.util.ArrayList<String> labels = new java.util.ArrayList<>();
        java.util.ArrayList<Runnable> actions = new java.util.ArrayList<>();
        for (int i = 1; i < SHORTCUTS.length; i++) {
            if (i == 5 && !supportsPip(this)) continue;
            int option = i;
            labels.add(getString(i == 2 && dimmed() ? R.string.restore_screen : SHORTCUTS[i]));
            actions.add(() -> runShortcut(option));
        }
        labels.add(getString(R.string.switch_phone));
        actions.add(() -> PhonePicker.show(this, true));
        labels.add(getString(R.string.to_dashboard));
        actions.add(this::finish);
        labels.add(getString(R.string.disconnect_aa));
        actions.add(() -> { cm.stop(); finish(); });
        quick = Dialogs.builder(this, R.string.quick_title).setItems(labels.toArray(new String[0]),
                (dialog, i) -> actions.get(i).run()).show();
    }

    private void openMixer() {
        if (mixer != null && mixer.isShowing()) return;
        mixer = new MixerDialog(this);
        mixer.setOnKeyListener((dialog, key, event) -> {
            int id = Controls.identity(key, event.getScanCode());
            if (id == 0 || cm.prefs().mapping(id) != Controls.MIXER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) dialog.dismiss();
            return true;
        });
        mixer.show();
    }

    private boolean acceptsInput() {
        Session s = cm.session();
        return cm.phase() == ConnectionManager.Phase.PROJECTING && s != null && !s.isClosed() && s.input.isBound();
    }

    private void updateTrackButtons() {
        boolean enabled = resumed && cm.phase() == ConnectionManager.Phase.PROJECTING
                && cm.prefs().mediaKeys() && cm.prefs().adayoKeys();
        if (!enabled) {
            if (adayo != null) adayo.close();
            adayo = null;
        } else if (adayo == null) {
            adayo = new AdayoKeys(this, new AdayoKeys.Listener() {
                @Override public void onTrack(int code) {
                    if (!resumed || small || !hasWindowFocus() || !acceptsInput()
                            || !cm.prefs().mediaKeys() || !cm.prefs().adayoKeys()) return;
                    // A mapped Android key (including Ignore) takes precedence over its radio echo.
                    int key = code == Wire.BTN_NEXT ? KeyEvent.KEYCODE_MEDIA_NEXT : KeyEvent.KEYCODE_MEDIA_PREVIOUS;
                    if (cm.prefs().mapping(key) == 0) cm.click(code, true);
                }

                @Override public void onStatus(boolean available) {
                    cm.addLog(available ? "ADAYO track buttons connected" : "ADAYO track buttons unavailable");
                }
            });
        }
    }

    @Override public boolean dispatchGenericMotionEvent(MotionEvent event) {
        if (event.getActionMasked() == MotionEvent.ACTION_SCROLL && acceptsInput() && cm.prefs().rotary()) {
            float distance = Build.VERSION.SDK_INT >= 26 ? event.getAxisValue(MotionEvent.AXIS_SCROLL) : 0;
            if (distance == 0) distance = -event.getAxisValue(MotionEvent.AXIS_VSCROLL);
            if (distance == 0) distance = event.getAxisValue(MotionEvent.AXIS_HSCROLL);
            if (distance != 0) {
                cm.scroll(wheel.steps(distance, cm.prefs().reverseWheel()));
                return true;
            }
        }
        return super.dispatchGenericMotionEvent(event);
    }

    @Override public boolean dispatchKeyEvent(KeyEvent event) {
        int key = event.getKeyCode();
        int id = Controls.identity(key, event.getScanCode());
        if (id != 0 && acceptsInput()) {
            int action = Controls.action(key, cm.prefs().mapping(id), cm.prefs().mediaKeys(), cm.prefs().rotary());
            if (action != 0) {
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) {
                    if (action == Controls.PREVIOUS_ITEM) cm.scroll(-1);
                    else if (action == Controls.NEXT_ITEM) cm.scroll(1);
                    else if (action == Controls.MIXER) openMixer();
                    else if (action > 0) cm.click(action);
                }
                return true;
            }
        }
        return super.dispatchKeyEvent(event);
    }

    @Override
    @SuppressLint("GestureBackNavigation") // head units have a hardware Back key; predictive back is API 33+
    public boolean onKeyDown(int keyCode, KeyEvent event) {
        if (keyCode == KeyEvent.KEYCODE_BACK) {
            if (event.getRepeatCount() == 0) onBack();
            return true;
        }
        return super.onKeyDown(keyCode, event);
    }

    /** Back key or gesture: either goes to the phone, or disconnects and returns to the launcher (Settings › Input). */
    private void onBack() {
        if ("phone".equals(cm.prefs().backKey()) && cm.isConnected()) {
            cm.click(Wire.BTN_BACK);
            return;
        }
        cm.stop(); // Android Auto's own Exit entry leaves this screen but keeps the session; Back ends it
        finish();
    }

    // ---- state -----------------------------------------------------------------------------------

    @Override
    public void onConnectionChanged(ConnectionManager m) {
        updateTrackButtons();
        if (m.phase() != ConnectionManager.Phase.PROJECTING) {
            if (mixer != null) mixer.dismiss();
            wheel = new Controls.Wheel();
            gestureSession = null;
        }
        if (m.phase() == ConnectionManager.Phase.IDLE) {
            finish();
            return;
        }
        // ERROR included: the reason stays on screen until the user closes it (a toast was too short to read).
        if (m.isConnected() && !askedForMic && m.prefs().mic() && !Perms.hasMic(this)) {
            askedForMic = true;
            Perms.requestMic(this);
        }
        layoutVideo(); // the session's margins are final once it exists
        updateStatus();
    }

    private boolean usbVideoStatus(ConnectionManager.Phase phase, VideoDecoder decoder) {
        if (decoder != usbDecoder) {
            usbVideo.reset();
            usbDecoder = decoder;
            usbHelp = false;
        }
        Session session = cm.session();
        boolean visible = started && resumed && phase == ConnectionManager.Phase.PROJECTING
                && session != null && decoder != null;
        boolean surfaceReady = shown != null && shown.isValid();
        boolean hasInput = session != null && session.video.bytesReceived > 0;
        UsbVideoStartup.Action action = usbVideo.tick(Session.monotonicMs(), visible, surfaceReady,
                decoder != null && decoder.hasPicture(), hasInput || (decoder != null && decoder.error() != null));
        if (action == UsbVideoStartup.Action.REQUEST || action == UsbVideoStartup.Action.RESTART_DECODER) {
            cm.retryUsbVideo(action == UsbVideoStartup.Action.RESTART_DECODER);
        }
        if (action != UsbVideoStartup.Action.HELP) {
            usbHelp = false;
            return false;
        }
        if (!usbHelp) {
            usbHelp = true;
            cm.addLog("USB video: no picture · surface=" + surfaceReady + " · " + decoder.stats()
                    + (decoder.error() == null ? "" : " · " + decoder.error()));
        }
        int help = !surfaceReady ? R.string.usb_video_no_surface : hasInput || decoder.error() != null
                ? R.string.usb_video_no_output : R.string.usb_video_no_data;
        showConnectionHelp(true, R.string.usb_video_missing, getString(help), R.string.usb_video_retry, true);
        return true;
    }

    private boolean wirelessStatus(ConnectionManager.Phase phase) {
        if (cm.isUsb() || cm.isSelfMode()) return false;
        int title;
        String help;
        switch (phase) {
            case ERROR:
                title = R.string.status_error;
                help = cm.detail();
                break;
            case WIRELESS_WAITING:
                title = R.string.wireless_waiting;
                help = getString(R.string.setup_waiting_help);
                break;
            case HOTSPOT:
                title = R.string.phase_hotspot;
                help = null;
                break;
            case CONNECTING:
                title = R.string.status_connecting;
                help = cm.detail();
                break;
            default:
                return false;
        }
        boolean waiting = phase == ConnectionManager.Phase.WIRELESS_WAITING;
        int label = waiting ? R.string.setup_pair : cm.isWireless() ? R.string.setup_fallback : R.string.setup_retry;
        showConnectionHelp(false, title, help, label, phase == ConnectionManager.Phase.ERROR || waiting);
        return true;
    }

    private void showConnectionHelp(boolean usb, int title, String help, int actionLabel, boolean actions) {
        ((IconView) findViewById(R.id.connection_icon)).setIcon(usb ? IconView.USB : IconView.WIFI);
        ((TextView) findViewById(R.id.wireless_state)).setText(title);
        TextView detail = (TextView) findViewById(R.id.wireless_help);
        detail.setText(help);
        detail.setVisibility(help == null ? View.GONE : View.VISIBLE);
        TextView action = (TextView) findViewById(R.id.wireless_action);
        action.setText(actionLabel);
        TextView secondary = (TextView) findViewById(R.id.fix_wireless);
        secondary.setText(usb ? R.string.cat_diagnostics : R.string.setup_wireless);
        action.setVisibility(actions ? View.VISIBLE : View.GONE);
        secondary.setVisibility(actions ? View.VISIBLE : View.GONE);
    }

    @SuppressWarnings("deprecation") // WifiInfo on old radios
    private void updateMeter(boolean visible, VideoDecoder decoder) {
        TextView view = (TextView) findViewById(R.id.stats_overlay);
        Session session = cm.session();
        if (!visible || !cm.prefs().overlay() || session == null || decoder == null) {
            view.setVisibility(View.GONE);
            measured = null;
            return;
        }
        if (measured != session.stats) {
            measured = session.stats;
            meter = new StreamStats.Meter();
            nextSignal = 0;
        }
        long now = Session.monotonicMs();
        String line = meter.sample(now, decoder.framesRendered, measured.bytes());
        if (line.isEmpty()) return;
        if (now >= nextSignal) {
            nextSignal = now + 3000;
            signal = session.config().wifi && !cm.isWireless()
                    ? me.ri3d.openauto.wireless.LinkInfo.station(this).toString() : "";
            long cpu = android.os.Process.getElapsedCpuTime();
            if (cpuAt > 0 && now > cpuAt) signal += "  CPU " + (cpu - lastCpu) * 100 / (now - cpuAt) + "%";
            cpuAt = now;
            lastCpu = cpu;
        }
        line += "\n" + (session.config().hevc ? "HEVC" : "AVC") + "  "
                + Math.max(0, System.currentTimeMillis() - decoder.lastFrameAtMs) + " ms  Q " + decoder.backlog()
                + "  ↻ " + decoder.restarts;
        if (measured.audio.lastMs != 0 && now - measured.audio.lastMs < 1200) {
            line += "\nAudio " + cm.media().mediaAudio.bufferedMs + " ms  ↻ " + cm.media().mediaAudio.refills;
        }
        view.setText(line.concat(signal));
        view.setVisibility(View.VISIBLE);
    }

    private void updateStatus() {
        ui.removeCallbacks(statsTick);
        if (resumed) cm.updateGps(true);
        ConnectionManager.Phase p = cm.phase();
        VideoDecoder dec = cm.media() == null ? null : cm.media().video;
        boolean videoFlowing = dec != null && (cm.isUsb() ? dec.hasPicture()
                : dec.framesRendered > 0 && System.currentTimeMillis() - dec.lastFrameAtMs < 2000);
        boolean panel = cm.isUsb() ? usbVideoStatus(p, dec) : !videoFlowing && wirelessStatus(p);
        updateBrightness();
        findViewById(R.id.quick_button).setVisibility(!panel && !small && p == ConnectionManager.Phase.PROJECTING
                && cm.prefs().raw().getBoolean(Prefs.QUICK, false) ? View.VISIBLE : View.GONE);
        boolean picture = dec != null && dec.hasPicture() && !panel && !small && p == ConnectionManager.Phase.PROJECTING;
        updateMeter(picture, dec);
        findViewById(R.id.close).setVisibility(videoFlowing ? View.GONE : View.VISIBLE);
        mixerButton.setVisibility(picture && showMixerButton ? View.VISIBLE : View.GONE);
        findViewById(R.id.wireless_progress).setVisibility(panel ? View.VISIBLE : View.GONE);
        if (videoFlowing || panel) {
            status.setVisibility(View.GONE);
        } else {
            status.setVisibility(View.VISIBLE);
            String text;
            switch (p) {
                case USB_PERMISSION: text = getString(R.string.wired_permission); break;
                case USB_SWITCHING: text = getString(R.string.phase_switching); break;
                case HOTSPOT: text = getString(R.string.phase_hotspot); break;
                case WIRELESS_WAITING: text = getString(R.string.phase_wireless_waiting) + (cm.detail() == null ? "" : " (" + cm.detail() + ")"); break;
                case CONNECTING: text = getString(R.string.status_connecting) + (cm.detail() == null ? "" : " " + cm.detail()); break;
                case VERSION: text = getString(R.string.phase_version); break;
                case HANDSHAKE: text = getString(R.string.phase_handshake); break;
                case DISCOVERY: text = getString(R.string.phase_discovery); break;
                case READY: text = getString(R.string.phase_ready, cm.detail() == null ? "" : cm.detail()); break;
                case RECONNECTING: text = getString(R.string.phase_reconnecting, cm.detail() == null ? "" : cm.detail()); break;
                case ERROR: text = getString(R.string.connection_failed, cm.detail() == null ? "" : cm.detail()); break;
                case PROJECTING:
                    if (cm.isUsb() && usbVideo.retrying()) text = getString(R.string.usb_video_retrying);
                    else text = dec != null && dec.error() != null ? getString(R.string.phase_decoder_error, dec.error())
                            : getString(R.string.phase_waiting_video);
                    break;
                default: text = p.toString();
            }
            status.setText(text);
        }
        ui.postDelayed(statsTick, 500);
    }

    public static void open(Activity from) {
        from.startActivity(new Intent(from, ProjectionActivity.class));
    }
}
