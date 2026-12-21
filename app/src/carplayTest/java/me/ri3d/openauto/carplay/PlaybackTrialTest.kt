package me.ri3d.openauto.carplay

import com.shilapi.xcertplay.airplay.ScreenCodec
import com.shilapi.xcertplay.airplay.VideoCodec
import me.ri3d.openauto.aa.H264
import me.ri3d.openauto.carplay.media.AvcFraming
import me.ri3d.openauto.carplay.media.TouchContacts.Point
import org.junit.Assert.*
import org.junit.Test
import java.io.File

class PlaybackTrialTest {
    @Test fun bundledClipStartsWithAPlayableCarPlayConfigurationAndKeyframe() {
        val trial = File("src/main/assets", PlaybackTrial.ASSET).inputStream().use { PlaybackTrial(it) }
        val (codec, data) = ScreenCodec.detectConfig(trial.configuration)
        assertEquals(VideoCodec.H264, codec)
        val config = AvcFraming.parseConfiguration(data)
        assertEquals(4, config.lengthBytes)
        val sps = H264.sps(config.annexB, 0, config.annexB.size)
        assertEquals(PlaybackTrial.WIDTH, sps.width)
        assertEquals(PlaybackTrial.HEIGHT, sps.height)
        assertEquals(24, trial.frames.size)
        trial.frames.forEachIndexed { index, frame ->
            assertSame(frame, AvcFraming.sinkAnnexB(frame))
            assertEquals(index == 0, H264.isKeyframe(frame, 0, frame.size))
        }
    }

    @Test fun fingerIdsAreMappedToSlotsAndLiftedAtTheirLastPosition() {
        val touch = PlaybackTouch()
        val first = Point(47, 300.0, 180.0)
        val second = Point(4, 600.0, 360.0)
        val both = touch.report(listOf(first, second), 1200, 720)
        assertArrayEquals(byteArrayOf(0, 1, -56, 0, 120, 0, 1, 1, -112, 1, -16, 0), both)
        val lift = touch.report(listOf(second), 1200, 720)
        assertArrayEquals(both.copyOf().apply { this[1] = 0 }, lift)
        val cancel = touch.report(emptyList(), 1200, 720)
        assertArrayEquals(byteArrayOf(0, 0, 0, 0, 0, 0, 1, 0, -112, 1, -16, 0), cancel)
    }
}
