@file:OptIn(androidx.media3.common.util.UnstableApi::class)

package com.music.bitchord.playback.usb

import com.music.bitchord.ui.audiophile.usbOutputProfile
import android.content.BroadcastReceiver
import android.content.Context
import android.content.Intent
import android.content.IntentFilter
import android.hardware.usb.UsbConstants
import android.hardware.usb.UsbDeviceConnection
import android.hardware.usb.UsbManager
import android.media.AudioManager
import android.os.SystemClock
import android.util.Log
import androidx.core.content.ContextCompat
import androidx.media3.common.C
import androidx.media3.common.Format
import androidx.media3.common.MimeTypes
import com.decent.usbaudio.DacQuirks
import com.decent.usbaudio.UsbAudioDevice
import com.decent.usbaudio.UsbAudioStream
import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.audio.ListenerVolumePolicy
import com.music.bitchord.playback.audio.MediaVolumeProbe
import com.music.bitchord.playback.audio.PrecisionAudioSink
import java.nio.ByteBuffer
import java.nio.ByteOrder

/**
 * Direct USB session around the decent-player usbdevfs driver (MIT), ported
 * from LastWave's implementation of the same feature.
 *
 * PCM goes to isochronous URBs. AudioFlinger never sees the stream.
 *
 * The listener's level is applied here, because nothing downstream of the
 * phone's own mixer is left to apply it: the DAC's own control takes it as
 * an offset from the level the DAC is already set to, and a DAC without a
 * usable control gets the samples scaled instead. Either way the DAC's knob
 * stays where the listener put it.
 *
 * The gold clock check is the DAC GET_CUR rate, not a successful open.
 */
class ExclusiveUsbOutput(
    context: Context,
) {
    private val appContext = context.applicationContext
    private val lock = Any()

    init {
        if (com.music.bitchord.BuildConfig.DEBUG) debugInstance = this
    }

    // ---- Debug measurement (debug builds only; see AudioLabReceiver) ----

    /** Live state for on-device verification. Reads only; changes nothing. */
    fun debugStatus(): Map<String, Any?> {
        val s = stream
        val fv = featureVolume
        return linkedMapOf(
            "wanted" to wanted,
            "active" to active,
            "paused" to paused,
            "dsd" to activeDsd,
            "dsdMode" to activeDsdMode.name,
            "rateHz" to configuredRateHz,
            "channels" to configuredChannelCount,
            "wireBits" to activeWireBits,
            "hardwareVolume" to hardwareVolume,
            "forceSoftwareVolume" to forceSoftwareVolume,
            "dacBaseDb" to (if (dacBaseKnown) dacBaseDb else null),
            "dacCurrentDb" to runCatching { fv?.currentDb() }.getOrNull(),
            "dacRangeDb" to fv?.let { "${it.minDb()}..${it.maxDb()}" },
            "claimDb" to claimDb,
            "softwareGain" to softwareGainValue,
            "listenerLevel" to listenerLevel,
            "keepAlive" to keepAliveEnabled,
            "releasedForPause" to releasedForPause,
            "lastStreamRateHz" to lastStreamRateHz,
            "device" to currentDeviceKey,
            "streamAlive" to s?.isAlive,
            "feedbackRateHz" to s?.feedbackRateHz,
            "xruns" to s?.xrunCount,
            "submittedBytes" to s?.submittedBytes,
            "submittedHash" to s?.submittedHash?.let { java.lang.Long.toHexString(it) },
            "framesWritten" to s?.framesWritten,
            "hwRateHz" to runCatching { if (active) usbAudio.readSampleRate() else null }.getOrNull(),
            "summary" to sessionSummary,
            "lastFailure" to lastFailureReason,
        )
    }

    fun debugStartCapture(limitBytes: Long): Boolean {
        val s = stream ?: return false
        s.startCapture(limitBytes)
        return true
    }

    fun debugTakeCapture(): ByteArray = stream?.takeCapture() ?: ByteArray(0)

    /** Debug lab: turn the DAC's own knob to [db], as if the listener had. */
    fun debugSetKnobDb(db: Double): Boolean = synchronized(lock) {
        val control = featureVolume ?: return false
        if (!featureVolumeAttached || !control.setDb(db)) return false
        dacBaseDb = db
        dacBaseKnown = true
        claimDb = db
        lastWrittenDb = null
        carriedDeviceKey = currentDeviceKey
        carriedBaseDb = db
        carriedWrittenDb = db
        saveHardwareLevelLocked()
        applyVolumeLocked()
        true
    }

    @Volatile private var wanted = false
    @Volatile private var active = false
    @Volatile private var activeSinceMs = 0L
    @Volatile private var clockMatched = false
    @Volatile private var hardwareVolume = false
    @Volatile private var configuredRateHz = 0
    @Volatile private var configuredChannelCount = 0
    @Volatile private var activeDsd = false
    @Volatile private var activeDsdMode = DsdOutputMode.PCM
    @Volatile private var softwareGainValue = 1f
    @Volatile private var lastHardwareRate = 0

    /**
     * The listener's own level, 0..1, as the app sees it.
     *
     * Not the system's media-stream volume: Android pins that at maximum
     * when a USB DAC attaches, so it is not a reading of anything the
     * listener chose. This is an *offset* from the DAC's own level, never an
     * absolute one — see [applyVolumeLocked] and
     * [com.music.bitchord.playback.audio.ListenerVolumePolicy].
     */
    @Volatile private var listenerLevel: Float =
        AppSettings.playerVolume.value.coerceIn(0f, 1f)

    /**
     * Whether the last DAC opened had a usable volume control of its own.
     * Unlike [hardwareVolume] it survives the session closing between songs,
     * so the next song's depth can be chosen before its session opens.
     */
    @Volatile private var dacHasHardwareVolume = false

    /** The level the DAC is set to, in dB, before the app's offset is added. */
    private var dacBaseDb: Double = 0.0
    /**
     * Survives teardown: the knob level and what the app last wrote for the
     * DAC it belongs to. A new session (next track, new rate) reads back the
     * level the app wrote, not the listener's knob; without this the slider
     * offset was applied again on every track until the DAC sat at minimum.
     */
    private var carriedDeviceKey: String? = null
    private var carriedBaseDb: Double? = null
    private var carriedWrittenDb: Double? = null
    private var dacBaseKnown = false

    /** The level the app last wrote to the DAC, in dB. */
    @Volatile private var lastWrittenDb: Double? = null

    /** What the DAC last read back, in dB. */
    @Volatile private var dacCurrentDb: Double? = null

    /**
     * Set when the listener's level has changed and has not been applied to
     * the DAC yet.
     *
     * The application is a USB control transfer, so it waits for the writer
     * thread rather than happening on the audio thread that reports the
     * change.
     */
    @Volatile private var volumeDirty = false

    /** When the DAC's own level was last re-read. */
    @Volatile private var lastDacLevelCheckMs = 0L

    private val usbAudio = UsbAudioDevice.getInstance(appContext)
    private var stream: UsbAudioStream? = null
    private val pcmLock = Object()
    private val pcmQueue = ArrayDeque<QueuedPcm>()
    @Volatile private var queuedBytes = 0
    @Volatile private var flushRequested = false
    @Volatile private var writerStop = false
    private var writer: Thread? = null
    private var connection: UsbDeviceConnection? = null
    private var sourceEncoding = 0
    private var activeWireBits = 0
    private var useFloatWrite = false
    @Volatile private var startMediaTimeUs = 0L
    @Volatile private var startMediaTimeNeedsInit = true
    @Volatile private var mediaTimeBaseFrames = 0L
    @Volatile private var lastWriteElapsedMs = 0L
    @Volatile private var writingInProgress = false
    @Volatile private var paused = false
    /**
     * The listener's transport state, independent of the lifetime of any one
     * usbdevfs session. A DAC hot-plug tears the session down and opens a new
     * one while the player may be paused; the new session must inherit that
     * pause instead of starting in the playing state and draining buffers.
     */
    @Volatile private var transportPaused = false
    private var featureVolume: UacFeatureVolume? = null
    /** True when the DAC answered GET_CUR for its clock during this session. */
    @Volatile private var clockReadbackSupported = false
    @Volatile private var lastClockCheckMs = 0L
    private var volumeReceiverRegistered = false
    /** Last exclusive open failure, for the signal-path dialog. Cleared on
     *  the next successful start so a stale reason never shows. */
    @Volatile var lastFailureReason: String? = null
        private set
    /** True when retrying the open could plausibly succeed (device/permission). */
    @Volatile private var lastFailureRetryable = false
    private var volumeProbed = false
    /** Fork setting: never let the DAC's Feature Unit own the listening level. */
    @Volatile private var forceSoftwareVolume = false
    @Volatile private var keepAliveEnabled = false
    @Volatile private var keepAliveRequested = false
    private val keepAliveSilence = ByteArray(16 * 1024)

    private val sessionBlockedDevices = java.util.concurrent.ConcurrentHashMap<String, String>()
    @Volatile private var currentDeviceKey: String? = null
    @Volatile private var sessionSummary: String = ""

    private val audioManager: AudioManager? =
        appContext.getSystemService(Context.AUDIO_SERVICE) as? AudioManager
    private val volumePrefs =
        appContext.getSharedPreferences("bitchord_exclusive_usb", Context.MODE_PRIVATE)

    init {
        // Async feedback is selected by UsbQuirkPolicy from the descriptors:
        // Auto enables continuous polling for any UAC2 DAC that advertises an
        // explicit feedback IN endpoint, so the UA4 needs no special entry.
        clearBlockedDevices()
    }

    private val volumeReceiver = object : BroadcastReceiver() {
        override fun onReceive(context: Context?, intent: Intent?) {
            if (intent?.action != VOLUME_CHANGED_ACTION) return
            val streamType = intent.getIntExtra(EXTRA_VOLUME_STREAM_TYPE, AudioManager.STREAM_MUSIC)
            if (streamType != AudioManager.STREAM_MUSIC) return
            syncSystemVolume()
        }
    }

    fun setWanted(enabled: Boolean) {
        synchronized(lock) {
            if (wanted == enabled) {
                if (enabled) {
                    ensureVolumeObserverLocked()
                    syncSystemVolume()
                }
                return
            }
            wanted = enabled
            if (!enabled) {
                teardownLocked(closeDevice = true)
            } else {
                clearBlockedDevices()
                ensureVolumeObserverLocked()
                syncSystemVolume()
            }
        }
    }

    fun isWanted(): Boolean = wanted

    /**
     * True when an exclusive open has something to try right now: a DAC is
     * attached, it has granted access, and a failed test has not disabled it.
     * Callers use this to avoid tearing down the working AudioTrack path for
     * an attempt that cannot get past the permission check.
     */
    fun canOpen(): Boolean {
        val manager = appContext.getSystemService(Context.USB_SERVICE) as? UsbManager ?: return false
        val device = manager.deviceList.values.firstOrNull { dev ->
            (0 until dev.interfaceCount).any {
                dev.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO
            }
        } ?: return false
        if (!manager.hasPermission(device)) return false
        return blockReasonFor(device.vendorId, device.productId) == null
    }

    /**
     * Software (PCM-scaled) volume instead of the DAC's hardware Feature Unit.
     *
     * Switching to software puts the DAC's own level back first, so the two
     * attenuations never stack — and so the DAC is not left louder than the
     * listener's knob says. Switching back takes effect at the next start.
     */
    fun setForceSoftwareVolume(value: Boolean) {
        synchronized(lock) {
            if (forceSoftwareVolume == value) return
            forceSoftwareVolume = value
            if (value && active && hardwareVolume) {
                // Undo the app's own offset and leave the DAC where the
                // listener's knob had it. Parking the control at 0 dB would
                // raise the level above that knob, which is the opposite of
                // what "use software instead" is meant to do.
                val base = if (dacBaseKnown) dacBaseDb else null
                if (base != null) {
                    runCatching { featureVolume?.setDb(base) }
                    lastWrittenDb = base
                }
                hardwareVolume = false
                applyVolumeLocked()
                Log.i(TAG, "volume forced to software; the DAC's own level left alone")
            }
        }
    }

    fun isForceSoftwareVolume(): Boolean = forceSoftwareVolume

    /** Optional silent USB traffic to keep DACs with aggressive auto-sleep awake. */
    fun setKeepAlive(value: Boolean) {
        keepAliveRequested = value
        keepAliveEnabled = value
    }

    fun isKeepAliveEnabled(): Boolean = keepAliveEnabled

    /** True when the attached DAC exposes a usable hardware volume (even if not used). */
    fun hasHardwareVolumeControl(): Boolean = active && featureVolume != null && (hardwareVolume || featureVolumeAttached)

    @Volatile private var featureVolumeAttached = false

    // ---- Per-output USB options (Settings › Audio Outputs › USB DAC) ----
    /** The DAC's level when the app took it, for "Restore Hardware Volume On Release". */
    private var claimDb: Double? = null
    /** Rate the last stream ran at, for "Reconfiguration Delay". */
    private var lastStreamRateHz = 0
    /** Devices warmed up since they were attached ("USB DAC Warmup on Startup"). */
    private val warmedDevices = HashSet<String>()
    /** Silence the writer sends before the first audio of this stream. */
    @Volatile private var pendingWarmupMs = 0
    /** Closed by "Release USB DAC while paused"; reopened by the sink on play. */
    @Volatile private var releasedForPause = false

    private fun usbProfile(): com.music.bitchord.ui.audiophile.OutputDeviceProfile? =
        com.music.bitchord.playback.ActiveOutputProfile.current()?.takeIf {
            it.kind == com.music.bitchord.ui.audiophile.OutputDeviceKind.USB_DAC ||
                it.kind == com.music.bitchord.ui.audiophile.OutputDeviceKind.NAMED
        } ?: AppSettings.audiophileAudioState.value.usbOutputProfile()

    private fun savedLevelKey(deviceKey: String) = "hw_level_db:$deviceKey"

    /** Remembers the DAC's own level for "Synchronize Hardware Volume". */
    private fun saveHardwareLevelLocked() {
        val key = currentDeviceKey ?: return
        if (!hardwareVolume || !dacBaseKnown) return
        volumePrefs?.edit()?.putFloat(savedLevelKey(key), dacBaseDb.toFloat())?.apply()
    }

    /**
     * "Release USB DAC while paused": hands the DAC back to Android. The
     * decoded audio already queued is kept; [consumeReleasedForPause] tells
     * the sink to reopen the endpoint when playback resumes.
     */
    fun releaseForPause() {
        synchronized(lock) {
            if (!active || !paused) return
            releasedForPause = true
            teardownLocked(closeDevice = true)
            Log.i(TAG, "USB DAC released while paused")
        }
    }

    fun isReleasedForPause(): Boolean = releasedForPause

    /** Released for a pause that is still on: the DAC belongs to Android. */
    fun holdsReleaseForPause(): Boolean = releasedForPause && paused

    fun consumeReleasedForPause(): Boolean {
        val was = releasedForPause
        releasedForPause = false
        return was
    }

    fun isActive(): Boolean = active && stream?.isDetached != true

    fun isDsdActive(): Boolean = active && activeDsd

    fun currentDsdMode(): DsdOutputMode = activeDsdMode

    fun isClockMatched(): Boolean = active && clockMatched

    /** Whether the last open failure is worth retrying at the next track. */
    fun failureIsRetryable(): Boolean = lastFailureRetryable

    fun usesHardwareVolume(): Boolean = active && hardwareVolume

    /**
     * PCM software gain for exclusive output. 1 when the DAC's own control
     * carries the level; otherwise the listener's level as a sample gain.
     */
    fun softwareGain(): Float = if (!active || (hardwareVolume && !forceSoftwareVolume)) 1f else softwareGainValue

    /**
     * Whether the listener's level will be applied to the samples (rather than
     * the DAC's own control) at less than full scale. Read before a session
     * opens, so it does not require [active].
     */
    fun appliesSoftwareGain(): Boolean =
        (forceSoftwareVolume || !dacHasHardwareVolume) &&
            ListenerVolumePolicy.perceptualGain(AppSettings.playerVolume.value.coerceIn(0f, 1f)) < 1f - 1e-6f

    /**
     * The absolute level the DAC's own volume control is at, in dB.
     *
     * What the app last wrote to it — the knob's own level plus the phone's
     * slider offset — or what the DAC reads back when nothing has been
     * written yet. Null when the DAC has no volume control of its own, or
     * when its level cannot be read: then there is no absolute level to
     * name, and the app is scaling the samples instead.
     */
    fun hardwareOutputLevelDb(): Double? {
        if (!active || !hardwareVolume || forceSoftwareVolume) return null
        val written = lastWrittenDb
        if (written != null) return written
        return dacCurrentDb
    }

    fun currentRateHz(): Int = if (isActive()) configuredRateHz else 0

    fun activeWireBits(): Int = if (isActive()) activeWireBits else 0

    fun lastHardwareRateHz(): Int = lastHardwareRate

    fun supportedHardwareRatesHz(): List<Int> = usbAudio.querySupportedSampleRates()

    fun framesWritten(): Long = stream?.framesWritten ?: 0L

    /** Stage-2 telemetry: DAC async-feedback clock, in Hz. */
    fun feedbackRateHz(): Double = stream?.feedbackRateHz ?: 0.0

    fun feedbackCount(): Long = stream?.feedbackCount ?: 0L

    fun xrunCount(): Long = stream?.xrunCount ?: 0L

    fun transportStrikes(): Int = stream?.transportStrikes ?: 0

    fun submittedBytes(): Long = stream?.submittedBytes ?: 0L

    fun submittedHash(): Long = stream?.submittedHash ?: 0L

    fun isPaused(): Boolean = paused

    /** Bytes the sink has handed over that the DAC has not been sent yet. */
    fun queuedPcmBytes(): Int = queuedBytes

    /**
     * Pause/resume ISO writes without tearing down the USB session or
     * discarding already-decoded PCM in [pcmQueue]. [flush] clears the queue
     * on explicit seek/stop.
     */
    fun setPaused(value: Boolean) {
        if (!value) revalidateClockOnResume()
        transportPaused = value
        paused = value
        if (value) {
            lastWriteElapsedMs = 0L
        }
        Log.i(TAG, "exclusive transport paused=$value active=$active queued=$queuedBytes")
        synchronized(pcmLock) {
            pcmLock.notifyAll()
        }
    }

    /**
     * A pause is the longest window in which another app, or the DAC itself,
     * can move the clock. Resuming without re-reading it is how a stale
     * 48 kHz session keeps counting frames at 44.1 kHz.
     */
    private fun revalidateClockOnResume() {
        if (!active || !clockReadbackSupported) return
        val expected = configuredRateHz
        val reported = runCatching { usbAudio.readSampleRate() }.getOrDefault(-1)
        if (reported > 0 && reported != expected) {
            val reason = "DAC clock is ${reported}Hz after pause, track needs ${expected}Hz"
            Log.w(TAG, "Exclusive USB resume rejected: $reason")
            synchronized(lock) {
                if (active) failLocked(reason)
            }
            return
        }
        lastClockCheckMs = SystemClock.elapsedRealtime()
    }

    /** True while the isochronous stream is still accepting PCM. */
    fun isStreamAlive(): Boolean =
        active && stream?.isAlive == true && stream?.isDetached != true

    /**
     * True while PCM is actively queued/writing to the DAC or a USB write
     * completed within the last 750 ms. Prevents the UI seekbar from advancing
     * on wall-clock time when the USB pipeline is starved.
     */
    fun isStreamingAudio(): Boolean {
        if (!isStreamAlive() || paused) return false
        if (writingInProgress || queuedBytes > 0) return true
        val last = lastWriteElapsedMs
        return last > 0L && (SystemClock.elapsedRealtime() - last) in 0L..750L
    }

    /** Re-anchor the Media3 clock after an explicit seek. */
    fun noteSeek(positionUs: Long) {
        val timeUs = positionUs.coerceAtLeast(0L)
        val rate = configuredRateHz.coerceAtLeast(1)
        val targetFrames = timeUs * rate / C.MICROS_PER_SECOND
        Log.i(
            TAG,
            "seek timeUs=$timeUs targetFrames=$targetFrames rate=$rate " +
                "clock=${stream?.framesWritten} alive=${stream?.isAlive}",
        )
        synchronized(pcmLock) {
            mediaTimeBaseFrames = stream?.framesWritten ?: 0L
            startMediaTimeNeedsInit = true
            lastWriteElapsedMs = 0L
        }
    }

    /** The last media-volume reading [syncSystemVolume] saw; negative before the first. */
    @Volatile private var lastSystemLevel = -1f

    /**
     * Follows the system's own media volume, when the system is in charge.
     *
     * A hardware volume key moves the system's media stream, and that is the
     * listener's level — until a USB DAC attaches, at which point Android
     * pins the stream at maximum and the reading says nothing about what the
     * listener chose. A pinned reading is ignored, and the app's own level
     * stands.
     */
    fun syncSystemVolume() {
        val system = MediaVolumeProbe.levelOf(audioManager)
        val last = lastSystemLevel
        lastSystemLevel = system
        // Only a reading that moved is the listener's doing; the same one
        // seen again at a track start must not undo the app's own level.
        if (!ListenerVolumePolicy.shouldAdoptSystemReading(system, last)) return
        val usbAttached = MediaVolumeProbe.usbOutputAttached(audioManager) || active
        val attachPin = usbAttached && system >= 0.999f &&
            AppSettings.playerVolume.value < 0.999f &&
            active && SystemClock.elapsedRealtime() - activeSinceMs < 2_000L
        if (attachPin) return
        AppSettings.setPlayerVolume(system)
    }

    /**
     * Opens the exclusive stream at the track's own rate and channel count.
     *
     * There is no resampler on this path, so a rate the DAC's clock cannot
     * lock to must not be streamed anyway: that plays at the wrong pitch and
     * speed, with the underruns showing up as artifacts in quiet passages.
     * PCM may fall back to AudioTrack; raw DSD/DoP is rejected by the sink
     * rather than reinterpreted as PCM.
     */
    fun configure(
        format: Format,
        bitDepthHint: Int? = null,
        dsdMode: DsdOutputMode? = null,
    ): Boolean {
        if (!wanted) return false
        // "Release USB DAC while paused" handed the DAC back to Android; it
        // stays released until playback resumes ([setPaused] false), or
        // another app could never use it.
        if (releasedForPause && paused) {
            Log.i(TAG, "open deferred: DAC released while paused, reopening on resume")
            return false
        }
        if (format.sampleMimeType != MimeTypes.AUDIO_RAW ||
            format.sampleRate <= 0 ||
            format.channelCount !in 1..PrecisionAudioSink.MAX_CHANNELS
        ) {
            return false
        }
        val floatSource = format.pcmEncoding == C.ENCODING_PCM_FLOAT
        val sourceBits = sourceBitDepth(format.pcmEncoding)
        if (!floatSource && sourceBits == 0) return false
        // An explicit depth (the output's Sample Format, or the source depth
        // under Bit Perfect) wins; configureLocked falls back to a depth the
        // DAC offers at this rate when it has no alt for the requested one.
        val resolvedBits = when {
            bitDepthHint != null && bitDepthHint > 0 -> bitDepthHint
            format.sampleRate > 192_000 -> 32
            format.sampleRate > 48_000 -> 24
            sourceBits > 0 -> sourceBits
            else -> 16
        }
        synchronized(lock) {
            if (!wanted) return false
            return runCatching {
                configureLocked(
                    format.sampleRate,
                    format.channelCount,
                    resolvedBits,
                    floatSource,
                    format.pcmEncoding,
                    dsdMode,
                )
            }.onFailure { error ->
                Log.w(TAG, "Exclusive USB configure failed", error)
                teardownLocked(closeDevice = true)
            }.getOrDefault(false)
        }
    }

    fun write(
        buffer: ByteBuffer,
        presentationTimeUs: Long,
        isFloatBuffer: Boolean = useFloatWrite,
        rawPcmEncoding: Int = sourceEncoding,
    ): Boolean {
        if (!buffer.hasRemaining()) return true
        if (paused) return false
        val running = stream
        if (!wanted || !active || running == null || !running.isAlive) return false
        val size = buffer.remaining()
        // Full queue means "try again", like AudioTrack. Blocking here holds
        // ExoPlayer's playback thread, and that thread is what loads the next
        // network bytes. A forward seek then plays the buffered couple of
        // seconds and sticks on the loading spinner.
        synchronized(pcmLock) {
            if (queuedBytes > 0 && queuedBytes + size > MAX_QUEUED_BYTES) return false
        }
        if (startMediaTimeNeedsInit) {
            mediaTimeBaseFrames = running.framesWritten
            startMediaTimeUs = presentationTimeUs.coerceAtLeast(0L)
            startMediaTimeNeedsInit = false
        }
        // Slice the sink's buffer into a few milliseconds each. The writer
        // checks pause and the listener's level between slices, so a stop or
        // a volume step is heard now rather than after the whole buffer has
        // been submitted to the DAC. The samples stay unscaled in the queue;
        // gain is applied at write time so a level change also covers audio
        // that was decoded ahead of the DAC.
        val bytesPerSample = when {
            isFloatBuffer -> Float.SIZE_BYTES
            rawPcmEncoding == C.ENCODING_PCM_16BIT -> 2
            rawPcmEncoding == C.ENCODING_PCM_24BIT -> 3
            else -> 4
        }
        val frameBytes = (bytesPerSample * configuredChannelCount).coerceAtLeast(1)
        val framesPerSlice = (configuredRateHz / 200).coerceAtLeast(24)
        val sliceBytes = (framesPerSlice * frameBytes).coerceAtLeast(frameBytes)
        val chunks = ArrayList<QueuedPcm>(4)
        if (isFloatBuffer) {
            val floats = FloatArray(size / Float.SIZE_BYTES)
            buffer.order(ByteOrder.LITTLE_ENDIAN).asFloatBuffer().get(floats)
            buffer.position(buffer.limit())
            val samplesPerSlice = (framesPerSlice * configuredChannelCount).coerceAtLeast(1)
            var offset = 0
            while (offset < floats.size) {
                val count = minOf(samplesPerSlice, floats.size - offset)
                val part = if (offset == 0 && count == floats.size) {
                    floats
                } else {
                    floats.copyOfRange(offset, offset + count)
                }
                chunks += QueuedPcm(part, null, 0, count * Float.SIZE_BYTES)
                offset += count
            }
        } else {
            val encoding = writeRawEncoding(rawPcmEncoding)
            if (encoding < 0) return false
            val bytes = ByteArray(size)
            buffer.get(bytes)
            if (activeDsd) {
                chunks += QueuedPcm(null, bytes, encoding, size)
            } else {
                var offset = 0
                while (offset < bytes.size) {
                    var count = minOf(sliceBytes, bytes.size - offset)
                    // Keep every slice frame-aligned; only the tail can be short.
                    if (offset + count < bytes.size) {
                        count -= count % frameBytes
                        if (count <= 0) count = minOf(sliceBytes, bytes.size - offset)
                    }
                    val part = if (offset == 0 && count == bytes.size) {
                        bytes
                    } else {
                        bytes.copyOfRange(offset, offset + count)
                    }
                    chunks += QueuedPcm(null, part, encoding, count)
                    offset += count
                }
            }
        }
        synchronized(pcmLock) {
            // A pause that lands mid-copy must not drop a buffer the caller
            // already handed over; the writer waits while paused anyway.
            if (writerStop) return false
            for (chunk in chunks) {
                pcmQueue.addLast(chunk)
                queuedBytes += chunk.byteSize
            }
            pcmLock.notifyAll()
        }
        return true
    }

    fun getCurrentPositionUs(): Long {
        val running = stream ?: return androidx.media3.exoplayer.audio.AudioSink.CURRENT_POSITION_NOT_SET
        if (!active || configuredRateHz <= 0 || startMediaTimeNeedsInit) {
            return androidx.media3.exoplayer.audio.AudioSink.CURRENT_POSITION_NOT_SET
        }
        val frames = (running.framesWritten - mediaTimeBaseFrames).coerceAtLeast(0L)
        return startMediaTimeUs + frames * C.MICROS_PER_SECOND / configuredRateHz
    }

    /**
     * Writes are blocking and consume the Media3 buffer. Reporting "pending"
     * while the ISO stream is merely alive makes ExoPlayer wait to drain an
     * AudioTrack that does not exist — next-track / seek stalls for seconds.
     */
    /**
     * ExoPlayer treats "no pending data" as "the sink is idle" and drops to
     * BUFFERING between DASH chunks. While exclusive USB is playing, the
     * isochronous pipeline is that pending audio.
     */
    fun hasPendingData(): Boolean =
        isStreamAlive() && (queuedBytes > 0 || !paused)

    fun flush() {
        synchronized(pcmLock) {
            pcmQueue.clear()
            queuedBytes = 0
            flushRequested = true
            lastWriteElapsedMs = 0L
            mediaTimeBaseFrames = stream?.framesWritten ?: 0L
            startMediaTimeNeedsInit = true
            // Seek only flushes the sink. ExoPlayer does not call play()
            // again, so a pause flag left set here means every later buffer
            // is refused and the DAC stays silent while the bar moves on.
            paused = transportPaused
            pcmLock.notifyAll()
        }
    }

    /**
     * The stream stopped without the device being closed. [flush] discards
     * leftover URBs and marks it running again. [start] would zero the DAC
     * clock and make the sink position jump back to the beginning.
     */
    fun restartIfStopped(): Boolean {
        val running = stream ?: return false
        // A session parked by the clock watchdog (or by teardown) is not a
        // stream to re-arm; restarting it would write the same bytes at the
        // wrong rate again.
        if (!active) return false
        if (running.isAlive) return false
        if (!running.start()) return false
        synchronized(lock) {
            paused = transportPaused
            mediaTimeBaseFrames = running.framesWritten
        }
        Log.i(TAG, "seek rearmed clock=${running.framesWritten} startUs=$startMediaTimeUs")
        return true
    }

    fun handleDiscontinuity() {
        // A DASH segment boundary is not a seek. Resetting the sink clock
        // here made ExoPlayer wait forever after the first ~5s chunk
        // ("keeps loading") while the DAC had already stopped.
    }

    /**
     * ExoPlayer sink reset between items. Keep the USB session so the next
     * configure can reuse the stream instead of closeDevice + Feature Unit
     * re-probe (seconds of control-transfer timeouts).
     */
    fun prepareForNextItem() {
        synchronized(pcmLock) {
            pcmQueue.clear()
            queuedBytes = 0
            flushRequested = true
            paused = transportPaused
            pcmLock.notifyAll()
        }
        synchronized(lock) {
            // The listener's level carries over to the next track. Resetting
            // it to full here is what used to make every track boundary jump
            // to maximum volume.
            listenerLevel = AppSettings.playerVolume.value.coerceIn(0f, 1f)
            volumeDirty = true
        }
        startMediaTimeNeedsInit = true
        startMediaTimeUs = 0L
        mediaTimeBaseFrames = stream?.framesWritten ?: 0L
    }

    fun reset() {
        synchronized(lock) {
            teardownLocked(closeDevice = true)
        }
    }

    fun release() {
        synchronized(lock) {
            wanted = false
            teardownLocked(closeDevice = true)
        }
    }

    /**
     * The listener's own level, 0..1.
     *
     * Applied as an attenuation *from* the level the output already has: the
     * DAC's knob stays where the listener put it, and the phone's slider
     * moves the sound down from there. It is never written as a level of its
     * own — that is what used to stomp the DAC's knob, and since Android
     * pins the media stream at maximum when a DAC attaches, the level
     * written was always "maximum".
     *
     * Only the level itself is set here. Writing it to the DAC is a USB
     * control transfer, and those are slow enough to be heard as a hiccup —
     * so they happen on the writer thread, never on the audio thread that
     * calls this.
     */
    fun setListenerLevel(level: Float) {
        val normalized = level.coerceIn(0f, 1f)
        synchronized(lock) {
            if (listenerLevel == normalized && !volumeDirty) return
            listenerLevel = normalized
            volumeDirty = true
        }
    }

    private fun configureLocked(
        sampleRate: Int,
        channelCount: Int,
        sourceBits: Int,
        floatSource: Boolean,
        pcmEncoding: Int,
        dsdMode: DsdOutputMode? = null,
    ): Boolean {
        val effectiveDsdMode = dsdMode
        val manager = appContext.getSystemService(Context.USB_SERVICE) as UsbManager
        val usbDevice = manager.deviceList.values.firstOrNull { dev ->
            (0 until dev.interfaceCount).any {
                dev.getInterface(it).interfaceClass == UsbConstants.USB_CLASS_AUDIO
            }
        } ?: return failLocked("no USB audio device", retryable = true)
        if (!manager.hasPermission(usbDevice)) {
            return failLocked("USB permission missing", retryable = true)
        }
        blockReasonFor(usbDevice.vendorId, usbDevice.productId)?.let { reason ->
            return failLocked("disabled for this DAC after a failed test ($reason) — turn USB Exclusive off and on to retry")
        }
        val deviceKey = "${usbDevice.vendorId}:${usbDevice.productId}"

        val bits = if (sourceBits > 0) sourceBits else (if (floatSource) 24 else 16)
        val reuse = stream
        if (reuse != null &&
            reuse.isAlive && !reuse.isDetached &&
            currentDeviceKey == deviceKey &&
            configuredRateHz == sampleRate &&
            configuredChannelCount == channelCount &&
            active &&
            sourceEncoding == pcmEncoding &&
            useFloatWrite == floatSource &&
            activeDsd == (effectiveDsdMode != null) &&
            (effectiveDsdMode == null || activeDsdMode == effectiveDsdMode)
        ) {
            // The session was opened for this exact format; before trusting
            // it again, ask the DAC whether its clock still sits there.
            val reported = runCatching { usbAudio.readSampleRate() }.getOrDefault(-1)
            if (reported <= 0 || reported == sampleRate) {
                if (reported > 0) {
                    lastHardwareRate = reported
                    clockMatched = true
                    clockReadbackSupported = true
                }
                paused = transportPaused
                startMediaTimeNeedsInit = true
                mediaTimeBaseFrames = reuse.framesWritten
                lastClockCheckMs = SystemClock.elapsedRealtime()
                ensureVolumeObserverLocked()
                // The listener's level carries over to the next track; it is
                // not reset to full here.
                listenerLevel = AppSettings.playerVolume.value.coerceIn(0f, 1f)
                volumeDirty = true
                return true
            }
            Log.w(TAG, "reuse rejected: DAC clock is ${reported}Hz, track needs ${sampleRate}Hz")
        }

        // "Reconfiguration Delay": DACs that need time between a stream ending
        // and the next one starting at another rate.
        val profileNow = usbProfile()
        val reconfDelay = profileNow?.reconfigurationDelayMs ?: 0
        if (reconfDelay > 0 && lastStreamRateHz > 0 && lastStreamRateHz != sampleRate) {
            stopStreamLocked()
            Log.i(TAG, "reconfiguration delay ${reconfDelay}ms: ${lastStreamRateHz}Hz -> ${sampleRate}Hz")
            Thread.sleep(reconfDelay.toLong())
        }
        stopStreamLocked()
        usbAudio.closeDevice()
        connection = null
        currentDeviceKey = deviceKey
        val info = usbAudio.openDevice(usbDevice)
            ?: return failLocked("openDevice failed" + (usbAudio.lastOpenError?.let { ": $it" } ?: ""))
        val tweaks = AppSettings.audiophileAudioState.value.advancedTweaks
        val quirk = UsbQuirkPolicy.resolve(
            base = DacQuirks.forDevice(usbDevice.vendorId, usbDevice.productId),
            uacVersion = info.uacVersion,
            hasFeedbackEndpoint = info.endpointFeedbackAddress > 0,
            asyncFeedbackMode = tweaks.usbAsyncFeedbackMode,
            rateSwitchSequence = tweaks.usbRateSwitchSequence,
            settleDelayMs = tweaks.usbPllSettleMs,
        )
        keepAliveEnabled = keepAliveRequested || quirk.keepAlive
        // Fills clockSourceRateMap, which lets setSampleRate() prefer the
        // crystal whose GET_RANGE actually covers the track rate.
        usbAudio.querySupportedSampleRates()
        val effectiveSampleRate = sampleRate

        val selectedDsdAlt = when (effectiveDsdMode) {
            DsdOutputMode.NATIVE_RAW -> usbAudio.findRawDsdAltSetting(effectiveSampleRate, channelCount)
            DsdOutputMode.DOP -> usbAudio.findDopAltSetting(effectiveSampleRate, channelCount)
            else -> null
        }
        if (effectiveDsdMode == DsdOutputMode.NATIVE_RAW && selectedDsdAlt == null) {
            // The extractor already emitted raw UAC2 slots. Selecting a DoP alt
            // here cannot repacketize them, so there is no safe transport fallback.
            return failLocked("DAC exposes no raw-DSD alt at ${effectiveSampleRate}Hz; select DoP or PCM before playback")
        }
        val dsdAlt = if (effectiveDsdMode == DsdOutputMode.DOP) {
            selectedDsdAlt ?: usbAudio.findDopAltSetting(effectiveSampleRate, channelCount)
        } else {
            selectedDsdAlt
        }
        var (alt, wireBits) = when {
            effectiveDsdMode != null && dsdAlt != null -> dsdAlt.alternateSetting to dsdAlt.bitResolution
            effectiveDsdMode != null -> return failLocked("no USB DSD alt carries ${channelCount}ch at ${effectiveSampleRate}Hz")
            else -> usbAudio.findAltSetting(bits, effectiveSampleRate, channelCount)
                ?: return failLocked("no USB alt carries ${channelCount}ch ${bits}-bit at ${effectiveSampleRate}Hz")
        }
        // DoP may use another PCM24 alt. Raw UAC2 must retain its real
        // raw-DSD alt; a generic PCM alt would reinterpret the DSD slots.
        fun armStreamingAlt(): Boolean {
            if (usbAudio.setAltSetting(alt)) return true
            val fallbackAlt = if (effectiveDsdMode == DsdOutputMode.NATIVE_RAW) {
                null
            } else {
                usbAudio.findAltSetting(24, effectiveSampleRate, channelCount)
            }
            if (fallbackAlt != null && fallbackAlt.first != alt &&
                usbAudio.setAltSetting(fallbackAlt.first)
            ) {
                alt = fallbackAlt.first
                wireBits = fallbackAlt.second
                return true
            }
            return false
        }

        // Drop Alt-0 first is the quirk for DACs that reject or mis-apply
        // SET_CUR while a streaming alternate is active. The settle delay is
        // applied in both orderings, before GET_CUR is trusted.
        if (quirk.altBeforeSetCur) {
            Log.i(TAG, "rate switch: drop alt 0 first, then SET_CUR ${effectiveSampleRate}Hz")
            usbAudio.setAltSetting(0)
        }
        var rateSetBefore = usbAudio.setSampleRate(effectiveSampleRate)
        if (quirk.settleDelayMs > 0) Thread.sleep(quirk.settleDelayMs.toLong())
        if (!armStreamingAlt()) return failLocked("setAltSetting $alt failed")
        var reported = usbAudio.readSampleRate()
        if (!rateSetBefore || (reported > 0 && reported != effectiveSampleRate)) {
            if (quirk.altBeforeSetCur) usbAudio.setAltSetting(0)
            rateSetBefore = usbAudio.setSampleRate(effectiveSampleRate)
            if (quirk.settleDelayMs > 0) Thread.sleep(quirk.settleDelayMs.toLong())
            if (quirk.altBeforeSetCur && !armStreamingAlt()) {
                return failLocked("setAltSetting $alt failed after rate retry")
            }
            reported = usbAudio.readSampleRate()
        }
        // A DAC's PLL needs a moment to relock, and GET_CUR can report the
        // old rate until it does. Give it a bounded settle before calling a
        // disagreeing readback a failure.
        var settleTries = 0
        while (reported > 0 && reported != effectiveSampleRate && settleTries < CLOCK_SETTLE_TRIES) {
            Thread.sleep(CLOCK_SETTLE_STEP_MS)
            reported = usbAudio.readSampleRate()
            settleTries++
        }

        // There is no resampler behind this path: the DAC either runs at the
        // track rate or the bytes are played at the wrong speed. A readback
        // that disagrees (or a write to a clock the descriptors do not name,
        // with no readback to check it) is a fail, not a reason to negotiate
        // some other rate.
        val clockReadback = reported > 0
        val clockVerified = if (clockReadback) {
            reported == effectiveSampleRate
        } else {
            rateSetBefore && usbAudio.isRateWriteTrusted()
        }
        if (!clockVerified) {
            val detail = if (clockReadback) {
                "DAC clock is ${reported}Hz, track needs ${effectiveSampleRate}Hz (no resampling in bit-perfect)"
            } else {
                "DAC did not accept the ${effectiveSampleRate}Hz clock request and does not report its rate"
            }
            return failLocked(detail)
        }

        val selected = (0 until usbDevice.interfaceCount)
            .map { usbDevice.getInterface(it) }
            .firstOrNull {
                it.interfaceClass == UsbConstants.USB_CLASS_AUDIO &&
                    it.interfaceSubclass == 2 &&
                    // Playback interface only: headset dongles also expose a
                    // microphone AS interface with the same alt numbers.
                    it.id == info.interfaceId &&
                    it.alternateSetting == alt &&
                    it.endpointCount > 0
            }
        val selectedOut = selected?.let { iface ->
            (0 until iface.endpointCount).map { iface.getEndpoint(it) }
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_OUT
                }
        }
        if (selectedOut == null) return failLocked("alt $alt has no isochronous OUT endpoint")
        val selectedFeedback = selected?.let { iface ->
            (0 until iface.endpointCount).map { iface.getEndpoint(it) }
                .firstOrNull {
                    it.type == UsbConstants.USB_ENDPOINT_XFER_ISOC &&
                        it.direction == UsbConstants.USB_DIR_IN
                }
        }
        val maxPacket = isoPacketBytes(selectedOut.maxPacketSize)
        val dataInterval = selectedOut.interval.coerceAtLeast(1)
        val feedbackPacketSize = selectedFeedback?.maxPacketSize?.let { isoPacketBytes(it) }
            ?: info.feedbackPacketSize
        val feedbackInterval = selectedFeedback?.interval?.coerceAtLeast(1) ?: dataInterval
        val created = UsbAudioStream(
            info.fd,
            info.interfaceId,
            selectedOut.address,
            selectedFeedback?.address ?: 0,
            effectiveSampleRate,
            channelCount,
            wireBits,
            maxPacket,
            dataInterval,
            feedbackPacketSize,
            feedbackInterval,
            settleDelayMs = quirk.settleDelayMs,
            continuousFeedback = quirk.continuousFeedback,
        )
        if (!created.isReady || !created.start()) {
            created.release()
            return failLocked("decent USB start failed")
        }
        connection = info.connection
        stream = created
        sourceEncoding = pcmEncoding
        activeDsd = effectiveDsdMode != null
        activeDsdMode = effectiveDsdMode ?: DsdOutputMode.PCM
        activeWireBits = wireBits
        useFloatWrite = floatSource
        configuredRateHz = effectiveSampleRate
        configuredChannelCount = channelCount
        active = true
        activeSinceMs = SystemClock.elapsedRealtime()
        lastFailureReason = null
        lastFailureRetryable = false
        paused = transportPaused
        startMediaTimeNeedsInit = true
        startMediaTimeUs = 0L
        mediaTimeBaseFrames = 0L
        clockReadbackSupported = clockReadback
        clockMatched = clockReadback
        lastHardwareRate = if (clockReadback) reported else 0
        lastClockCheckMs = SystemClock.elapsedRealtime()
        // The DAC's own level, before the app adds anything to it. Read once
        // here and re-read whenever the listener moves the DAC's knob.
        dacBaseDb = 0.0
        dacBaseKnown = false
        lastWrittenDb = null
        dacCurrentDb = null
        volumeDirty = false
        if (!forceSoftwareVolume) {
            val controlId = (0 until usbDevice.interfaceCount)
                .map { usbDevice.getInterface(it) }
                .firstOrNull {
                    it.interfaceClass == UsbConstants.USB_CLASS_AUDIO && it.interfaceSubclass == 1
                }?.id ?: 0
            val volumeControl = UacFeatureVolume(info.connection, controlId)
            featureVolume = volumeControl
            val attached = volumeControl.attach()
            featureVolumeAttached = attached
            hardwareVolume = attached
            dacHasHardwareVolume = attached
            if (attached) {
                // The DAC's own level, before the app touched it: the
                // listener's knob, and the base the phone's slider offsets
                // from. What the control reads now is the same thing unless
                // the verification failed to put it back.
                val read = volumeControl.originalDb() ?: volumeControl.currentDb()
                val carried = carriedBaseDb
                val written = carriedWrittenDb
                val base = if (read != null && carried != null && written != null &&
                    carriedDeviceKey == deviceKey &&
                    kotlin.math.abs(read - written) <= volumeControl.resolutionDb() + 0.5
                ) {
                    // Still where this app left it: the knob is the carried base.
                    carried
                } else {
                    read
                }
                claimDb = base
                // "Synchronize Hardware Volume": put back the level saved for
                // this DAC (DACs that forget it come up at MAXIMUM).
                val saved = if (profileNow?.syncHardwareVolume != false) {
                    volumePrefs?.takeIf { it.contains(savedLevelKey(deviceKey)) }
                        ?.getFloat(savedLevelKey(deviceKey), 0f)?.toDouble()
                        ?.takeIf { it in volumeControl.minDb()..volumeControl.maxDb() }
                } else {
                    null
                }
                if (saved != null && (base == null || kotlin.math.abs(saved - base) > 0.05) &&
                    volumeControl.setDb(saved)
                ) {
                    dacBaseDb = saved
                    dacBaseKnown = true
                    Log.i(TAG, "hardware volume synchronized to saved ${saved}dB (DAC was ${base}dB)")
                } else if (base != null) {
                    dacBaseDb = base
                    dacBaseKnown = true
                }
            }
        } else {
            featureVolume = null
            featureVolumeAttached = false
            hardwareVolume = false
        }
        Log.i(
            TAG,
            "decent USB started ${usbDevice.productName} ${effectiveSampleRate}Hz " +
                "alt=$alt wireBits=$wireBits reported=$reported clockMatched=$clockMatched " +
                "hardwareVolume=$hardwareVolume transportPaused=$transportPaused",
        )

        // Playing again on the DAC: a later pause starts a fresh release.
        releasedForPause = false
        ensureVolumeObserverLocked()
        listenerLevel = AppSettings.playerVolume.value.coerceIn(0f, 1f)
        // Applied here rather than left to the writer thread: this is the
        // session's first level, and the writer has not started yet.
        applyVolumeLocked()
        Log.i(
            TAG,
            "exclusive volume hardware=$hardwareVolume level=$listenerLevel " +
                "dacBase=${dacBaseDb}dB softwareGain=$softwareGainValue",
        )
        sessionSummary = "started rate=${effectiveSampleRate}Hz ch=$channelCount alt=$alt wireBits=$wireBits " +
            "reported=$reported clockMatched=$clockMatched readback=$clockReadbackSupported " +
            "hardwareVolume=$hardwareVolume maxPacket=$maxPacket interval=$dataInterval " +
            "feedback=${selectedFeedback != null} dsdMode=$activeDsdMode"
        val warmStart = profileNow?.usbWarmupOnStartup == true && deviceKey !in warmedDevices
        val warmFormat = profileNow?.usbFormatWarmups == true && lastStreamRateHz > 0
        pendingWarmupMs = if (warmStart || warmFormat) WARMUP_MS else 0
        warmedDevices += deviceKey
        lastStreamRateHz = effectiveSampleRate
        debugArmCapture.takeIf { it > 0 }?.let { n ->
            created.startCapture(n)
            debugArmCapture = 0L
        }
        startWriterLocked(created)
        return true
    }

    // ── Fork: safety guard + diagnostics ──

    private fun blockReasonFor(vendorId: Int, productId: Int): String? =
        sessionBlockedDevices[vendorId.toString() + ":" + productId]

    /** Forget every DAC the guard disabled. */
    fun clearBlockedDevices() {
        sessionBlockedDevices.clear()
        val prefs = volumePrefs ?: return
        val editor = prefs.edit()
        prefs.all?.keys?.filter { it.startsWith(KEY_BLOCK_PREFIX) }?.forEach { editor.remove(it) }
        editor.apply()
    }

    /** Text for the signal-path "copy USB diagnostic" button. */
    fun diagnosticReport(): String = buildString {
        append("BitChord USB diagnostic\n")
        append("active=$active wanted=$wanted rate=$configuredRateHz clockMatched=$clockMatched ")
        append("hardwareVolume=$hardwareVolume forceSoftwareVolume=$forceSoftwareVolume\n")
        if (sessionSummary.isNotEmpty()) append(sessionSummary).append('\n')
        lastFailureReason?.let { append("lastFailure=").append(it).append('\n') }
        append(runCatching { usbAudio.diagnosticReport() }.getOrDefault(""))
    }

    private fun ensureVolumeObserverLocked() {
        if (volumeReceiverRegistered) return
        volumeReceiverRegistered = runCatching {
            ContextCompat.registerReceiver(
                appContext,
                volumeReceiver,
                IntentFilter(VOLUME_CHANGED_ACTION),
                ContextCompat.RECEIVER_EXPORTED,
            )
            true
        }.getOrDefault(false)
    }

    private fun unregisterVolumeObserverLocked() {
        if (!volumeReceiverRegistered) return
        runCatching { appContext.unregisterReceiver(volumeReceiver) }
        volumeReceiverRegistered = false
    }

    /**
     * Applies the listener's level.
     *
     * Two ways to do it, and the DAC's own control decides which:
     *
     *  - **The DAC's own volume control.** The level written is the DAC's
     *    own level plus the slider's attenuation: an *offset*, never a level
     *    of its own. The listener's knob stays where they put it, and the
     *    phone's slider moves the sound down from there. Writing an absolute
     *    level instead is what used to stomp the knob — and since Android
     *    pins the media stream at maximum when a DAC attaches, the absolute
     *    level was always "maximum", which is how a DAC ended up at full
     *    volume with the phone's slider showing something else entirely.
     *  - **Software.** When the DAC has no usable volume control, or its
     *    level cannot be read, the samples are scaled instead — with the
     *    same curve the phone's own mixer uses, so that the slider means the
     *    same thing on every path.
     */
    private fun applyVolumeLocked() {
        val level = listenerLevel.coerceIn(0f, 1f)
        if (hardwareVolume && !forceSoftwareVolume) {
            val control = featureVolume
            val base = if (control != null) dacBaseDbLocked(control) else null
            if (base != null && control != null) {
                val target = ListenerVolumePolicy.dacTargetDb(
                    baseDb = base,
                    level = level,
                    minDb = control.minDb(),
                    maxDb = control.maxDb(),
                )
                val current = dacCurrentDb
                val alreadyThere = current != null && kotlin.math.abs(target - current) <= 0.05
                val written = lastWrittenDb
                val needsWrite = !alreadyThere &&
                    (written == null || kotlin.math.abs(target - written) > 0.05)
                if (needsWrite) {
                    if (control.setDb(target)) {
                        lastWrittenDb = target
                        carriedDeviceKey = currentDeviceKey
                        carriedBaseDb = base
                        carriedWrittenDb = target
                        softwareGainValue = 1f
                        return
                    }
                    Log.w(TAG, "Feature Unit SET_CUR failed; falling back to perceptual software gain")
                    hardwareVolume = false
                } else {
                    // The DAC is already where it should be — at full volume
                    // with the knob where the listener left it, nothing is
                    // written to it at all.
                    lastWrittenDb = target
                    carriedDeviceKey = currentDeviceKey
                    carriedBaseDb = base
                    carriedWrittenDb = target
                    softwareGainValue = 1f
                    return
                }
            } else {
                // The DAC's own level cannot be read, so there is no base to
                // offset from. The app scales the samples instead.
                hardwareVolume = false
            }
        }
        softwareGainValue = ListenerVolumePolicy.perceptualGain(level)
    }

    /**
     * The DAC's own level, which the phone's slider offsets from.
     *
     * Read rather than remembered, so a knob the listener turns while the
     * app is playing is picked up: when the DAC's level is no longer what
     * this app last wrote to it, the listener has moved it, and that is the
     * new base.
     */
    private fun dacBaseDbLocked(control: UacFeatureVolume): Double? {
        val current = control.currentDb()
        dacCurrentDb = current
        if (current == null) return null
        val written = lastWrittenDb
        val epsilon = control.resolutionDb() + 0.5
        if (written != null && kotlin.math.abs(current - written) > epsilon) {
            dacBaseDb = current
            lastWrittenDb = null
            Log.i(TAG, "DAC level moved to ${current}dB; the phone's slider offsets from there")
        }
        if (!dacBaseKnown) {
            dacBaseDb = current
            dacBaseKnown = true
        }
        return dacBaseDb
    }

    private fun startWriterLocked(target: UsbAudioStream) {
        stopWriterLocked()
        writerStop = false
        flushRequested = false
        val thread = Thread({ writeLoop(target) }, "ExclusiveUsbWriter")
        writer = thread
        thread.start()
    }

    /**
     * Signal the writer thread to exit, drop queued PCM, and wait for it to
     * finish. The join is unbounded on purpose: a timeout here is what let the
     * old code release() the native context while the writer was still inside
     * write() — a use-after-free. Callers MUST stop the native stream first
     * (see [stopStreamLocked]) so a write() blocked on a full URB ring returns
     * and this join is guaranteed to terminate.
     */
    private fun stopWriterLocked() {
        writerStop = true
        synchronized(pcmLock) {
            pcmQueue.clear()
            queuedBytes = 0
            pcmLock.notifyAll()
        }
        writer?.join()
        writer = null
    }

    /**
     * The app's fades and ducking on the DAC. Android's volume stage is not in
     * this path, so the level is put into the samples here, next to the wire,
     * where it is heard within the ring's few tens of milliseconds. At full
     * level nothing is touched. DSD cannot be scaled and is left alone.
     */
    @Volatile private var fadeTarget = 1f
    private var fadeNow = 1f

    /** The player's level (pause, skip and sleep fades, ducking), 0..1. */
    fun setFade(level: Float) {
        fadeTarget = level.coerceIn(0f, 1f)
    }

    private fun applyFades(next: QueuedPcm) {
        val from = fadeNow
        val goal = fadeTarget
        fadeNow = goal
        if (activeDsd || (from == 1f && goal == 1f)) return
        val channels = configuredChannelCount.coerceAtLeast(1)
        val bytesPerSample = when {
            next.floats != null -> 4
            next.encoding == RAW_PCM16 -> 2
            next.encoding == RAW_PCM24 -> 3
            else -> 4
        }
        val samples = next.floats?.size ?: ((next.raw?.size ?: 0) / bytesPerSample)
        val frames = samples / channels
        for (frame in 0 until frames) {
            val gain = (from + (goal - from) * (frame + 1) / frames).toDouble()
            for (channel in 0 until channels) {
                val i = frame * channels + channel
                if (next.floats != null) next.floats[i] = (next.floats[i] * gain).toFloat()
                else if (next.raw != null) scaleSample(next.raw, i * bytesPerSample, bytesPerSample, gain)
            }
        }
    }

    private fun writeLoop(target: UsbAudioStream) {
        runCatching { writeWarmup(target) }
        while (!writerStop) {
            val next = synchronized(pcmLock) {
                if (!writerStop && !flushRequested && (paused || pcmQueue.isEmpty())) {
                    pcmLock.wait(20)
                }
                if (writerStop) return@synchronized null
                if (flushRequested) {
                    flushRequested = false
                    return@synchronized FLUSH_MARKER
                }
                if (paused || pcmQueue.isEmpty()) return@synchronized IDLE_MARKER
                val chunk = pcmQueue.removeFirst()
                queuedBytes = (queuedBytes - chunk.byteSize).coerceAtLeast(0)
                chunk
            } ?: break
            if (next === FLUSH_MARKER) {
                runCatching { target.flush() }
                mediaTimeBaseFrames = target.framesWritten
                continue
            }
            if (next === IDLE_MARKER) {
                if (keepAliveEnabled) {
                    val encoding = when (activeWireBits) {
                        16 -> C.ENCODING_PCM_16BIT
                        24 -> C.ENCODING_PCM_24BIT
                        else -> C.ENCODING_PCM_32BIT
                    }
                    runCatching { target.writeRaw(keepAliveSilence, encoding) }
                } else {
                    runCatching { target.pump() }
                }
                continue
            }
            if (!clockStillMatches()) break
            maybeApplyVolume()
            maybeReapplyDacLevel()
            if (!target.isAlive) break
            // Software level is applied here, not when the buffer was queued:
            // a slider move then covers decoded-ahead audio immediately.
            val gain = softwareGain()
            if (!activeDsd && gain < 1f - 1e-6f) {
                if (next.floats != null) {
                    ExclusivePcmGain.apply(next.floats, gain)
                } else if (next.raw != null && next.encoding != 0) {
                    scalePcmBytes(next.raw, next.encoding, gain)
                }
            }
            applyFades(next)
            writingInProgress = true
            lastWriteElapsedMs = SystemClock.elapsedRealtime()
            try {
                if (next.floats != null) target.write(next.floats)
                else if (next.raw != null && activeDsd) target.writeDsd(next.raw, activeWireBits)
                else if (next.raw != null) target.writeRaw(next.raw, next.encoding)
            } finally {
                writingInProgress = false
                lastWriteElapsedMs = SystemClock.elapsedRealtime()
            }
        }
    }

    /**
     * Warm-up silence: PCM zeros, or DSD idle (0x69) packed as DoP / raw, so
     * the DAC locks onto the format before the first note.
     */
    private fun writeWarmup(target: UsbAudioStream) {
        val ms = pendingWarmupMs
        pendingWarmupMs = 0
        if (ms <= 0) return
        val ch = configuredChannelCount.coerceAtLeast(1)
        val frames = configuredRateHz.toLong() * ms / 1000
        if (activeDsd) {
            // One carrier frame = 2 (DoP) or 4 (raw) DSD bytes per channel.
            val perFrame = if (activeDsdMode == DsdOutputMode.DOP) 2 else 4
            val idle = ByteArray((frames * perFrame * ch).toInt().coerceAtMost(4 shl 20)) { 0x69 }
            val packed = if (activeDsdMode == DsdOutputMode.DOP) {
                com.music.bitchord.playback.decoder.DopPacker(ch).pack(idle, 0, idle.size)
            } else {
                com.music.bitchord.playback.decoder.RawDsdUac2Packer(ch)
                    .pack(idle, 0, idle.size, java.nio.ByteOrder.BIG_ENDIAN)
            }
            target.writeDsd(packed, activeWireBits)
        } else {
            val encoding = when (activeWireBits) {
                16 -> C.ENCODING_PCM_16BIT
                24 -> C.ENCODING_PCM_24BIT
                else -> C.ENCODING_PCM_32BIT
            }
            val bytesPerFrame = ch * (activeWireBits.coerceAtLeast(16) / 8)
            var left = frames * bytesPerFrame
            while (left > 0 && !writerStop) {
                val n = minOf(left, keepAliveSilence.size.toLong()).toInt() / bytesPerFrame * bytesPerFrame
                if (n <= 0) break
                target.writeRaw(if (n == keepAliveSilence.size) keepAliveSilence else keepAliveSilence.copyOf(n), encoding)
                left -= n
            }
        }
        Log.i(TAG, "USB warm-up: ${ms}ms of silence before the first audio")
    }

    /**
     * Applies a level change that has been waiting.
     *
     * Called from the writer thread: the transfer to the DAC is slow enough
     * to be heard as a hiccup on the audio thread.
     */
    private fun maybeApplyVolume() {
        if (!volumeDirty) return
        synchronized(lock) {
            if (!volumeDirty) return
            volumeDirty = false
            applyVolumeLocked()
        }
    }

    /**
     * Keeps the phone's offset on top of the DAC's own level.
     *
     * The listener can turn the DAC's knob while the app is playing. The
     * knob moves the DAC's level, the app's offset would be lost with it,
     * and the sound would jump up by whatever the offset was. Re-reading
     * the level every couple of seconds puts the offset back on top of
     * wherever the knob now is.
     */
    private fun maybeReapplyDacLevel() {
        if (!active || !hardwareVolume || forceSoftwareVolume) return
        val now = SystemClock.elapsedRealtime()
        if (now - lastDacLevelCheckMs < DAC_LEVEL_CHECK_INTERVAL_MS) return
        lastDacLevelCheckMs = now
        synchronized(lock) { applyVolumeLocked() }
    }

    /**
     * Writer-thread clock watchdog. A DAC that moves its clock mid-stream
     * plays the same bytes at another pitch; the sink has to let go rather
     * than keep writing. Teardown cannot run here because it joins this
     * thread, so the session is parked and the next configure() tears it
     * down from the caller's thread.
     */
    private fun clockStillMatches(): Boolean {
        if (!clockReadbackSupported) return true
        val now = SystemClock.elapsedRealtime()
        if (now - lastClockCheckMs < CLOCK_CHECK_INTERVAL_MS) return true
        lastClockCheckMs = now
        val expected = configuredRateHz
        val reported = runCatching { usbAudio.readSampleRate() }.getOrDefault(-1)
        if (reported <= 0 || reported == expected) return true
        val reason = "DAC clock moved to ${reported}Hz mid-track (expected ${expected}Hz)"
        Log.w(TAG, "Exclusive USB writer stopped: $reason")
        currentDeviceKey?.let { sessionBlockedDevices[it] = reason }
        lastFailureReason = "stopped for safety: $reason"
        lastFailureRetryable = false
        clockMatched = false
        active = false
        writerStop = true
        return false
    }

    private fun stopStreamLocked() {
        val running = stream
        // Stop the native stream FIRST. This flips running=false so a write()
        // blocked on a full URB ring returns (the native reap loop wakes roughly
        // every 200ms and breaks). Only then can stopWriterLocked()'s unbounded
        // join() terminate — joining before stop() would always time out and
        // leave the writer alive.
        runCatching { running?.stop() }
        stopWriterLocked()
        // The writer thread is now guaranteed dead, so releasing native state is
        // safe. Releasing it while the writer was still alive was a use-after-free.
        if (running != null) {
            runCatching { running.drainUrbs() }
            runCatching { running.release() }
        }
        stream = null
        active = false
    }

    private fun teardownLocked(closeDevice: Boolean) {
        saveHardwareLevelLocked()
        if (closeDevice && hardwareVolume && usbProfile()?.restoreHardwareVolumeOnRelease == true) {
            // "Restore Hardware Volume On Release": the level the DAC had
            // when the app took it.
            claimDb?.let { level -> runCatching { featureVolume?.setDb(level) } }
        }
        claimDb = null
        stopStreamLocked()
        if (closeDevice) {
            runCatching { usbAudio.closeDevice() }
            connection = null
        }
        featureVolume = null
        featureVolumeAttached = false
        volumeProbed = false
        hardwareVolume = false
        clockMatched = false
        clockReadbackSupported = false
        configuredRateHz = 0
        configuredChannelCount = 0
        activeDsd = false
        activeDsdMode = DsdOutputMode.PCM
        active = false
        softwareGainValue = 1f
        dacBaseDb = 0.0
        dacBaseKnown = false
        lastWrittenDb = null
        dacCurrentDb = null
        volumeDirty = false
        startMediaTimeNeedsInit = true
        startMediaTimeUs = 0L
        mediaTimeBaseFrames = 0L
        paused = transportPaused
        if (closeDevice) unregisterVolumeObserverLocked()
    }

    private class QueuedPcm(
        val floats: FloatArray?,
        val raw: ByteArray?,
        val encoding: Int,
        val byteSize: Int,
    )

    private fun failLocked(reason: String, retryable: Boolean = false): Boolean {
        Log.w(TAG, "Exclusive USB fail-open: $reason")
        lastFailureReason = reason
        lastFailureRetryable = retryable
        teardownLocked(closeDevice = true)
        return false
    }

    companion object {
        /** The live instance, for the debug-only audio lab. Null in release. */
        @Volatile var debugInstance: ExclusiveUsbOutput? = null
        /** Debug: capture this many bytes from the first byte of the next stream. */
        @Volatile var debugArmCapture: Long = 0L

        const val TAG = "ExclusiveUsb"
        const val VOLUME_CHANGED_ACTION = "android.media.VOLUME_CHANGED_ACTION"
        const val EXTRA_VOLUME_STREAM_TYPE = "android.media.EXTRA_VOLUME_STREAM_TYPE"
        const val KEY_BLOCK_PREFIX = "blocked_dac_"
        const val WARMUP_MS = 250
        const val CLOCK_CHECK_INTERVAL_MS = 5_000L
        /** How often the DAC's own level is re-read while the session plays. */
        const val DAC_LEVEL_CHECK_INTERVAL_MS = 2_000L
        const val CLOCK_SETTLE_TRIES = 10
        const val CLOCK_SETTLE_STEP_MS = 20L
        const val RAW_PCM16 = 2
        const val RAW_PCM24 = 0x15
        const val RAW_PCM32 = 0x16
        // Keep decoded-ahead PCM small: EQ/reverb is baked in before this
        // queue, so anything sitting here is heard with the previous curve.
        // 64 KB is ~0.25 s at 44.1 kHz/24-bit and ~55 ms at 192 kHz/24-bit,
        // while still giving the writer enough to absorb scheduling jitter.
        const val MAX_QUEUED_BYTES = 64 * 1024
        private val FLUSH_MARKER = QueuedPcm(null, null, -1, 0)
        private val IDLE_MARKER = QueuedPcm(null, null, -2, 0)

        fun isoPacketBytes(raw: Int): Int {
            if (raw <= 0) return 0
            val extra = (raw shr 11) and 0x3
            val size = raw and 0x7FF
            return if (extra > 0) size * (1 + extra) else raw
        }

        fun minIsoPacketBytes(rateHz: Int, channels: Int, bitDepth: Int, interval: Int = 1): Int {
            val bpf = ((bitDepth + 7) / 8).coerceAtLeast(1) * channels.coerceIn(1, 8)
            val microframes = if (interval > 1) 1 shl (interval - 1).coerceAtMost(4) else 1
            val frames = ((rateHz + 7999) / 8000) * microframes + 1
            return frames * bpf
        }

        fun sourceBitDepth(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT, RAW_PCM16 -> 16
            C.ENCODING_PCM_24BIT, RAW_PCM24 -> 24
            C.ENCODING_PCM_32BIT, RAW_PCM32 -> 32
            else -> 0
        }

        fun writeRawEncoding(encoding: Int): Int = when (encoding) {
            C.ENCODING_PCM_16BIT, RAW_PCM16 -> RAW_PCM16
            C.ENCODING_PCM_24BIT, RAW_PCM24 -> RAW_PCM24
            C.ENCODING_PCM_32BIT, RAW_PCM32 -> RAW_PCM32
            else -> -1
        }

        /** One little-endian signed sample, scaled and rounded to its own depth. */
        internal fun scaleSample(bytes: ByteArray, at: Int, size: Int, gain: Double) {
            var sample = bytes[at + size - 1].toLong()
            for (k in size - 2 downTo 0) sample = (sample shl 8) or (bytes[at + k].toLong() and 0xFF)
            val scaled = Math.round(sample * gain)
            for (k in 0 until size) bytes[at + k] = (scaled shr (8 * k)).toByte()
        }

        /** What the USB ring holds: a fade has to play this out before the sound is cut. */
        const val RING_TAIL_MS = 32

        internal fun scalePcmBytes(bytes: ByteArray, rawEncoding: Int, gain: Float) {
            if (gain <= 0f) {
                bytes.fill(0)
                return
            }
            when (rawEncoding) {
                RAW_PCM16 -> {
                    var i = 0
                    while (i + 1 < bytes.size) {
                        val sample = ((bytes[i].toInt() and 0xFF) or (bytes[i + 1].toInt() shl 8))
                            .toShort().toInt()
                        val scaled = (sample * gain + if (sample >= 0) 0.5f else -0.5f).toInt()
                            .coerceIn(Short.MIN_VALUE.toInt(), Short.MAX_VALUE.toInt())
                        bytes[i] = (scaled and 0xFF).toByte()
                        bytes[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                        i += 2
                    }
                }
                RAW_PCM24 -> {
                    var i = 0
                    while (i + 2 < bytes.size) {
                        val b0 = bytes[i].toInt() and 0xFF
                        val b1 = bytes[i + 1].toInt() and 0xFF
                        // toInt() already carries the sign. Taking it off a
                        // second time threw every negative sample to full scale.
                        val sample = (bytes[i + 2].toInt() shl 16) or (b1 shl 8) or b0
                        val scaled = (sample * gain.toDouble() + if (sample >= 0) 0.5 else -0.5).toInt()
                            .coerceIn(-0x800000, 0x7FFFFF)
                        bytes[i] = (scaled and 0xFF).toByte()
                        bytes[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                        bytes[i + 2] = ((scaled shr 16) and 0xFF).toByte()
                        i += 3
                    }
                }
                RAW_PCM32 -> {
                    var i = 0
                    while (i + 3 < bytes.size) {
                        val b0 = bytes[i].toInt() and 0xFF
                        val b1 = bytes[i + 1].toInt() and 0xFF
                        val b2 = bytes[i + 2].toInt() and 0xFF
                        val b3 = bytes[i + 3].toInt()
                        val sample = (b3.toLong() shl 24) or (b2.toLong() shl 16) or (b1.toLong() shl 8) or (b0.toLong() and 0xFF)
                        val scaled = (sample * gain.toDouble()).toLong()
                            .coerceIn(Int.MIN_VALUE.toLong(), Int.MAX_VALUE.toLong()).toInt()
                        bytes[i] = (scaled and 0xFF).toByte()
                        bytes[i + 1] = ((scaled shr 8) and 0xFF).toByte()
                        bytes[i + 2] = ((scaled shr 16) and 0xFF).toByte()
                        bytes[i + 3] = ((scaled shr 24) and 0xFF).toByte()
                        i += 4
                    }
                }
            }
        }
    }
}
