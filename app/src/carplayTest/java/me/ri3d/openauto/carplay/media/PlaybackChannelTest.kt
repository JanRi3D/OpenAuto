package me.ri3d.openauto.carplay.media

import me.ri3d.openauto.aa.Wire
import org.junit.Assert.assertEquals
import org.junit.Test

class PlaybackChannelTest {
    @Test fun streamsUseTheMatchingOpenAutoMixerChannel() {
        assertEquals(Wire.CH_MEDIA_AUDIO, playbackChannel(100, "media"))
        assertEquals(Wire.CH_MEDIA_AUDIO, playbackChannel(100, "default"))
        assertEquals(Wire.CH_MEDIA_AUDIO, playbackChannel(100, "compatibility"))
        assertEquals(Wire.CH_SPEECH_AUDIO, playbackChannel(101, "default"))
        assertEquals(Wire.CH_SPEECH_AUDIO, playbackChannel(100, "speechrecognition"))
        assertEquals(Wire.CH_SPEECH_AUDIO, playbackChannel(100, "telephony"))
        assertEquals(Wire.CH_SYSTEM_AUDIO, playbackChannel(100, "alert"))
    }
}
