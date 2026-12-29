package me.ri3d.openauto.carplay

import android.annotation.SuppressLint
import android.graphics.Canvas
import android.graphics.Color
import android.graphics.Paint
import android.os.Bundle
import android.os.SystemClock
import android.util.Log
import android.view.Gravity
import android.view.MotionEvent
import android.view.Surface
import android.view.View
import android.view.View.MeasureSpec
import android.view.WindowManager
import android.widget.FrameLayout
import android.widget.TextView
import android.widget.Toast
import com.shilapi.xcertplay.airplay.ScreenCodec
import me.ri3d.openauto.LocalizedActivity
import me.ri3d.openauto.ProjectionOwner
import me.ri3d.openauto.R
import me.ri3d.openauto.carplay.PlaybackTrial.Companion.HEIGHT
import me.ri3d.openauto.carplay.PlaybackTrial.Companion.WIDTH
import me.ri3d.openauto.carplay.media.CarPlayDeviceMedia
import me.ri3d.openauto.carplay.media.TouchContacts
import me.ri3d.openauto.settings.Prefs
import me.ri3d.openauto.ui.Insets
import me.ri3d.openauto.ui.Skin
import java.nio.ByteBuffer
import java.nio.ByteOrder

/** A disposable local screen and touch sink. No session, network or accessory is opened. */
class CarPlayPlaybackActivity : LocalizedActivity() {
    private lateinit var videoStatus: TextView
    private lateinit var touchStatus: TextView
    private var ownsPlayback = false
    private var running = false
    @Volatile private var stopped = false

    override fun onCreate(state: Bundle?) {
        super.onCreate(state)
        // The last activity's decoder can still be draining when the user reopens the test.
        if (!ProjectionOwner.PLAYBACK.acquire()) {
            Toast.makeText(this, R.string.trial_busy, Toast.LENGTH_SHORT).show()
            finish()
            return
        }
        ownsPlayback = true
        window.addFlags(WindowManager.LayoutParams.FLAG_KEEP_SCREEN_ON)
        setContentView(R.layout.activity_carplay_playback)
        Insets.systemBars(window)
        Insets.fit(findViewById(R.id.root))
        findViewById<View>(R.id.close).apply {
            background = Skin.NIGHT.card(context, R.dimen.scene_button_radius)
            setOnClickListener { finish() }
        }
        videoStatus = findViewById(R.id.carplay_trial_video)
        touchStatus = findViewById(R.id.carplay_trial_touch)

        val stage = findViewById<FrameLayout>(R.id.stage)
        // Fit both layers in one measure pass. Even on old radios the decoder sees the final
        // aspect ratio on the first surface, and the letterbox margins never receive touches.
        val picture = object : FrameLayout(this) {
            override fun onMeasure(widthMeasureSpec: Int, heightMeasureSpec: Int) {
                val w = minOf(MeasureSpec.getSize(widthMeasureSpec), MeasureSpec.getSize(heightMeasureSpec) * WIDTH / HEIGHT)
                super.onMeasure(MeasureSpec.makeMeasureSpec(w, MeasureSpec.EXACTLY),
                    MeasureSpec.makeMeasureSpec(w * HEIGHT / WIDTH, MeasureSpec.EXACTLY))
            }
        }
        val video = ReceiverSurface(this) { surface ->
            if (surface == null) stopPlayback() else startPlayback(surface)
        }
        picture.addView(video.view)
        picture.addView(TouchOverlay())
        stage.addView(picture, FrameLayout.LayoutParams(-2, -2, Gravity.CENTER))
    }

    private fun startPlayback(surface: Surface) {
        if (running || stopped) return
        running = true
        Thread({
            try {
                val trial = assets.open(PlaybackTrial.ASSET).use { PlaybackTrial(it) }
                if (!stopped) CarPlayDeviceMedia(this, Prefs(this)).use { play(it, surface, trial) }
            } catch (e: Exception) {
                if (!stopped) {
                    Log.w("CarPlayPlayback", "Local decoder test failed", e)
                    runOnUiThread { videoStatus.setText(R.string.carplay_trial_failed) }
                }
            } finally {
                runOnUiThread {
                    running = false
                    releaseIfStopped()
                }
            }
        }, "carplay-playback").start()
    }

    private fun play(media: CarPlayDeviceMedia, surface: Surface, trial: PlaybackTrial) {
        val screen = 110
        media.video.enablePacing(false)
        media.setDisplay(WIDTH, HEIGHT, 30)
        media.setSurface(surface)
        media.onScreenStreamActive(screen, true)
        val (codec, data) = ScreenCodec.detectConfig(trial.configuration)
        media.onVideoCodec(screen, codec)
        media.onVideoConfig(screen, data)
        var index = 0
        var rendered = 0L
        var lastProgress = SystemClock.elapsedRealtime()
        var next = lastProgress
        while (!stopped && surface.isValid) {
            val now = SystemClock.elapsedRealtime()
            check(media.video.error() == null && now - lastProgress < 3000) { "Decoder stalled" }
            val count = media.video.framesRendered
            if (count > rendered && (rendered == 0L || now - lastProgress >= 500)) {
                rendered = count
                lastProgress = now
                runOnUiThread { videoStatus.text = getString(R.string.carplay_trial_frames, count) }
            }
            if (media.video.backlog() < 4) {
                media.onVideoFrame(screen, trial.frames[index], now * 1_000_000L, System.nanoTime())
                index = (index + 1) % trial.frames.size
            }
            next = maxOf(now, next) + 33L
            Thread.sleep(maxOf(1L, next - SystemClock.elapsedRealtime()))
        }
    }

    override fun onStop() {
        stopPlayback()
        super.onStop()
    }

    private fun stopPlayback() {
        stopped = true
        releaseIfStopped()
        finish()
    }

    private fun releaseIfStopped() {
        if (ownsPlayback && stopped && !running) {
            ProjectionOwner.PLAYBACK.release()
            ownsPlayback = false
        }
    }

    /** Draw what the receiver would report, including scaling, rounding and slot assignment. */
    @SuppressLint("ViewConstructor", "ClickableViewAccessibility")
    private inner class TouchOverlay : View(this@CarPlayPlaybackActivity) {
        private val encoder = PlaybackTouch()
        private val ring = Paint(Paint.ANTI_ALIAS_FLAG).apply { style = Paint.Style.STROKE }
        private val radius = 20f * resources.displayMetrics.density
        private var reports = 0
        private val markers = mutableListOf<Pair<Int, Int>>()

        override fun onTouchEvent(event: MotionEvent): Boolean {
            if (width <= 0 || height <= 0) return false
            val points = when (event.actionMasked) {
                MotionEvent.ACTION_CANCEL, MotionEvent.ACTION_UP -> emptyList()
                else -> (0 until event.pointerCount).filterNot {
                    event.actionMasked == MotionEvent.ACTION_POINTER_UP && event.actionIndex == it
                }.map {
                    TouchContacts.Point(event.getPointerId(it), event.getX(it).toDouble(), event.getY(it).toDouble())
                }
            }
            val data = ByteBuffer.wrap(encoder.report(points, width, height)).order(ByteOrder.LITTLE_ENDIAN)
            markers.clear()
            while (data.hasRemaining()) {
                data.get() // slot id
                val down = data.get().toInt() != 0
                val x = data.short.toInt()
                val y = data.short.toInt()
                if (down) markers.add(x to y)
            }
            val status = if (markers.isEmpty()) getString(R.string.carplay_trial_up)
                else markers.joinToString("  ·  ") { "(${it.first}, ${it.second})" }
            touchStatus.text = getString(R.string.carplay_trial_reports, ++reports, status)
            invalidate()
            return true
        }

        override fun onDraw(canvas: Canvas) {
            for ((x, y) in markers) {
                val cx = x.toFloat() * width / WIDTH
                val cy = y.toFloat() * height / HEIGHT
                ring.color = Color.BLACK
                ring.strokeWidth = radius / 4
                canvas.drawCircle(cx, cy, radius, ring)
                ring.color = Color.WHITE
                ring.strokeWidth = radius / 8
                canvas.drawCircle(cx, cy, radius, ring)
            }
        }
    }
}
