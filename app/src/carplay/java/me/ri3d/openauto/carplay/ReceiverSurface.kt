package me.ri3d.openauto.carplay

import android.content.Context
import android.graphics.SurfaceTexture
import android.os.Build
import android.view.Surface
import android.view.SurfaceHolder
import android.view.SurfaceView
import android.view.TextureView
import android.view.View
import me.ri3d.openauto.diag.Decoders
import me.ri3d.openauto.settings.Prefs

/**
 * CarPlay and the local test both fit the video to a sub-rectangle. A smaller SurfaceView
 * can stay black with the Android 4.1 software decoder even while it consumes every frame.
 * Mirror ProjectionActivity's auto policy: the fast overlay on old hardware and on Android 10+,
 * where no margins have to be cropped here.
 */
internal class ReceiverSurface(context: Context, private val changed: (Surface?) -> Unit) {
    var surface: Surface? = null
        private set
    val view: View

    init {
        val settings = Prefs(context)
        val direct = when (settings.videoOut()) {
            "auto" -> Build.VERSION.SDK_INT >= 29 || Build.VERSION.SDK_INT < 21 && settings.decoder() != "sw" && Decoders.hasHardware()
            "gpu" -> false
            else -> true
        }
        view = if (direct) SurfaceView(context).also {
            it.holder.addCallback(object : SurfaceHolder.Callback {
                override fun surfaceCreated(holder: SurfaceHolder) = Unit
                override fun surfaceChanged(holder: SurfaceHolder, format: Int, width: Int, height: Int) =
                    show(holder.surface)
                override fun surfaceDestroyed(holder: SurfaceHolder) = show(null)
            })
        } else TextureView(context).apply {
            surfaceTextureListener = object : TextureView.SurfaceTextureListener {
                override fun onSurfaceTextureAvailable(texture: SurfaceTexture, width: Int, height: Int) =
                    show(Surface(texture))
                override fun onSurfaceTextureSizeChanged(texture: SurfaceTexture, width: Int, height: Int) = Unit
                override fun onSurfaceTextureUpdated(texture: SurfaceTexture) = Unit
                override fun onSurfaceTextureDestroyed(texture: SurfaceTexture): Boolean {
                    val old = surface
                    show(null)
                    old?.release()
                    return true
                }
            }
        }
    }

    private fun show(next: Surface?) {
        if (surface === next) return
        surface = next
        changed(next)
    }
}
