package com.music.bitchord.playback.reference

import android.content.Context
import android.media.AudioDeviceInfo
import android.media.AudioFormat
import android.media.AudioTrack
import androidx.annotation.OptIn
import androidx.media3.common.MimeTypes
import androidx.media3.common.PlaybackParameters
import androidx.media3.common.util.UnstableApi
import androidx.media3.exoplayer.audio.AudioOutput
import androidx.media3.exoplayer.audio.AudioOutputProvider
import androidx.media3.exoplayer.audio.AudioTrackAudioOutputProvider
import androidx.media3.exoplayer.audio.DefaultAudioTrackBufferSizeProvider
import androidx.media3.exoplayer.audio.ForwardingAudioOutputProvider
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.data.settings.ReferenceEngineMode
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.drivers.AudioTrackHiResOutputProvider
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.playback.audio.drivers.OutputDriverTelemetry
import com.music.bitchord.playback.output.NativeAudioOutput
import com.music.bitchord.playback.output.NativeOutputSharing
import com.music.bitchord.playback.output.NativeOutputTelemetry
import com.music.bitchord.playback.usb.DecentUsbAudioOutput
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow
import java.nio.ByteBuffer
import java.util.concurrent.ConcurrentHashMap
import java.util.concurrent.CopyOnWriteArrayList

/**
 * Media3 1.11 output-provider bridge; stock AudioTrack remains the fallback.
 *
 * Single-layer dispatch: the [UnifiedAudioGraphRouter] resolves one graph
 * route from the frozen 2-mode schema and this provider hands Media3 exactly
 * one terminal for it — [DecentUsbAudioOutput] for the decent UAC2 driver
 * (PURE_BIT_PERFECT and PAWS -> USB), the HiBy native writer for HIBY_ONLY,
 * and the S32_LE cascade (HiBy `write(sampleBits=32, formatType=1)`) for
 * CASCADE. Legacy driver selection stays as the FALLBACK_AUDIOTRACK path.
 */
@OptIn(UnstableApi::class)
class AurisAudioOutputProvider(
    context: Context,
    private val isAudible: () -> Boolean = { true },
    activeDevice: () -> AudioDeviceInfo? = { null },
    private val router: UnifiedAudioGraphRouter = UnifiedAudioGraphRouter(),
    /**
     * True while [PrecisionAudioSink]'s usbdevfs session owns a granted DAC.
     * The provider then keeps Media3 on AudioTrack: DefaultAudioSink has no
     * 24/32-bit integer path of its own, and opening the decent terminal here
     * as well would give the endpoint two owners.
     */
    private val legacyUsbExclusive: () -> Boolean = { false },
) : ForwardingAudioOutputProvider(
    AudioTrackAudioOutputProvider.Builder(context.applicationContext)
        // Ask the platform for its fast path. Without this the media
        // AudioTrack is opened on the deep-buffer output and its minimum
        // buffer alone is ~800 ms, so a live EQ move is heard long after the
        // slider stops.
        .setAudioTrackBuilderModifier { builder, _ ->
            builder.setPerformanceMode(AudioTrack.PERFORMANCE_MODE_LOW_LATENCY)
        }
        // Media3's default multiplies the platform minimum buffer by 8. On
        // this device that becomes a four-second AudioTrack, so every
        // EQ/reverb change is heard seconds after the slider. Keep it to a
        // normal 100 ms target, capped at 200 ms.
        .setAudioTrackBufferSizeProvider(
            DefaultAudioTrackBufferSizeProvider.Builder()
                .setMinPcmBufferDurationUs(5_000)
                .setTargetPcmBufferDurationUs(25_000)
                .setMaxPcmBufferDurationUs(100_000)
                .setPcmBufferMultiplicationFactor(1)
                .build(),
        )
        .build(),
) {
    private val appContext = context.applicationContext
    private val hiRes = AudioTrackHiResOutputProvider(context, activeDevice)
    private val nativeOutputs = mutableMapOf<Int, NativeAudioOutput>()
    private val decentOutputs = mutableMapOf<Int, DecentUsbAudioOutput>()

    /** The one graph route this provider currently dispatches on. */
    private fun route(): UnifiedAudioGraphRouter.GraphRoute {
        val resolved = router.currentRoute()
        return if (legacyUsbExclusive() &&
            (resolved == UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB ||
                resolved == UnifiedAudioGraphRouter.GraphRoute.PAWS_TO_USB)
        ) {
            // The sink writes integer PCM straight to usbdevfs; this terminal
            // is only the paused fallback.
            UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK
        } else {
            resolved
        }
    }

    private fun hibyReady(): Boolean =
        ReferenceEngineLoader.status.value.hiby.state == NativeLoadState.LOADED_ACTIVE

    override fun getFormatSupport(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.FormatSupport =
        when (route()) {
            UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB,
            UnifiedAudioGraphRouter.GraphRoute.PAWS_TO_USB -> decentFormatSupport(formatConfig)
            UnifiedAudioGraphRouter.GraphRoute.HIBY_DIRECT -> hibyFormatSupport(formatConfig)
            UnifiedAudioGraphRouter.GraphRoute.CASCADE -> cascadeFormatSupport(formatConfig)
            UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK -> when (selectedDriver()) {
            OutputDriver.HI_RES -> hiRes.getFormatSupport(formatConfig)
            OutputDriver.AAUDIO, OutputDriver.OPENSL_ES -> {
                if (formatConfig.format.channelCount > 2) {
                    // Dolby Atmos decodes to 5.1. The native AAudio/OpenSL
                    // endpoints are stereo-only in practice on the built-in
                    // speaker; opening a six-channel stream there starts and
                    // then dies. Let the Android mixer carry multichannel.
                    super.getFormatSupport(formatConfig)
                } else if (AppSettings.playbackSpeed.value != 1f) {
                    AudioOutputProvider.FormatSupport.UNSUPPORTED
                } else {
                    // Native PCM outputs have no offload/tunneling implementation.
                    super.getFormatSupport(formatConfig).buildUpon()
                        .setIsFormatSupportedForOffload(false)
                        .setIsGaplessSupportedForOffload(false)
                        .setIsSpeedChangeSupportedForOffload(false)
                        .build()
                }
            }
            OutputDriver.AUDIO_TRACK -> {
                if (!hibySelected()) {
                    super.getFormatSupport(formatConfig)
                } else if (hibyPcmFormat(formatConfig) == null) {
                    // PCM_FLOAT stays unsupported: the official float formatType
                    // is UNRESOLVED_NO_OFFICIAL_FLOAT_CALL_SITE.
                    AudioOutputProvider.FormatSupport.UNSUPPORTED
                } else {
                    super.getFormatSupport(formatConfig).buildUpon()
                        .setIsFormatSupportedForOffload(false)
                        .setIsGaplessSupportedForOffload(false)
                        .setIsSpeedChangeSupportedForOffload(false)
                        .build()
                }
            }
                else -> super.getFormatSupport(formatConfig)
            }
        }

    override fun getOutputConfig(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.OutputConfig =
        when (route()) {
            UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB,
            UnifiedAudioGraphRouter.GraphRoute.PAWS_TO_USB -> decentOutputConfig(formatConfig)
            UnifiedAudioGraphRouter.GraphRoute.HIBY_DIRECT -> hibyOutputConfig(formatConfig)
            UnifiedAudioGraphRouter.GraphRoute.CASCADE -> cascadeOutputConfig(formatConfig)
            UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK -> when (selectedDriver()) {
            OutputDriver.HI_RES -> hiRes.getOutputConfig(formatConfig)
            OutputDriver.AAUDIO, OutputDriver.OPENSL_ES -> {
                if (formatConfig.format.channelCount > 2) {
                    return super.getOutputConfig(formatConfig)
                }
                val config = super.getOutputConfig(formatConfig)
                val problem = nativeConfigurationProblem(config)
                if (problem != null) {
                    throw AudioOutputProvider.ConfigurationException(problem)
                }
                config
            }
            OutputDriver.AUDIO_TRACK -> {
                if (!hibySelected()) {
                    super.getOutputConfig(formatConfig)
                } else {
                    val pcm = hibyPcmFormat(formatConfig)
                        ?: throw AudioOutputProvider.ConfigurationException(hibyUnsupportedReason(formatConfig))
                    // Keep the negotiated PCM16/24-packed/32 encoding so the writer
                    // can map it to createTrack(sampleSize=16/24/32, formatType=1).
                    super.getOutputConfig(formatConfig).buildUpon()
                        .setEncoding(formatConfig.format.pcmEncoding)
                        .setIsOffload(false)
                        .setIsTunneling(false)
                        .setUseOffloadGapless(false)
                        .build()
                }
            }
                else -> super.getOutputConfig(formatConfig)
            }
        }

    override fun getAudioOutput(outputConfig: AudioOutputProvider.OutputConfig): AudioOutput {
        when (route()) {
            UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB,
            UnifiedAudioGraphRouter.GraphRoute.PAWS_TO_USB -> {
                // H-OUT-B lock: PURE_BIT_PERFECT and the PAWS -> USB tap both
                // terminate on the decent UAC2 driver. The router performs the
                // arbiter handoff; the output claims DECENT_UAC2_DRIVER itself
                // and a rejection is fail-closed (no endpoint is opened).
                router.handoffFor(route())
                try {
                    val output = DecentUsbAudioOutput(
                        context = appContext,
                        config = outputConfig,
                        arbiter = router.arbiter,
                        deviceFingerprint = { router.arbiter.diagnostics().fingerprint },
                        // "Decent UAC2" is displayed only once PCM has actually
                        // gone out over usbdevfs — never while the AudioTrack /
                        // System mixer path is the one carrying audio.
                        onOwnsEndpoint = {
                            ReferenceEngineLoader.markDriver(
                                telemetry(outputConfig, "Decent UAC2 (usbdevfs)", "Exclusive"),
                            )
                            AudioOutputStatus.publishExclusiveUsb(
                                active = true,
                                detail = "${outputConfig.sampleRate} Hz integer PCM via usbdevfs, " +
                                    "AudioFlinger not in the path",
                            )
                        },
                        onReleasedEndpoint = { reason ->
                            AudioOutputStatus.publishExclusiveUsb(active = false, detail = reason)
                        },
                    ).open()
                    val key = System.identityHashCode(output)
                    decentOutputs[key] = output
                    output.addListener(object : AudioOutput.Listener {
                        override fun onUnderrun() = Unit
                        override fun onPositionAdvancing(presentationTimeUs: Long) = Unit
                        override fun onOffloadDataRequest() = Unit
                        override fun onOffloadPresentationEnded() = Unit
                        override fun onReleased() {
                            decentOutputs.remove(key)
                        }
                    })
                    return output
                } catch (error: Exception) {
                    // Fail-closed to the AudioTrack output below: no granted
                    // DAC means the shared mixer path, never a half-open USB
                    // session. The arbiter handoff is rolled back too, and the
                    // exact failure is surfaced (never a fake "Decent UAC2").
                    val reason = "INIT FAILED: Decent UAC2: ${error.message ?: error.javaClass.simpleName}"
                    router.handoffFor(UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK)
                    ReferenceEngineLoader.markDriver(
                        telemetry(outputConfig, "Decent UAC2 (usbdevfs)", "Unavailable", reason),
                    )
                    AudioOutputStatus.publishExclusiveUsb(active = false, detail = reason)
                    return super.getAudioOutput(outputConfig).also {
                        ReferenceEngineLoader.markDriver(telemetry(outputConfig, "AudioTrack", "Shared"))
                    }
                }
            }
            UnifiedAudioGraphRouter.GraphRoute.HIBY_DIRECT -> return hibyAudioOutput(outputConfig, cascade = false)
            UnifiedAudioGraphRouter.GraphRoute.CASCADE -> return hibyAudioOutput(outputConfig, cascade = true)
            UnifiedAudioGraphRouter.GraphRoute.FALLBACK_AUDIOTRACK -> when (selectedDriver()) {
            OutputDriver.HI_RES -> {
                return hiRes.getAudioOutput(outputConfig).also {
                    ReferenceEngineLoader.markDriver(
                        telemetry(
                            outputConfig,
                            "AudioTrack Hi-Res",
                            if (hiRes.lastDirect) "Direct requested" else "Shared / unverified",
                            if (hiRes.lastDirect) {
                                "Direct flag accepted by the builder; endpoint path not independently verified"
                            } else {
                                "HAL direct profile unavailable; shared fallback"
                            },
                        ),
                    )
                }
            }
            OutputDriver.AAUDIO, OutputDriver.OPENSL_ES -> {
                if (Integer.bitCount(outputConfig.channelMask) > 2) {
                    return super.getAudioOutput(outputConfig)
                }
                val driver = selectedDriver()
                nativeConfigurationProblem(outputConfig)?.let { problem ->
                    val failure = IllegalStateException(problem)
                    markNativeFailure(driver, outputConfig, problem)
                    throw AudioOutputProvider.InitializationException(failure)
                }
                try {
                    val output = when (driver) {
                        OutputDriver.AAUDIO -> NativeAudioOutput.openAAudio(outputConfig)
                        OutputDriver.OPENSL_ES -> NativeAudioOutput.openOpenSlEs(outputConfig)
                        else -> error("Not a native output driver")
                    }
                    val key = System.identityHashCode(output)
                    nativeOutputs[key] = output
                    nativeRegistrations[key] = NativeRegistration(output, isAudible)
                    output.addListener(object : AudioOutput.Listener {
                        override fun onUnderrun() = refreshNativeOutputTelemetry()
                        override fun onPositionAdvancing(presentationTimeUs: Long) = Unit
                        override fun onOffloadDataRequest() = Unit
                        override fun onOffloadPresentationEnded() = Unit
                        override fun onReleased() {
                            nativeRegistrations.remove(key)
                            refreshNativeOutputTelemetry()
                        }
                    })
                    publishNativeTelemetry(output.telemetry())
                    return output
                } catch (error: Exception) {
                    val detail = "INIT FAILED: ${driver.label}: ${error.message ?: error.javaClass.simpleName}"
                    markNativeFailure(driver, outputConfig, detail)
                    throw AudioOutputProvider.InitializationException(error)
                }
            }
                else -> Unit
            }
        }

        if (hibySelected() && isAudible()) {
            return hibyAudioOutput(outputConfig, cascade = false)
        }
        return super.getAudioOutput(outputConfig).also {
            ReferenceEngineLoader.markDriver(telemetry(outputConfig, "AudioTrack", "Shared"))
        }
    }

    /**
     * HiBy terminal output (H-OUT-B). [cascade] forces the S32_LE bridge:
     * `OtHiByTrackUtils.write` with sampleBits=32, formatType=1, and applies
     * the one-way `<= 0 dB` preamp headroom through `peq_global_param_peq`
     * only (never `peq_global_param`).
     */
    private fun hibyAudioOutput(
        outputConfig: AudioOutputProvider.OutputConfig,
        cascade: Boolean,
    ): AudioOutput {
        val owner = System.identityHashCode(this)
        val channels = Integer.bitCount(outputConfig.channelMask).coerceAtLeast(1)
        try {
            check(ReferenceEngineLoader.status.value.hiby.state == NativeLoadState.LOADED_ACTIVE) {
                ReferenceEngineLoader.status.value.hiby.detail
            }
            val pcm = if (cascade) {
                // Phase 4.5: the cascade transport is S32_LE, sampleBits=32,
                // formatType=1. Float32 stays fail-closed for HiBy.
                HibyPcmFormat(32, HibyPcmFormat.OFFICIAL_PCM_FORMAT_TYPE)
            } else {
                HibyPcmFormat.fromMedia3Encoding(outputConfig.encoding)
                    ?: throw IllegalStateException(hibyUnsupportedReason(outputConfig.encoding))
            }
            check(!outputConfig.isOffload && !outputConfig.isTunneling) {
                "HiBy native output does not support offload or tunneling"
            }
            if (cascade) {
                // HiBy PEQ was removed; the exact app-side EQ/MSEB owns preamp and headroom.
                // Keep the one-way headroom at unity for the cascade gate.
                router.applyUnifiedPreampDb(0f)
            }
            if (HibyNativeTrackWriter.configure(
                    outputConfig.sampleRate,
                    channels,
                    pcm.sampleBits,
                    pcm.formatType,
                    owner,
                )
            ) {
                ReferenceEngineLoader.markDriver(
                    telemetry(
                        outputConfig,
                        if (cascade) "HiBy Native (S32_LE cascade)" else "HiBy Native",
                        "Native",
                    ),
                )
                return HibyAudioOutput(
                    if (cascade) {
                        outputConfig.buildUpon()
                            .setEncoding(AudioFormat.ENCODING_PCM_32BIT)
                            .build()
                    } else {
                        outputConfig
                    },
                    owner,
                )
            }
            error("HiBy native endpoint is busy by another sink")
        } catch (error: Exception) {
            val detail = ReferenceEngineLoader.status.value.hibyOutput.detail
                ?.takeIf { ReferenceEngineLoader.status.value.hibyOutput.state == NativeStreamState.FAILED }
                ?: "INIT FAILED: HiBy output: ${error.message ?: error.javaClass.simpleName}"
            ReferenceEngineLoader.markHibyOutput(NativeStreamState.FAILED, detail)
            ReferenceEngineLoader.markDriver(telemetry(outputConfig, "HiBy Native", "Unavailable", detail))
            throw AudioOutputProvider.InitializationException(error)
        }
    }

    /**
     * Decent UAC2 driver (PURE_BIT_PERFECT / PAWS -> USB): raw integer PCM
     * only — S16_LE/S24_3LE/S32_LE. PCM_FLOAT has no raw wire path here and
     * stays fail-closed rather than going through float math.
     */
    private fun decentFormatSupport(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.FormatSupport {
        if (formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            HibyPcmFormat.fromMedia3Encoding(formatConfig.format.pcmEncoding) == null
        ) {
            return AudioOutputProvider.FormatSupport.UNSUPPORTED
        }
        return super.getFormatSupport(formatConfig).buildUpon()
            .setIsFormatSupportedForOffload(false)
            .setIsGaplessSupportedForOffload(false)
            .setIsSpeedChangeSupportedForOffload(false)
            .build()
    }

    /** HiBy terminal: raw PCM16/24-packed/32 with formatType=1; float unsupported. */
    private fun hibyFormatSupport(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.FormatSupport =
        if (hibyPcmFormat(formatConfig) == null) {
            AudioOutputProvider.FormatSupport.UNSUPPORTED
        } else {
            super.getFormatSupport(formatConfig).buildUpon()
                .setIsFormatSupportedForOffload(false)
                .setIsGaplessSupportedForOffload(false)
                .setIsSpeedChangeSupportedForOffload(false)
                .build()
        }

    /**
     * S32_LE cascade: raw integer PCM is admitted and the output config is
     * forced to PCM32, so the terminal always writes S32_LE to HiBy with
     * sampleBits=32, formatType=1. Float32 stays fail-closed for HiBy.
     */
    private fun cascadeFormatSupport(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.FormatSupport =
        if (formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            HibyPcmFormat.fromMedia3Encoding(formatConfig.format.pcmEncoding) == null
        ) {
            AudioOutputProvider.FormatSupport.UNSUPPORTED
        } else {
            super.getFormatSupport(formatConfig).buildUpon()
                .setIsFormatSupportedForOffload(false)
                .setIsGaplessSupportedForOffload(false)
                .setIsSpeedChangeSupportedForOffload(false)
                .build()
        }

    private fun decentOutputConfig(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.OutputConfig {
        if (formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            HibyPcmFormat.fromMedia3Encoding(formatConfig.format.pcmEncoding) == null
        ) {
            throw AudioOutputProvider.ConfigurationException(decentUnsupportedReason(formatConfig))
        }
        // Keep the negotiated integer encoding so the driver writes the
        // matching raw wire format.
        return super.getOutputConfig(formatConfig).buildUpon()
            .setEncoding(formatConfig.format.pcmEncoding)
            .setIsOffload(false)
            .setIsTunneling(false)
            .setUseOffloadGapless(false)
            .build()
    }

    private fun hibyOutputConfig(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.OutputConfig {
        val pcm = hibyPcmFormat(formatConfig)
            ?: throw AudioOutputProvider.ConfigurationException(hibyUnsupportedReason(formatConfig))
        // Keep the negotiated PCM16/24-packed/32 encoding so the writer
        // can map it to createTrack(sampleSize=16/24/32, formatType=1).
        return super.getOutputConfig(formatConfig).buildUpon()
            .setEncoding(formatConfig.format.pcmEncoding)
            .setIsOffload(false)
            .setIsTunneling(false)
            .setUseOffloadGapless(false)
            .build()
    }

    private fun cascadeOutputConfig(formatConfig: AudioOutputProvider.FormatConfig): AudioOutputProvider.OutputConfig {
        if (formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            HibyPcmFormat.fromMedia3Encoding(formatConfig.format.pcmEncoding) == null
        ) {
            throw AudioOutputProvider.ConfigurationException(hibyUnsupportedReason(formatConfig))
        }
        // Force S32_LE on the wire to HiBy: the cascade bridge quantizes the
        // PAWS tap to S32_LE and OtHiByTrackUtils.write runs sampleBits=32,
        // formatType=1.
        return super.getOutputConfig(formatConfig).buildUpon()
            .setEncoding(AudioFormat.ENCODING_PCM_32BIT)
            .setIsOffload(false)
            .setIsTunneling(false)
            .setUseOffloadGapless(false)
            .build()
    }

    private fun decentUnsupportedReason(formatConfig: AudioOutputProvider.FormatConfig): String = when {
        formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW ->
            "Decent UAC2 output accepts only raw PCM (AUDIO_RAW) input, got ${formatConfig.format.sampleMimeType}"
        formatConfig.format.pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT ->
            "Decent UAC2 output is raw integer PCM only (S16_LE/S24_3LE/S32_LE); " +
                "PCM_FLOAT has no fail-closed wire path on this endpoint"
        else ->
            "Decent UAC2 output accepts PCM16/PCM24_PACKED/PCM32, got pcmEncoding=${formatConfig.format.pcmEncoding}"
    }

    private fun selectedDriver(): OutputDriver =
        if (legacyUsbExclusive()) OutputDriver.AUDIO_TRACK else AppSettings.outputDriver.value

    /**
     * Legacy FALLBACK-route HiBy selection. The unified router owns the real
     * dispatch; this path only exists for driver-based fallbacks and has no
     * Quality Options gate — the 2-mode schema decides.
     */
    private fun hibySelected(): Boolean =
        hibyReady() &&
            AppSettings.audioEngineMode.value == AudioEngineMode.UNIFIED_MASTER &&
            selectedDriver() == OutputDriver.AUDIO_TRACK &&
            (AppSettings.referenceEngineMode.value == ReferenceEngineMode.HIBY ||
                AppSettings.referenceEngineMode.value == ReferenceEngineMode.HYBRID)

    /**
     * Maps a raw Media3 PCM format to the verified OtHiByTrackUtils.createTrack
     * arguments (sampleSize 16/24/32, formatType=1). PCM_FLOAT returns null: the
     * official float formatType is unresolved, so float is never accepted.
     */
    private fun hibyPcmFormat(formatConfig: AudioOutputProvider.FormatConfig): HibyPcmFormat? {
        if (formatConfig.format.sampleMimeType != MimeTypes.AUDIO_RAW) return null
        return HibyPcmFormat.fromMedia3Encoding(formatConfig.format.pcmEncoding)
    }

    private fun hibyUnsupportedReason(formatConfig: AudioOutputProvider.FormatConfig): String = when {
        formatConfig.format.sampleMimeType == MimeTypes.AUDIO_RAW &&
            formatConfig.format.pcmEncoding == AudioFormat.ENCODING_PCM_FLOAT ->
            "HiBy native output cannot accept PCM_FLOAT: the official OtHiByTrackUtils float " +
                "formatType is UNRESOLVED_NO_OFFICIAL_FLOAT_CALL_SITE " +
                "(docs/native_audit/discovered_contracts.json); only PCM16/PCM24_PACKED/PCM32 " +
                "with formatType=1 are verified"
        formatConfig.format.sampleMimeType == MimeTypes.AUDIO_RAW ->
            "HiBy native output accepts only raw PCM16/PCM24_PACKED/PCM32 with formatType=1, " +
                "got pcmEncoding=${formatConfig.format.pcmEncoding}"
        else ->
            "HiBy native output accepts only raw PCM (AUDIO_RAW) input, got ${formatConfig.format.sampleMimeType}"
    }

    private fun hibyUnsupportedReason(encoding: Int): String = when (encoding) {
        AudioFormat.ENCODING_PCM_FLOAT ->
            "HiBy native output cannot accept PCM_FLOAT: the official OtHiByTrackUtils float " +
                "formatType is UNRESOLVED_NO_OFFICIAL_FLOAT_CALL_SITE " +
                "(docs/native_audit/discovered_contracts.json); only PCM16/PCM24_PACKED/PCM32 " +
                "with formatType=1 are verified"
        else ->
            "HiBy native output requires raw PCM16/PCM24_PACKED/PCM32, got encoding=$encoding"
    }

    private fun nativeConfigurationProblem(config: AudioOutputProvider.OutputConfig): String? = when {
        AppSettings.playbackSpeed.value != 1f ->
            "AAudio and OpenSL ES currently require 1.0x playback speed; choose AudioTrack for speed changes"
        config.encoding != AudioFormat.ENCODING_PCM_FLOAT ->
            "AAudio and OpenSL ES require the Media3 Float32 PCM path"
        config.isOffload || config.isTunneling ->
            "AAudio and OpenSL ES do not implement offload or tunneling"
        // Media3 marks the config as using playback parameters whenever its
        // AudioTrack playback-param path is enabled, even at 1.0x. The native
        // output retains those parameters without applying them; rejecting
        // that harmless 1.0x marker made every buffer retry configure and
        // produced the rapid play/pause loop. Real speed changes are rejected
        // by the 1.0x check above.
        Integer.bitCount(config.channelMask) !in 1..32 ->
            "Native output channel mask is empty or exceeds 32 channels"
        else -> null
    }

    private fun markNativeFailure(
        driver: OutputDriver,
        config: AudioOutputProvider.OutputConfig,
        detail: String,
    ) {
        ReferenceEngineLoader.markDriver(
            telemetry(config, driver.label, driver.sharingLabel, detail),
        )
    }

    private fun telemetry(
        config: AudioOutputProvider.OutputConfig,
        driver: String,
        sharing: String,
        detail: String? = null,
    ): OutputDriverTelemetry {
        val channels = Integer.bitCount(config.channelMask).coerceAtLeast(1)
        val bits = when (config.encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> 16
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 24
            AudioFormat.ENCODING_PCM_32BIT -> 32
            AudioFormat.ENCODING_PCM_FLOAT -> 32
            else -> 0
        }
        val bytesPerFrame = channels * when (config.encoding) {
            AudioFormat.ENCODING_PCM_16BIT -> 2
            AudioFormat.ENCODING_PCM_24BIT_PACKED -> 3
            else -> 4
        }
        val frames = if (bytesPerFrame > 0) config.bufferSize / bytesPerFrame else 0
        return OutputDriverTelemetry(
            driver = driver,
            sharing = sharing,
            sampleRateHz = config.sampleRate,
            bitDepth = bits,
            // Buffer telemetry is a transport fact, not the decoder's
            // multi-second prefetch: clamp the reported window to 10-80 ms.
            bufferMs = if (config.sampleRate > 0) {
                clampBufferTelemetryMs(frames * 1000 / config.sampleRate)
            } else {
                0
            },
            xruns = null,
            detail = detail,
        )
    }

    /** Silences every live native endpoint before its replacement opens. */
    fun stopForSwitch() {
        nativeOutputs.values.toList().forEach { output ->
            runCatching { output.releaseForSwitch() }
        }
        nativeOutputs.clear()
    }

    override fun release() {
        // NativeAudioOutput.release() detaches its handle immediately and
        // closes it on a daemon thread, so this loop is cheap even when the
        // sink is swapping providers under a playing track.
        nativeOutputs.values.toList().forEach { output -> runCatching { output.release() } }
        nativeOutputs.clear()
        decentOutputs.values.toList().forEach { output -> runCatching { output.release() } }
        decentOutputs.clear()
        HibyNativeTrackWriter.close(System.identityHashCode(this))
        hiRes.release()
        super.release()
    }

    private class NativeRegistration(
        val output: NativeAudioOutput,
        val isAudible: () -> Boolean,
    )

    companion object {
        /**
         * Buffer telemetry is always reported inside the 10-80 ms transport
         * band. A zero stays "not measured"; anything larger (a 4000 ms
         * decoder/prefetch buffer leaking into the sink row) is clamped.
         */
        internal fun clampBufferTelemetryMs(rawMs: Int): Int =
            if (rawMs <= 0) 0 else rawMs.coerceIn(MIN_BUFFER_TELEMETRY_MS, MAX_BUFFER_TELEMETRY_MS)

        private const val MIN_BUFFER_TELEMETRY_MS = 10
        private const val MAX_BUFFER_TELEMETRY_MS = 80

        private val nativeRegistrations = ConcurrentHashMap<Int, NativeRegistration>()
        private val mutableNativeTelemetry = MutableStateFlow<NativeOutputTelemetry?>(null)

        /** Live native endpoint facts; null means no native endpoint has reported them. */
        val nativeOutputTelemetry: StateFlow<NativeOutputTelemetry?> = mutableNativeTelemetry.asStateFlow()

        /** Polls the audible native stream without guessing any missing driver fact. */
        @JvmStatic
        fun refreshNativeOutputTelemetry() {
            val registration = nativeRegistrations.values.firstOrNull { registration ->
                runCatching { registration.isAudible() }.getOrDefault(false)
            } ?: nativeRegistrations.values.firstOrNull()
            if (registration == null) {
                mutableNativeTelemetry.value = null
                return
            }
            runCatching { publishNativeTelemetry(registration.output.telemetry()) }
        }

        private fun publishNativeTelemetry(value: NativeOutputTelemetry) {
            mutableNativeTelemetry.value = value
            ReferenceEngineLoader.markDriver(
                OutputDriverTelemetry(
                    driver = value.driverName,
                    sharing = when (value.sharing) {
                        NativeOutputSharing.SHARED -> "Shared"
                        NativeOutputSharing.EXCLUSIVE -> "Exclusive"
                        NativeOutputSharing.UNKNOWN -> "Not reported"
                    },
                    sampleRateHz = value.sampleRateHz ?: 0,
                    bitDepth = value.bitsPerSample ?: 0,
                    bufferMs = 0,
                    xruns = value.xruns,
                    detail = value.failure,
                ),
            )
        }
    }
}

/** HiBy native output with frame accounting in the emitted PCM clock domain. */
@OptIn(UnstableApi::class)
internal class HibyAudioOutput(
    private val config: AudioOutputProvider.OutputConfig,
    private val owner: Int,
    private val flushNative: (owner: Int, sampleRate: Int, channels: Int, sampleBits: Int, formatType: Int) -> Boolean =
        HibyNativeTrackWriter::flush,
    private val startNative: (Int) -> Unit = HibyNativeTrackWriter::start,
    private val pauseNative: (Int) -> Unit = HibyNativeTrackWriter::pause,
    private val stopNative: (Int) -> Unit = HibyNativeTrackWriter::stop,
    private val closeNative: (Int) -> Unit = HibyNativeTrackWriter::close,
    private val positionUsNative: () -> Long = HibyNativeTrackWriter::positionUs,
    private val volumeNative: (Int, Float) -> Unit = HibyNativeTrackWriter::setVolume,
    private val preferredDeviceNative: (Int, Int) -> Boolean = HibyNativeTrackWriter::setPreferredDevice,
    private val writeNative: (ByteBuffer, Int) -> Int = HibyNativeTrackWriter::write,
) : AudioOutput {
    private val listeners = CopyOnWriteArrayList<AudioOutput.Listener>()
    private var playbackParameters = PlaybackParameters.DEFAULT
    private var stalled = false
    private var released = false
    private var pendingDevice: AudioDeviceInfo? = null
    private var pendingDeviceId = 0

    private val channels: Int get() = Integer.bitCount(config.channelMask).coerceAtLeast(1)
    private val pcm: HibyPcmFormat
        get() = HibyPcmFormat.fromMedia3Encoding(config.encoding)
            ?: HibyPcmFormat(16, HibyPcmFormat.OFFICIAL_PCM_FORMAT_TYPE)

    override fun play() = startNative(owner)

    override fun pause() = pauseNative(owner)

    override fun write(
        buffer: ByteBuffer,
        encodedAccessUnitCount: Int,
        presentationTimeUs: Long,
    ): Boolean {
        if (released) return false
        // PCM uses the remaining bytes; the second Media3 argument is an
        // encoded access-unit count (normally one), not a byte count.
        val writable = buffer.remaining()
        val initialPosition = buffer.position()
        val slice = buffer.slice().apply { limit(writable) }
        // Keep the Media3 buffer's position in lockstep with native consumption.
        // The writer bounds its own retry (2000ms ceiling, 1ms backoff) and only
        // returns a negative result after that ceiling.
        val result = writeNative(slice, owner)
        buffer.position(initialPosition + slice.position())
        if (result < 0) {
            stalled = false
            throw AudioOutput.WriteException(result, true)
        }
        stalled = buffer.hasRemaining()
        return !stalled
    }

    override fun flush() {
        // Same-format flush drains + ring reset + streamStart inside the writer
        // (no configure/createTrack); a different format reconfigures there.
        check(flushNative(owner, config.sampleRate, channels, pcm.sampleBits, pcm.formatType)) {
            "HiBy native output could not be flushed for the current format"
        }
        stalled = false
    }

    override fun stop() = stopNative(owner)

    override fun release() {
        if (released) return
        released = true
        closeNative(owner)
        listeners.forEach { it.onReleased() }
    }

    override fun setVolume(volume: Float) {
        // Routed to the HiBy hardware/digital volume rule by the writer; never
        // stack a second software gain on the native PCM.
        volumeNative(owner, volume)
    }

    override fun isOffloadedPlayback(): Boolean = false
    override fun getAudioSessionId(): Int = config.audioSessionId
    override fun getSampleRate(): Int = config.sampleRate
    override fun getBufferSizeInFrames(): Long {
        val frameBytes = channels * pcm.bytesPerSample
        // Fallback is 10ms of audio (sampleRate/100 frames), not 50ms.
        val bufferBytes = config.bufferSize.takeIf { it > 0 } ?: (config.sampleRate / 100) * frameBytes
        return bufferBytes.toLong() / frameBytes
    }

    override fun getPositionUs(): Long = positionUsNative()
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
    // Offload is never enabled for this output; end-of-stream must not stop it.
    override fun setOffloadEndOfStream() = Unit
    override fun attachAuxEffect(effectId: Int) = Unit
    override fun setAuxEffectSendLevel(level: Float) = Unit
    override fun setPreferredDevice(device: AudioDeviceInfo?) {
        // Stores the pending device and schedules a reconfigure only when the
        // device id actually changed; never throws.
        val id = device?.id ?: 0
        if (id != pendingDeviceId) {
            pendingDevice = device
            pendingDeviceId = id
            preferredDeviceNative(owner, id)
        }
    }

    override fun canReuseAudioOutput(
        outputConfig: AudioOutputProvider.OutputConfig,
        formatConfig: AudioOutputProvider.FormatConfig,
        otherOutputConfig: AudioOutputProvider.OutputConfig,
    ): Boolean {
        val fixedRate = AppSettings.hibyFixedOutputRateHz.value
        return outputConfig.encoding == otherOutputConfig.encoding &&
            HibyPcmFormat.fromMedia3Encoding(outputConfig.encoding) ==
            HibyPcmFormat.fromMedia3Encoding(otherOutputConfig.encoding) &&
            outputConfig.sampleRate == otherOutputConfig.sampleRate &&
            outputConfig.channelMask == otherOutputConfig.channelMask &&
            !otherOutputConfig.isOffload &&
            !otherOutputConfig.isTunneling &&
            // With a forced output rate, reuse only when both streams sit at it.
            (fixedRate <= 0 || (outputConfig.sampleRate == fixedRate && otherOutputConfig.sampleRate == fixedRate))
    }
}
