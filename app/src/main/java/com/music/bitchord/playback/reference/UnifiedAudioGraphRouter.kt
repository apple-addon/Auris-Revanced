package com.music.bitchord.playback.reference

import com.music.bitchord.data.settings.AppSettings
import com.music.bitchord.data.settings.AudioEngineMode
import com.music.bitchord.playback.reference.paws.PawsTrace
import com.music.bitchord.playback.usb.UsbExclusiveArbiter
import kotlinx.coroutines.flow.MutableStateFlow
import kotlinx.coroutines.flow.StateFlow
import kotlinx.coroutines.flow.asStateFlow

/**
 * Picks where the app's one engine sends its sound.
 *
 * There is one engine: the app's own 64-bit DSP (EQ, tone, sound character,
 * reverb, compressor, limiter, balance, stereo, mono). It runs inside
 * [com.music.bitchord.playback.audio.PrecisionAudioSink] on every output, and
 * Bit Perfect is the only bypass. The output is one of three:
 *
 * - [GraphRoute.FALLBACK_AUDIOTRACK]: no USB DAC. Android's own output
 *   (speaker, wired, Bluetooth) through the selected Android driver.
 * - [GraphRoute.PURE_BIT_PERFECT_USB]: Bit Perfect with a USB DAC. The
 *   untouched stream to the app's UAC2 driver.
 * - [GraphRoute.DSP_TO_USB]: Hybrid with a USB DAC. The processed stream to
 *   the app's UAC2 driver.
 *
 * On a USB route the app's UAC2 driver owns the DAC through
 * [UsbExclusiveArbiter]; it steps aside when the sink's own USB Exclusive
 * session already holds it.
 */
class UnifiedAudioGraphRouter(
    val arbiter: UsbExclusiveArbiter = UsbExclusiveArbiter(),
    private val usbPresent: () -> Boolean = { true },
    private val deviceFingerprint: () -> String = { "" },
) {
    /** The final output the Media3 provider dispatches on. */
    enum class GraphRoute {
        PURE_BIT_PERFECT_USB,
        DSP_TO_USB,
        FALLBACK_AUDIOTRACK,
    }

    private val mutableRoute = MutableStateFlow(GraphRoute.FALLBACK_AUDIOTRACK)
    val route: StateFlow<GraphRoute> = mutableRoute.asStateFlow()

    /**
     * Resolves the route and performs the arbiter handoff when it changed.
     * Safe on the audio thread: flow reads and one synchronized arbiter call.
     */
    fun currentRoute(): GraphRoute {
        val resolved = resolve()
        val previous = mutableRoute.value
        if (resolved != previous) {
            PawsTrace.event("ROUTE", "route $previous -> $resolved mode=${AppSettings.audioEngineMode.value}")
            handoffFor(resolved)
            mutableRoute.value = resolved
        }
        return resolved
    }

    /** Whether Bit Perfect bypasses the app's DSP; no external engine is ever loaded. */
    fun bitPerfectMode(): Boolean =
        AppSettings.audioEngineMode.value == AudioEngineMode.PURE_BIT_PERFECT

    /** Pure resolution, without side effects (tests). */
    fun resolve(): GraphRoute {
        if (!usbPresent()) return GraphRoute.FALLBACK_AUDIOTRACK
        return when (AppSettings.audioEngineMode.value) {
            AudioEngineMode.PURE_BIT_PERFECT -> GraphRoute.PURE_BIT_PERFECT_USB
            AudioEngineMode.UNIFIED_MASTER -> GraphRoute.DSP_TO_USB
        }
    }

    /**
     * Arbiter handoff for [route]: USB routes claim the app's UAC2 driver,
     * the Android route releases it. Returns false when the claim was
     * rejected (fail-closed: the caller must not open the endpoint).
     */
    fun handoffFor(route: GraphRoute): Boolean {
        val fingerprint = deviceFingerprint()
        return when (route) {
            GraphRoute.PURE_BIT_PERFECT_USB, GraphRoute.DSP_TO_USB -> {
                arbiter.release(UsbExclusiveArbiter.Owner.HIBY_SMART_USB)
                arbiter.release(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN)
                arbiter.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, fingerprint) is
                    UsbExclusiveArbiter.ClaimResult.Granted
            }
            GraphRoute.FALLBACK_AUDIOTRACK -> {
                arbiter.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
                arbiter.release(UsbExclusiveArbiter.Owner.HIBY_SMART_USB)
                arbiter.release(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN)
                true
            }
        }
    }
}
