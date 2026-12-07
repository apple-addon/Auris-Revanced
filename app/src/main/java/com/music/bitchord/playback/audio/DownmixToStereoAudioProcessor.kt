package com.music.bitchord.playback.audio

import androidx.media3.common.C
import androidx.media3.common.audio.AudioProcessor
import androidx.media3.common.audio.BaseAudioProcessor
import androidx.media3.common.util.UnstableApi
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Folds a decoded surround/height layout down to stereo before the sink.
 *
 * Dolby Atmos on this platform is decoded by the vendor DAP, which asks for a
 * 7.1.4 output: twelve channels at 48 kHz. No phone speaker endpoint can open
 * twelve channels, and the DSP host only accepts up to eight — the track then
 * died in configure instead of playing.
 *
 * Front L/R and centre carry the music; LFE and the surround/height channels
 * are folded in quietly so they add space without making the mix louder than
 * the stereo master it came from. Float and 16-bit PCM are both handled,
 * because those are the two encodings [androidx.media3.exoplayer.audio.DefaultAudioSink]
 * can open.
 */
@UnstableApi
class DownmixToStereoAudioProcessor : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        if (inputAudioFormat.channelCount <= 2) return inputAudioFormat
        require(
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_16BIT,
        ) { "Downmix supports float and 16-bit PCM only" }
        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            OUTPUT_CHANNELS,
            inputAudioFormat.encoding,
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val input = inputAudioFormat
        val channels = input.channelCount
        if (channels <= 2) return
        val bytesPerSample = if (input.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frameBytes = channels * bytesPerSample
        val frames = inputBuffer.remaining() / frameBytes
        if (frames <= 0) return
        val source = inputBuffer.order(ByteOrder.nativeOrder())
        val output = replaceOutputBuffer(frames * OUTPUT_CHANNELS * bytesPerSample)
            .order(ByteOrder.nativeOrder())
        val float = input.encoding == C.ENCODING_PCM_FLOAT
        repeat(frames) {
            var left: Float
            var right: Float
            var centre = 0f
            var lfe = 0f
            var surrounds = 0f
            if (float) {
                left = source.float
                right = source.float
                for (channel in 2 until channels) {
                    val sample = source.float
                    when (channel) {
                        2 -> centre = sample
                        3 -> lfe = sample
                        4, 5 -> surrounds += sample
                        else -> surrounds += sample * 0.5f
                    }
                }
            } else {
                left = source.short.toFloat() / 32768f
                right = source.short.toFloat() / 32768f
                for (channel in 2 until channels) {
                    val sample = source.short.toFloat() / 32768f
                    when (channel) {
                        2 -> centre = sample
                        3 -> lfe = sample
                        4, 5 -> surrounds += sample
                        else -> surrounds += sample * 0.5f
                    }
                }
            }
            left += CENTRE_GAIN * centre + LFE_GAIN * lfe + SURROUND_GAIN * surrounds
            right += CENTRE_GAIN * centre + LFE_GAIN * lfe + SURROUND_GAIN * surrounds
            if (float) {
                output.putFloat(left.coerceIn(-1f, 1f))
                output.putFloat(right.coerceIn(-1f, 1f))
            } else {
                output.putShort((left.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
                output.putShort((right.coerceIn(-1f, 1f) * 32767f).toInt().toShort())
            }
        }
        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }

    private companion object {
        const val OUTPUT_CHANNELS = 2
        const val CENTRE_GAIN = 0.707f
        const val LFE_GAIN = 0.5f
        const val SURROUND_GAIN = 0.5f
    }
}
