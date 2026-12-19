package com.music.bitchord.playback

import com.music.bitchord.playback.audio.AudioBlock
import org.junit.Assert.assertArrayEquals
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test
import kotlin.math.PI
import kotlin.math.sin

class BlendTrimProcessorTest {

    private val sampleRate = 44_100

    private fun sine(amplitude: Float, frames: Int = 4096): AudioBlock {
        val block = AudioBlock(channelCount = 2, capacityFrames = frames)
        for (f in 0 until frames) {
            val v = amplitude * sin(2.0 * PI * 440.0 * f / sampleRate).toFloat()
            block.samples[f * 2] = v
            block.samples[f * 2 + 1] = v
        }
        block.setFrameCount(frames)
        return block
    }

    @Test
    fun noTrimLeavesSamplesBitExact() {
        val trim = BlendTrimProcessor().apply { configure(sampleRate, 2) }
        val block = sine(0.9f)
        val before = block.samples.copyOf()
        trim.process(block)
        assertTrue(trim.isParked())
        assertArrayEquals(before, block.samples, 0f)
    }

    @Test
    fun blendTrimIsAPlainGainThatNeverReshapesLoudTracks() {
        // The midpoint of a blend: trim 1/sqrt(1.414).
        val amount = 1f / kotlin.math.sqrt(1.4142135f)
        val trim = BlendTrimProcessor().apply { configure(sampleRate, 2); setBlendTrim(amount) }
        val block = sine(0.98f)
        val before = block.samples.copyOf()
        trim.process(block)
        for (i in 0 until block.sampleCount) assertEquals(before[i] * amount, block.samples[i], 1e-4f)
    }

    @Test
    fun releasedTrimGlidesBackToUntouchedSamples() {
        val trim = BlendTrimProcessor().apply { configure(sampleRate, 2); setBlendTrim(0.7f) }
        trim.process(sine(0.5f))
        trim.setBlendTrim(1f)
        assertFalse(trim.isParked())
        repeat(10) { trim.process(sine(0.5f)) }
        assertTrue(trim.isParked())
    }
}
