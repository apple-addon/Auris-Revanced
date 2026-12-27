package com.music.bitchord.playback.audio

import android.util.Log
import android.os.SystemClock
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import androidx.media3.common.util.UnstableApi
import androidx.media3.common.util.Util
import androidx.media3.exoplayer.audio.AudioSink
import androidx.media3.exoplayer.audio.DefaultAudioSink
import androidx.media3.exoplayer.audio.ForwardingAudioSink
import com.music.bitchord.BuildConfig
import com.music.bitchord.data.TrackLog
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.ui.audiophile.OutputSampleFormat
import com.music.bitchord.ui.audiophile.usbOutputProfile
import com.music.bitchord.playback.AudioOutputStatus
import com.music.bitchord.playback.audio.usb.DirectAudioOutput
import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.audio.drivers.OutputDriverTelemetry
import com.music.bitchord.playback.audio.drivers.withPacking
import com.music.bitchord.playback.reference.ReferenceEngineLoader
import com.music.bitchord.playback.reference.UnifiedAudioGraphRouter
import com.music.bitchord.playback.usb.ExclusiveUsbOutput
import java.nio.ByteBuffer
import java.nio.ByteOrder
import kotlin.math.pow

/**
 * Precision audio sink intercepting decoder PCM buffers before Media3's internal
 * processing pipeline can bypass BitChord's custom DSP chain.
 *
 * Architecture:
 * - In Precision Mode (for all supported linear PCM sources):
 *   decoder PCM -> PcmBoundary.decode -> AudioBlock (Float32) -> DspChain (Spatial -> EQ -> Transition)
 *   -> PcmBoundary.encode -> delegate [DefaultAudioSink].
 *   Internal DSP precision and AudioTrack output precision are independent:
 *   - Float-capable route ([enableFloatOutput] is true and the delegate opens float natively):
 *     encodes to Float32 PCM -> delegate [DefaultAudioSink] (configured for Float32).
 *   - PCM16-only route ([enableFloatOutput] is false or unsupported by route/hardware):
 *     encodes to PCM16 -> delegate [DefaultAudioSink] (configured for PCM16).
 *
 *   Downstream, custom processors are excluded from [DefaultAudioSink]'s internal processor chain,
 *   guaranteeing ZERO duplicate processing, while SilenceSkipping and Sonic processors remain functional.
 *
 *   With every DSP stage idle and matching input/output encodings, the decoder's
 *   buffer is handed to the delegate untouched: the decode and re-encode would
 *   have reproduced it byte for byte, so the cheapest correct path is no path.
 *
 * - In Fallback/Legacy Mode (for non-linear PCM sources — a passthrough or offload
 *   bitstream): decoder buffers pass straight through to [DefaultAudioSink]. Nothing
 *   here can process a compressed stream, and nothing here pretends to.
 *
 * ## Output encoding
 *
 * [DefaultAudioSink] has exactly two linear-PCM output encodings: float, and 16-bit.
 * Its `configure` puts `ToInt16PcmAudioProcessor` in the chain for every input
 * encoding whenever float output is off, and `ToFloatPcmAudioProcessor` when it is
 * on. There is no 24-bit or 32-bit AudioTrack path through it, so asking for one
 * gets a silent downconvert rather than what was asked for — which is why
 * [resolveTargetEncoding] only ever answers float or 16-bit, however high-res the
 * route claims to be.
 *
 * Float is checked with [AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY] rather than
 * `supportsFormat`, which is too weak to be a gate: with float output disabled,
 * `getFormatSupport` rewrites a float format to 16-bit and still answers
 * SUPPORTED_WITH_TRANSCODING, so `supportsFormat` says "yes" about a track it is
 * going to downconvert.
 *
 * Threading & Buffer Contract:
 * - Steady-state execution avoids heap allocations by reusing an audio-thread-owned [AudioBlock]
 *   and a native-order [outputByteBuffer].
 * - Partial delegate consumption is fully supported: when [delegate] returns false, the exact same
 *   [outputByteBuffer] instance is retained and drained on subsequent ticks before accepting new input.
 */
@androidx.annotation.OptIn(UnstableApi::class)
class PrecisionAudioSink(
    private val delegate: AudioSink,
    val dspChain: DspChain,
    private val enableFloatOutput: Boolean,
    val directAudioOutput: DirectAudioOutput? = null,
    private val preferredOutputEncodingProvider: ((Format) -> PcmEncoding?)? = null,
    /**
     * True when a granted USB DAC is present, even if the graph route is
     * momentarily between topologies. The decent UAC2 terminal accepts
     * integer PCM only, so this keeps the target encoding integer during a
     * PURE -> UNIFIED rebuild instead of selecting Float32 and failing.
     */
    private val usbOutputExpected: () -> Boolean = { false },
    /**
     * Whether this sink is the one the listener can currently hear.
     *
     * A crossfade keeps two players alive, each with its own sink, both writing
     * into the process-wide [AudioOutputStatus]. Without this the idle one wins
     * the race regularly — its `reset` publishes "not exact" over the audible
     * player's verdict, and its `configure` publishes the *next* track's format
     * as though it were the playing one. Telemetry is therefore the audible
     * sink's to write; the spare stays quiet.
     */
    private val isAudible: () -> Boolean = { true },
    /**
     * Whether the listener has asked for bit-perfect output — see
     * [com.music.bitchord.data.settings.AppSettings.bitPerfect]. Read per
     * decoder buffer, so a switch flipped mid-track stops altering the next
     * buffer instead of waiting for the next configure.
     */
    private val bitPerfect: () -> Boolean = { false },
    /**
     * The userspace usbdevfs session, when the listener has granted USB access
     * and the DAC is attached. Ported from LastWave: it writes isochronous
     * URBs straight to the endpoint, so AudioFlinger and the system mixer are
     * not in the path at all — the part [BitPerfectMixer] can only ask the
     * Android 14 mixer to do.
     */
    private val exclusiveUsb: ExclusiveUsbOutput? = null,
    /** The level last handed to the DAC, so it is only sent when it changes. */
    @Volatile private var exclusiveLevelApplied: Float = Float.NaN,
    /**
     * Whether exclusive USB output should be attempted for the next configure.
     * Same switch as [bitPerfect]; separate so the caller decides the route.
     */
    private val exclusiveWanted: () -> Boolean = { false },
    /** Source bit depth, for float decodes that cannot name their own. */
    private val bitDepthHint: () -> Int? = { null },
    /**
     * The output router. When set, the sink targets the USB DAC's integer
     * depth on the USB routes and Android's own format otherwise.
     */
    private val graphRouter: UnifiedAudioGraphRouter? = null,
) : ForwardingAudioSink(delegate) {

    /** Whether the precision Float32 DSP path is currently active for the configured format. */
    var isPrecisionActive: Boolean = false
        private set

    /** The PCM encoding format of the incoming decoder buffers when precision mode is active. */
    var inputPcmEncoding: PcmEncoding? = null
        private set

    /** The target PCM encoding format written to [delegate] when precision mode is active. */
    var targetOutputEncoding: PcmEncoding? = null
        private set

    /** The format passed to the most recent [configure] invocation. */
    var activeFormat: Format? = null
        private set

    /**
     * The mastered depth of the song whose decoded audio arrives next, set by
     * this sink's renderers from the song's encoded format ([noteDecoderInput]).
     * The renderer sees the new song's format on the playback thread before its
     * first decoded buffer configures this sink, so it never describes the
     * previous song.
     */
    @Volatile private var pendingSourceBits: Int? = null

    /** The mastered depth of the configured song, or null when unknown (lossy). */
    private var activeSongBits: Int? = null

    /** The last configure's input, kept for a mid-song depth switch. */
    private var lastSinkConfig: AudioSink.AudioSinkConfig? = null

    /** When a mid-song depth switch started waiting for the DAC queue; 0 when not waiting. */
    private var depthSwitchWaitSinceMs = 0L

    /** Android's output refused 24-bit for this song; it stays at 16 until the next one. */
    private var depthUpgradeRefused = false

    /** Called by this sink's renderers with each new song's encoded format. */
    fun noteDecoderInput(format: Format) {
        pendingSourceBits = SourceBitDepth.of(format)
    }

    private var processCounter: Long = 0L

    /** What [bitPerfect] said when the last buffer was processed. */
    private var dspBypassLatched = false

    /**
     * Whether this configure is actually rendering through the userspace USB
     * session. Only the renderer thread flips it, except for [reset]/[flush]
     * which Media3 also calls on that thread.
     */
    @Volatile private var exclusiveActive = false
    /**
     * The AudioTrack is configured only as an idle standby at a rate Android
     * accepts, because the track's own rate (352.8/384 kHz…) is above what
     * this phone's mixer takes. Audio for it goes to the USB DAC only; it
     * must never reach that standby, which would play it at the wrong speed.
     */
    @Volatile private var delegateStandbyOnly = false

    /** Set by [playToEndOfStream] once the exclusive stream has all its PCM. */
    private var exclusiveEnded = false

    /** Whether the renderer currently wants audio — used when leaving exclusive. */
    private var playing = false

    /** One adoption attempt per configured track; a failed claim is not retried per buffer. */
    private var lastExclusiveAttemptMs = 0L

    /** Fast-build diagnostics: what reaches the sink, and at what gain. */
    private var lastPcmProbeUs = 0L
    private var lastSinkVolume = Float.NaN

    /** The player's level (fades, ducking), which the DAC path applies itself. */
    private var requestedVolume = 1f
    private var lastEntryLogMs = 0L

    /** Last value actually forwarded to the delegate, for the seek fade-out. */
    private var lastEffectiveVolume = 1f

    /**
     * Set when the exclusive open failed for a reason retrying cannot fix
     * (wrong clock, no matching alt). Without it the 5 s retry loop keeps
     * pausing and flushing the working AudioTrack, which is heard as a
     * dropout — and would fix nothing.
     */
    private var exclusiveAdoptionSuppressed = false

    /** Source sample rate of the configured format, for timestamping input frames. */
    private var configuredSampleRate: Int = 0
    /** Rate the delegate/AudioTrack is actually configured for (L6 output rate). */
    private var configuredOutputRate: Int = 0
    private val quantizer = AurisDspQuantizer()
    private var quantizerRate = 0
    private var quantizerChannels = 0
    private var quantizerScratch = ByteArray(0)
    private val resampler = AurisDspResampler()

    // ---- DSD Remastering (Settings › Audio › Bit Perfect) ----
    /** Wanted for the configured track; used only if the DAC takes a DSD stream. */
    private var remasterPlan: DsdRemasterPlan? = null
    /** Live while the exclusive session carries the remastered DSD stream. */
    private var remasterStage: DsdRemasterStage? = null
    /** Processed PCM -> 8x base rate for the modulator (separate from L6 SoX). */
    private val remasterResampler = AurisDspResampler()
    private var remasterOut = FloatArray(0)
    private var remasterPending: ByteBuffer? = null
    private var remasterPendingTimeUs: Long = C.TIME_UNSET
    private var resamplerFilterKey: Triple<Float, Boolean, Boolean>? = null
    private var resamplerChannels = 2

    private fun com.music.bitchord.ui.audiophile.ResamplerSettingsState.filterKey() = Triple(
        cutoffFrequencyPercent,
        phase == com.music.bitchord.ui.audiophile.ResamplerPhase.MINIMUM,
        steepFilterEnabled,
    )
    private var resamplingActive = false
    private var resampledBlock: AudioBlock = AudioBlock(
        channelCount = AudioBlock.DEFAULT_CHANNELS,
        capacityFrames = DEFAULT_CAPACITY_FRAMES,
    )

    /** The volume application point last published, for the pipeline readout. */
    @Volatile private var publishedVolumeApplication: VolumeApplication? = null
    @Volatile private var publishedVolumeGain: Float = -1f
    @Volatile private var publishedVolumeOffsetDb: Double? = null
    @Volatile private var publishedVolumeOutputDb: Double? = null

    private var audioBlock: AudioBlock = AudioBlock(
        channelCount = AudioBlock.DEFAULT_CHANNELS,
        capacityFrames = DEFAULT_CAPACITY_FRAMES,
    )

    private var outputByteBuffer: ByteBuffer = ByteBuffer.allocateDirect(0).order(ByteOrder.nativeOrder())

    /**
     * A decoder buffer the pass-through below handed to the delegate which the
     * delegate did not finish taking.
     *
     * The renderer hands the same buffer back on the next call, so nothing is
     * copied here — that would give back the entire cost the pass-through
     * exists to avoid. It is kept only so [hasPendingData] and [isEnded] can
     * answer for the bytes the delegate still holds.
     */
    private var passthroughBuffer: ByteBuffer? = null
    private var passthroughPresentationTimeUs: Long = C.TIME_UNSET
    private var passthroughAccessUnitCount: Int = 0

    private var pendingPresentationTimeUs: Long = C.TIME_UNSET
    private var pendingAccessUnitCount: Int = 0

    /**
     * Frames already emitted from the decoder buffer currently being drained,
     * and the timestamp that identifies it.
     *
     * Kept across calls rather than per call because backpressure splits one
     * buffer over several: when the delegate refuses a sub-block, the renderer
     * hands the same partially-consumed buffer back with its *original*
     * presentation time, and a per-call counter would restart at zero and
     * re-issue a timestamp already used.
     */
    private var timestampedInputTimeUs: Long = C.TIME_UNSET
    private var framesEmittedForInput: Long = 0L

    /**
     * Whether audio has flowed since the last flush — which is what tells a
     * gapless track boundary apart from a skip. Both reach [setOutputStreamOffsetUs],
     * but only a boundary arrives mid-stream, and only there is the chain's
     * "next track" the one actually starting.
     */

    /**
     * End of the last block the DSP chain processed, in the renderer's
     * timebase — the same one [getCurrentPositionUs] answers in, so the gap
     * between the two is how far ahead of the speaker the chain is running.
     */
    private var processedEndUs: Long = C.TIME_UNSET

    /** The decoder's own format while a wide layout is folded to stereo for the engine. */
    private var foldFrom: Format? = null

    /** The folded copy of the buffer the renderer is offering; kept until it is all taken. */
    private var foldedBuffer: ByteBuffer? = null
    private var foldScratch: ByteBuffer = ByteBuffer.allocateDirect(0)

    /**
     * Dolby's decoder on some phones answers in 7.1.4: twelve channels, more
     * than the engine or any phone output takes. Folded to stereo Float32
     * first, it is an ordinary song to everything after, effects included;
     * folded after the engine, as it was, every effect was skipped.
     */
    /** The sound as it leaves the decoder, or null for a bitstream. */
    private var decoded: Format? = null
    private var notedUs = Long.MIN_VALUE

    override fun setOutputStreamOffsetUs(outputStreamOffsetUs: Long) {
        dspChain.lane.clock.songStartsUs = outputStreamOffsetUs
        super.setOutputStreamOffsetUs(outputStreamOffsetUs)
    }

    override fun configure(audioSinkConfig: AudioSink.AudioSinkConfig) {
        val leadIn = audioSinkConfig.format.encoderDelay
        if (leadIn > 0 && dspChain.lane.gate.midSong) {
            // Media3 cuts a file's lead-in off the first sound it is given, wherever in the song that is. Entered in
            // the middle this was music: the other version came 0.07 s early (recorded on the POCO, 2026-12-27).
            TrackLog.d("BitChord", "entered in the middle: a lead-in of $leadIn samples is not cut")
            return configure(
                AudioSink.AudioSinkConfig.Builder(audioSinkConfig.format.buildUpon().setEncoderDelay(0).build())
                    .setTimeline(audioSinkConfig.timeline)
                    .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
                    .build(),
            )
        }
        val format = audioSinkConfig.format
        decoded = format.takeIf { it.sampleMimeType == null || it.sampleMimeType == MimeTypes.AUDIO_RAW }
        foldedBuffer = null
        val wide = format.channelCount > MAX_CHANNELS &&
            (format.sampleMimeType == null || format.sampleMimeType == MimeTypes.AUDIO_RAW) &&
            StereoFold.folds(format.pcmEncoding)
        foldFrom = format.takeIf { wide }
        configureEngine(
            if (!wide) {
                audioSinkConfig
            } else {
                AudioSink.AudioSinkConfig.Builder(
                    format.buildUpon()
                        .setChannelCount(StereoFold.CHANNELS)
                        // The decoder's mask names twelve speakers; kept beside
                        // a count of two, Media3 refuses to build the format.
                        .setChannelMask(Format.NO_VALUE)
                        .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                        .build(),
                )
                    .setTimeline(audioSinkConfig.timeline)
                    .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
                    .build()
            },
        )
    }

    private fun foldToStereo(input: ByteBuffer, from: Format): ByteBuffer {
        val frames = input.remaining() / (from.channelCount * StereoFold.bytesPerSample(from.pcmEncoding))
        val bytes = frames * StereoFold.CHANNELS * 4
        if (foldScratch.capacity() < bytes) foldScratch = ByteBuffer.allocateDirect(bytes)
        val output = foldScratch.order(ByteOrder.nativeOrder())
        output.clear()
        StereoFold.forEachFrame(input, from.channelCount, from.pcmEncoding) { left, right ->
            output.putFloat(left)
            output.putFloat(right)
        }
        output.flip()
        return output
    }

    private fun configureEngine(audioSinkConfig: AudioSink.AudioSinkConfig) {
        delegateStandbyOnly = false
        val format = audioSinkConfig.format
        // Integer PCM names its own depth; Float32 carries the depth the
        // renderer read from the song's encoded format.
        val songBits = sourceIntegerBits(format)
            ?: pendingSourceBits.takeIf { format.pcmEncoding == C.ENCODING_PCM_FLOAT }
        // A reconfigure to a new format lets the old session go first: it
        // would be fed the wrong clock. The same format again (a gapless next
        // track, repeat-one) keeps it: the USB session reuses the running
        // stream after checking the DAC clock, so the boundary has no gap and
        // the queued tail of the last track still plays out.
        if (exclusiveActive) {
            // A song of another depth needs the DAC in another mode, even at
            // the same rate and decoder format.
            if (sameExclusiveStream(activeFormat, format) && activeSongBits == songBits) {
                // Adopted again below through the session's reuse check; if
                // exclusive is not wanted for this format the check after the
                // log line closes it.
                exclusiveActive = false
                exclusiveEnded = false
            } else {
                leaveExclusiveUsb(resume = false)
            }
        }
        TrackLog.i(
            "AUDIO_OUT",
            "sink configure probe=${BuildConfig.AUDIO_PROBE} mime=${format.sampleMimeType} " +
                "pcm=${format.pcmEncoding} sr=${format.sampleRate} ch=${format.channelCount}",
        )
        // The endpoint is shared by the A/B crossfade sinks. Only the audible
        // one may keep or close it; the standby configuring early is what
        // used to retune the DAC under the track that was still playing.
        if (!exclusiveActive && isAudible() &&
            !(exclusiveWanted() && shouldActivatePrecision(format) && format.channelCount in 1..MAX_CHANNELS)
        ) {
            runCatching { exclusiveUsb?.reset() }
        }
        exclusiveEnded = false
        lastExclusiveAttemptMs = 0L
        exclusiveAdoptionSuppressed = false
        // The level is pushed to the session again after every configure:
        // the session may have been torn down and opened afresh, and its own
        // level starts from the app's.
        exclusiveLevelApplied = Float.NaN
        activeFormat = format
        activeSongBits = songBits
        lastSinkConfig = audioSinkConfig
        depthSwitchWaitSinceMs = 0L
        depthUpgradeRefused = false

        if (shouldActivatePrecision(format)) {
            val encoding = mapToPcmEncoding(format.pcmEncoding)
            if (encoding != null) {
                val sampleRate = format.sampleRate
                val channelCount = format.channelCount

                // 1. Configure the Float32 DSP chain at the source rate. EQ,
                //    tone, MSEB, reverb, compressor and limiter always run on
                //    the source clock (L1-L5).
                dspChain.configure(sampleRate, channelCount)
                closeRemaster()
                remasterPlan = if (dsdModeFor(format) == null) {
                    DsdRemasterPlan.resolve(
                        settings = AppSettings.audiophileAudioState.value.bitPerfect,
                        sourceRateHz = sampleRate,
                        outputMode = AppSettings.dsdOutputMode.value,
                        packing = AppSettings.audiophileAudioState.value.advancedTweaks.dsdPackingMode,
                    )
                } else {
                    null
                }

                // 2. Ensure internal buffers are sized for max frames and channel count
                ensureBuffers(channelCount)
                configuredSampleRate = sampleRate

                // 2b. Resolve the L6 SoX state. Bypass, Source and an already
                //     matching target all return the source rate and never
                //     touch a sample. Bit-perfect is raw by definition.
                val resamplerSettings = AppSettings.audiophileAudioState.value.resampler
                val usbProfile = AppSettings.audiophileAudioState.value.usbOutputProfile()
                val usbProfileActive = !bitPerfect() &&
                    (usbOutputExpected() ||
                        graphRouter?.currentRoute() in setOf(
                            UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB,
                            UnifiedAudioGraphRouter.GraphRoute.DSP_TO_USB,
                        ))
                // The active output's profile decides the rate: USB DAC when the
                // usbdevfs path is expected, otherwise the device that sounds.
                val rateProfile = if (usbProfileActive) {
                    com.music.bitchord.playback.ActiveOutputProfile.current()
                        ?.takeIf { it.kind == com.music.bitchord.ui.audiophile.OutputDeviceKind.USB_DAC ||
                            it.kind == com.music.bitchord.ui.audiophile.OutputDeviceKind.NAMED }
                        ?: usbProfile
                } else {
                    com.music.bitchord.playback.ActiveOutputProfile.current()
                }
                val autoTarget = if (resamplerSettings.type ==
                    com.music.bitchord.ui.audiophile.ResamplerType.SOX
                ) resamplerSettings.targetRateHz else 0
                val requestedRate = OutputRateResolver.resolve(
                    trackRateHz = sampleRate,
                    choiceHz = rateProfile?.sampleRateHz ?: 0,
                    followTrackForced = AppSettings.audiophileAudioState.value.bitPerfect.followTrackSampleRate,
                    allowedHz = rateProfile?.allowedSampleRatesHz.orEmpty(),
                    supportedHz = if (usbProfileActive) {
                        exclusiveUsb?.supportedHardwareRatesHz()?.takeIf { it.isNotEmpty() }
                    } else {
                        null
                    },
                    baseRateSync = rateProfile?.baseRateSynchronousScaling == true,
                    autoTargetHz = autoTarget,
                )
                // Bit Perfect bypasses everything (no resampling); DoP/raw DSD
                // carriers are never resampled.
                resamplingActive = !bitPerfect() && dsdModeFor(format) == null &&
                    requestedRate > 0 && requestedRate != sampleRate
                configuredOutputRate = if (resamplingActive) requestedRate else sampleRate
                if (resamplingActive) {
                    resamplerFilterKey = resamplerSettings.filterKey()
                    resamplerChannels = channelCount
                    resampler.configure(
                        inputRate = sampleRate,
                        outputRate = configuredOutputRate,
                        channels = channelCount,
                        cutoffPercent = resamplerSettings.cutoffFrequencyPercent,
                        phase = resamplerSettings.phase.engineCode(),
                        steep = resamplerSettings.steepFilterEnabled,
                    )
                    val outputCapacity = kotlin.math.ceil(
                        audioBlock.capacityFrames.toDouble() * configuredOutputRate / sampleRate,
                    ).toInt() + 64
                    if (resampledBlock.channelCount != channelCount ||
                        resampledBlock.capacityFrames < outputCapacity
                    ) {
                        resampledBlock = AudioBlock(
                            channelCount = channelCount,
                            capacityFrames = outputCapacity,
                        )
                    } else {
                        resampledBlock.reset(0)
                    }
                } else {
                    resampler.release()
                    resampledBlock.reset(0)
                }
                ensureOutputCapacity(
                    maxOf(audioBlock.capacityFrames, resampledBlock.capacityFrames),
                    channelCount,
                )
                val scratchBytes = maxOf(audioBlock.capacityFrames, resampledBlock.capacityFrames) *
                    channelCount * 3
                if (quantizerScratch.size < scratchBytes) quantizerScratch = ByteArray(scratchBytes)
                val resamplerLabel = if (resamplingActive) {
                    "SoX VHQ ${formatRateLabel(sampleRate)} → " +
                        "${formatRateLabel(configuredOutputRate)} · " +
                        String.format(
                            java.util.Locale.US,
                            "%.1f%% %s",
                            resamplerSettings.cutoffFrequencyPercent,
                            if (resamplerSettings.phase ==
                                com.music.bitchord.ui.audiophile.ResamplerPhase.MINIMUM
                            ) "Minimum" else "Linear",
                        ) + if (resamplerSettings.steepFilterEnabled) " · Steep" else ""
                } else {
                    "Resampler: Bypassed"
                }
                if (isAudible()) AudioOutputStatus.publishResampler(resamplerLabel)

                // 3. Determine target output encoding. The delegate format is
                //    built at the L6 output rate so AudioTrack opens there.
                val floatFormat = format.buildUpon()
                    .setSampleRate(configuredOutputRate)
                    .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                    .build()
                val pcm16Format = format.buildUpon()
                    .setSampleRate(configuredOutputRate)
                    .setPcmEncoding(C.ENCODING_PCM_16BIT)
                    .build()

                val route = graphRouter?.currentRoute()
                val usbIntegerRoute = route == UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB ||
                    route == UnifiedAudioGraphRouter.GraphRoute.DSP_TO_USB ||
                    usbOutputExpected()
                val preferred = preferredOutputEncodingProvider?.invoke(format)
                val profileEncoding = usbProfile
                    ?.takeIf { usbProfileActive }
                    ?.sampleFormat
                    ?.toUsbPcmEncoding()
                val targetEncoding = when {
                    // An explicit USB profile format wins; Auto keeps the
                    // device-derived integer depth below.
                    usbIntegerRoute && profileEncoding != null -> profileEncoding
                    // A USB DAC gets the song's own depth: 16 as 16, 24 as
                    // 24, 32 as 32 (see [wireBitsForSong]).
                    usbIntegerRoute && songBits != null -> usbEncodingFor(wireBitsForSong(songBits))
                    // Depth unknown (lossy): the requested integer encoding.
                    // Never collapse a 24/32-bit USB DAC path to 16-bit.
                    usbIntegerRoute && preferred != null -> preferred
                    else -> resolveTargetEncoding(preferred = preferred, floatFormat = floatFormat)
                }

                // 4. Configure delegate DefaultAudioSink at the L6 output rate.
                val delegateFormat = format.buildUpon()
                    .setSampleRate(configuredOutputRate)
                    .setPcmEncoding(targetEncoding.toMedia3PcmEncoding())
                    .build()

                val delegateConfig = AudioSink.AudioSinkConfig.Builder(delegateFormat)
                    .setPreferredBufferSizeOverride(profileBufferBytes(audioSinkConfig, configuredOutputRate, channelCount, targetEncoding))
                    .setOutputChannelMapping(audioSinkConfig.outputChannelMapping)
                    .setTimeline(audioSinkConfig.timeline)
                    .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
                    .build()

                try {
                    delegate.configure(delegateConfig)
                    inputPcmEncoding = encoding
                    targetOutputEncoding = targetEncoding
                    isPrecisionActive = true
                    publishTelemetry(encoding, targetEncoding)
                    logConfig(
                        precisionActive = true,
                        inputEncoding = encoding.name,
                        sampleRate = sampleRate,
                        channelCount = channelCount,
                        targetOutputEncoding = targetEncoding.name,
                        enableFloatOutput = enableFloatOutput,
                        delegateEncoding = delegateFormat.pcmEncoding,
                        outputRate = configuredOutputRate,
                        resampler = resamplerLabel,
                    )
                    if (startExclusiveIfWanted(format, configuredOutputRate)) {
                        exclusiveAdoptionSuppressed = true
                    }
                    requireExclusiveForRawDsd(format)
                    return
                } catch (e: Exception) {
                    // A rate Android's mixer refuses (above its maximum) can
                    // still go to a USB DAC that takes it. The AudioTrack is
                    // then only an idle standby; the DAC gets the audio.
                    if (exclusiveWanted() && exclusiveUsb?.canOpen() == true) {
                        val standbyRate = if (configuredOutputRate % 11_025 == 0) 44_100 else 48_000
                        val standbyFormat = format.buildUpon()
                            .setSampleRate(standbyRate)
                            .setPcmEncoding(C.ENCODING_PCM_16BIT)
                            .build()
                        delegate.configure(
                            AudioSink.AudioSinkConfig.Builder(standbyFormat)
                                .setOutputChannelMapping(audioSinkConfig.outputChannelMapping)
                                .setTimeline(audioSinkConfig.timeline)
                                .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
                                .build(),
                        )
                        inputPcmEncoding = encoding
                        targetOutputEncoding = targetEncoding
                        isPrecisionActive = true
                        delegateStandbyOnly = true
                        publishTelemetry(encoding, targetEncoding)
                        if (!isAudible()) return
                        if (startExclusiveIfWanted(format, configuredOutputRate)) {
                            exclusiveAdoptionSuppressed = true
                        }
                        if (exclusiveActive) {
                            Log.i(TAG, "${configuredOutputRate} Hz is above Android's output; USB DAC only (AudioTrack idle at $standbyRate Hz)")
                            return
                        }
                        delegateStandbyOnly = false
                        throw AudioSink.ConfigurationException(
                            "PCM FAILED: ${configuredOutputRate} Hz is above what Android's output takes, and the USB DAC " +
                                "session did not start (${exclusiveUsb?.lastFailureReason ?: "no reason given"})",
                            format,
                        )
                    }
                    requireExclusiveForRawDsd(format)
                    // If the Float32 delegate config failed, try PCM16 before aborting precision
                    if (targetEncoding != PcmEncoding.PCM_16BIT) {
                        try {
                            val fallbackPcm16Config = AudioSink.AudioSinkConfig.Builder(pcm16Format)
                                .setPreferredBufferSizeOverride(profileBufferBytes(audioSinkConfig, configuredOutputRate, channelCount, PcmEncoding.PCM_16BIT))
                                .setOutputChannelMapping(audioSinkConfig.outputChannelMapping)
                                .setTimeline(audioSinkConfig.timeline)
                                .setMediaPeriodId(audioSinkConfig.mediaPeriodId)
                                .build()
                            delegate.configure(fallbackPcm16Config)
                            inputPcmEncoding = encoding
                            targetOutputEncoding = PcmEncoding.PCM_16BIT
                            isPrecisionActive = true
                            publishTelemetry(encoding, PcmEncoding.PCM_16BIT)
                            logConfig(
                                precisionActive = true,
                                inputEncoding = encoding.name,
                                sampleRate = sampleRate,
                                channelCount = channelCount,
                                targetOutputEncoding = PcmEncoding.PCM_16BIT.name,
                                enableFloatOutput = enableFloatOutput,
                                delegateEncoding = pcm16Format.pcmEncoding,
                                outputRate = configuredOutputRate,
                                resampler = resamplerLabel,
                            )
                            if (startExclusiveIfWanted(format, configuredOutputRate)) {
                                exclusiveAdoptionSuppressed = true
                            }
                            requireExclusiveForRawDsd(format)
                            return
                        } catch (e2: Exception) {
                            requireExclusiveForRawDsd(format)
                            // Delegate configuration failed completely; fall back safely
                        }
                    }
                    isPrecisionActive = false
                    inputPcmEncoding = null
                    targetOutputEncoding = null
                    resamplingActive = false
                    resampler.release()
                    resampledBlock.reset(0)
                    configuredOutputRate = 0
                    if (isAudible()) AudioOutputStatus.publishResampler(null)
                }
            }
        }

        // Fallback / legacy mode: forward configuration unchanged. A passthrough
        // or offload bitstream reaches here, in which case nothing of ours is
        // altering samples — but nothing of ours can vouch for them either, and
        // no DSP stage can run on a stream that was never decoded to PCM.
        isPrecisionActive = false
        inputPcmEncoding = null
        targetOutputEncoding = null
        configuredSampleRate = 0
        configuredOutputRate = 0
        resamplingActive = false
        resampler.release()
        resampledBlock.reset(0)
        if (isAudible()) AudioOutputStatus.publishResampler(null)
        // Bit-perfect is a promise about decoded PCM; a bitstream that was
        // never decoded has nothing for it to promise.
        dspBypassLatched = false
        if (isAudible()) {
            AudioOutputStatus.publishOutputExactness(
                exact = false,
                detail = if (Util.isEncodingLinearPcm(format.pcmEncoding)) {
                    "${encodingLabel(format.pcmEncoding)} goes to Android as it is"
                } else {
                    "still encoded; Android decodes it"
                },
            )
            AudioOutputStatus.publishDsp(
                decoderOutputEncoding = null,
                dspFormat = "Legacy PCM",
                dspAvailable = false,
            )
        }
        requireExclusiveForRawDsd(format)
        delegate.configure(audioSinkConfig)
        logConfig(
            precisionActive = false,
            inputEncoding = format.pcmEncoding.toString(),
            sampleRate = format.sampleRate,
            channelCount = format.channelCount,
            targetOutputEncoding = "NONE",
            enableFloatOutput = enableFloatOutput,
            delegateEncoding = format.pcmEncoding,
        )
    }

    /**
     * Hands the configured track to the userspace USB session when the
     * listener asked for bit-perfect and a DAC has granted access.
     *
     * The Android delegate is configured first and then paused and flushed,
     * which is what LastWave does before claiming the endpoint: while
     * AudioFlinger still owns the DAC, the usbdevfs claim fails and the
     * session falls back onto the shared mixer path.
     *
     * @return true when the failure is definitive for this format, so the
     *   caller can stop retrying until the next configure.
     */
    private fun startExclusiveIfWanted(format: Format, outputRateHz: Int = format.sampleRate): Boolean {
        exclusiveActive = false
        // The crossfade standby must never claim the endpoint: its configure
        // runs while the outgoing track still owns the DAC.
        if (!isAudible()) return false
        val session = exclusiveUsb ?: return false
        if (!exclusiveWanted()) return false
        // The service arms the session on mode/DAC changes; arming again here
        // is idempotent and covers a grant arriving between those emissions.
        session.setWanted(true)
        if (format.channelCount !in 1..MAX_CHANNELS) {
            publishExclusiveUnavailable(
                "This track has ${format.channelCount} channels; the Android mixer stays in the path",
            )
            return false
        }
        // Nothing to try without a DAC that grants access. Pausing the
        // delegate first would cost a dropout for an attempt that cannot
        // even reach the endpoint.
        if (!session.canOpen()) {
            publishExclusiveUnavailable(null)
            return false
        }
        // LastWave's order: release the mixer's claim before opening usbdevfs.
        runCatching { delegate.pause() }
        runCatching { delegate.flush() }
        // A DSD file always leaves untouched as native DSD/DoP, in every mode:
        // DSD bits cannot pass through the PCM DSP, so they bypass it like
        // Bit Perfect does.
        val pure = bitPerfect() || dsdModeFor(format) != null
        // One Hybrid path: remastering follows the DSP. Perfect Bit Perfect
        // bypasses everything, remastering included.
        if (!pure && startRemaster(session, format)) return false
        val dsdMode = if (pure) dsdModeFor(format) else null
        // Bit-perfect sends the decoder's own bytes. Every other mode sends the
        // exact DSP output, so the exclusive endpoint must be configured for
        // that target encoding instead of the source encoding.
        val target = targetOutputEncoding
        val exclusiveRate = if (pure) format.sampleRate else outputRateHz
        val exclusiveFormat = format.buildUpon()
            .setSampleRate(exclusiveRate)
            .apply {
                if (!pure && target != null) setPcmEncoding(target.toMedia3PcmEncoding())
            }
            .build()
        val started = runCatching {
            session.configure(
                format = exclusiveFormat,
                bitDepthHint = when {
                    dsdMode == DsdOutputMode.DOP -> 24
                    dsdMode == DsdOutputMode.NATIVE_RAW -> 32
                    // The depth the DAC path picks when a track starts on it.
                    // [target] was chosen for whatever route the track began
                    // on — a track that started on the speaker carries the
                    // mixer's 32-bit target, and a DAC plugged in mid-track
                    // would then get 32-bit words for a 16- or 24-bit source.
                    !pure && target != null -> usbWireBitsFor(format) ?: target.bitDepth
                    else -> pureWireBits(format)
                },
                dsdMode = dsdMode,
            )
        }.getOrDefault(false)
        // A DAC that latched a different clock would get source-rate bytes fed
        // to the wrong rate. PCM may use the mixer fallback; raw DSD/DoP is
        // rejected by requireExclusiveForRawDsd instead of becoming noise.
        if (started && session.currentRateHz() != exclusiveRate) {
            val latched = session.currentRateHz()
            runCatching { session.reset() }
            publishExclusiveUnavailable(
                "DAC clock ${latched} Hz for a ${exclusiveRate} Hz stream; no resampling on this route",
            )
            if (playing) runCatching { delegate.play() }
            return true
        }
        if (!started) {
            publishExclusiveUnavailable(session.lastFailureReason)
            if (playing) runCatching { delegate.play() }
            return !session.failureIsRetryable()
        }
        exclusiveActive = true
        exclusiveUsb?.setFade(requestedVolume)
        exclusiveEnded = false
        if (isAudible()) {
            val bits = session.activeWireBits()
            val rate = session.currentRateHz()
            val wire = if (bits > 0) "$bits-bit" else "PCM"
            exclusivePure = pure
            publishExclusiveStatus(session)
            ReferenceEngineLoader.markDriver(
                OutputDriverTelemetry(
                    driver = "USB Exclusive (usbdevfs)",
                    sharing = "Exclusive",
                    sampleRateHz = rate,
                    bitDepth = bits,
                    bufferMs = 0,
                    xruns = 0,
                    detail = "$wire / $rate Hz direct to the DAC; AudioFlinger not in the path",
                ),
            )
        }
        Log.i(
            TAG,
            "exclusive USB active rate=${session.currentRateHz()}Hz wireBits=${session.activeWireBits()} " +
                "sourceRate=${format.sampleRate} enc=$inputPcmEncoding ch=${format.channelCount} AudioTrack=idle",
        )
        return false
    }

    /**
     * DSD Remastering: opens the DAC's DSD endpoint for [remasterPlan],
     * stepping down one DSD rate at a time when the DAC refuses a rate. Off,
     * or nothing the DAC takes: false, and the PCM route opens as before.
     */
    private fun startRemaster(session: ExclusiveUsbOutput, format: Format): Boolean {
        var plan = remasterPlan ?: return false
        if (!AurisDspNative.available) {
            publishRemasterStatus(null, "DSD Remastering: native DSP library unavailable")
            return false
        }
        while (true) {
            val carrier = format.buildUpon()
                .setSampleRate(plan.carrierRateHz)
                .setPcmEncoding(if (plan.wireBits == 24) C.ENCODING_PCM_24BIT else C.ENCODING_PCM_32BIT)
                .build()
            val started = runCatching {
                session.configure(format = carrier, bitDepthHint = plan.wireBits, dsdMode = plan.mode)
            }.getOrDefault(false)
            if (started && session.isDsdActive() && session.currentRateHz() == plan.carrierRateHz) {
                val stage = DsdRemasterStage(plan, format.channelCount)
                if (!stage.ok) {
                    stage.close()
                    runCatching { session.reset() }
                    publishRemasterStatus(null, "DSD Remastering: modulator failed to start")
                    return false
                }
                remasterResampler.configure(
                    inputRate = format.sampleRate,
                    outputRate = plan.intermediateRateHz,
                    channels = format.channelCount,
                    cutoffPercent = 99.7f,
                    phase = 0,
                )
                remasterStage = stage
                remasterPending = null
                exclusiveActive = true
                exclusiveUsb?.setFade(requestedVolume)
                exclusiveEnded = false
                exclusivePure = false
                publishExclusiveStatus(session)
                Log.i(TAG, "DSD remastering active: ${plan.label} carrier=${plan.carrierRateHz}Hz/${plan.wireBits}-bit src=${format.sampleRate}Hz")
                return true
            }
            if (started) runCatching { session.reset() }
            val reason = session.lastFailureReason ?: "DAC refused ${plan.label}"
            plan = plan.lower() ?: run {
                publishRemasterStatus(null, "DSD Remastering not possible on this DAC: $reason; playing PCM")
                return false
            }
            Log.w(TAG, "DSD remaster: $reason; trying ${plan.label}")
        }
    }

    private fun publishRemasterStatus(plan: DsdRemasterPlan?, failure: String?) {
        if (!isAudible()) return
        if (plan == null) {
            failure?.let { AudioOutputStatus.publishOutputExactness(exact = false, detail = it) }
            return
        }
        val detail = "DSD Remastering: ${plan.label} " +
            "(${plan.dsdBitRate / 1000.0} kHz 1-bit), 5th-order SDM after the DSP chain"
        AudioOutputStatus.publishOutputExactness(exact = false, detail = detail)
        AudioOutputStatus.publishExclusiveUsb(
            active = true,
            detail = "${plan.label} / carrier ${plan.carrierRateHz} Hz ${plan.wireBits}-bit via usbdevfs",
        )
        ReferenceEngineLoader.markDriver(
            OutputDriverTelemetry(
                driver = "USB Exclusive (usbdevfs)",
                sharing = "Exclusive",
                sampleRateHz = plan.carrierRateHz,
                bitDepth = plan.wireBits,
                bufferMs = 0,
                xruns = 0,
                detail = "DSD Remastering ${plan.label}; AudioFlinger not in the path",
            ),
        )
    }

    /**
     * The active output's Buffer Size for the AudioTrack: buffer ms × buffers.
     * The Normal preset keeps Android's own sizing (what Media3 picks).
     */
    private fun profileBufferBytes(
        config: AudioSink.AudioSinkConfig,
        rateHz: Int,
        channels: Int,
        encoding: PcmEncoding,
    ): Int {
        val profile = com.music.bitchord.playback.ActiveOutputProfile.current()
            ?: return config.preferredBufferSizeOverride
        if (profile.bufferPreset == com.music.bitchord.ui.audiophile.OutputBufferPreset.NORMAL ||
            rateHz <= 0 || channels <= 0
        ) return config.preferredBufferSizeOverride
        val bytesPerSample = when (encoding) {
            PcmEncoding.PCM_16BIT -> 2
            PcmEncoding.PCM_24BIT_PACKED -> 3
            else -> 4
        }
        val frames = rateHz.toLong() * profile.bufferMs * profile.bufferCount / 1000
        return (frames * channels * bytesPerSample).coerceIn(4_096L, 16L * 1024 * 1024).toInt()
    }

    private fun closeRemaster() {
        remasterStage?.close()
        remasterStage = null
        remasterPending = null
        remasterResampler.release()
    }

    /** The last block reached the DAC changed by the app (effects, resampling, dither). */
    private var blockAlteredOnWire = false
    private var exclusivePure = false
    private var publishedExclusiveAltered = false

    /** What the DAC is being sent, for the pipeline page: measured from the session, not the settings. */
    private fun publishExclusiveStatus(session: ExclusiveUsbOutput) {
        if (!isAudible()) return
        val bits = session.activeWireBits()
        val rate = session.currentRateHz()
        val wire = if (bits > 0) "$bits-bit" else "PCM"
        val altered = blockAlteredOnWire && !exclusivePure
        publishedExclusiveAltered = altered
        AudioOutputStatus.publishExclusiveFormat(
            encoding = when (bits) {
                16 -> C.ENCODING_PCM_16BIT
                24 -> C.ENCODING_PCM_24BIT
                else -> C.ENCODING_PCM_32BIT
            },
            sampleRateHz = rate,
            channelCount = activeFormat?.channelCount ?: 2,
        )
        remasterStage?.plan?.let {
            publishRemasterStatus(it, null)
            AudioOutputStatus.publishDsp(
                decoderOutputEncoding = inputPcmEncoding?.let { e -> encodingLabel(mapFromPcmEncoding(e)) },
                dspFormat = "Float32 RBJ cascade",
                dspAvailable = true,
                dspBypassed = false,
            )
            return
        }
        val songBits = activeSongBits ?: when (inputPcmEncoding) {
            PcmEncoding.PCM_16BIT -> 16
            PcmEncoding.PCM_32BIT -> 32
            else -> 24
        }
        val fits = songBits <= bits
        AudioOutputStatus.publishOutputExactness(
            exact = exclusivePure || (!altered && fits && foldFrom == null),
            detail = when {
                exclusivePure -> "USB exclusive: $wire / $rate Hz direct to the DAC"
                foldFrom != null -> "${foldFrom?.channelCount} Dolby channels mixed to stereo"
                altered -> "USB exclusive: the app's sound settings, sent at $wire / $rate Hz"
                !fits -> "$songBits-bit song cut to the $wire format picked on the DAC's page"
                else -> "USB exclusive: $wire / $rate Hz, samples unchanged"
            },
        )
        AudioOutputStatus.publishDsp(
            decoderOutputEncoding = foldFrom?.let { encodingLabel(it.pcmEncoding) }
                ?: inputPcmEncoding?.let { encodingLabel(mapFromPcmEncoding(it)) },
            dspFormat = if (exclusivePure) "Float32 (bypassed)" else "Float32 RBJ cascade",
            dspAvailable = true,
            dspBypassed = exclusivePure,
        )
        AudioOutputStatus.publishExclusiveUsb(
            active = true,
            detail = "$wire / $rate Hz via usbdevfs, AudioFlinger not in the path",
        )
    }

    /** The listener's level on the DAC session, and where it is applied, for the pipeline and the engine. */
    private fun syncExclusiveLevel(session: ExclusiveUsbOutput) {
        // On the exclusive route the PCM goes to the DAC untouched, and the
        // listener's level is applied by the session: as an offset on the
        // DAC's own volume control where it has one, and as a sample gain
        // where it does not. The samples stay bit-exact either way, and the
        // sound still gets quieter.
        val exclusiveLevel = AppSettings.playerVolume.value.coerceIn(0f, 1f)
        if (exclusiveLevel != exclusiveLevelApplied) {
            exclusiveLevelApplied = exclusiveLevel
            runCatching { session.setListenerLevel(exclusiveLevel) }
        }
        // The session applies the level either in the DAC's own control or
        // on the samples; either way the app is the one doing it.
        // A track change clears the page after this sink has reported, and an
        // effect can come or go mid-song: say it again when either happens.
        val shown = AudioOutputStatus.current.value
        if (shown.decoderOutputEncoding == null || !shown.exclusiveUsbActive ||
            shown.actualSampleRateHz != session.currentRateHz() ||
            (blockAlteredOnWire && !exclusivePure) != publishedExclusiveAltered
        ) {
            publishExclusiveStatus(session)
        }
        publishVolumeApplication(
            if (session.usesHardwareVolume()) {
                VolumeApplication.DAC_HARDWARE
            } else {
                VolumeApplication.APP_SOFTWARE
            },
            session.softwareGain(),
            ListenerVolumePolicy.offsetDb(exclusiveLevel),
            session.hardwareOutputLevelDb(),
        )
    }

    /** Sends packed DSD to the DAC; false = backpressure (keep [remasterPending]). */
    private fun writeRemaster(): ExclusiveOutcome {
        val pending = remasterPending ?: return ExclusiveOutcome.CONSUMED
        val stage = remasterStage ?: return ExclusiveOutcome.FALL_THROUGH
        val outcome = tryExclusiveProcessed(
            pending,
            remasterPendingTimeUs,
            if (stage.plan.wireBits == 24) PcmEncoding.PCM_24BIT_PACKED else PcmEncoding.PCM_32BIT,
        )
        if (outcome == ExclusiveOutcome.CONSUMED && !pending.hasRemaining()) remasterPending = null
        if (outcome == ExclusiveOutcome.FALL_THROUGH) {
            // The DAC went away: the PCM route takes over from the next buffer.
            closeRemaster()
        }
        return outcome
    }

    /** The DSP-processed equivalent of [tryExclusiveBuffer]. */
    private fun tryExclusiveProcessed(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        encoding: PcmEncoding,
    ): ExclusiveOutcome {
        val session = exclusiveUsb ?: return ExclusiveOutcome.FALL_THROUGH
        if (!exclusiveActive || !exclusiveWanted()) return ExclusiveOutcome.FALL_THROUGH
        if (session.isPaused()) return ExclusiveOutcome.BACKPRESSURE
        syncExclusiveLevel(session)
        if (session.write(
                buffer,
                presentationTimeUs,
                isFloatBuffer = encoding == PcmEncoding.PCM_FLOAT,
                rawPcmEncoding = encoding.toMedia3PcmEncoding(),
            )
        ) {
            exclusiveEnded = false
            return ExclusiveOutcome.CONSUMED
        }
        if (session.isStreamAlive()) return ExclusiveOutcome.BACKPRESSURE
        Log.w(TAG, "exclusive USB stopped during DSP; falling back (${session.lastFailureReason})")
        // A physical detach is recoverable at the same fingerprint once the
        // device is replugged and the grant returns; do not latch the refusal.
        exclusiveAdoptionSuppressed = false
        leaveExclusiveUsb(resume = true)
        return ExclusiveOutcome.FALL_THROUGH
    }

    /** Leaves the userspace session and re-reports the AudioTrack path. */
    /** Whether [next] would open the exact stream [current] is already running. */
    private fun sameExclusiveStream(current: Format?, next: Format): Boolean =
        current != null &&
            current.sampleMimeType == next.sampleMimeType &&
            current.sampleRate == next.sampleRate &&
            current.channelCount == next.channelCount &&
            current.pcmEncoding == next.pcmEncoding &&
            current.codecs == next.codecs &&
            dsdModeFor(current) == dsdModeFor(next) &&
            remasterStage == null

    private fun leaveExclusiveUsb(resume: Boolean) {
        val rate = configuredOutputRate.takeIf { it > 0 } ?: configuredSampleRate
        val bits = targetOutputEncoding?.bitDepth?.takeIf { it > 0 } ?: 16
        runCatching {
            ReferenceEngineLoader.markDriver(
                OutputDriverTelemetry(
                    driver = "AudioTrack",
                    sharing = "Shared",
                    sampleRateHz = rate,
                    bitDepth = bits,
                    bufferMs = 0,
                    xruns = 0,
                    detail = "USB exclusive released; Android mixer is the fallback",
                ),
            )
        }
        exclusiveActive = false
        exclusiveEnded = false
        runCatching { exclusiveUsb?.reset() }
        val input = inputPcmEncoding
        val output = targetOutputEncoding
        if (input != null && output != null) publishTelemetry(input, output)
        if (resume && playing) runCatching { delegate.play() }
    }

    private fun publishExclusiveUnavailable(reason: String?) {
        if (!isAudible()) return
        AudioOutputStatus.publishExclusiveUsb(
            active = false,
            detail = reason?.takeIf { it.isNotBlank() }
                ?: "USB exclusive unavailable; the Android mixer stays in the path",
        )
    }

    private fun requireExclusiveForRawDsd(format: Format) {
        if (!isAudible() || exclusiveActive || dsdModeFor(format) == null) return
        val reason = exclusiveUsb?.lastFailureReason?.takeIf { it.isNotBlank() }
            ?: "exclusive USB is not active"
        throw AudioSink.ConfigurationException(
            "INIT FAILED: raw DSD/DoP cannot enter the Android mixer ($reason); select PCM DSD output or fix the USB route",
            format,
        )
    }

    /**
     * The delegate, when it may be given audio. A standby AudioTrack (see
     * [delegateStandbyOnly]) is at the wrong rate: the track fails with the
     * real reason instead of playing at the wrong speed.
     */
    private fun audibleDelegate(): AudioSink {
        if (delegateStandbyOnly && !exclusiveActive) {
            throw AudioSink.WriteException(-1, activeFormat ?: Format.Builder().build(), false)
        }
        return delegate
    }

    private enum class ExclusiveOutcome { CONSUMED, BACKPRESSURE, FALL_THROUGH }

    /**
     * Takes over mid-track when the switch is flipped while a track plays,
     * the way LastWave adopts its exclusive session. Only the audible sink
     * may claim the endpoint; the idle half of a handoff must stay on
     * AudioTrack. One attempt per configured track: a refused claim should
     * not re-prompt or re-open on every buffer.
     */
    /**
     * Moves a 16-bit song to 24 bits on the DAC as soon as its samples start
     * being changed mid-song (EQ, an effect, tone, software volume), so the
     * change is not rounded back to 16 bits until the next track. The DAC's
     * queue plays out first, so no audio is lost; the listener hears one short
     * gap while the DAC switches alt settings. It never steps back down
     * mid-song: 16-bit samples carried in 24-bit words are still exact, and a
     * second gap would buy nothing. The next song starts at its own depth.
     *
     * Returns true while the switch waits for the queue or has just happened.
     * The caller then reports backpressure, so the renderer hands the same
     * buffer back and it is encoded at the new depth.
     */
    private fun upgradeWireDepthIfAltered(): Boolean {
        if (!exclusiveActive || !isAudible() || bitPerfect() || depthUpgradeRefused) return false
        if (targetOutputEncoding != PcmEncoding.PCM_16BIT) return false
        val songBits = activeSongBits ?: return false
        val format = activeFormat ?: return false
        if (dsdModeFor(format) != null || remasterStage != null || remasterPlan != null) return false
        if (wireBitsForSong(songBits) != 24) return false
        // A format picked on the DAC's page stays: the driver would only cut
        // the 24-bit samples back down, without dither or rounding.
        if (AppSettings.audiophileAudioState.value.usbOutputProfile()?.sampleFormat?.toUsbPcmEncoding() != null) return false
        if (outputByteBuffer.hasRemaining() || passthroughBuffer != null) return false
        val session = exclusiveUsb ?: return false
        if (session.isPaused()) return false
        val now = SystemClock.elapsedRealtime()
        if (session.queuedPcmBytes() > 0) {
            if (depthSwitchWaitSinceMs == 0L) depthSwitchWaitSinceMs = now
            if (now - depthSwitchWaitSinceMs < DEPTH_SWITCH_DRAIN_MS) return true
        }
        depthSwitchWaitSinceMs = 0L
        val sinkConfig = lastSinkConfig ?: return false
        val next = PcmEncoding.PCM_24BIT_PACKED
        // The idle fallback follows, so a session that dies later hands the
        // AudioTrack bytes in the encoding it was opened for. If Android's
        // output cannot take 24-bit, the song stays at 16 as it was.
        if (!delegateStandbyOnly) {
            val delegateFormat = format.buildUpon()
                .setSampleRate(configuredOutputRate)
                .setPcmEncoding(next.toMedia3PcmEncoding())
                .build()
            val reconfigured = runCatching {
                delegate.configure(
                    AudioSink.AudioSinkConfig.Builder(delegateFormat)
                        .setPreferredBufferSizeOverride(
                            profileBufferBytes(sinkConfig, configuredOutputRate, format.channelCount, next),
                        )
                        .setOutputChannelMapping(sinkConfig.outputChannelMapping)
                        .setTimeline(sinkConfig.timeline)
                        .setMediaPeriodId(sinkConfig.mediaPeriodId)
                        .build(),
                )
            }
            if (reconfigured.isFailure) {
                Log.w(TAG, "mid-song 24-bit switch refused by the fallback output; staying at 16-bit", reconfigured.exceptionOrNull())
                depthUpgradeRefused = true
                return false
            }
        }
        targetOutputEncoding = next
        exclusiveLevelApplied = Float.NaN
        Log.i(TAG, "16-bit song now changed by the app: DAC moves to 24-bit mid-song at ${configuredOutputRate} Hz")
        startExclusiveIfWanted(format, configuredOutputRate)
        inputPcmEncoding?.let { publishTelemetry(it, next) }
        return true
    }

    private fun maybeAdoptExclusive() {
        if (!exclusiveWanted()) {
            // A fresh ask starts a fresh attempt after an earlier refusal.
            exclusiveAdoptionSuppressed = false
            return
        }
        if (exclusiveActive || !isPrecisionActive) return
        if (exclusiveAdoptionSuppressed) return
        val session = exclusiveUsb ?: return
        if (!isAudible()) return
        // A live session belongs to the other sink; do not feed two clocks
        // into one isochronous queue.
        if (session.isStreamAlive()) return
        val format = activeFormat ?: return
        if (format.channelCount !in 1..MAX_CHANNELS) return
        // A claim refused for a missing grant must be able to succeed once
        // the user accepts the system dialog, so retry on a slow clock
        // instead of latching the failure for the whole track. Without a
        // grant there is nothing to try, so leave the delegate alone.
        val now = SystemClock.elapsedRealtime()
        if (now - lastExclusiveAttemptMs < EXCLUSIVE_RETRY_MS) return
        lastExclusiveAttemptMs = now
        if (!session.canOpen()) return
        // The pre-toggle processed tail belongs to the AudioTrack path; drop
        // it rather than replaying it on a clock that just changed owner.
        outputByteBuffer.clear()
        outputByteBuffer.flip()
        passthroughBuffer = null
        timestampedInputTimeUs = C.TIME_UNSET
        framesEmittedForInput = 0L
        if (startExclusiveIfWanted(format)) exclusiveAdoptionSuppressed = true
        requireExclusiveForRawDsd(format)
    }

    /**
     * One decoder buffer to the isochronous endpoint, untouched.
     *
     * The buffer is already what the wire carries — [inputPcmEncoding] is the
     * format the session was opened for — so no conversion, gain or DSP runs
     * here. "Queue full" is backpressure, not failure; a dead stream after a
     * seek is re-armed once before the AudioTrack fallback takes the buffer.
     */
    private fun tryExclusiveBuffer(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
    ): ExclusiveOutcome {
        val session = exclusiveUsb ?: return ExclusiveOutcome.FALL_THROUGH
        // The switch, the DAC or the permission can go away mid-track. Leave
        // the endpoint and hand this buffer to the delegate instead of writing
        // to a session the service has already torn down.
        if (!exclusiveWanted()) {
            leaveExclusiveUsb(resume = true)
            return ExclusiveOutcome.FALL_THROUGH
        }
        if (session.isPaused()) return ExclusiveOutcome.BACKPRESSURE
        syncExclusiveLevel(session)
        val encoding = inputPcmEncoding ?: return ExclusiveOutcome.FALL_THROUGH
        if (session.write(buffer, presentationTimeUs, isFloatBuffer = encoding == PcmEncoding.PCM_FLOAT)) {
            exclusiveEnded = false
            return ExclusiveOutcome.CONSUMED
        }
        // Queue full: the DAC is still running. Returning false makes the
        // renderer retry and keep loading the network instead of stalling.
        if (session.isStreamAlive()) return ExclusiveOutcome.BACKPRESSURE
        // A seek discards in-flight URBs; the first write afterwards can fail
        // once, and tearing the session down there left the DAC silent.
        if (session.restartIfStopped()) return ExclusiveOutcome.BACKPRESSURE
        Log.w(
            TAG,
            "exclusive USB stopped; falling back to AudioTrack (${session.lastFailureReason})",
        )
        leaveExclusiveUsb(resume = true)
        return ExclusiveOutcome.FALL_THROUGH
    }

    override fun handleBuffer(
        inputBuffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        val lane = dspChain.lane
        val atMs = lane.clock.songMs(presentationTimeUs)
        val say = lane.gate.ask(atMs)
        if (say == SoundGate.Say.WAIT) return false
        // The renderer offers a buffer again until it is taken: noted once.
        if (presentationTimeUs != notedUs) {
            notedUs = presentationTimeUs
            decoded?.let { lane.trail.write(inputBuffer, atMs, it.sampleRate, it.channelCount, it.pcmEncoding) }
        }
        if (say == SoundGate.Say.SWALLOW) {
            inputBuffer.position(inputBuffer.limit())
            return true
        }
        lane.clock.wrote(presentationTimeUs)
        val from = foldFrom ?: return handleEngineBuffer(inputBuffer, presentationTimeUs, encodedAccessUnitCount)
        // Refused, the renderer offers the same buffer again: what is left of
        // its folded copy goes first, not a second copy.
        val folded = foldedBuffer ?: foldToStereo(inputBuffer, from).also { foldedBuffer = it }
        if (!handleEngineBuffer(folded, presentationTimeUs, encodedAccessUnitCount)) return false
        foldedBuffer = null
        inputBuffer.position(inputBuffer.limit())
        return true
    }

    private fun handleEngineBuffer(
        inputBuffer: ByteBuffer,
        presentationTimeUs: Long,
        encodedAccessUnitCount: Int,
    ): Boolean {
        if (BuildConfig.AUDIO_PROBE) {
            val now = SystemClock.elapsedRealtime()
            if (now - lastEntryLogMs >= 2_000L) {
                lastEntryLogMs = now
                TrackLog.d(
                    "AUDIO_OUT",
                    "sink buffer bytes=${inputBuffer.remaining()} precision=$isPrecisionActive " +
                        "enc=$inputPcmEncoding pts=$presentationTimeUs",
                )
            }
        }
        // A DAC attached mid-track has to be claimed in every mode, not only
        // PURE: processed playback also belongs on the usbdevfs endpoint once
        // the grant exists. Adoption is rate-limited and refused when another
        // sink owns the session.
        // "Release USB DAC while paused" closed the endpoint; take it back
        // now, before any buffer could reach the AudioTrack.
        // While paused the player keeps pre-filling the sink. Taking those
        // buffers would reclaim the DAC "Release USB DAC while paused" just
        // gave back, so report full until playback resumes.
        if (exclusiveUsb?.holdsReleaseForPause() == true) return false
        if (exclusiveActive && exclusiveUsb?.consumeReleasedForPause() == true) {
            exclusiveActive = false
            exclusiveAdoptionSuppressed = false
            lastExclusiveAttemptMs = 0L
        }
        if (!exclusiveActive) maybeAdoptExclusive()
        // A remastered stream stays DSD until the next configure: raw PCM must
        // never be written into a DSD endpoint.
        if (exclusiveActive && (bitPerfect() || activeFormat?.let(::dsdModeFor) != null) &&
            remasterStage == null
        ) {
            when (tryExclusiveBuffer(inputBuffer, presentationTimeUs)) {
                ExclusiveOutcome.CONSUMED -> return true
                ExclusiveOutcome.BACKPRESSURE -> return false
                ExclusiveOutcome.FALL_THROUGH -> Unit
            }
        }
        if (!isPrecisionActive) {
            return audibleDelegate().handleBuffer(inputBuffer, presentationTimeUs, encodedAccessUnitCount)
        }

        // A pass-through buffer the delegate did not finish with last time.
        // The renderer passes the same buffer again; feeding it here first
        // leaves the bypass below an empty remainder rather than a second copy.
        passthroughBuffer?.let { pending ->
            val accepted = audibleDelegate().handleBuffer(
                pending,
                passthroughPresentationTimeUs,
                passthroughAccessUnitCount,
            )
            if (!accepted || pending.hasRemaining()) return false
            passthroughBuffer = null
        }

        val inEncoding = inputPcmEncoding ?: return audibleDelegate().handleBuffer(
            inputBuffer,
            presentationTimeUs,
            encodedAccessUnitCount,
        )
        if (
            BuildConfig.AUDIO_PROBE &&
            inEncoding == PcmEncoding.PCM_16BIT &&
            presentationTimeUs > 0 &&
            presentationTimeUs - lastPcmProbeUs >= 2_000_000L
        ) {
            lastPcmProbeUs = presentationTimeUs
            val probe = inputBuffer.duplicate()
            var peak = 0
            while (probe.remaining() >= 2) {
                val sample = probe.short.toInt()
                val magnitude = if (sample < 0) -sample else sample
                if (magnitude > peak) peak = magnitude
            }
            TrackLog.d(
                "AUDIO_OUT",
                "PCM peak=$peak at ${presentationTimeUs / 1000}ms",
            )
        }
        val outEncoding = targetOutputEncoding ?: return audibleDelegate().handleBuffer(
            inputBuffer,
            presentationTimeUs,
            encodedAccessUnitCount,
        )

        val channelCount = audioBlock.channelCount
        val bytesPerFrame = inEncoding.bytesPerFrame(channelCount)
        if (bytesPerFrame <= 0) return true

        // Bit-perfect is a per-buffer promise rather than a configure-time one:
        // switching it on must stop the very next buffer being altered, and
        // switching it off must not resume a limiter from where it left off.
        val dsdDirect = activeFormat?.let(::dsdModeFor) != null
        val skipDsp = bitPerfect() || dsdDirect
        // The listener's own volume, cut here rather than by the system.
        //
        // A bit-perfect route bypasses the mixer, and the mixer's gain is
        // exactly what that gives up: the system volume stops attenuating
        // anything, so the bar moves and the sound does not. The level is
        // applied to the samples here instead, on their way to the DAC.
        //
        // Only where the mixer really is bypassed. Where it is not — an
        // older Android, or a route the mixer will not let go of — the system
        // still cuts, and cutting here as well would be twice.
        //
        // The curve is the same one the exclusive USB route and the DAC's own
        // control use, so the slider means the same thing on every path.
        val mixerOutOfPath = skipDsp && mixerBypassed()
        // The exclusive session applies the listener level itself (DAC Feature
        // Unit or its software gain). Scaling here too would attenuate twice.
        val appOwnsVolume = !exclusiveActive && mixerOutOfPath
        // "USB gain compensation": on the exclusive USB path the listener
        // level is applied by the session, so the compensation is applied
        // here on its own. Never under Bit Perfect or on DSD.
        val usbGainCompensation = if (exclusiveActive && !skipDsp) {
            val tweaks = AppSettings.audiophileAudioState.value.advancedTweaks
            if (tweaks.usbGainCompensationEnabled && tweaks.usbGainCompensationDb != 0f) {
                10f.pow(tweaks.usbGainCompensationDb.coerceIn(-24f, 24f) / 20f)
            } else {
                1f
            }
        } else {
            1f
        }
        val userGain = if (dsdDirect) {
            1f // DoP/raw DSD is never sample-scaled.
        } else if (appOwnsVolume) {
            ListenerVolumePolicy.perceptualGain(AppSettings.playerVolume.value)
        } else {
            1f
        }
        // The readout says where the level is applied: the system mixer when
        // it is in the path, and the app's own gain when it is not.
        // The exclusive session publishes its own application point as it
        // writes. Naming the mixer here undid that on every block: Smooth
        // gains read the phone's volume and the pipeline named the mixer.
        if (!exclusiveActive) {
            publishVolumeApplication(
                if (appOwnsVolume) {
                    VolumeApplication.APP_SOFTWARE
                } else {
                    VolumeApplication.SYSTEM_MIXER
                },
                userGain,
                if (appOwnsVolume) {
                    ListenerVolumePolicy.offsetDb(AppSettings.playerVolume.value)
                } else {
                    null
                },
            )
        }
        if (skipDsp != dspBypassLatched) {
            if (!skipDsp) dspChain.reset()
            publishTelemetry(inEncoding, outEncoding)
        }

        // 1. Drain pending output from previous cycle if the endpoint had backpressure
        if (remasterPending?.hasRemaining() == true) {
            when (writeRemaster()) {
                ExclusiveOutcome.BACKPRESSURE -> return false
                ExclusiveOutcome.CONSUMED -> Unit
                ExclusiveOutcome.FALL_THROUGH -> remasterPending = null
            }
        }
        if (outputByteBuffer.hasRemaining()) {
            if (exclusiveActive && !bitPerfect()) {
                when (tryExclusiveProcessed(outputByteBuffer, pendingPresentationTimeUs, outEncoding)) {
                    ExclusiveOutcome.CONSUMED -> Unit
                    ExclusiveOutcome.BACKPRESSURE -> return false
                    ExclusiveOutcome.FALL_THROUGH -> {
                        val consumed = audibleDelegate().handleBuffer(
                            outputByteBuffer,
                            pendingPresentationTimeUs,
                            pendingAccessUnitCount,
                        )
                        if (!consumed || outputByteBuffer.hasRemaining()) return false
                    }
                }
            } else {
                val consumed = audibleDelegate().handleBuffer(
                    outputByteBuffer,
                    pendingPresentationTimeUs,
                    pendingAccessUnitCount,
                )
                if (!consumed || outputByteBuffer.hasRemaining()) {
                    // Delegate still busy; backpressure to renderer
                    return false
                }
            }
        }

        // 1b. A 16-bit song the listener has just started changing moves to
        //     24 bits on the DAC; the renderer hands this buffer back after.
        if (upgradeWireDepthIfAltered()) return false

        // 2. Output buffer is drained; process available input in blocks.
        //    A decoder buffer larger than the block capacity is split, and each
        //    sub-block carries its own timestamp: handing the delegate the same
        //    presentation time for every piece makes its expected-position check
        //    drift by one block each time, and past 200ms of accumulated drift it
        //    raises UnexpectedDiscontinuityException and resyncs the clock.
        // Nothing in the chain would alter a sample, and the delegate is already
        // configured for exactly this encoding: forward the decoder's buffer
        // instead of decoding to float and encoding it back to identical bytes.
        // On the 16-bit speaker path this is the whole per-buffer cost of the
        // app's audio processing.
        //
        // The gate is isBypassed() alone — NOT skipDsp — so that a DSP effect
        // the listener switched on (simulated Atmos, EQ, spatial…) is never
        // silently skipped under bit-perfect: if any stage is engaged,
        // isBypassed() is false and the block is decoded and processed. Bit-
        // perfect still passes through untouched when every stage is idle.
        val fadeGain = if (dsdDirect) 1f else pinnedFadeGain()
        if (inEncoding == outEncoding && (dsdDirect || dspChain.isBypassed()) &&
            userGain * fadeGain >= 0.999f && !resamplingActive &&
            !(exclusiveActive && !bitPerfect()) && remasterStage == null
        ) {
            timestampedInputTimeUs = C.TIME_UNSET
            framesEmittedForInput = 0L
            if (!inputBuffer.hasRemaining()) return true
            val accepted = audibleDelegate().handleBuffer(inputBuffer, presentationTimeUs, encodedAccessUnitCount)
            if (!accepted || inputBuffer.hasRemaining()) {
                // Keep the buffer (not a copy) so isEnded/hasPendingData answer
                // for the bytes still in the delegate's hands.
                passthroughBuffer = inputBuffer
                passthroughPresentationTimeUs = presentationTimeUs
                passthroughAccessUnitCount = encodedAccessUnitCount
                return false
            }
            return true
        }

        if (presentationTimeUs != timestampedInputTimeUs) {
            timestampedInputTimeUs = presentationTimeUs
            framesEmittedForInput = 0L
        }
        while (inputBuffer.remaining() >= bytesPerFrame) {
            val availableFrames = inputBuffer.remaining() / bytesPerFrame
            if (availableFrames <= 0) break

            val framesToRead = minOf(availableFrames, audioBlock.capacityFrames)
            val rawStart = inputBuffer.position()
            val decodedFrames = PcmBoundary.decode(
                inputBuffer = inputBuffer,
                encoding = inEncoding,
                destinationBlock = audioBlock,
                maxFrames = framesToRead,
            )
            if (decodedFrames <= 0) break

            if (BuildConfig.DEBUG) {
                processCounter++
                if (processCounter == 1L || processCounter % 500L == 0L) {
                    try {
                        val count = processCounter
                        val active = isPrecisionActive
                        val inEnc = inEncoding.name
                        val outEnc = outEncoding.name
                        val frames = decodedFrames
                        Log.d(
                            TAG,
                            "handleBuffer() #$count precisionActive=$active inEnc=$inEnc outEnc=$outEnc frames=$frames",
                        )
                    } catch (_: Throwable) {
                    }
                }
            }

            // Process normalized Float32 samples through custom DSP chain
            if (!skipDsp) {
                dspChain.process(audioBlock)
                if (usbGainCompensation != 1f) scaleBlock(audioBlock, usbGainCompensation)
                if (fadeGain < 0.999f) scaleBlock(audioBlock, fadeGain)
            } else if (userGain * fadeGain < 0.999f) {
                scaleBlock(audioBlock, userGain * fadeGain)
            }

            // DSD Remastering: the processed block goes to SoX at 8x the DSD
            // base rate, then the 5th-order modulator, then DoP/raw packing
            // for the DAC's DSD endpoint. Replaces the L6/PCM steps below.
            val remaster = remasterStage
            if (remaster != null && exclusiveActive) {
                // Without a hardware volume the listener's level is applied
                // here, in PCM, before modulation (DSD bits are never scaled).
                val level = exclusiveUsb?.softwareGain() ?: 1f
                if (level < 0.999f) scaleBlock(audioBlock, level)
                val ch = audioBlock.channelCount
                val capacity = (decodedFrames.toLong() * remaster.plan.intermediateRateHz /
                    configuredSampleRate.coerceAtLeast(1)).toInt() + 256
                if (remasterOut.size < capacity * ch) remasterOut = FloatArray(capacity * ch)
                val produced = remasterResampler.process(
                    input = audioBlock.samples,
                    inputFrames = decodedFrames,
                    output = remasterOut,
                    outputCapacityFrames = capacity,
                    channels = ch,
                )
                val advancedR = advanceTimestamp(presentationTimeUs, framesEmittedForInput)
                val timeR = if (advancedR == C.TIME_UNSET) advancedR else advancedR
                if (timeR != C.TIME_UNSET && configuredSampleRate > 0) {
                    processedEndUs = timeR + Util.sampleCountToDurationUs(decodedFrames.toLong(), configuredSampleRate)
                }
                framesEmittedForInput += decodedFrames
                if (produced < 0) {
                    Log.e(TAG, "DSD remaster resampler failed; failing closed")
                    return false
                }
                if (produced == 0) continue
                val packed = remaster.process(remasterOut, produced)
                if (packed.isEmpty()) continue
                remasterPending = ByteBuffer.wrap(packed)
                remasterPendingTimeUs = timeR
                when (writeRemaster()) {
                    ExclusiveOutcome.BACKPRESSURE -> return false
                    else -> Unit
                }
                continue
            }

            // L6: SoX VHQ runs after every DSP stage and before integer
            // quantization. The native stream keeps its own phase history;
            // the output block is preallocated at configure time.
            var outputBlock = audioBlock
            var outputFrames = decodedFrames
            if (resamplingActive) {
                // Cutoff, phase and Steep Filter do not change the output
                // rate, so a change rebuilds the SoX filter in place instead
                // of waiting for the next track.
                val live = AppSettings.audiophileAudioState.value.resampler
                if (live.filterKey() != resamplerFilterKey) {
                    resamplerFilterKey = live.filterKey()
                    resampler.configure(
                        inputRate = configuredSampleRate,
                        outputRate = configuredOutputRate,
                        channels = resamplerChannels,
                        cutoffPercent = live.cutoffFrequencyPercent,
                        phase = live.phase.engineCode(),
                        steep = live.steepFilterEnabled,
                    )
                }
                val produced = resampler.process(
                    input = audioBlock.samples,
                    inputFrames = decodedFrames,
                    output = resampledBlock.samples,
                    outputCapacityFrames = resampledBlock.capacityFrames,
                    channels = audioBlock.channelCount,
                )
                if (produced < 0) {
                    Log.e(TAG, "SoX resampler failed at sourceFrame=$framesEmittedForInput; failing closed")
                    return false
                }
                if (produced <= 0) {
                    // soxr's FIR needs a few frames before its first output.
                    // Keep the input timeline moving and wait for the next
                    // decoder block; never hand the delegate a zero-byte buffer.
                    framesEmittedForInput += decodedFrames
                    continue
                }
                resampledBlock.setFrameCount(produced)
                outputBlock = resampledBlock
                outputFrames = produced
            }

            // Encode processed samples to target PCM output buffer (Float32 or PCM16).
            // Integer USB exclusive output gets the native TPDF/noise-shaped
            // quantizer at the L6 output rate; the float speaker path never does.
            val ditherMode = AppSettings.audiophileAudioState.value.resampler.dither
            // Dither only a block whose samples were actually changed (DSP,
            // gain or resampling). An untouched 16/24-bit source decoded to
            // Float32 converts back to its exact original integers; adding
            // dither noise there would alter a lossless stream for nothing.
            val blockAltered = resamplingActive ||
                (!skipDsp && (!dspChain.isBypassed() || usbGainCompensation != 1f || fadeGain < 0.999f)) ||
                (skipDsp && userGain * fadeGain < 0.999f)
            blockAlteredOnWire = resamplingActive ||
                (!skipDsp && (!dspChain.isBypassed() || usbGainCompensation != 1f))
            val useDither = exclusiveActive && !bitPerfect() && blockAltered &&
                ditherMode != com.music.bitchord.ui.audiophile.DitherMode.NONE &&
                (outEncoding == PcmEncoding.PCM_16BIT ||
                    outEncoding == PcmEncoding.PCM_24BIT_PACKED)
            if (useDither) {
                if (quantizerRate != configuredOutputRate || quantizerChannels != outputBlock.channelCount) {
                    quantizer.configure(configuredOutputRate, outputBlock.channelCount)
                    quantizerRate = configuredOutputRate
                    quantizerChannels = outputBlock.channelCount
                }
                val bytes = outputFrames * outputBlock.channelCount *
                    (if (outEncoding == PcmEncoding.PCM_16BIT) 2 else 3)
                if (quantizerScratch.size < bytes) quantizerScratch = ByteArray(bytes)
                val shaped = ditherMode.engineCode()
                if (outEncoding == PcmEncoding.PCM_16BIT) {
                    quantizer.quantize16(outputBlock.samples, outputFrames, quantizerScratch, true, shaped)
                } else {
                    quantizer.quantize24(outputBlock.samples, outputFrames, quantizerScratch, true, shaped)
                }
                outputByteBuffer.clear()
                outputByteBuffer.put(quantizerScratch, 0, bytes)
                outputByteBuffer.flip()
            } else if (outEncoding == PcmEncoding.PCM_32BIT && inEncoding == PcmEncoding.PCM_32BIT &&
                exclusiveActive && !blockAltered && foldFrom == null
            ) {
                // Nothing changed this block, and Float32 cannot hold all 32
                // bits of a loud sample: the song's own bytes go out instead.
                outputByteBuffer.clear()
                val raw = inputBuffer.duplicate()
                raw.position(rawStart)
                raw.limit(rawStart + outputFrames * outputBlock.channelCount * 4)
                outputByteBuffer.put(raw)
                outputByteBuffer.flip()
            } else {
                outputByteBuffer.clear()
                PcmBoundary.encode(
                    sourceBlock = outputBlock,
                    encoding = outEncoding,
                    outputBuffer = outputByteBuffer,
                    framesToEncode = outputFrames,
                )
                outputByteBuffer.flip()
            }

            val advanced = advanceTimestamp(presentationTimeUs, framesEmittedForInput)
            val blockTimeUs = advanced
            if (blockTimeUs != C.TIME_UNSET && configuredOutputRate > 0) {
                processedEndUs = blockTimeUs +
                    Util.sampleCountToDurationUs(outputFrames.toLong(), configuredOutputRate)
            }
            // The access-unit count describes the whole decoder buffer, so it is
            // reported once, on the first piece of it.
            val blockAccessUnits = if (framesEmittedForInput == 0L) encodedAccessUnitCount else 0
            pendingPresentationTimeUs = blockTimeUs
            pendingAccessUnitCount = blockAccessUnits
            framesEmittedForInput += decodedFrames

            if (exclusiveActive && !bitPerfect()) {
                when (tryExclusiveProcessed(outputByteBuffer, blockTimeUs, outEncoding)) {
                    ExclusiveOutcome.CONSUMED -> Unit
                    ExclusiveOutcome.BACKPRESSURE -> return false
                    ExclusiveOutcome.FALL_THROUGH -> {
                        val consumed = audibleDelegate().handleBuffer(
                            outputByteBuffer,
                            blockTimeUs,
                            blockAccessUnits,
                        )
                        if (!consumed || outputByteBuffer.hasRemaining()) return false
                    }
                }
            } else {
                val consumed = audibleDelegate().handleBuffer(
                    outputByteBuffer,
                    blockTimeUs,
                    blockAccessUnits,
                )
                if (!consumed || outputByteBuffer.hasRemaining()) {
                    // Delegate could not accept all output frames in this cycle
                    return false
                }
            }
        }

        // Drop any incomplete trailing frame bytes so we don't stall
        if (inputBuffer.remaining() in 1 until bytesPerFrame) {
            inputBuffer.position(inputBuffer.limit())
        }

        return !inputBuffer.hasRemaining() && !outputByteBuffer.hasRemaining() &&
            remasterPending?.hasRemaining() != true
    }

    /** [presentationTimeUs] moved on by [frames], or left alone when the rate is unknown. */
    private fun advanceTimestamp(presentationTimeUs: Long, frames: Long): Long {
        if (frames <= 0L || configuredSampleRate <= 0 || presentationTimeUs == C.TIME_UNSET) {
            return presentationTimeUs
        }
        return presentationTimeUs + Util.sampleCountToDurationUs(frames, configuredSampleRate)
    }

    /**
     * Passed straight through, noting on the way how far the DSP chain is
     * running ahead of it — see [OutputLane.leadUs]. The
     * renderer polls this on every clock tick, so the lead stays current for
     * free.
     */
    override fun getCurrentPositionUs(sourceEnded: Boolean): Long {
        if (exclusiveActive) {
            dspChain.lane.leadUs = 0L
            // The USB clock, not AudioTrack's: no track exists on this path.
            return exclusiveUsb?.getCurrentPositionUs() ?: AudioSink.CURRENT_POSITION_NOT_SET
        }
        val position = super.getCurrentPositionUs(sourceEnded)
        val processed = processedEndUs
        if (position != AudioSink.CURRENT_POSITION_NOT_SET && processed != C.TIME_UNSET) {
            dspChain.lane.leadUs = (processed - position).coerceAtLeast(0L)
        }
        return position
    }

    override fun flush() {
        foldedBuffer = null
        // A seek starts the modulator and its resampler from silence.
        remasterPending = null
        remasterStage?.reset()
        if (remasterStage != null) remasterResampler.reset()
        processedEndUs = C.TIME_UNSET
        dspChain.lane.leadUs = 0L
        dspChain.lane.clock.flushed()
        notedUs = Long.MIN_VALUE
        outputByteBuffer.clear()
        outputByteBuffer.flip()
        audioBlock.clear()
        // Drop the SoX FIR history so a seek/skip cannot leak the old song's
        // tail into the next one. Synchronous and before the delegate flush.
        resampler.reset()
        resampledBlock.clear()
        pendingPresentationTimeUs = C.TIME_UNSET
        pendingAccessUnitCount = 0
        timestampedInputTimeUs = C.TIME_UNSET
        framesEmittedForInput = 0L
        passthroughBuffer = null
        passthroughPresentationTimeUs = C.TIME_UNSET
        passthroughAccessUnitCount = 0
        exclusiveEnded = false
        if (exclusiveActive && isAudible()) {
            // Drop the URBs already queued for the pre-seek position. The
            // delegate is already idle and flushed from configure.
            runCatching { exclusiveUsb?.flush() }
        }
        if (isPrecisionActive && playing && !exclusiveActive && lastEffectiveVolume > 0f) {
            // A seek/next stops the delegate mid-waveform. Ramp the level
            // before the flush so the cut is not a step (click/pop). Only the
            // anti-click floor: this blocks the playback thread, and Fade on
            // Seek has already run in TransportFades, off this thread.
            val level = lastEffectiveVolume
            try {
                for (step in CUT_FADE_STEPS downTo 0) {
                    super.setVolume(level * step / CUT_FADE_STEPS.toFloat())
                    Thread.sleep(1L)
                }
            } catch (_: InterruptedException) {
                Thread.currentThread().interrupt()
            }
        }
        delegate.flush()
        if (isPrecisionActive && playing && !exclusiveActive) {
            super.setVolume(lastEffectiveVolume)
        }
        if (isPrecisionActive) {
            dspChain.flush()
        }
    }

    override fun reset() {
        foldedBuffer = null
        closeRemaster()
        // Keep the claimed endpoint between items when the switch is still
        // on: closing it would put the DAC back behind snd-usb-audio and the
        // next configure would pay the Feature Unit re-probe again.
        if (exclusiveActive && exclusiveWanted()) {
            runCatching { exclusiveUsb?.prepareForNextItem() }
        } else if (isAudible()) {
            runCatching { exclusiveUsb?.reset() }
        }
        exclusiveActive = false
        exclusiveEnded = false
        processedEndUs = C.TIME_UNSET
        dspChain.lane.leadUs = 0L
        processCounter = 0L
        outputByteBuffer.clear()
        outputByteBuffer.flip()
        audioBlock.clear()
        resampler.release()
        resamplingActive = false
        resampledBlock.clear()
        pendingPresentationTimeUs = C.TIME_UNSET
        pendingAccessUnitCount = 0
        timestampedInputTimeUs = C.TIME_UNSET
        framesEmittedForInput = 0L
        passthroughBuffer = null
        passthroughPresentationTimeUs = C.TIME_UNSET
        passthroughAccessUnitCount = 0
        dspChain.reset()
        isPrecisionActive = false
        inputPcmEncoding = null
        targetOutputEncoding = null
        activeFormat = null
        configuredSampleRate = 0
        configuredOutputRate = 0
        if (isAudible()) {
            AudioOutputStatus.publishResampler(null)
            AudioOutputStatus.publishOutputExactness(exact = false, detail = null)
            AudioOutputStatus.publishExclusiveUsb(active = false, detail = null)
            AudioOutputStatus.publishDsp(
                decoderOutputEncoding = null,
                dspFormat = "Float32",
                dspAvailable = true,
            )
        }
        delegate.reset()
    }

    override fun handleDiscontinuity() {
        if (exclusiveActive) {
            // A segment boundary, not a seek: the USB clock keeps running.
            runCatching { exclusiveUsb?.handleDiscontinuity() }
            return
        }
        delegate.handleDiscontinuity()
    }

    override fun playToEndOfStream() {
        if (exclusiveActive) {
            // Everything the decoder produced is already queued as URBs.
            exclusiveEnded = true
            return
        }
        passthroughBuffer?.let { pending ->
            audibleDelegate().handleBuffer(pending, passthroughPresentationTimeUs, passthroughAccessUnitCount)
            if (!pending.hasRemaining()) passthroughBuffer = null
        }
        if (isPrecisionActive && outputByteBuffer.hasRemaining()) {
            audibleDelegate().handleBuffer(outputByteBuffer, pendingPresentationTimeUs, pendingAccessUnitCount)
        }
        delegate.playToEndOfStream()
    }

    override fun isEnded(): Boolean {
        if (exclusiveActive) {
            return exclusiveEnded
        }
        if (passthroughBuffer?.hasRemaining() == true) {
            return false
        }
        if (isPrecisionActive && outputByteBuffer.hasRemaining()) {
            return false
        }
        return delegate.isEnded()
    }

    override fun hasPendingData(): Boolean {
        if (remasterPending?.hasRemaining() == true) return true
        if (exclusiveActive) {
            return !exclusiveEnded && exclusiveUsb?.hasPendingData() == true
        }
        if (passthroughBuffer?.hasRemaining() == true) {
            return true
        }
        if (isPrecisionActive && outputByteBuffer.hasRemaining()) {
            return true
        }
        return delegate.hasPendingData()
    }

    override fun play() {
        playing = true
        if (exclusiveActive) exclusiveUsb?.setFade(requestedVolume)
        // The service owns the usbdevfs transport gate. Unpausing here raced
        // the listener's pause and let queued audio keep playing.
        if (exclusiveActive) return
        super.play()
    }

    override fun pause() {
        playing = false
        // Media3 pauses for STATE_BUFFERING as well as for the listener. An
        // exclusive pause flag would then refuse the post-seek pre-fill and
        // leave the DAC silent while the bar moved; LastWave learned that
        // the hard way and so leaves the isochronous stream running here.
        if (exclusiveActive) return
        super.pause()
    }

    /**
     * A fade's level where the platform track is pinned at unity: bit-perfect
     * on, off the exclusive session (which fades next to the wire). Applied
     * when the block is processed, which is ahead of the speaker by
     * [OutputLane.leadUs]; the crossfade sets it for that moment.
     */
    private fun pinnedFadeGain(): Float =
        if (AppSettings.bitPerfect.value && !exclusiveActive) requestedVolume else 1f

    override fun setVolume(volume: Float) {
        if (BuildConfig.AUDIO_PROBE && volume != lastSinkVolume) {
            lastSinkVolume = volume
            TrackLog.d("AUDIO_OUT", "sink volume=$volume exclusive=$exclusiveActive")
        }
        // This is a fade's gain (crossfade, skip, pause, sleep), not the
        // listener's level: the level lives in [AppSettings.playerVolume] and
        // is applied by the app when the mixer is out of the path.
        //
        // While bit-perfect is on, the platform track stays at unity and the
        // fade rides on the app's own software volume, the one stage Bit
        // Perfect keeps: on the exclusive session next to the wire
        // ([ExclusiveUsbOutput.setFade]), elsewhere on the samples in
        // [handleBuffer] ([pinnedFadeGain]). It is never written into the
        // DAC's own control, which belongs to the listener's knob, and never
        // published as the listener's level, so the pipeline score does not
        // count it.
        requestedVolume = volume.coerceIn(0f, 1f)
        // Paused, the level waits for play(): the fade that ended in the pause
        // must not rise again before the next one starts.
        if (exclusiveActive && playing) exclusiveUsb?.setFade(requestedVolume)
        if (AppSettings.bitPerfect.value) {
            lastEffectiveVolume = 1f
            super.setVolume(1f)
            return
        }
        lastEffectiveVolume = if (exclusiveActive) 1f else volume
        super.setVolume(lastEffectiveVolume)
    }

    override fun release() {
        // The exclusive session is service-owned and survives a renderer
        // rebuild. Releasing it here let the outgoing player close the
        // endpoint the new player had just opened, which is what made a
        // PURE -> UNIFIED switch fall back to the speaker.
        closeRemaster()
        exclusiveActive = false
        exclusiveEnded = false
        resampler.release()
        quantizer.release()
        super.release()
    }

    override fun supportsFormat(format: Format): Boolean =
        getFormatSupport(format) != AudioSink.SINK_FORMAT_UNSUPPORTED

    /**
     * How well this sink can carry [format], which Media3 reads for more than a
     * yes/no: `MediaCodecAudioRenderer.getMediaFormat` asks about a PCM-float
     * format and requests float decoder output *only* when the answer is
     * [AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY].
     *
     * So answering SUPPORTED_DIRECTLY for float on a route that cannot open a
     * float track is not a harmless overstatement — it makes every decoder emit
     * float, including on the 16-bit speaker path. A 16-bit source then arrives
     * here as Float32 and is reported as converted-on-the-way-out, when in fact
     * the round trip through the float block recovers it exactly. The float
     * answer therefore tracks what [resolveTargetEncoding] will really do.
     */
    override fun getFormatSupport(format: Format): Int {
        // The userspace path writes the decoder's own bytes to the endpoint,
        // at the source rate, with no AudioTrack involved — the one claim
        // AudioTrack support cannot make. It needs stereo (or mono) and the
        // session itself validates the encoding before opening.
        if (exclusiveWanted() && bitPerfect() && shouldActivatePrecision(format) &&
            format.channelCount in 1..MAX_CHANNELS
        ) {
            return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
        }
        if (shouldActivatePrecision(format)) {
            val pcm16Format = format.buildUpon()
                .setPcmEncoding(C.ENCODING_PCM_16BIT)
                .build()
            val floatFormat = format.buildUpon()
                .setPcmEncoding(C.ENCODING_PCM_FLOAT)
                .build()
            val pcm16Playable =
                delegate.getFormatSupport(pcm16Format) != AudioSink.SINK_FORMAT_UNSUPPORTED
            val floatIsNative = floatIsNative(floatFormat)

            val route = graphRouter?.currentRoute()
            // Decent UAC2 routes preserve the requested integer depth; direct
            // support means the delegate/provider can carry that exact encoding.
            if (route == UnifiedAudioGraphRouter.GraphRoute.PURE_BIT_PERFECT_USB ||
                route == UnifiedAudioGraphRouter.GraphRoute.DSP_TO_USB ||
                usbOutputExpected()
            ) {
                val preferred = preferredOutputEncodingProvider?.invoke(format) ?: PcmEncoding.PCM_32BIT
                val usbFormat = format.buildUpon()
                    .setPcmEncoding(preferred.toMedia3PcmEncoding())
                    .build()
                if (delegate.getFormatSupport(usbFormat) != AudioSink.SINK_FORMAT_UNSUPPORTED) {
                    return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                }
            }

            if (format.pcmEncoding == C.ENCODING_PCM_FLOAT) {
                return when {
                    floatIsNative -> AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
                    pcm16Playable -> AudioSink.SINK_FORMAT_SUPPORTED_WITH_TRANSCODING
                    else -> AudioSink.SINK_FORMAT_UNSUPPORTED
                }
            }
            if (floatIsNative || pcm16Playable) {
                // PrecisionAudioSink natively consumes every supported linear PCM input
                // encoding (Float32, PCM16, PCM24, PCM32) straight into its canonical
                // Float32 AudioBlock, without requiring Media3 to transcode first.
                return AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY
            }
        }
        return delegate.getFormatSupport(format)
    }

    /**
     * Whether the delegate will open a genuine float AudioTrack for [floatFormat].
     *
     * [enableFloatOutput] is checked first because `getFormatSupport` alone cannot
     * answer it: with float output off the delegate rewrites the format to 16-bit
     * and reports SUPPORTED_WITH_TRANSCODING, which is a different claim than the
     * one being made here.
     */
    private fun floatIsNative(floatFormat: Format): Boolean =
        enableFloatOutput &&
            delegate.getFormatSupport(floatFormat) == AudioSink.SINK_FORMAT_SUPPORTED_DIRECTLY

    /**
     * The encoding handed to the delegate, which is only ever float or 16-bit.
     *
     * [OutputNegotiator] can name PCM_24BIT_PACKED when a route advertises packed
     * 24-bit, and that used to be passed straight through. It cannot be honoured:
     * [DefaultAudioSink] has no 24-bit AudioTrack path, so it quietly converted the
     * result again — to 16-bit whenever float output was off — leaving a needless
     * extra quantization in the middle and a route summary claiming 24 bits that
     * were never written. A preference for more than 16 bits is therefore read as
     * what it is, a request for float, and honoured only where float is real.
     */
    /** The integer depth a USB route is configured for at track start: profile first, then the source's. */
    private fun usbWireBitsFor(format: Format): Int? {
        // Only called on the way into exclusive USB outside bit-perfect, which
        // is exactly when configure() treats the USB profile as active.
        val profileEncoding = AppSettings.audiophileAudioState.value.usbOutputProfile()
            ?.sampleFormat
            ?.toUsbPcmEncoding()
        if (profileEncoding != null) return profileEncoding.bitDepth.takeIf { it > 0 }
        // The song's own depth when it is known (see [wireBitsForSong]).
        activeSongBits?.let { return wireBitsForSong(it) }
        // Unknown (lossy): the decoder's own depth for integer PCM. Float gets
        // at least 24 bits, so the DSP output is never cut to 16.
        return when (format.pcmEncoding) {
            C.ENCODING_PCM_FLOAT -> maxOf(24, preferredOutputEncodingProvider?.invoke(format)?.bitDepth ?: 24)
            else -> sourceIntegerBits(format)
                ?: preferredOutputEncodingProvider?.invoke(format)?.bitDepth?.takeIf { it > 0 }
        }
    }

    /**
     * The wire depth for Bit Perfect, from the format being configured rather
     * than the player's track statistics: those still describe the previous
     * track when the DAC opens, which sent a 24-bit track after a 16-bit one
     * out on a 16-bit wire. Float carries 16- and 24-bit sources exactly in a
     * 24-bit word.
     */
    private fun pureWireBits(format: Format): Int? = when (format.pcmEncoding) {
        C.ENCODING_PCM_FLOAT -> activeSongBits?.let(::wireBitsForSong) ?: maxOf(24, bitDepthHint() ?: 24)
        else -> sourceIntegerBits(format) ?: bitDepthHint()
    }

    /**
     * The DAC depth for a song mastered at [songBits]: its own depth, so the
     * DAC receives exactly the song's samples (16 as 16, 24 as 24, 32 as 32).
     *
     * One exception: when the app changes the samples of a 16-bit song (EQ or
     * another effect, resampling, or software volume below full), the result
     * goes out at 24 bits so the change is rounded below the song's own
     * resolution instead of into it. Nothing is lost either way; a 24-bit word
     * holds every 16-bit value exactly.
     */
    private fun wireBitsForSong(songBits: Int): Int {
        val own = when {
            songBits <= 16 -> 16
            songBits <= 24 -> 24
            else -> 32
        }
        return if (own == 16 && samplesAltered()) 24 else own
    }

    /** Whether the app will change the samples of the configured song. */
    private fun samplesAltered(): Boolean =
        (!bitPerfect() && (!dspChain.isBypassed() || resamplingActive)) ||
            exclusiveUsb?.appliesSoftwareGain() == true

    private fun usbEncodingFor(bits: Int): PcmEncoding = when {
        bits <= 16 -> PcmEncoding.PCM_16BIT
        bits <= 24 -> PcmEncoding.PCM_24BIT_PACKED
        else -> PcmEncoding.PCM_32BIT
    }

    private fun sourceIntegerBits(format: Format): Int? = when (format.pcmEncoding) {
        C.ENCODING_PCM_16BIT, C.ENCODING_PCM_16BIT_BIG_ENDIAN -> 16
        C.ENCODING_PCM_24BIT, C.ENCODING_PCM_24BIT_BIG_ENDIAN -> 24
        C.ENCODING_PCM_32BIT, C.ENCODING_PCM_32BIT_BIG_ENDIAN -> 32
        C.ENCODING_PCM_8BIT -> 16
        else -> null
    }

    private fun resolveTargetEncoding(preferred: PcmEncoding?, floatFormat: Format): PcmEncoding {
        val wantsAbove16Bit = when {
            AurisDspNative.available && !bitPerfect() -> true
            preferred == PcmEncoding.PCM_16BIT -> return PcmEncoding.PCM_16BIT
            preferred == PcmEncoding.PCM_FLOAT ||
                preferred == PcmEncoding.PCM_24BIT_PACKED ||
                preferred == PcmEncoding.PCM_32BIT -> true
            preferred == null -> enableFloatOutput
            else -> enableFloatOutput
        }
        return if (wantsAbove16Bit && floatIsNative(floatFormat)) {
            PcmEncoding.PCM_FLOAT
        } else {
            PcmEncoding.PCM_16BIT
        }
    }

    private fun dsdModeFor(format: Format): DsdOutputMode? {
        val container = format.containerMimeType?.lowercase(java.util.Locale.ROOT)
        if (container !in setOf("audio/x-sacd-iso", "audio/x-dsf", "audio/x-dff") ||
            format.codecs != "dsd-dop"
        ) {
            return null
        }
        val packing = AppSettings.audiophileAudioState.value.advancedTweaks.dsdPackingMode
        return AppSettings.dsdOutputMode.value
            .withPacking(packing)
            .takeIf { it != DsdOutputMode.PCM }
    }

    private fun shouldActivatePrecision(format: Format): Boolean {
        val sampleMimeType = format.sampleMimeType
        if (sampleMimeType != null && sampleMimeType != MimeTypes.AUDIO_RAW) return false
        if (!Util.isEncodingLinearPcm(format.pcmEncoding)) return false
        if (mapToPcmEncoding(format.pcmEncoding) == null) return false
        // Any channel layout the decoder produces, not just mono and stereo. A
        // Dolby (E-AC-3 JOC) stream decodes to 5.1, and capping this at two
        // channels was what silently dropped the whole DSP chain — equaliser
        // included — for every immersive track. Each stage handles an arbitrary
        // channel count already; the ones that are inherently stereo, like
        // spatial widening, bow out on their own.
        if (format.channelCount !in 1..MAX_CHANNELS) return false
        if (format.sampleRate <= 0) return false
        return true
    }

    private fun ensureBuffers(channelCount: Int) {
        if (audioBlock.channelCount != channelCount) {
            audioBlock = AudioBlock(channelCount = channelCount, capacityFrames = DEFAULT_CAPACITY_FRAMES)
        } else {
            audioBlock.reset(0)
        }

        ensureOutputCapacity(audioBlock.capacityFrames, channelCount)
    }

    /** Sizes the encoded-output ring for the L6 rate without per-buffer allocation. */
    private fun ensureOutputCapacity(frames: Int, channelCount: Int) {
        val requiredCapacity = frames * channelCount * PcmEncoding.PCM_FLOAT.bytesPerSample
        if (outputByteBuffer.capacity() < requiredCapacity) {
            outputByteBuffer = ByteBuffer.allocateDirect(requiredCapacity).order(ByteOrder.nativeOrder())
        }
        outputByteBuffer.clear()
        outputByteBuffer.flip()
    }

    private fun formatRateLabel(rateHz: Int): String =
        if (rateHz % 1000 == 0) "${rateHz / 1000} kHz" else
            String.format(java.util.Locale.US, "%.1f kHz", rateHz / 1000.0)

    /**
     * Reports whether the decoder's samples survive the trip to AudioTrack.
     *
     * This is the *encoding* half of bit-exactness — whether anything is being
     * lost between [PcmBoundary] and the track. Whether the listener also has a
     * DSP stage switched on is a separate question, and the readout combines the
     * two; see `AudioPipelineDialog.bitExactVerdict`.
     *
     * The combinations that are genuinely lossless:
     *
     * - 16-bit source to a 16-bit track. [PcmBoundary] scales by 32768, a power
     *   of two, so the float round trip recovers every original integer.
     * - 24-bit source to a float track. Scaled by 8388608, likewise exact, and
     *   float32 has the 24 bits of significand to hold the result.
     * - A float source to a float track, which is a copy.
     *
     * Everything else is inexact, and there are two of those worth naming. A
     * hi-res source on a route that will not open a float track gets 16-bit,
     * because Media3 offers nothing between. And **32-bit integer PCM cannot be
     * delivered exactly at all** — float32 carries 24 bits of significand, so
     * eight bits go regardless of route, and no setting in this app can change
     * that while [DefaultAudioSink] is doing the writing.
     */
    /**
     * The listener's volume, applied to the samples in place.
     *
     * A multiply on the decoded floats, before they are encoded for the
     * route: the same place the app's own levelling sits, so the bar and the
     * pipeline agree on what was done to the sound.
     */
    private fun scaleBlock(block: AudioBlock, gain: Float) {
        val samples = block.samples
        val count = block.sampleCount
        for (index in 0 until count) samples[index] *= gain
    }

    /**
     * Whether the system mixer is genuinely out of the path.
     *
     * The bit-perfect request asks for it; the route decides. Until the
     * platform says the mixer took the request, the system volume still
     * attenuates and the app must not attenuate as well.
     */
    private fun mixerBypassed(): Boolean =
        AudioOutputStatus.current.value.bitPerfectMixer?.active == true

    /**
     * Where the listener's level is being applied, for the pipeline readout.
     *
     * Published only when it changes: this is called from the audio thread,
     * and a state flow write per decoder buffer would cost more than the
     * answer is worth.
     *
     * [offsetDb] is the attenuation the slider asks for, and [outputDb] the
     * absolute level the output ended up at where anything can name one.
     */
    private fun publishVolumeApplication(
        application: VolumeApplication,
        gain: Float,
        offsetDb: Double? = null,
        outputDb: Double? = null,
    ) {
        // The spare half of a crossfade must not publish: it is not the
        // sound the listener is hearing, and the latch is per sink — a spare
        // that latched the value would leave the audible one silent.
        if (!isAudible()) return
        if (
            publishedVolumeApplication == application &&
            publishedVolumeGain == gain &&
            publishedVolumeOffsetDb == offsetDb &&
            publishedVolumeOutputDb == outputDb
        ) {
            return
        }
        publishedVolumeApplication = application
        publishedVolumeGain = gain
        publishedVolumeOffsetDb = offsetDb
        publishedVolumeOutputDb = outputDb
        AudioOutputStatus.publishVolumeApplication(application, gain, offsetDb, outputDb)
    }

    private fun publishOutputExactness(source: PcmEncoding, target: PcmEncoding) {
        if (activeFormat?.let(::dsdModeFor) != null) {
            AudioOutputStatus.publishOutputExactness(
                exact = true,
                detail = "Native DSD passthrough; no DSP, dither, resampling, or software volume",
            )
            return
        }
        foldFrom?.let {
            AudioOutputStatus.publishOutputExactness(
                exact = false,
                detail = "${it.channelCount} Dolby channels mixed to stereo",
            )
            return
        }
        val exact = when (source) {
            PcmEncoding.PCM_16BIT -> target == PcmEncoding.PCM_16BIT
            PcmEncoding.PCM_24BIT_PACKED -> target == PcmEncoding.PCM_FLOAT
            PcmEncoding.PCM_FLOAT -> target == PcmEncoding.PCM_FLOAT
            // 24 bits of significand cannot hold 32.
            PcmEncoding.PCM_32BIT -> false
        }
        val sourceLabel = encodingLabel(mapFromPcmEncoding(source))
        val detail = when {
            exact -> "$sourceLabel → ${encodingLabel(mapFromPcmEncoding(target))}"
            source == PcmEncoding.PCM_32BIT ->
                "32-bit PCM exceeds what AudioTrack can carry; 8 bits lost"
            else -> "$sourceLabel → 16-bit; this route cannot open a float track"
        }
        AudioOutputStatus.publishOutputExactness(exact = exact, detail = detail)
    }

    private fun publishTelemetry(inEncoding: PcmEncoding, outEncoding: PcmEncoding) {
        dspBypassLatched = bitPerfect()
        if (!isAudible()) return
        publishOutputExactness(inEncoding, outEncoding)
        // Any route report from here means the AudioTrack path is the one
        // playing; the exclusive session publishes its own state after this.
        if (!exclusiveActive) {
            AudioOutputStatus.publishExclusiveUsb(active = false, detail = null)
        }
        AudioOutputStatus.publishDsp(
            decoderOutputEncoding = foldFrom?.let { encodingLabel(it.pcmEncoding) }
                ?: encodingLabel(mapFromPcmEncoding(inEncoding)),
            dspFormat = "Float32",
            dspAvailable = true,
            dspBypassed = dspBypassLatched,
        )
    }

    private fun logConfig(
        precisionActive: Boolean,
        inputEncoding: String,
        sampleRate: Int,
        channelCount: Int,
        targetOutputEncoding: String,
        enableFloatOutput: Boolean,
        delegateEncoding: Int,
        outputRate: Int = sampleRate,
        resampler: String? = null,
    ) {
        if (BuildConfig.DEBUG) {
            try {
                Log.d(
                    TAG,
                    "configure() precisionActive=$precisionActive inputEncoding=$inputEncoding " +
                        "sourceRate=$sampleRate outputRate=$outputRate ch=$channelCount " +
                        "targetOutputEncoding=$targetOutputEncoding " +
                        "enableFloatOutput=$enableFloatOutput delegateEncoding=$delegateEncoding " +
                        "resampler=${resampler ?: "Resampler: Bypassed"}",
                )
            } catch (_: Throwable) {
            }
        }
    }

    companion object {
        private const val TAG = "PrecisionAudioSink"
        // Small enough that a live EQ/reverb change reaches the next DSP
        // block in roughly 23 ms at 44.1 kHz instead of waiting for a 93 ms
        // decode buffer. CPU cost stays negligible for the 64-bit cascade.
        const val DEFAULT_CAPACITY_FRAMES: Int = 1024

        /** Level steps, 1 ms apart, in the anti-click cut before a flush. */
        private const val CUT_FADE_STEPS = 4

        /** How often an unclaimed exclusive session is retried mid-track. */
        private const val EXCLUSIVE_RETRY_MS = 5_000L

        /** Longest a mid-song depth switch waits for the DAC queue to play out. */
        private const val DEPTH_SWITCH_DRAIN_MS = 1_000L

        /**
         * Widest channel layout the precision path will take on. Eight covers
         * 7.1, which is the most any decoder here produces; the cap exists so a
         * nonsense channel count cannot size a buffer without bound.
         */
        const val MAX_CHANNELS: Int = 8

        /** Human-readable name for a Media3 PCM encoding constant. */
        fun encodingLabel(pcmEncoding: Int): String = when (pcmEncoding) {
            C.ENCODING_PCM_16BIT -> "16-bit PCM"
            C.ENCODING_PCM_24BIT -> "24-bit PCM"
            C.ENCODING_PCM_32BIT -> "32-bit PCM"
            C.ENCODING_PCM_FLOAT -> "Float32"
            else -> "Non-PCM"
        }

        fun mapToPcmEncoding(pcmEncoding: Int): PcmEncoding? = when (pcmEncoding) {
            C.ENCODING_PCM_16BIT -> PcmEncoding.PCM_16BIT
            C.ENCODING_PCM_24BIT -> PcmEncoding.PCM_24BIT_PACKED
            C.ENCODING_PCM_32BIT -> PcmEncoding.PCM_32BIT
            C.ENCODING_PCM_FLOAT -> PcmEncoding.PCM_FLOAT
            else -> null
        }

        fun mapFromPcmEncoding(pcmEncoding: PcmEncoding): Int = when (pcmEncoding) {
            PcmEncoding.PCM_16BIT -> C.ENCODING_PCM_16BIT
            PcmEncoding.PCM_24BIT_PACKED -> C.ENCODING_PCM_24BIT
            PcmEncoding.PCM_32BIT -> C.ENCODING_PCM_32BIT
            PcmEncoding.PCM_FLOAT -> C.ENCODING_PCM_FLOAT
        }

        fun PcmEncoding.toMedia3PcmEncoding(): Int = mapFromPcmEncoding(this)
    }
}

/**
 * Profile format -> the integer wire encoding the decent UAC2 endpoint can
 * carry. Float is mapped to S32 instead of being sent as float; DSD formats
 * are handled by the DSD path, not this PCM sink.
 */
private fun OutputSampleFormat.toUsbPcmEncoding(): PcmEncoding? = when (this) {
    OutputSampleFormat.AUTO -> null
    OutputSampleFormat.PCM_16 -> PcmEncoding.PCM_16BIT
    OutputSampleFormat.PCM_24,
    OutputSampleFormat.PCM_24_PACKED,
    -> PcmEncoding.PCM_24BIT_PACKED
    OutputSampleFormat.PCM_32,
    OutputSampleFormat.FLOAT_32,
    -> PcmEncoding.PCM_32BIT
    OutputSampleFormat.DSD_NATIVE,
    OutputSampleFormat.DSD_OVER_PCM,
    -> null
}

/** The engine's own numbers for these options (aurisdsp_core.cpp, aurisdsp_jni.cpp). */
private fun com.music.bitchord.ui.audiophile.ResamplerPhase.engineCode(): Int = when (this) {
    com.music.bitchord.ui.audiophile.ResamplerPhase.LINEAR -> 0
    com.music.bitchord.ui.audiophile.ResamplerPhase.MINIMUM -> 1
    com.music.bitchord.ui.audiophile.ResamplerPhase.INTERMEDIATE -> 2
}

private fun com.music.bitchord.ui.audiophile.DitherMode.engineCode(): Int = when (this) {
    com.music.bitchord.ui.audiophile.DitherMode.NONE,
    com.music.bitchord.ui.audiophile.DitherMode.TRIANGULAR,
    -> 0
    com.music.bitchord.ui.audiophile.DitherMode.TRIANGULAR_HIGH_PASS -> 1
    com.music.bitchord.ui.audiophile.DitherMode.SHIBATA -> 2
    com.music.bitchord.ui.audiophile.DitherMode.RECTANGULAR -> 3
    com.music.bitchord.ui.audiophile.DitherMode.RECTANGULAR_HIGH_PASS -> 4
    com.music.bitchord.ui.audiophile.DitherMode.F_WEIGHTED -> 5
    com.music.bitchord.ui.audiophile.DitherMode.MODIFIED_E_WEIGHTED -> 6
    com.music.bitchord.ui.audiophile.DitherMode.IMPROVED_E_WEIGHTED -> 7
}
