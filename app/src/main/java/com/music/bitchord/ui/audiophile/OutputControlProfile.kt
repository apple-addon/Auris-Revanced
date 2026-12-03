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
