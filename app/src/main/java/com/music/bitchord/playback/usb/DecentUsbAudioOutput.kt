package com.music.bitchord.playback.usb

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import com.decent.usbaudio.UsbAudioDevice
import com.decent.usbaudio.UsbAudioStream
import java.nio.ByteBuffer
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Media3 [AudioOutput] terminal for the decent UAC2 usbdevfs driver
 * (H-OUT-B lock: PURE_BIT_PERFECT and the PAWS -> USB tap both end here).
 *
 * Claims [UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER] on open and releases
 * it on [release], so the HiBy topologies can take the DAC and give it back.
 * PCM is written raw — S16_LE / S24_3LE / S32_LE via
 * [UsbAudioStream.writeRawFormat] — never through float math, which is what
 * keeps PURE_BIT_PERFECT honest on this endpoint.
 *
 * The stream itself is behind [DecentUsbStreamOps] so tests can inject a
 * fake; the production factory opens the first UAC2 playback device through
 * [UsbAudioDevice] and returns null (fail-closed) when there is no granted
 * DAC, which makes the provider fall back to the AudioTrack output.
 */
@OptIn(UnstableApi::class)
class DecentUsbAudioOutput(
    private val context: Context,
    val config: AudioOutputProvider.OutputConfig,
    private val arbiter: UsbExclusiveArbiter? = null,
    private val deviceFingerprint: () -> String = { "" },
    private val streamFactory: ((sampleRateHz: Int, channels: Int, wireBits: Int) -> DecentUsbStreamOps?)? = null,
) : AudioOutput {

    /** Minimal surface of the decent driver this output needs. */
    interface DecentUsbStreamOps {
        val isAlive: Boolean
        val framesConsumed: Long
        fun setAltSetting(altSetting: Int): Boolean
        fun setSampleRate(sampleRateHz: Int, clockSourceId: Int): Boolean
        fun start(): Boolean
        fun stop()
        fun flush()
        fun writeRawFormat(pcmBytes: ByteArray, wireFormat: Int)
        fun release()
    }

    private class NativeDecentUsbStream(private val stream: UsbAudioStream) : DecentUsbStreamOps {
        override val isAlive: Boolean get() = stream.isAlive
        override val framesConsumed: Long get() = stream.framesConsumed
        override fun setAltSetting(altSetting: Int): Boolean = stream.setAltSetting(altSetting)
        override fun setSampleRate(sampleRateHz: Int, clockSourceId: Int): Boolean =
            stream.setSampleRate(sampleRateHz, clockSourceId)
        override fun start(): Boolean = stream.start()
        override fun stop() = stream.stop()
        override fun flush() = stream.flush()
        override fun writeRawFormat(pcmBytes: ByteArray, wireFormat: Int) = stream.writeRawFormat(pcmBytes, wireFormat)
        override fun release() = stream.release()
    }

    /** Production factory: open the granted UAC2 device and wrap its stream. */
    private fun openNativeStream(sampleRateHz: Int, channels: Int, wireBits: Int): DecentUsbStreamOps? {
        val usbAudio = UsbAudioDevice.getInstance(context.applicationContext)
        val device = usbAudio.findUsbAudioDevice() ?: return null
        if (!usbAudio.hasPermission(device)) return null
        val info = usbAudio.openDevice(device) ?: return null
        val stream = UsbAudioStream(
            info.fd,
            info.interfaceId,
            info.endpointOutAddress,
            info.endpointFeedbackAddress,
            sampleRateHz,
            channels,
            wireBits,
            info.maxPacketSize,
            info.dataInterval,
            info.feedbackPacketSize,
            info.feedbackInterval,
        )
        if (!stream.isReady) {
            stream.release()
            return null
        }
        return NativeDecentUsbStream(stream)
    }

    private val listeners = CopyOnWriteArrayList<AudioOutput.Listener>()
    private var playbackParameters = PlaybackParameters.DEFAULT
    private var stream: DecentUsbStreamOps? = null
    private var opened = false
    private var released = false
    private var stalled = false
    private var scratch = ByteArray(0)
    private var volume = 1f

    private val channels: Int get() = Integer.bitCount(config.channelMask).coerceAtLeast(1)

    /** Wire bit depth carried on the UAC2 endpoint for the negotiated encoding. */
    val wireBits: Int get() = when (config.encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> 16
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
        else -> 32
    }

    /** Raw wire format code for the negotiated encoding (never float). */
    val wireFormat: Int get() = when (config.encoding) {
        AudioFormat.ENCODING_PCM_16BIT -> UsbAudioStream.FMT_S16_LE
        AudioFormat.ENCODING_PCM_24BIT_PACKED -> UsbAudioStream.FMT_S24_3LE
        else -> UsbAudioStream.FMT_S32_LE
    }

    /**
     * Opens the stream under the H-OUT-B lock: claims
     * [UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER] first, and releases it
     * again when no granted DAC can serve this format, so a failed open never
     * leaves the arbiter holding the endpoint. Throws fail-closed.
     */
    fun open(): DecentUsbAudioOutput {
        if (released) throw IllegalStateException("released")
        if (opened) return this
        val granted = arbiter?.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, deviceFingerprint())
        check(granted is UsbExclusiveArbiter.ClaimResult.Granted) {
            "DECENT_UAC2_DRIVER not granted by UsbExclusiveArbiter: $granted"
        }
        try {
            val factory = streamFactory ?: ::openNativeStream
            val created = factory(config.sampleRate, channels, wireBits)
                ?: throw IllegalStateException("no granted UAC2 DAC for ${config.sampleRate} Hz / $wireBits-bit")
            created.setSampleRate(config.sampleRate, 0)
            stream = created
            opened = true
            return this
        } catch (error: Throwable) {
            arbiter?.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
            throw error
        }
    }

    override fun play(): Unit = run {
        stream?.start()
    }

    override fun pause() {
        stream?.stop()
    }

    override fun write(buffer: ByteBuffer, encodedAccessUnitCount: Int, presentationTimeUs: Long): Boolean {
        if (released) return false
        val ops = stream ?: throw AudioOutput.WriteException(-1, true)
        val writable = buffer.remaining()
        if (writable > 0) {
            if (scratch.size < writable) scratch = ByteArray(writable)
            val position = buffer.position()
            buffer.get(scratch, 0, writable)
            buffer.position(position + writable)
            // Raw integer PCM straight to the endpoint; the native layer pads
            // losslessly to the DAC bit depth. No float conversion on this path.
            ops.writeRawFormat(scratch.copyOf(writable), wireFormat)
        }
        stalled = buffer.hasRemaining()
        return !stalled
    }

    override fun flush() {
        stream?.flush()
        stalled = false
    }

    override fun stop() {
        stream?.stop()
    }

    override fun release() {
        if (released) return
        released = true
        runCatching { stream?.release() }
        stream = null
        // Hand the USB path back so a HiBy topology (or the next decent one) can claim it.
        arbiter?.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
        listeners.forEach { it.onReleased() }
    }

    override fun setVolume(volume: Float) {
        // No software gain on the bit-perfect endpoint: the level belongs to
        // the DAC's own feature unit, driven by the arbiter/volume path.
        this.volume = volume
    }

    override fun isOffloadedPlayback(): Boolean = false
    override fun getAudioSessionId(): Int = config.audioSessionId
    override fun getSampleRate(): Int = config.sampleRate

    override fun getBufferSizeInFrames(): Long {
        val frameBytes = channels * (wireBits / 8)
        val bufferBytes = config.bufferSize.takeIf { it > 0 } ?: (config.sampleRate / 100) * frameBytes
        return if (frameBytes > 0) bufferBytes.toLong() / frameBytes else 0L
    }

    override fun getPositionUs(): Long {
        val ops = stream ?: return 0L
        val rate = config.sampleRate.takeIf { it > 0 } ?: return 0L
        return ops.framesConsumed * 1_000_000L / rate
    }

    override fun getPlaybackParameters(): PlaybackParameters = playbackParameters
    override fun isStalled(): Boolean = stalled

    override fun addListener(listener: AudioOutput.Listener) {
        listeners += listener
    }

    override fun removeListener(listener: AudioOutput.Listener) {
        listeners -= listener
    }

    override fun setPlaybackParameters(parameters: PlaybackParameters) {
        playbackParameters = parameters
    }

    override fun setOffloadDelayPadding(delayFrames: Int, paddingFrames: Int) = Unit
    override fun setOffloadEndOfStream() = Unit
    override fun attachAuxEffect(effectId: Int) = Unit
    override fun setAuxEffectSendLevel(level: Float) = Unit

    override fun setPreferredDevice(device: AudioDeviceInfo?) {
        // The decent driver owns the USB device itself; the platform
        // preference is meaningless here and must never throw.
    }

    override fun canReuseAudioOutput(
        outputConfig: AudioOutputProvider.OutputConfig,
        formatConfig: AudioOutputProvider.FormatConfig,
        otherOutputConfig: AudioOutputProvider.OutputConfig,
    ): Boolean = outputConfig.encoding == otherOutputConfig.encoding &&
        outputConfig.sampleRate == otherOutputConfig.sampleRate &&
        outputConfig.channelMask == otherOutputConfig.channelMask &&
        !otherOutputConfig.isOffload &&
        !otherOutputConfig.isTunneling
}
