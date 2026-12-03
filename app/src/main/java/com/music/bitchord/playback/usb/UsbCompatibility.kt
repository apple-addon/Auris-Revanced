package com.music.bitchord.playback.usb

import com.decent.usbaudio.DacQuirkProfile

/**
 * User-facing async-feedback policy for the USB exclusive path.
 *
 * Auto is the default: continuous feedback is enabled only for a UAC2 device
 * that advertises an explicit feedback IN endpoint. The UA4 therefore keeps
 * the exact behavior it had before this setting existed, while other async
 * UAC2 DACs get the same clock tracking without a per-device quirk entry.
 */
enum class UsbAsyncFeedbackMode(val label: String) {
    AUTO("Auto"),
    CONTINUOUS("Continuous"),
    NOMINAL("Nominal"),
}

/** Ordering used when a new sample rate is applied to the DAC. */
enum class UsbRateSwitchSequence(val label: String) {
    STANDARD("Standard"),
    DROP_ALT_FIRST("Drop Alt-0 first"),
}

/**
 * Pure policy that turns the per-device quirk plus the user's compatibility
 * choices into the profile the transport actually uses. Kept free of Android
 * and settings types so it is unit-testable and cannot silently depend on a
 * particular phone or DAC.
 */
object UsbQuirkPolicy {
    fun resolve(
        base: DacQuirkProfile,
        uacVersion: Int,
        hasFeedbackEndpoint: Boolean,
        asyncFeedbackMode: UsbAsyncFeedbackMode,
        rateSwitchSequence: UsbRateSwitchSequence,
        settleDelayMs: Int,
    ): DacQuirkProfile {
        val continuousFeedback = when (asyncFeedbackMode) {
            UsbAsyncFeedbackMode.AUTO ->
                if (uacVersion >= 200) hasFeedbackEndpoint else base.continuousFeedback
            UsbAsyncFeedbackMode.CONTINUOUS -> true
            UsbAsyncFeedbackMode.NOMINAL -> false
        }
        return base.copy(
            continuousFeedback = continuousFeedback,
            altBeforeSetCur = base.altBeforeSetCur ||
                rateSwitchSequence == UsbRateSwitchSequence.DROP_ALT_FIRST,
            settleDelayMs = settleDelayMs.coerceIn(0, 100),
        )
    }
}
