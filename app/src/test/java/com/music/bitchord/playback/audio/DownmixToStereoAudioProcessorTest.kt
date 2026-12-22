package com.music.bitchord.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessingPipeline
import androidx.media3.common.audio.AudioProcessor
import com.google.common.collect.ImmutableList
import java.nio.ByteBuffer
import java.nio.ByteOrder
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DownmixToStereoAudioProcessorTest {

    private fun pipeline(channels: Int) =
        AudioProcessingPipeline(ImmutableList.of<AudioProcessor>(DownmixToStereoAudioProcessor())).apply {
            configure(AudioProcessor.AudioFormat(44_100, channels, C.ENCODING_PCM_16BIT))
            flush()
        }

    private fun pcm16(samples: Int): ByteBuffer =
        ByteBuffer.allocateDirect(samples * 2).order(ByteOrder.nativeOrder()).apply {
            repeat(samples) { putShort(1_000) }
            flip()
        }

    /** Active for stereo, it took no input and the sink looped for ever. */
    @Test
    fun `stays out of the chain for stereo and mono`() {
        assertFalse(pipeline(2).isOperational)
        assertFalse(pipeline(1).isOperational)
    }

    @Test
    fun `takes all of a surround buffer and answers in stereo`() {
        val pipeline = pipeline(6)
        assertTrue(pipeline.isOperational)
        val input = pcm16(6 * 100)
        pipeline.queueInput(input)
        assertFalse(input.hasRemaining())
        assertEquals(100 * 2 * 2, pipeline.output.remaining())
    }

    @Test
    fun `takes a piece shorter than a frame instead of leaving it`() {
        val pipeline = pipeline(6)
        val input = pcm16(3)
        pipeline.queueInput(input)
        assertFalse(input.hasRemaining())
    }
}
