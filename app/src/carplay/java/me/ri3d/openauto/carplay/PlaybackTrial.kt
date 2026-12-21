package me.ri3d.openauto.carplay

import com.shilapi.xcertplay.airplay.AirPlayHid
import com.shilapi.xcertplay.airplay.AirPlayTouchSlots
import com.shilapi.xcertplay.airplay.ScreenCodec
import me.ri3d.openauto.aa.H264
import me.ri3d.openauto.carplay.media.TouchContacts
import me.ri3d.openauto.diag.VideoTrial
import java.io.ByteArrayOutputStream
import java.io.DataOutputStream
import java.io.InputStream

/** Repack the bundled single-SPS/PPS test clip at the receiver's screen codec boundary. */
internal class PlaybackTrial(input: InputStream) {
    val configuration: ByteArray
    val frames: List<ByteArray>

    init {
        var sps = byteArrayOf()
        var pps = byteArrayOf()
        frames = VideoTrial.units(input).map { unit ->
            val payload = ByteArrayOutputStream()
            val stream = DataOutputStream(payload)
            var header = H264.nalStart(unit, 0, unit.size)
            while (header >= 0) {
                val next = H264.nalStart(unit, header + 1, unit.size)
                val end = when {
                    next < 0 -> unit.size
                    unit[next - 4] == 0.toByte() -> next - 4
                    else -> next - 3
                }
                when (unit[header].toInt() and 31) {
                    7 -> sps = unit.copyOfRange(header, end)
                    8 -> pps = unit.copyOfRange(header, end)
                    1, 5 -> {
                        stream.writeInt(end - header)
                        stream.write(unit, header, end - header)
                    }
                }
                header = next
            }
            require(payload.size() > 0)
            ScreenCodec.lengthPrefixedToAnnexB(payload.toByteArray())
        }
        require(sps.size in 4..65535 && pps.size in 1..65535)
        val record = ByteArrayOutputStream()
        DataOutputStream(record).apply {
            write(byteArrayOf(1, sps[1], sps[2], sps[3], 0xff.toByte(), 0xe1.toByte()))
            writeShort(sps.size)
            write(sps)
            writeByte(1)
            writeShort(pps.size)
            write(pps)
        }
        configuration = record.toByteArray()
    }

    companion object {
        const val ASSET = "trial/480.h264"
        const val WIDTH = 800
        const val HEIGHT = 480
    }
}

/** Match AirPlaySession.sendTouch up to the point where a report would leave the radio. */
internal class PlaybackTouch {
    private val contacts = TouchContacts()
    private val slots = AirPlayTouchSlots(AirPlayHid.TOUCH_CONTACTS)

    fun report(points: List<TouchContacts.Point>, width: Int, height: Int): ByteArray {
        val normalized = contacts.update(points, 0.0, 0.0, width.toDouble(), height.toDouble())
        return AirPlayHid.touchReport(slots.assign(normalized).map {
            it.copy(x = it.x * PlaybackTrial.WIDTH, y = it.y * PlaybackTrial.HEIGHT)
        })
    }
}
