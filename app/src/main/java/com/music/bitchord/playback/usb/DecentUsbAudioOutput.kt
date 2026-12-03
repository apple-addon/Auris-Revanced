package com.music.bitchord.playback.usb

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import androidx.annotation.OptIn
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import com.decent.usbaudio.DacQuirks
import com.decent.usbaudio.Uac2ClockController
import com.decent.usbaudio.UsbAudioDevice
import com.decent.usbaudio.UsbAudioStream
import com.music.bitchord.data.settings.AppSettings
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
    /**
     * Called only once PCM has actually been handed to usbdevfs — the proof
     * this endpoint owns the DAC. The caller must not display "Decent UAC2"
     * before then (an AudioTrack/System-mixer path may still be active).
     */
    private val onOwnsEndpoint: (() -> Unit)? = null,
    /** Called when the endpoint is released or fails, with the exact reason. */
    private val onReleasedEndpoint: ((String?) -> Unit)? = null,
) : AudioOutput {

    /** Exact reason the last open/write failed, for the signal-path readout. */
    @Volatile
    var lastFailureReason: String? = null
        private set

    @Volatile private var ownsEndpoint = false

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

    private fun fail(reason: String): Nothing {
        lastFailureReason = reason
        throw IllegalStateException(reason)
    }

    /**
     * Production factory: open the granted UAC2 device and wrap its stream at
     * the TRACK's own rate (never a forced 48 kHz), preserving 24/32-bit, and
     * verifying the UAC2 SET_CUR rate with GET_CUR + the per-DAC settle quirk.
     */
    private fun openNativeStream(sampleRateHz: Int, channels: Int, wireBits: Int): DecentUsbStreamOps? {
        val usbAudio = UsbAudioDevice.getInstance(context.applicationContext)
        val device = usbAudio.findUsbAudioDevice()
            ?: fail("no USB audio device on the bus")
        if (!usbAudio.hasPermission(device)) {
            fail("USB permission missing for ${device.productName ?: device.deviceName}")
        }
        val info = usbAudio.openDevice(device)
            ?: fail("openDevice failed" + (usbAudio.lastOpenError?.let { ": $it" } ?: ""))
        val alt = usbAudio.findAltSetting(wireBits, sampleRateHz, channels)
            ?: fail("no USB alt carries ${channels}ch ${wireBits}-bit at ${sampleRateHz} Hz")
        // Never narrow the wire format: a 24/32-bit request must not silently
        // land on a 16-bit alt.
        if (alt.second < wireBits) {
            fail("USB alt ${alt.first} narrows ${wireBits}-bit to ${alt.second}-bit at ${sampleRateHz} Hz")
        }
        val tweaks = AppSettings.audiophileAudioState.value.advancedTweaks
        val quirk = UsbQuirkPolicy.resolve(
            base = DacQuirks.forDevice(device.vendorId, device.productId),
            uacVersion = info.uacVersion,
            hasFeedbackEndpoint = info.endpointFeedbackAddress > 0,
            asyncFeedbackMode = tweaks.usbAsyncFeedbackMode,
            rateSwitchSequence = tweaks.usbRateSwitchSequence,
            settleDelayMs = tweaks.usbPllSettleMs,
        )
        // Quirk-ordered SET_CUR <rate> + settle + GET_CUR verify. A write that
        // is not confirmed by read-back fails with the exact values.
        when (val rate = usbAudio.applyRateChange(sampleRateHz, alt.first, quirk)) {
            is Uac2ClockController.RateResult.Verified -> Unit
            is Uac2ClockController.RateResult.Unverified -> fail(rate.reason)
            Uac2ClockController.RateResult.Failed ->
                fail("UAC2 SET_CUR ${sampleRateHz} Hz rejected by every clock source")
        }
        val stream = UsbAudioStream(
            info.fd,
            info.interfaceId,
            info.endpointOutAddress,
            info.endpointFeedbackAddress,
            sampleRateHz,
            channels,
            alt.second,
            info.maxPacketSize,
            info.dataInterval,
            info.feedbackPacketSize,
            info.feedbackInterval,
            settleDelayMs = quirk.settleDelayMs,
            continuousFeedback = quirk.continuousFeedback,
        )
        if (!stream.isReady) {
            stream.release()
            fail("native USB stream creation failed at ${sampleRateHz} Hz / ${alt.second}-bit")
        }
        return NativeDecentUsbStream(stream)
    }

    /** Marks the endpoint as genuinely owned; idempotent. */
    private fun markOwned() {
        if (ownsEndpoint) return
        ownsEndpoint = true
        onOwnsEndpoint?.invoke()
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
            val factory = streamFactory
            val created = if (factory != null) {
                // Test seam: the fake stream records the exact track rate.
                factory(config.sampleRate, channels, wireBits)
                    ?.also { it.setSampleRate(config.sampleRate, 0) }
            } else {
                openNativeStream(config.sampleRate, channels, wireBits)
            } ?: fail("no granted UAC2 DAC for ${config.sampleRate} Hz / $wireBits-bit")
            stream = created
            opened = true
            lastFailureReason = null
            return this
        } catch (error: Throwable) {
            if (lastFailureReason == null) {
                lastFailureReason = "INIT FAILED: Decent UAC2: ${error.message ?: error.javaClass.simpleName}"
            }
            arbiter?.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
            onReleasedEndpoint?.invoke(lastFailureReason)
            throw error
        }
    }

    override fun play(): Unit = run {
        if (stream?.start() == true) markOwned()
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
            try {
                // Raw integer PCM straight to the endpoint; the native layer
                // pads losslessly to the DAC bit depth. No float conversion.
                ops.writeRawFormat(scratch.copyOf(writable), wireFormat)
            } catch (error: Throwable) {
                lastFailureReason = "PCM FAILED: ${error.message ?: error.javaClass.simpleName}"
                throw AudioOutput.WriteException(-1, false)
            }
            // The first accepted PCM block is the proof usbdevfs owns the DAC.
            markOwned()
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
        if (ownsEndpoint) {
            ownsEndpoint = false
            onReleasedEndpoint?.invoke(lastFailureReason ?: "released")
        }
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
