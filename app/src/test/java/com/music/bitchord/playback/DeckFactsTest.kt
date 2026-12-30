package com.music.bitchord.playback

import android.media.AudioFormat
import org.junit.After
import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Test

class DeckFactsTest {
    @After
    fun clean() {
        AudioOutputStatus.current.value = AudioOutputStatus.Snapshot()
    }

    @Test
    fun `the player that takes over tells what it had opened in silence`() {
        val lossless = DeckFacts().apply { decoder("ffmpeg-alac"); track(AudioFormat.ENCODING_PCM_FLOAT, 44_100, 4096, 2) }
        val dolby = DeckFacts().apply { decoder("c2.dolby.eac3.decoder"); track(AudioFormat.ENCODING_PCM_16BIT, 48_000, 8192, 2) }
        lossless.publish()
        AudioOutputStatus.onTrackTransition()
        assertNull(AudioOutputStatus.current.value.decoderName)
        dolby.publish()
        with(AudioOutputStatus.current.value) {
            assertEquals("c2.dolby.eac3.decoder", decoderName)
            assertEquals(48_000, actualSampleRateHz)
        }
    }

    @Test
    fun `one that has opened nothing changes nothing`() {
        DeckFacts().apply { decoder("ffmpeg-alac"); track(AudioFormat.ENCODING_PCM_FLOAT, 44_100, 4096, 2) }.publish()
        DeckFacts().publish()
        assertEquals("ffmpeg-alac", AudioOutputStatus.current.value.decoderName)
        assertEquals(44_100, AudioOutputStatus.current.value.actualSampleRateHz)
    }
}
