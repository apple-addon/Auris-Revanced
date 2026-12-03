package com.music.bitchord.ui.audiophile

import com.music.bitchord.playback.audio.drivers.OutputDriver

/**
 * Which Poweramp output page a device profile belongs to. The profile is
 * determined by the physical device, not by whichever global driver happens
 * to be selected, so every page keeps the same controls while inactive.
 */
enum class OutputControlProfile {
    SPEAKER,
    WIRED_HEADSET,
    BLUETOOTH,
    USB_DAC,
    CHROMECAST,
    OTHER,
}

fun outputControlProfile(routeId: AudioOutputRouteId, kind: OutputDeviceKind): OutputControlProfile =
    when {
        routeId == AudioOutputRouteId.CHROMECAST || kind == OutputDeviceKind.CHROMECAST ->
            OutputControlProfile.CHROMECAST
        routeId == AudioOutputRouteId.USB_EXCLUSIVE || kind == OutputDeviceKind.USB_DAC ->
            OutputControlProfile.USB_DAC
        kind == OutputDeviceKind.SPEAKER -> OutputControlProfile.SPEAKER
        kind == OutputDeviceKind.WIRED_HEADSET -> OutputControlProfile.WIRED_HEADSET
        kind == OutputDeviceKind.BLUETOOTH -> OutputControlProfile.BLUETOOTH
        else -> OutputControlProfile.OTHER
    }

/** Drivers that can physically serve this device. Cast is a single network sink. */
val OutputControlProfile.allowedDrivers: List<OutputDriver>
    get() = when (this) {
        OutputControlProfile.SPEAKER,
        OutputControlProfile.OTHER,
        -> listOf(OutputDriver.AAUDIO, OutputDriver.AUDIO_TRACK, OutputDriver.OPENSL_ES)
        OutputControlProfile.WIRED_HEADSET,
        OutputControlProfile.BLUETOOTH,
        -> listOf(
            OutputDriver.AAUDIO,
            OutputDriver.AUDIO_TRACK,
            OutputDriver.HI_RES,
            OutputDriver.OPENSL_ES,
        )
        OutputControlProfile.USB_DAC -> listOf(
            OutputDriver.USB_EXCLUSIVE,
            OutputDriver.AAUDIO,
            OutputDriver.AUDIO_TRACK,
            OutputDriver.HI_RES,
            OutputDriver.OPENSL_ES,
        )
        OutputControlProfile.CHROMECAST -> emptyList()
    }

val OutputControlProfile.showsSampleRate: Boolean
    get() = this == OutputControlProfile.WIRED_HEADSET ||
        this == OutputControlProfile.BLUETOOTH ||
        this == OutputControlProfile.USB_DAC

val OutputControlProfile.showsSampleFormat: Boolean
    get() = this == OutputControlProfile.WIRED_HEADSET ||
        this == OutputControlProfile.USB_DAC

val OutputControlProfile.showsFloat32Switch: Boolean
    get() = this == OutputControlProfile.SPEAKER ||
        this == OutputControlProfile.BLUETOOTH ||
        this == OutputControlProfile.OTHER

val OutputControlProfile.showsBufferAndDelay: Boolean
    get() = this != OutputControlProfile.CHROMECAST

val OutputControlProfile.showsProcessing: Boolean
    get() = this != OutputControlProfile.CHROMECAST

val OutputControlProfile.showsEqualizerPreset: Boolean
    get() = this != OutputControlProfile.CHROMECAST

val OutputControlProfile.showsBitPerfectControls: Boolean
    get() = this == OutputControlProfile.USB_DAC

val OutputControlProfile.showsUsbHardware: Boolean
    get() = this == OutputControlProfile.USB_DAC

val OutputControlProfile.showsDsdControls: Boolean
    get() = this == OutputControlProfile.USB_DAC

/** The set of drivers that must never appear on this page. */
fun OutputControlProfile.forbiddenDrivers(): Set<OutputDriver> =
    OutputDriver.entries.toSet() - allowedDrivers.toSet()

fun OutputControlProfile.allowsDriver(driver: OutputDriver): Boolean =
    driver in allowedDrivers

/**
 * Per-driver visibility. Every flag maps to a control whose backend already
 * exists in Phase 1; unsupported backend controls stay out of the page.
 */
data class DriverControlFlags(
    val sampleRate: Boolean = false,
    val sampleFormat: Boolean = false,
    val float32: Boolean = false,
    val pipeline64: Boolean = false,
    val followTrack: Boolean = false,
    val perfectBitPerfect: Boolean = false,
    val dsd: Boolean = false,
    val buffer: Boolean = false,
    val processing: Boolean = false,
    val dolbyWarning: Boolean = false,
    val usbHardware: Boolean = false,
)

fun driverControlFlags(control: OutputControlProfile, driver: OutputDriver): DriverControlFlags =
    when (driver) {
        OutputDriver.AUDIO_TRACK -> DriverControlFlags(
            float32 = true,
            buffer = true,
            processing = true,
        )
        OutputDriver.OPENSL_ES -> DriverControlFlags(
            sampleRate = true,
            float32 = true,
            buffer = true,
            processing = true,
            dolbyWarning = true,
        )
        OutputDriver.AAUDIO -> DriverControlFlags(
            sampleRate = control != OutputControlProfile.OTHER,
            pipeline64 = true,
            followTrack = true,
            perfectBitPerfect = control == OutputControlProfile.WIRED_HEADSET ||
                control == OutputControlProfile.USB_DAC,
            buffer = true,
            processing = true,
            dolbyWarning = true,
        )
        OutputDriver.HI_RES -> DriverControlFlags(
            sampleRate = true,
            sampleFormat = true,
            pipeline64 = true,
            followTrack = true,
            perfectBitPerfect = control == OutputControlProfile.USB_DAC,
            buffer = true,
            processing = true,
            dolbyWarning = true,
        )
        OutputDriver.USB_EXCLUSIVE,
        OutputDriver.USB_SYSTEM_BIT_PERFECT,
        -> DriverControlFlags(
            sampleRate = true,
            sampleFormat = true,
            pipeline64 = true,
            followTrack = true,
            perfectBitPerfect = true,
            dsd = true,
            buffer = true,
            processing = true,
            usbHardware = true,
        )
    }

fun castControlFlags(): DriverControlFlags = DriverControlFlags(
    sampleRate = true,
    sampleFormat = true,
    pipeline64 = true,
    buffer = true,
    processing = true,
)


fun defaultDriverFor(control: OutputControlProfile): OutputDriver? = when (control) {
    OutputControlProfile.SPEAKER,
    OutputControlProfile.WIRED_HEADSET,
    OutputControlProfile.BLUETOOTH,
    OutputControlProfile.OTHER,
    -> OutputDriver.AUDIO_TRACK
    OutputControlProfile.USB_DAC -> OutputDriver.USB_EXCLUSIVE
    OutputControlProfile.CHROMECAST -> null
}

fun effectiveDriver(control: OutputControlProfile, profile: OutputDeviceProfile): OutputDriver? =
    profile.driver ?: defaultDriverFor(control)
