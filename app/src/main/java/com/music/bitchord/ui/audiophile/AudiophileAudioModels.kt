package com.music.bitchord.ui.audiophile

import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.audio.drivers.OutputDriver
import com.music.bitchord.playback.usb.UsbAsyncFeedbackMode
import com.music.bitchord.playback.usb.UsbRateSwitchSequence

/** Immutable snapshot for the complete Audio settings hierarchy. */
data class AudiophileAudioState(
    val qualityOptionsEnabled: Boolean = false,
    val crossfadeFadeGapless: CrossfadeFadeGaplessState = CrossfadeFadeGaplessState(),
    val replayGain: ReplayGainState = ReplayGainState(),
    val audioFocus: AudioFocusState = AudioFocusState(),
    val equalizer: EqualizerSettingsState = EqualizerSettingsState(),
    val resampler: ResamplerSettingsState = ResamplerSettingsState(),
    val directVolumeControl: DirectVolumeControlState = DirectVolumeControlState(),
    val outputs: List<AudioOutputRouteState> = AudiophileAudioDefaults.outputRoutes,
    val bitPerfect: BitPerfectSettingsState = BitPerfectSettingsState(),
    val advancedTweaks: AdvancedTweaksState = AdvancedTweaksState(),
    /** Canonical local output selection; route enabled flags are derived from this scalar. */
    val outputDriver: OutputDriver = OutputDriver.AUDIO_TRACK,
)

data class AudiophileAudioUiState(
    val page: AudiophileAudioPage = AudiophileAudioPage.HOME,
    val selectedRouteId: AudioOutputRouteId? = null,
    val selectedProfileId: String? = null,
    val bitPerfectShowMore: Boolean = false,
    val namedDeviceName: String = "",
    /**
     * The page a device profile was opened from: the Outputs list opens a
     * device straight to its profile, the device's own page opens one too,
     * and Back has to land on whichever it was.
     */
    val profileOpenedFrom: AudiophileAudioPage? = null,
)

enum class AudiophileAudioPage {
    HOME,
    AUDIO_INFO,
    CROSSFADE_FADE_GAPLESS,
    REPLAY_GAIN,
    AUDIO_FOCUS,
    EQUALIZER,
    RESAMPLER,
    DIRECT_VOLUME_CONTROL,
    OUTPUTS,
    OUTPUT_ROUTE,
    OUTPUT_PROFILE,
    OUTPUT_ADVANCED_TWEAKS,
    BIT_PERFECT,
    ADVANCED_TWEAKS,
}

enum class AudiophileSettingsSection {
    QUALITY_OPTIONS,
    CROSSFADE_FADE_GAPLESS,
    REPLAY_GAIN,
    AUDIO_FOCUS,
    EQUALIZER,
    RESAMPLER,
    DIRECT_VOLUME_CONTROL,
    OUTPUTS,
    BIT_PERFECT,
    ADVANCED_TWEAKS,
}

/** Read-only runtime information. It is deliberately separate from persisted settings. */
data class AudioInfoState(
    val trackTitle: String = "No active track",
    val source: List<AudioInfoEntry> = emptyList(),
    val processing: List<AudioInfoEntry> = emptyList(),
    val output: List<AudioInfoEntry> = emptyList(),
    val badges: List<AudioStatusBadge> = emptyList(),
)

data class AudioInfoEntry(
    val label: String,
    val value: String,
)

data class AudioStatusBadge(
    val label: String,
    val tone: AudioStatusBadgeTone = AudioStatusBadgeTone.NEUTRAL,
)

enum class AudioStatusBadgeTone { NEUTRAL, ACTIVE, SUCCESS, WARNING, ERROR }

/** Poweramp's factory transition values; durations are milliseconds. */
data class CrossfadeFadeGaplessState(
    val autoAdvanceFading: AutoAdvanceFading = AutoAdvanceFading.NO_FADING,
    val manualTrackChangeFading: ManualTrackChangeFading = ManualTrackChangeFading.SHORT_CROSSFADE,
    val crossfadeLengthMs: Int = 5_000,
    val shortManualCrossfadeLengthMs: Int = 400,
    val fadeOnPlayPauseStop: Boolean = true,
    val playPauseStopFadeLengthMs: Int = 400,
    val fadeOnSeek: Boolean = true,
    val seekFadeLengthMs: Int = 100,
    val gaplessEnabled: Boolean = true,
    val cutSilenceEnabled: Boolean = true,
    val preloadGaplessTracksMs: Int = 0,
    /** Poweramp's Silence Between Tracks (track_end_silence_ms), 0..5000 ms. */
    val silenceBetweenTracksMs: Int = 0,
)

enum class AutoAdvanceFading(val label: String) {
    NO_FADING("No fading"),
    CROSSFADE("Crossfade"),
}

enum class ManualTrackChangeFading(val label: String) {
    NO_FADING("No fading"),
    SHORT_CROSSFADE("Short crossfade"),
    CROSSFADE("Crossfade"),
}

data class ReplayGainState(
    val mode: ReplayGainMode = ReplayGainMode.APPLY_GAIN_PREVENT_CLIPPING,
    val source: ReplayGainSource = ReplayGainSource.ALBUM,
    val rgPreampDb: Float = 0f,
    val noRgPreampDb: Float = 0f,
)

enum class ReplayGainMode(val label: String) {
    OFF("No ReplayGain"),
    APPLY_GAIN("Apply gain"),
    APPLY_GAIN_PREVENT_CLIPPING("Apply gain / prevent clipping according to peak"),
}

enum class ReplayGainSource(val label: String) {
    TRACK("Track"),
    ALBUM("Album"),
    SMART("Smart"),
}

data class AudioFocusState(
    val pauseInCall: Boolean = true,
    val shortAudioFocusChangeCalls: Boolean = true,
    val duckVolumeEnabled: Boolean = true,
    val shortFocusDuckPolicy: AudioFocusDuckPolicy = AudioFocusDuckPolicy.DUCK,
    val notificationDuckPolicy: AudioFocusDuckPolicy = AudioFocusDuckPolicy.DUCK,
    val navigationDuckingEnabled: Boolean = true,
    val duckVolumePercent: Int = 20,
    val permanentAudioFocusChange: Boolean = true,
    val resumeAfterCall: Boolean = true,
    val resumeOnStart: Boolean = false,
    val resumeOnReopen: Boolean = false,
    val resumeOnFocusGain: Boolean = true,
    val waitForStorage: Boolean = true,
)

enum class AudioFocusDuckPolicy(val label: String) {
    PAUSE("Pause"),
    DUCK("Duck"),
    IGNORE("Ignore"),
}

/**
 * What the audio-focus panel must present in PURE_BIT_PERFECT: ducking is
 * forced to Pause and no volume duck is applied, because changing the level
 * would change the untouched PCM. The saved preference is left untouched.
 */
fun AudioFocusState.effectiveInPureBitPerfect(pureBitPerfect: Boolean): AudioFocusState =
    if (!pureBitPerfect) {
        this
    } else {
        copy(
            duckVolumeEnabled = false,
            shortFocusDuckPolicy = AudioFocusDuckPolicy.PAUSE,
            notificationDuckPolicy = AudioFocusDuckPolicy.PAUSE,
            navigationDuckingEnabled = false,
        )
    }

/** Settings only: the actual graphic/parametric editor belongs to the EQ agent. */
data class EqualizerSettingsState(
    val bandCount: Int = 10,
    val mode: AudiophileEqualizerMode = AudiophileEqualizerMode.GRAPHIC,
    val customBandsEnabled: Boolean = false,
    val customBandCount: Int = 10,
    val firstFrequencyHz: Int = 20,
    val lastFrequencyHz: Int = 16_000,
    val layout: EqualizerLayout = EqualizerLayout.STANDARD,
    /** Poweramp › Equalizer › Tone: bass shelf 20..250 Hz, Q 0.10..2.00. */
    val toneBassHz: Int = 90,
    val toneBassQ: Float = 0.8f,
    /** Treble shelf 5..15 kHz, Q 0.10..2.00. */
    val toneTrebleHz: Int = 10_000,
    val toneTrebleQ: Float = 0.6f,
    /** Poweramp's Equalizer Values: how the hub labels band gains. */
    val eqValueLabels: EqValueLabels = EqValueLabels.DB,
    /** Poweramp's Tone Values: how the hub labels the Bass/Treble knobs. */
    val toneValueLabels: EqValueLabels = EqValueLabels.PERCENT,
    /** Auto Save: edits are written back to the selected user preset. */
    val autoSave: Boolean = false,
    /** Smooth Equalizer/Tone Gains (dsp_border_gain), on by default. */
    val smoothGains: Boolean = true,
)

enum class EqValueLabels(val label: String) {
    HIDDEN("Hidden"),
    DB("dB"),
    PERCENT("%"),
}

val EqualizerSettingsState.effectiveBandCount: Int
    get() = if (customBandsEnabled) customBandCount else bandCount

enum class AudiophileEqualizerMode(val label: String) {
    GRAPHIC("Graphic"),
    PARAMETRIC("Parametric"),
}

enum class EqualizerLayout(val label: String) {
    STANDARD("Standard"),
    ALTERNATIVE("Alternative (wide screens)"),
}

data class ResamplerSettingsState(
    val type: ResamplerType = ResamplerType.BYPASS,
    /** 0 means "keep the source rate"; otherwise the requested output rate. */
    val targetRateHz: Int = 0,
    val quality: ResamplerQuality = ResamplerQuality.VERY_HIGH,
    val cutoffFrequencyPercent: Float = 97f,
    val phase: ResamplerPhase = ResamplerPhase.LINEAR,
    val steepFilterEnabled: Boolean = false,
    val dither: DitherMode = DitherMode.NONE,
) {
    companion object {
        /** Source first, then the standard audio clock families. */
        val TARGET_RATES_HZ: List<Int> = listOf(0, 44_100, 48_000, 88_200, 96_000, 176_400, 192_000)

        fun targetRateLabel(rateHz: Int): String = when (rateHz) {
            0 -> "Source"
            44_100 -> "44.1 kHz"
            48_000 -> "48 kHz"
            88_200 -> "88.2 kHz"
            96_000 -> "96 kHz"
            176_400 -> "176.4 kHz"
            192_000 -> "192 kHz"
            else -> "$rateHz Hz"
        }
    }
}

enum class ResamplerType(val label: String) {
    BYPASS("Bypass"),
    SOX("SoX VHQ"),
}

enum class ResamplerQuality(val label: String) {
    QUICK("Quick"),
    LOW("Low"),
    MEDIUM("Medium"),
    HIGH("High"),
    VERY_HIGH("Very high"),
}

enum class ResamplerPhase(val label: String) {
    MINIMUM("Minimum"),
    INTERMEDIATE("Intermediate"),
    LINEAR("Linear"),
}

enum class DitherMode(val label: String) {
    NONE("None"),
    RECTANGULAR("Rectangular"),
    RECTANGULAR_HIGH_PASS("Rectangular (high-pass)"),
    TRIANGULAR("Triangular"),
    TRIANGULAR_HIGH_PASS("Triangular (high-pass)"),
    F_WEIGHTED("F-weighted noise shaping"),
    MODIFIED_E_WEIGHTED("Modified E-weighted noise shaping"),
    IMPROVED_E_WEIGHTED("Improved E-weighted noise shaping"),
    SHIBATA("Shibata noise shaping"),
}

data class DirectVolumeControlState(
    val dvcEnabled: Boolean = true,
    val volumeCompensationEnabled: Boolean = false,
    val noDvcHeadroomGainDb: Float = -6f,
    val noDvcForBluetoothAbsoluteVolume: Boolean = true,
    val bluetoothAbsoluteVolumeEnabled: Boolean = false,
)

data class BitPerfectSettingsState(
    val pipeline64Enabled: Boolean = false,
    val followTrackSampleRate: Boolean = false,
    val dsdRemasteringEnabled: Boolean = false,
    val dsdRate: DsdRate = DsdRate.DSD64,
    val dsdRemaster48kFamilyEnabled: Boolean = false,
    val dsdRemasterGainDb: Float = -2f,
    val perfectBitPerfectEnabled: Boolean = false,
)

enum class DsdRate(val label: String, val multiplier: Int) {
    DSD64("DSD64", 64),
    DSD128("DSD128", 128),
    DSD256("DSD256", 256),
    DSD512("DSD512", 512),
    DSD1024("DSD1024", 1024),
}

data class AdvancedTweaksState(
    val referenceModeEnabled: Boolean = false,
    val referenceMode: ReferenceMode = ReferenceMode.POWERAMP,
    val usbVolumeLockEnabled: Boolean = false,
    /** Default on: apply the player level to samples, keep the DAC knob fixed. */
    val usbSoftwareVolumeEnabled: Boolean = true,
    val usbGainCompensationEnabled: Boolean = false,
    val usbGainCompensationDb: Float = 0f,
    val usbAsyncFeedbackMode: UsbAsyncFeedbackMode = UsbAsyncFeedbackMode.AUTO,
    val usbRateSwitchSequence: UsbRateSwitchSequence = UsbRateSwitchSequence.STANDARD,
    val usbPllSettleMs: Int = 35,
    val dsdPackingMode: DsdPackingMode = DsdPackingMode.U32_BE,
    val volumeLevels: Int = 0,
    val volumeSteps: Int = 0,
    val musicFxEnabled: Boolean = false,
    /** Poweramp's Pause/Resume on Volume: pause at volume 0, resume when raised from 0. */
    val pauseOnVolume: Boolean = false,
    val forceSpeakerOff: Boolean = false,
    val forceAudioOnFocusChange: Boolean = false,
    val emulatedMediaStream: Boolean = false,
    val audioThreadPriority: Int = 0,
)

enum class ReferenceMode(val label: String) {
    POWERAMP("Poweramp"),
    HIBY("HiBy"),
    HYBRID("Hybrid"),
    BIT_PERFECT("Bit-perfect"),
}

enum class AudioOutputRouteId(val label: String, val description: String) {
    OPEN_SL_ES("OpenSL ES Output", "Native optimized output"),
    HI_RES("Hi-Res Output", "Device high-resolution output"),
    AAUDIO("AAudio Output", "Low-latency Android output"),
    USB_EXCLUSIVE("USB Exclusive Output", "Direct USB DAC output"),
    AUDIO_TRACK("AudioTrack Output", "Java-based Android output"),
    CHROMECAST("Chromecast Output", "Network Cast output"),
}

data class AudioOutputRouteState(
    val id: AudioOutputRouteId = AudioOutputRouteId.OPEN_SL_ES,
    /** Derived local-driver selection. Chromecast alone retains an independent Cast flag. */
    val enabled: Boolean = id == AudioOutputRouteId.AUDIO_TRACK,
    val available: Boolean = true,
    val status: OutputConnectionStatus = OutputConnectionStatus.AVAILABLE,
    val statusDetail: String = "",
    /** Live device name, not persisted; used by the named-profile controls. */
    val runtimeDeviceName: String = "",
    val profiles: List<OutputDeviceProfile> = emptyList(),
)

/**
 * Profiles the route page is allowed to list. USB Exclusive is a DAC-only
 * driver: Speaker / Wired / Bluetooth profiles there were a device-confirmed
 * UI defect and are never shown, even if an older snapshot persisted them.
 */
val AudioOutputRouteState.pageProfiles: List<OutputDeviceProfile>
    get() = if (id == AudioOutputRouteId.USB_EXCLUSIVE) {
        profiles.filter {
            it.kind == OutputDeviceKind.USB_DAC || it.kind == OutputDeviceKind.NAMED
        }
    } else {
        profiles
    }

/**
 * Route selection that can never fall through to an "unavailable" page. A
 * persisted route wins; otherwise the factory route for that id is opened so
 * every output stays editable while disconnected.
 */
fun AudiophileAudioState.outputRouteOrDefault(id: AudioOutputRouteId?): AudioOutputRouteState? =
    outputs.firstOrNull { it.id == id } ?: id?.let(AudiophileAudioDefaults::defaultRoute)

/** Profile selection with the same rule: a missing profile falls back to the route's first. */
fun AudioOutputRouteState.outputProfileOrDefault(id: String?): OutputDeviceProfile? =
    profiles.firstOrNull { it.id == id } ?: pageProfiles.firstOrNull() ?: profiles.firstOrNull()

/** The enabled USB DAC profile that owns the exclusive endpoint, when present. */
fun AudiophileAudioState.usbOutputProfile(): OutputDeviceProfile? =
    outputs.firstOrNull { it.id == AudioOutputRouteId.USB_EXCLUSIVE }
        ?.profiles
        ?.firstOrNull { it.enabled && it.kind == OutputDeviceKind.USB_DAC }

data class OutputDeviceProfile(
    val id: String,
    val kind: OutputDeviceKind,
    val name: String,
    val enabled: Boolean = kind.defaultEnabled,
    /** Per-device driver choice. Null means the device's factory default. */
    val driver: OutputDriver? = null,
    val connectionStatus: OutputConnectionStatus = OutputConnectionStatus.UNKNOWN,
    val statusDetail: String = "",
    /** 0 means Auto: follow the track (or the configured SoX target). */
    val sampleRateHz: Int = 0,
    val supportedSampleRatesHz: List<Int> = AudiophileAudioDefaults.standardSampleRates,
    val actualSampleRateHz: Int? = null,
    val sampleFormat: OutputSampleFormat = OutputSampleFormat.AUTO,
    val actualSampleFormat: OutputSampleFormat? = null,
    val bufferPreset: OutputBufferPreset = OutputBufferPreset.NORMAL,
    val bufferMs: Int = 50,
    val bufferCount: Int = 2,
    val postFadeBufferCount: Int = 8,
    val visualizationLyricsDelayMs: Int = 0,
    val noDvc: Boolean = false,
    val noHeadroomGain: Boolean = false,
    val noEquTone: Boolean = false,
    val noDuck: Boolean = false,
    val equalizerPresetId: String? = null,
    val availableEqualizerPresets: List<EqualizerPresetOption> = emptyList(),
    val bitPerfect: BitPerfectSettingsState = BitPerfectSettingsState(),
    /** Rates Follow Track may pick from (the "Allowed Sample Rates" chips). */
    val allowedSampleRatesHz: List<Int> = supportedSampleRatesHz,
    /** Follow Track prefers integer multiples of the track's 44.1/48 kHz family. */
    val baseRateSynchronousScaling: Boolean = false,
    // ---- USB DAC (usbdevfs) ----
    /** Restore the level saved for this DAC on connect (else the DAC's own, often MAXIMUM). */
    val syncHardwareVolume: Boolean = true,
    /** Put the DAC's level back to what it was when the app took it, on release. */
    val restoreHardwareVolumeOnRelease: Boolean = false,
    /** Extra wait before a stream is reopened at a new rate/format. */
    val reconfigurationDelayMs: Int = 0,
    /** Hand the DAC back to Android while paused/stopped. */
    val releaseUsbWhilePaused: Boolean = false,
    /** Silence before the first audio after the DAC is opened. */
    val usbWarmupOnStartup: Boolean = false,
    /** Silence after every PCM/DSD format or rate change. */
    val usbFormatWarmups: Boolean = false,
)

/** Sample-rate choice stored in [OutputDeviceProfile.sampleRateHz]. */
const val OUTPUT_RATE_FOLLOW_TRACK = -1

data class EqualizerPresetOption(
    val id: String,
    val name: String,
)

enum class OutputDeviceKind(val label: String, val defaultEnabled: Boolean) {
    SPEAKER("Speaker", true),
    WIRED_HEADSET("Wired Headset / AUX", true),
    BLUETOOTH("Bluetooth", true),
    USB_DAC("USB DAC", true),
    CHROMECAST("Chromecast", true),
    OTHER("Other output devices", true),
    NAMED("Named device", true),
}

enum class OutputConnectionStatus(val label: String) {
    UNKNOWN("Status unknown"),
    AVAILABLE("Available"),
    CONNECTED("Connected"),
    ACTIVE("Active"),
    DISCONNECTED("Disconnected"),
    UNSUPPORTED("Unsupported"),
    ERROR("Error"),
}

enum class OutputSampleFormat(val label: String) {
    AUTO("Auto (device/track)"),
    PCM_16("16-bit PCM"),
    PCM_24("24-bit PCM"),
    PCM_24_PACKED("24-bit packed PCM"),
    PCM_32("32-bit PCM"),
    FLOAT_32("32-bit float"),
    DSD_NATIVE("Native DSD"),
    DSD_OVER_PCM("DSD over PCM (DoP)"),
}

enum class OutputBufferPreset(val label: String) {
    SMALL("Small"),
    NORMAL("Normal"),
    LARGE("Large"),
    CUSTOM("Custom"),
}

object AudiophileAudioDefaults {
    const val CROSSFADE_LENGTH_MS = 5_000
    const val SHORT_MANUAL_CROSSFADE_LENGTH_MS = 400
    const val PLAY_PAUSE_STOP_FADE_LENGTH_MS = 400
    const val SEEK_FADE_LENGTH_MS = 100
    const val PRELOAD_GAPLESS_TRACKS_MS = 0
    const val RESAMPLER_CUTOFF_PERCENT = 97f
    const val NO_DVC_HEADROOM_GAIN_DB = -6f
    const val DSD_REMASTER_GAIN_DB = -2f

    /** Poweramp's Number of Bands choices (10, 15 and 31 are the ISO layouts). */
    val fixedBandCounts: List<Int> = listOf(5, 10, 12, 15, 16, 24, 31, 32)
    val standardSampleRates: List<Int> = listOf(44_100, 48_000)
    val highResolutionSampleRates: List<Int> = listOf(
        44_100, 48_000, 88_200, 96_000, 176_400, 192_000, 352_800, 384_000,
        705_600, 768_000,
    )

    val outputRoutes: List<AudioOutputRouteState> = AudioOutputRouteId.entries.map(::defaultRoute)

    fun defaultRoute(id: AudioOutputRouteId): AudioOutputRouteState {
        val profiles = when (id) {
            AudioOutputRouteId.CHROMECAST -> listOf(OutputDeviceKind.CHROMECAST)
            // USB Exclusive is a DAC-only driver: no Speaker/Wired/Bluetooth rows.
            AudioOutputRouteId.USB_EXCLUSIVE -> listOf(OutputDeviceKind.USB_DAC)
            else -> listOf(
                OutputDeviceKind.SPEAKER,
                OutputDeviceKind.WIRED_HEADSET,
                OutputDeviceKind.BLUETOOTH,
                OutputDeviceKind.USB_DAC,
                OutputDeviceKind.OTHER,
            )
        }.map { kind -> defaultProfile(id, kind) }
        return AudioOutputRouteState(
            id = id,
            enabled = id == AudioOutputRouteId.AUDIO_TRACK,
            status = OutputConnectionStatus.AVAILABLE,
            profiles = profiles,
        )
    }

    fun defaultProfile(
        routeId: AudioOutputRouteId,
        kind: OutputDeviceKind,
        name: String = kind.label,
        id: String = kind.name.lowercase(),
    ): OutputDeviceProfile = OutputDeviceProfile(
        id = id,
        kind = kind,
        name = name,
        supportedSampleRatesHz = when (routeId) {
            AudioOutputRouteId.HI_RES,
            AudioOutputRouteId.AAUDIO,
            AudioOutputRouteId.USB_EXCLUSIVE,
            -> highResolutionSampleRates
            else -> standardSampleRates
        },
        sampleRateHz = 0,
        sampleFormat = OutputSampleFormat.AUTO,
        bufferPreset = if (routeId == AudioOutputRouteId.CHROMECAST) {
            OutputBufferPreset.LARGE
        } else {
            OutputBufferPreset.NORMAL
        },
        bufferMs = if (routeId == AudioOutputRouteId.CHROMECAST) 1_500 else 50,
    )
}
