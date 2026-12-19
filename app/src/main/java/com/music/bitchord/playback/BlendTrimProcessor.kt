package com.music.bitchord.playback

import com.music.bitchord.playback.audio.AudioBlock
import kotlin.math.exp

/**
 * The headroom Automix and crossfade take off both tracks while they overlap.
 *
 * Two tracks faded equal-power sum to more than either alone, up to 1.41 at the
 * midpoint. A smooth trim of `1 / sqrt(inGain + outGain)` costs at most 1.5 dB
 * there and, being a plain gain, changes no waveform's shape. Limiting each
 * side's peaks instead pumped audibly on loud modern masters.
 *
 * Between transitions the trim is 1 and not a sample is touched.
 */
class BlendTrimProcessor {

    @Volatile
    private var target = 1f

    private var channelCount = 0
    private var current = 1f
    private var glideCoef = 1f

    /** Set by anything that breaks continuity, so the next block jumps rather than glides. */
    @Volatile
    private var snap = true

    /** 1 between transitions, a little lower during one. Glided on the audio thread. */
    fun setBlendTrim(value: Float) {
        target = value.coerceIn(MIN_TRIM, 1f)
    }

    fun configure(sampleRate: Int, channelCount: Int) {
        this.channelCount = channelCount
        glideCoef = if (sampleRate <= 0) 1f else (1.0 - exp(-1.0 / (GLIDE_SECONDS * sampleRate))).toFloat()
        snap = true
    }

    fun flush() {
        snap = true
    }

    fun reset() {
        channelCount = 0
        snap = true
    }

    /** Whether the next [process] would return before touching a sample. */
    fun isParked(): Boolean = target >= 1f && (snap || current >= 1f - SETTLED)

    fun process(block: AudioBlock) {
        val frames = block.frameCount
        val channels = channelCount
        if (frames == 0 || channels < 1) return
        val wanted = target
        if (snap) {
            current = wanted
            snap = false
        }
        if (wanted >= 1f && current >= 1f - SETTLED) {
            current = 1f
            return
        }
        val samples = block.samples
        var trim = current
        var index = 0
        repeat(frames) {
            trim += (wanted - trim) * glideCoef
            for (channel in 0 until channels) samples[index + channel] *= trim
            index += channels
        }
        current = trim
    }

    private companion object {
        /** Never let a trim request take more than 6 dB off a track. */
        const val MIN_TRIM = 0.5f

        /** Time constant for trim changes: long enough not to zipper. */
        const val GLIDE_SECONDS = 0.04

        const val SETTLED = 1e-4f
    }
}
