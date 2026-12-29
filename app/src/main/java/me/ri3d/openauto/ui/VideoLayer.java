package me.ri3d.openauto.ui;

import android.annotation.TargetApi;
import android.graphics.Rect;
import android.view.Surface;
import android.view.SurfaceControl;
import android.view.SurfaceView;

/**
 * A layer inside a SurfaceView that shows one part of the video, on Android 10 and later. The system's
 * compositor crops and scales it, so the picture stays whole on every device and never passes through
 * this app's own drawing. A TextureView does pass through it: it shows at most one frame per redraw and
 * loses those that arrive close together.
 */
@TargetApi(29)
public final class VideoLayer {
    public final Surface surface;
    public final int videoWidth, videoHeight;
    private final SurfaceControl control;

    /** @param view its surface must exist; the layer has to be released before that surface goes away */
    public VideoLayer(SurfaceView view, int videoWidth, int videoHeight) {
        this.videoWidth = videoWidth;
        this.videoHeight = videoHeight;
        control = new SurfaceControl.Builder().setName("OpenAuto video").setParent(view.getSurfaceControl())
                .setBufferSize(videoWidth, videoHeight).setOpaque(true).build();
        surface = new Surface(control);
    }

    /** Shows the video without its margins (half of each on either side) over the whole view. */
    public void place(int marginWidth, int marginHeight, int viewWidth, int viewHeight) {
        Rect content = new Rect(marginWidth / 2, marginHeight / 2, videoWidth - marginWidth / 2, videoHeight - marginHeight / 2);
        try (SurfaceControl.Transaction t = new SurfaceControl.Transaction()) {
            t.setGeometry(control, content, new Rect(0, 0, viewWidth, viewHeight), Surface.ROTATION_0).setVisibility(control, true).apply();
        }
    }

    /** Only after the decoder has let go of the surface. */
    public void release() {
        surface.release();
        try (SurfaceControl.Transaction t = new SurfaceControl.Transaction()) {
            t.reparent(control, null).apply();
        }
        control.release();
    }
}
