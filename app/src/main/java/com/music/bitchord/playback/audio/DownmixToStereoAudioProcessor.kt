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
 * [PrecisionAudioSink] folds those itself, ahead of the effects; this covers
 * what still reaches the plain path. The mix is [StereoFold]'s. Float and
 * 16-bit PCM are both handled, because those are the two encodings [androidx.media3.exoplayer.audio.DefaultAudioSink]
 * can open.
 */
@UnstableApi
class DownmixToStereoAudioProcessor : BaseAudioProcessor() {

    override fun onConfigure(inputAudioFormat: AudioProcessor.AudioFormat): AudioProcessor.AudioFormat {
        // NOT_SET leaves this step out of the chain. Answering with the input
        // format made it active for stereo while [queueInput] took nothing, and
        // the sink offered it the same buffer for ever: no song started in Bit
        // Perfect on a 16-bit route.
        if (inputAudioFormat.channelCount <= 2) return AudioProcessor.AudioFormat.NOT_SET
        require(
            inputAudioFormat.encoding == C.ENCODING_PCM_FLOAT ||
                inputAudioFormat.encoding == C.ENCODING_PCM_16BIT,
        ) { "Downmix supports float and 16-bit PCM only" }
        return AudioProcessor.AudioFormat(
            inputAudioFormat.sampleRate,
            StereoFold.CHANNELS,
            inputAudioFormat.encoding,
        )
    }

    override fun queueInput(inputBuffer: ByteBuffer) {
        val input = inputAudioFormat
        val channels = input.channelCount
        val bytesPerSample = if (input.encoding == C.ENCODING_PCM_FLOAT) 4 else 2
        val frames = inputBuffer.remaining() / (channels * bytesPerSample)
        if (frames <= 0) {
            // Less than a frame can never be mixed; left in place it would be
            // offered again without end.
            inputBuffer.position(inputBuffer.limit())
            return
        }
        val output = replaceOutputBuffer(frames * StereoFold.CHANNELS * bytesPerSample)
            .order(ByteOrder.nativeOrder())
        val float = input.encoding == C.ENCODING_PCM_FLOAT
        StereoFold.forEachFrame(inputBuffer, channels, input.encoding) { l, r ->
            val left = l.coerceIn(-1f, 1f)
            val right = r.coerceIn(-1f, 1f)
            if (float) {
                output.putFloat(left)
                output.putFloat(right)
            } else {
                output.putShort((left * 32767f).toInt().toShort())
                output.putShort((right * 32767f).toInt().toShort())
            }
        }
        inputBuffer.position(inputBuffer.limit())
        output.flip()
    }
}
