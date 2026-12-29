package me.ri3d.openauto;

import android.annotation.SuppressLint;
import android.app.Activity;
import android.app.Dialog;
import android.content.Intent;
import android.content.res.Configuration;
import android.graphics.Matrix;
import android.graphics.SurfaceTexture;
import android.graphics.drawable.GradientDrawable;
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
import me.ri3d.openauto.input.RadioKeys;
import me.ri3d.openauto.settings.DisplayOptions;
import me.ri3d.openauto.settings.Prefs;
import me.ri3d.openauto.ui.Dialogs;
import me.ri3d.openauto.ui.ScenePage;
import me.ri3d.openauto.ui.Skin;
import me.ri3d.openauto.ui.VideoLayer;
import me.ri3d.openauto.media.VideoDecoder;
import me.ri3d.openauto.media.UsbVideoStartup;
import me.ri3d.openauto.ui.IconView;
import me.ri3d.openauto.settings.MixerDialog;
import me.ri3d.openauto.ui.BackGesture;
import me.ri3d.openauto.ui.Insets;

/**
 * Full-screen stage for the phone's video, behind a landscape page while there is no picture. The video
 * keeps its aspect ratio: the phone is told to render a content area shaped like this stage
 * (video margins), and the video view shows exactly that area. Touch is converted to content
 * coordinates. The optional performance overlay leaves touch handling to the projection.
 */
public class ProjectionActivity extends LocalizedActivity implements ConnectionManager.Listener {
    private ConnectionManager cm;
    private FrameLayout stage;
    private View videoView;      // SurfaceView, or TextureView when this app crops the margins itself
    private VideoLayer layer;    // inside the SurfaceView on Android 10+: the system crops the margins
    private boolean layered, noLayer;
    private Surface shown;       // the video view's surface while it exists
    private int decoderCrop;     // VideoDecoder.CROP_*: how the decoder removes the margins for a SurfaceView
    private boolean started;
    private boolean resumed;
    private ScenePage page;
    private boolean askedForMic;
    private final Handler ui = new Handler();
    private final UsbVideoStartup usbVideo = new UsbVideoStartup();
    private VideoDecoder usbDecoder;
    private boolean usbHelp;
    private int noPicture; // advice while usbHelp is set
    private final Runnable statsTick = this::updateStatus;
    private StreamStats measured;
    private StreamStats.Meter meter;
    private long nextSignal, lastCpu, cpuAt;
    private String signal = "", cpu = "";
    private final int[] point = new int[2];
    private Controls.Wheel wheel = new Controls.Wheel();
    private AdayoKeys adayo;
    private RadioKeys radioKeys;
    private Session gestureSession;
    private Dialog mixer;
    private View mixerButton;
    private boolean showMixerButton, gestures, small, enteringPip, systemPip;
    private Boolean dimOverride;
    private final EdgeGesture edge = new EdgeGesture();
    private QuickSheet quick;
    private String bars;

    @Override
    protected void onCreate(Bundle savedInstanceState) {
        super.onCreate(savedInstanceState);
        cm = ConnectionManager.get(this);
        if (cm.prefs().keepScreenOn()) getWindow().addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON);
        setContentView(R.layout.activity_projection);
        Insets.systemBars(getWindow());
        Insets.fit(findViewById(R.id.projection)); // keeps video and controls clear of visible bars and, by default, a camera cutout
        page = (ScenePage) findViewById(R.id.page);
        Insets.fit(page);
        stage = (FrameLayout) findViewById(R.id.stage);
        mixerButton = findViewById(R.id.mixer_button);
        mixerButton.setOnClickListener(v -> openMixer());
        mixerButton.setOnLongClickListener(v -> { quickSettings(); return true; });
        stage.addOnLayoutChangeListener((v, l, t, r, b, ol, ot, or, ob) -> {
            if (r - l != or - ol || b - t != ob - ot) ui.post(this::onStageSized); // adds a view: not during layout
        });
        // The arrow comes from another font. Its height must not push the values below their names.
        if (Build.VERSION.SDK_INT >= 28) ((TextView) findViewById(R.id.stats_values)).setFallbackLineSpacing(false);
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
        boolean left = "left".equals(edge);
        FrameLayout.LayoutParams button = (FrameLayout.LayoutParams) mixerButton.getLayoutParams();
        button.gravity = Gravity.CENTER_VERTICAL | (left ? Gravity.LEFT : Gravity.RIGHT);
        mixerButton.setLayoutParams(button);
        float round = getResources().getDimension(R.dimen.scene_option_radius);
        GradientDrawable tab = new GradientDrawable();
        tab.setColor(getResources().getColor(R.color.glass));
        tab.setCornerRadii(left ? new float[]{0, 0, round, round, round, round, 0, 0}
                : new float[]{round, round, 0, 0, 0, 0, round, round});
        mixerButton.setBackground(tab);
        FrameLayout corner = (FrameLayout) findViewById(R.id.quick_corner);
        corner.removeAllViews(); // the handle has the user's colour
        View handle = Dialogs.handle(this, IconView.SLIDERS, R.string.quick_title, v -> quickSettings());
        corner.addView(handle, handle.getLayoutParams().width, handle.getLayoutParams().height);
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
        // Android 4.2 head unit managed only 16 fps that way, and frames that arrive close together get
        // lost. Neither Direct variant is honoured everywhere (see VideoDecoder), so "Auto" takes Direct
        // only where it matters and is likely to work: old Android with a hardware decoder. Android 10+
        // has a way that is both fast and exact, a VideoLayer.
        boolean plain = !cropped && size[0] == w && size[1] == h;
        String output = cm.prefs().videoOut();
        layered = Build.VERSION.SDK_INT >= 29 && "auto".equals(output) && !noLayer;
        if (layered) output = "layer";
        else if ("auto".equals(output)) {
            boolean oldWithHardwareDecoder = Build.VERSION.SDK_INT < 21 && !"sw".equals(cm.prefs().decoder())
                    && Decoders.hasHardware();
            output = oldWithHardwareDecoder ? "direct" : "gpu";
        }
        boolean texture = !plain && "gpu".equals(output) && stage.isHardwareAccelerated();
        int crop = !cropped || texture || layered ? VideoDecoder.CROP_NONE : "stream".equals(output) ? VideoDecoder.CROP_STREAM : VideoDecoder.CROP_SCALE;
        if (crop != decoderCrop) {
            decoderCrop = crop;
            if (shown != null && started) cm.setSurface(shown, crop);
        }
        if (!layered) dropLayer(); // another output was chosen, or the system refused the layer
        if (videoView == null || texture != (videoView instanceof TextureView)) {
            dropLayer();
            stage.removeAllViews(); // the old view reports its surface as destroyed
            videoView = texture ? textureView() : surfaceView();
            videoView.setOnTouchListener(this::onSurfaceTouch);
            stage.addView(videoView, new FrameLayout.LayoutParams(size[0], size[1], Gravity.CENTER));
            cm.addLog("video output: " + (texture ? "TextureView" : crop == VideoDecoder.CROP_STREAM ? "SurfaceView, stream crop"
                    : crop == VideoDecoder.CROP_SCALE ? "SurfaceView, scaling-mode crop" : layered ? "SurfaceView, own layer" : "SurfaceView")
                    + " " + size[0] + "x" + size[1] + " in " + w + "x" + h);
        }
        FrameLayout.LayoutParams lp = (FrameLayout.LayoutParams) videoView.getLayoutParams();
        if (lp.width != size[0] || lp.height != size[1]) {
            lp.width = size[0];
            lp.height = size[1];
            videoView.setLayoutParams(lp);
        }
        if (layered) placeLayer();
        else if (!texture && shown == null) {
            Surface plainSurface = ((SurfaceView) videoView).getHolder().getSurface();
            if (plainSurface.isValid()) show(plainSurface); // the layer was in its place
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
                if (v != videoView) return;
                if (layered) placeLayer(); else show(holder.getSurface());
            }

            @Override
            public void surfaceDestroyed(SurfaceHolder holder) {
                if (v == videoView) dropLayer();
                hide(holder.getSurface());
            }
        });
        return v;
    }

    /** Follows the size of the view and the video; a video of another size needs a new layer. */
    private void placeLayer() {
        SurfaceView v = (SurfaceView) videoView;
        if (Build.VERSION.SDK_INT < 29 || v.getWidth() == 0 || !v.getHolder().getSurface().isValid()) return; // surfaceChanged follows
        Session s = cm.session();
        Session.Config c = s != null ? s.config() : cm.previewConfig();
        if (layer != null && (layer.videoWidth != c.videoWidth || layer.videoHeight != c.videoHeight)) dropLayer();
        try {
            VideoLayer current = layer != null ? layer : new VideoLayer(v, c.videoWidth, c.videoHeight);
            current.place(c.marginWidth, c.marginHeight, v.getWidth(), v.getHeight());
            if (layer == null) {
                layer = current;
                show(current.surface);
            }
        } catch (RuntimeException e) {
            cm.addLog("video layer unavailable: " + e);
            noLayer = true;
            dropLayer();
            ui.post(this::layoutVideo);
        }
    }

    private void dropLayer() {
        if (layer == null || Build.VERSION.SDK_INT < 29) return;
        VideoLayer old = layer;
        layer = null;
        hide(old.surface); // stops the decoder before its output goes away
        old.release();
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

    boolean barsHidden() {
        String mode = bars == null ? cm.prefs().systemBars() : bars;
        return "full".equals(mode) || "notch".equals(mode);
    }

    boolean dimmed() {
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

    static final int MIXER = 1, DIM = 2, FULL = 3, STATS = 4, PIP = 5; // positions in SHORTCUTS, saved in the settings

    void runShortcut(int choice) {
        switch (choice) {
            case MIXER: openMixer(); break;
            case DIM: dimOverride = !dimmed(); updateBrightness(); break;
            case FULL:
                bars = barsHidden() ? "normal" : "notch";
                Insets.systemBars(getWindow(), bars);
                break;
            case STATS: cm.prefs().put(Prefs.OVERLAY, !cm.prefs().overlay()); updateStatus(); break;
            case PIP: showPip(); break;
            default: quickSettings();
        }
    }

    private void quickSettings() {
        if (small || !cm.isConnected() || (quick != null && quick.isShowing())) return;
        quick = new QuickSheet(this);
        quick.show();
    }

    private void openMixer() {
        if (mixer != null && mixer.isShowing()) return;
        mixer = new MixerDialog(this).show();
        mixer.setOnKeyListener((dialog, key, event) -> {
            int id = Controls.identity(key, event.getScanCode());
            if (id == 0 || cm.prefs().mapping(id) != Controls.MIXER) return false;
            if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) dialog.dismiss();
            return true;
        });
    }

    private boolean acceptsInput() {
        Session s = cm.session();
        return cm.phase() == ConnectionManager.Phase.PROJECTING && s != null && !s.isClosed() && s.input.isBound();
    }

    private void updateTrackButtons() {
        boolean projecting = resumed && cm.phase() == ConnectionManager.Phase.PROJECTING;
        if (!projecting || cm.prefs().radioKeys().isEmpty()) {
            if (radioKeys != null) radioKeys.close();
            radioKeys = null;
        } else if (radioKeys == null) radioKeys = new RadioKeys(this, this::onRadioKey);
        boolean enabled = projecting && cm.prefs().mediaKeys() && cm.prefs().adayoKeys();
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

    private void onRadioKey(String id) {
        int action = cm.prefs().radioKey(id);
        if (action == Controls.MIXER && mixer != null && mixer.isShowing()) mixer.dismiss();
        else if (resumed && !small && hasWindowFocus() && acceptsInput()) perform(action, true);
    }

    private void perform(int action, boolean fromRadio) {
        if (action == Controls.PREVIOUS_ITEM) cm.scroll(-1);
        else if (action == Controls.NEXT_ITEM) cm.scroll(1);
        else if (action == Controls.MIXER) openMixer();
        else if (action > 0) cm.click(action, fromRadio);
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
                if (event.getAction() == KeyEvent.ACTION_DOWN && event.getRepeatCount() == 0) perform(action, false);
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
        // The phone sends nothing: 0. Otherwise the radio is at fault and has its own advice.
        noPicture = !surfaceReady ? R.string.usb_video_no_surface : hasInput || decoder.error() != null
                ? R.string.usb_video_no_output : 0;
        return true;
    }

    // ---- pages while there is no picture -----------------------------------------------------------

    private static final int[] USB_STAGES = {R.string.link_usb_access, R.string.link_usb_switch, R.string.link_secure, R.string.link_video};
    private static final int[] HOTSPOT_STAGES = {R.string.link_hotspot, R.string.link_bluetooth, R.string.link_move, R.string.link_video};
    private static final int[] WIFI_STAGES = {R.string.link_reach, R.string.link_secure, R.string.link_features, R.string.link_video};
    private static final int[] SELF_STAGES = {R.string.link_reach_self, R.string.link_secure, R.string.link_features, R.string.link_video};

    private int stage(ConnectionManager.Phase phase) {
        switch (phase) {
            case USB_PERMISSION: case HOTSPOT: case RECONNECTING: return 0;
            case USB_SWITCHING: case WIRELESS_WAITING: return 1;
            case CONNECTING: return cm.isUsb() || cm.isWireless() ? 2 : 0;
            case VERSION: case HANDSHAKE: return cm.isUsb() || cm.isWireless() ? 2 : 1;
            case DISCOVERY: return 2;
            default: return 3;
        }
    }

    private void showPage(ConnectionManager.Phase phase, VideoDecoder decoder) {
        if (page.getVisibility() != View.VISIBLE) {
            page.setSkin(Skin.current(this));
            page.forget();
            page.setVisibility(View.VISIBLE);
        }
        if (phase == ConnectionManager.Phase.ERROR) failed();
        else if (usbHelp) noPicture();
        else connecting(phase, decoder);
    }

    private void connecting(ConnectionManager.Phase phase, VideoDecoder decoder) {
        int stage = stage(phase);
        boolean again = cm.isReconnecting(), waiting = cm.isWireless() && stage < 2;
        String below = null;
        int hint = R.string.link_hint;
        if (again) {
            below = getString(cm.isUsb() ? R.string.link_cable_dropped : R.string.link_dropped);
            hint = R.string.link_hint_drop;
        } else if (waiting) {
            below = getString(R.string.link_both_on);
            hint = R.string.link_hint_wait;
        } else if (cm.isUsb() && stage == 0) hint = R.string.link_hint_usb;
        else if (cm.isSelfMode()) hint = R.string.link_hint_self;
        else if (cm.isUsb() && usbVideo.retrying()) hint = R.string.link_hint_picture;
        String progress = decoder != null && decoder.error() != null
                ? getString(R.string.phase_decoder_error, decoder.error()) : getString(hint);
        page.hero(getString(again ? R.string.link_reconnecting : waiting ? R.string.link_waiting : R.string.link_to),
                cm.phoneTitle(this), below);
        page.rise(30 + 30 * stage);
        if (!page.begin("link", stage, waiting, progress)) return;
        page.header(null, null);
        page.progress(stage, 4, progress);
        int[] names = cm.isUsb() ? USB_STAGES : cm.isWireless() ? HOTSPOT_STAGES : cm.isSelfMode() ? SELF_STAGES : WIFI_STAGES;
        CharSequence[] stages = new CharSequence[names.length];
        for (int i = 0; i < stages.length; i++) stages[i] = getString(names[i]);
        page.stages(stage, stages);
        page.space();
        if (waiting) page.option(IconView.BLUETOOTH, getString(R.string.link_pair), getString(R.string.link_pair_note),
                v -> BluetoothScreen.SETTINGS.open(this));
        page.small(R.string.cancel, v -> disconnect());
    }

    private void failed() {
        String detail = cm.detail();
        boolean brief = detail == null || detail.length() <= 60;
        page.hero(getString(R.string.link_failed), cm.phoneTitle(this), brief ? detail : null);
        page.rise(ScenePage.LOW);
        if (!page.begin("failed", detail, cm.isUsb(), cm.isWireless())) return;
        page.header(null, null);
        page.main(IconView.RETRY, getString(R.string.link_retry), null, v -> {
            if (cm.isUsb()) cm.connectUsb(null);
            else if (cm.isWireless()) cm.startWireless();
            else cm.retryManual();
        });
        page.heading(getString(cm.isSelfMode() ? R.string.link_check_self : R.string.link_check));
        if (!brief) page.text(detail);
        if (cm.isUsb()) {
            if (brief) page.steps(0, getString(R.string.link_check_unlocked), getString(R.string.link_check_cable), getString(R.string.link_check_plug));
        } else if (cm.isSelfMode()) {
            page.steps(0, getString(R.string.link_check_server));
        } else if (!cm.isWireless()) {
            page.steps(0, getString(R.string.link_check_wifi), getString(R.string.link_check_server));
        }
        page.space();
        if (cm.isUsb()) {
            page.option(IconView.WIFI, getString(R.string.link_use_wifi), getString(R.string.link_use_wifi_note), v -> setup(SetupActivity.Page.WIRELESS));
        } else if (cm.isSelfMode()) {
            Intent app = SelfMode.openAndroidAuto(this);
            if (app != null) page.option(IconView.ARROW_UP_RIGHT, getString(R.string.self_open_aa), null, v -> startActivity(app));
        } else if (cm.isWireless()) {
            page.option(IconView.BLUETOOTH, getString(R.string.link_pair_help), getString(R.string.link_pair_help_note), v -> setup(SetupActivity.Page.AUTOMATIC));
            page.option(IconView.PEN, getString(R.string.link_type_address), getString(R.string.link_type_address_note), v -> setup(SetupActivity.Page.MANUAL));
        } else {
            page.option(IconView.PEN, getString(R.string.link_address), cm.prefs().manualIp(), v -> setup(SetupActivity.Page.MANUAL));
            page.option(IconView.USB, getString(R.string.link_use_cable), getString(R.string.home_cable_note), v -> setup(SetupActivity.Page.WIRED));
        }
        page.small(R.string.back, v -> disconnect());
    }

    /** Only USB gives up waiting. Over Wi-Fi a phone without a picture ends the connection by itself. */
    private void noPicture() {
        page.hero(getString(R.string.link_no_picture), cm.phoneTitle(this), null);
        page.rise(90);
        if (!page.begin("no picture", noPicture)) return;
        page.header(null, null);
        page.main(IconView.RETRY, getString(R.string.link_restart_video), null, v -> {
            usbVideo.reset();
            if (shown == null || !shown.isValid()) {
                videoView = null;
                layoutVideo();
            } else {
                cm.retryUsbVideo(usbDecoder != null && usbDecoder.error() != null);
            }
            updateStatus();
        });
        if (noPicture == 0) {
            page.heading(getString(R.string.link_check));
            page.steps(0, getString(R.string.link_check_unlocked), getString(R.string.link_check_question));
        } else page.text(getString(noPicture));
        page.space();
        page.option(IconView.MONITOR, getString(R.string.link_resolution), getString(R.string.link_resolution_note), v -> settings(SettingsActivity.VIDEO));
        page.option(IconView.ACTIVITY, getString(R.string.cat_diagnostics), getString(R.string.link_diagnostics_note), v -> settings(SettingsActivity.DIAGNOSTICS));
        page.small(R.string.link_disconnect, v -> disconnect());
    }

    private void settings(int category) {
        startActivity(new Intent(this, SettingsActivity.class).putExtra(SettingsActivity.EXTRA_CATEGORY, category));
    }

    private void setup(SetupActivity.Page target) {
        cm.stop();
        SetupActivity.open(this, target);
        finish();
    }

    private void disconnect() {
        cm.stop();
        finish();
    }

    @SuppressWarnings("deprecation") // WifiInfo on old radios
    private void updateMeter(boolean visible, VideoDecoder decoder) {
        View panel = findViewById(R.id.stats_overlay);
        Session session = cm.session();
        if (!visible || !cm.prefs().overlay() || session == null || decoder == null) {
            panel.setVisibility(View.GONE);
            measured = null;
            return;
        }
        if (measured != session.stats) {
            measured = session.stats;
            meter = new StreamStats.Meter();
            nextSignal = 0;
        }
        long now = Session.monotonicMs();
        if (!meter.sample(now, decoder.framesRendered, measured.bytes())) return;
        if (now >= nextSignal) {
            nextSignal = now + 3000;
            signal = session.config().wifi && !cm.isWireless()
                    ? me.ri3d.openauto.wireless.LinkInfo.station(this).toString().trim() : "";
            long cpuNow = android.os.Process.getElapsedCpuTime();
            if (cpuAt > 0 && now > cpuAt) cpu = (cpuNow - lastCpu) * 100 / (now - cpuAt) + " %";
            cpuAt = now;
            lastCpu = cpuNow;
        }
        StringBuilder names = new StringBuilder(), values = new StringBuilder();
        stat(names, values, R.string.stats_picture, meter.fps() + " fps · " + (session.config().hevc ? "HEVC" : "AVC"));
        stat(names, values, R.string.stats_data, meter.rate() + " Mbit/s");
        stat(names, values, R.string.stats_delay, Math.max(0, System.currentTimeMillis() - decoder.lastFrameAtMs) + " ms · Q "
                + decoder.backlog() + " · ↻ " + decoder.restarts);
        if (measured.audio.lastMs != 0 && now - measured.audio.lastMs < 1200) {
            stat(names, values, R.string.stats_buffer, cm.media().mediaAudio.bufferedMs + " ms · ↻ " + cm.media().mediaAudio.refills);
        }
        if (!signal.isEmpty()) stat(names, values, R.string.stats_wifi, signal);
        if (!cpu.isEmpty()) stat(names, values, R.string.stats_cpu, cpu);
        ((TextView) findViewById(R.id.stats_names)).setText(names);
        ((TextView) findViewById(R.id.stats_values)).setText(values);
        panel.setVisibility(View.VISIBLE);
    }

    private void stat(StringBuilder names, StringBuilder values, int name, String value) {
        if (names.length() > 0) {
            names.append('\n');
            values.append('\n');
        }
        names.append(getString(name));
        values.append(value);
    }

    private void updateStatus() {
        ui.removeCallbacks(statsTick);
        if (resumed) cm.updateGps(true);
        ConnectionManager.Phase p = cm.phase();
        VideoDecoder dec = cm.media() == null ? null : cm.media().video;
        boolean videoFlowing = dec != null && (cm.isUsb() ? dec.hasPicture()
                : dec.framesRendered > 0 && System.currentTimeMillis() - dec.lastFrameAtMs < 2000);
        if (cm.isUsb()) usbVideoStatus(p, dec);
        else usbHelp = false;
        boolean projecting = p == ConnectionManager.Phase.PROJECTING;
        // A still picture is no reason to hide it. Over Wi-Fi it may also be a stalled link: say so on top.
        boolean picture = projecting && dec != null && !usbHelp && (cm.isUsb() ? dec.hasPicture() : dec.framesRendered > 0);
        updateBrightness();
        findViewById(R.id.quick_corner).setVisibility(picture && !small
                && cm.prefs().raw().getBoolean(Prefs.QUICK, false) ? View.VISIBLE : View.GONE);
        updateMeter(picture && !small, dec);
        mixerButton.setVisibility(picture && !small && showMixerButton ? View.VISIBLE : View.GONE);
        findViewById(R.id.stalled).setVisibility(picture && !videoFlowing && !small ? View.VISIBLE : View.GONE);
        if (picture || small) page.setVisibility(View.GONE);
        else showPage(p, dec);
        ui.postDelayed(statsTick, 500);
    }

    public static void open(Activity from) {
        from.startActivity(new Intent(from, ProjectionActivity.class));
    }
}
