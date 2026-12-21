package me.ri3d.openauto.carplay

import java.io.Closeable
import java.io.IOException

/** Closing RFCOMM after authenticated Wi-Fi handoff is expected, even inside a blocked receive. */
internal object WirelessBootstrap {
    /** Android returns null or a placeholder when it cannot expose the access point address. */
    fun accessPointBssid(value: String?): ByteArray? {
        if (value == null || !mac.matches(value) || value == "02:00:00:00:00:00") return null
        val bytes = ByteArray(6) { value.substring(it * 3, it * 3 + 2).toInt(16).toByte() }
        return bytes.takeIf { (it[0].toInt() and 1) == 0 && it.any { b -> b.toInt() != 0 } }
    }

    private val mac = Regex("[0-9A-Fa-f]{2}(:[0-9A-Fa-f]{2}){5}")

    /** Keep the unspecified channel when Android does not report a 2.4 or 5 GHz center frequency. */
    fun channel(mhz: Int): Int = when {
        mhz == 2484 -> 14
        mhz in 2412..2472 && (mhz - 2407) % 5 == 0 -> (mhz - 2407) / 5
        mhz in 5160..5885 && mhz % 5 == 0 -> (mhz - 5000) / 5
        else -> 0
    }

    fun run(scope: AttemptScope, channel: Closeable, handedOff: () -> Boolean, control: () -> Unit) {
        var controlFailure: Throwable? = null
        try {
            control()
        } catch (failure: Throwable) {
            controlFailure = failure
            if (failure !is IOException || (scope.isOpen && !handedOff())) throw failure
        } finally {
            try {
                channel.close()
            } catch (failure: IOException) {
                // A cleanup error must neither end a completed handoff nor hide the first failure.
                if (controlFailure == null && scope.isOpen && !handedOff()) throw failure
            } finally {
                scope.forget(channel)
            }
        }
    }
}

/** Main-thread state for one connection attempt. A Wi-Fi handoff can start before RTSP RECORD.
 * Neither a control link nor video SETUP proves that the decoder has shown a picture. */
internal class ProjectionStartup(
    wireless: Boolean,
    private val schedule: (Runnable, Long) -> Unit,
    private val cancel: (Runnable) -> Unit,
    private val connected: () -> Unit,
    private val expired: (String) -> Unit,
) {
    // Wired SETUP already passes the AirPlay verification gate. Wireless must also reach iAP2 ready.
    private var ready = !wireless
    private var rendered = false
    private var confirmed = false
    private var stopped = false
    private var pending: Runnable? = null

    fun awaitPicture() {
        if (stopped || confirmed || pending != null) return
        val timeout = object : Runnable {
            override fun run() {
                if (pending !== this) return
                stop()
                expired(if (ready) "The iPhone sent no CarPlay picture in 90 seconds"
                        else "CarPlay control did not finish connecting in 90 seconds")
            }
        }
        pending = timeout
        schedule(timeout, 90_000L)
    }

    fun controlReady() {
        ready = true
        confirm()
    }

    fun frameRendered() {
        rendered = true
        if (!ready) awaitPicture()
        confirm()
    }

    fun pictureLost() {
        if (!rendered) return
        rendered = false
        confirmed = false
        awaitPicture()
    }

    private fun confirm() {
        if (stopped || confirmed || !ready || !rendered) return
        confirmed = true
        clearTimeout()
        connected()
    }

    private fun clearTimeout() {
        pending?.let(cancel)
        pending = null
    }

    fun stop() {
        stopped = true
        clearTimeout()
    }
}
