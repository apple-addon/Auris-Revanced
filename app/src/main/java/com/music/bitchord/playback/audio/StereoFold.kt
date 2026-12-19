package com.music.bitchord.playback.audio

import androidx.media3.common.C
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Folds a decoded surround/height layout down to stereo.
 *
 * Interleaved Android layouts run FL, FR, FC, LFE and then left/right pairs
 * (back, side, top front, top back), so from the fifth channel on an even index
 * is a left one. Each stays on its own side: mixed into both ears the surrounds
 * lose the width they were there to give. The gains keep the surrounds as loud,
 * in power, as when both were summed at half.
 */
@UnstableApi
object StereoFold {
    const val CHANNELS = 2
    private const val CENTRE = 0.707f
    private const val LFE = 0.5f
    private const val SURROUND = 0.707f
    private const val OUTER = 0.354f

    fun folds(encoding: Int): Boolean =
        encoding == C.ENCODING_PCM_16BIT || encoding == C.ENCODING_PCM_24BIT ||
            encoding == C.ENCODING_PCM_32BIT || encoding == C.ENCODING_PCM_FLOAT

    /** Calls [emit] with each folded frame of [source], whose position is left alone. */
    inline fun forEachFrame(
        source: ByteBuffer,
        channels: Int,
        encoding: Int,
        emit: (left: Float, right: Float) -> Unit,
    ) {
        val input = source.duplicate().order(ByteOrder.nativeOrder())
        val width = bytesPerSample(encoding)
        val frameBytes = channels * width
        var at = input.position()
        repeat(input.remaining() / frameBytes) {
            var left = 0f
            var right = 0f
            for (channel in 0 until channels) {
                val sample = sample(input, at + channel * width, encoding)
                left += sample * gain(channel, 0)
                right += sample * gain(channel, 1)
            }
            at += frameBytes
            emit(left, right)
        }
    }

    fun gain(channel: Int, side: Int): Float = when (channel) {
        0, 1 -> if (channel == side) 1f else 0f
        2 -> CENTRE
        3 -> LFE
        else -> if (channel % 2 != side) 0f else if (channel < 6) SURROUND else OUTER
    }

    fun bytesPerSample(encoding: Int): Int = when (encoding) {
        C.ENCODING_PCM_16BIT -> 2
        C.ENCODING_PCM_24BIT -> 3
        else -> 4
    }

    fun sample(input: ByteBuffer, at: Int, encoding: Int): Float = when (encoding) {
        C.ENCODING_PCM_16BIT -> input.getShort(at) / 32_768f
        C.ENCODING_PCM_24BIT ->
            ((input.get(at).toInt() and 0xFF) or ((input.get(at + 1).toInt() and 0xFF) shl 8) or
                (input.get(at + 2).toInt() shl 16)) / 8_388_608f
        C.ENCODING_PCM_32BIT -> input.getInt(at) / 2_147_483_648f
        else -> input.getFloat(at)
    }
}
