package com.decent.usbaudio

/**
 * DSD routing policy: DoP markers and native raw-DSD alternate settings.
 *
 * Fail closed everywhere: when the DAC has no alt setting that can carry
 * the requested DSD route, the result is [DsdRoute.Unsupported] and the
 * caller must refuse playback — never wrap DSD in fake PCM and never let it
 * reach the mixer as if it were PCM.
 */
object DsdRoutePolicy {
    /** DoP marker bytes: 0x05 0xFA at the start of every 16-frame block. */
    const val DOP_MARKER_0 = 0x05
    const val DOP_MARKER_1 = 0xFA

    sealed interface DsdRoute {
        /** Native raw DSD over a bmFormats bit-31 alt setting. */
        data class NativeDsd(val alt: UacStreamAltSetting, val dsdRateHz: Int) : DsdRoute

        /** DSD over PCM (DoP) at the PCM container rate on a 24-bit alt. */
        data class Dop(val alt: UacStreamAltSetting, val containerRateHz: Int, val dsdRateHz: Int) : DsdRoute

        /** No legal route exists. Caller must fail closed — never fake PCM. */
        data class Unsupported(val dsdRateHz: Int, val reason: String) : DsdRoute
    }

    /** True when [block] starts with the DoP marker (first 2 bytes). */
    fun isDopMarker(block: ByteArray): Boolean =
        block.size >= 2 &&
            (block[0].toInt() and 0xFF) == DOP_MARKER_0 &&
            (block[1].toInt() and 0xFF) == DOP_MARKER_1

    /**
     * DSD rate (bit clock) → DoP container rate: DoP64 = 2.8224 MHz rides a
     * 176.4 kHz PCM24 stream, DoP128 = 5.6448 MHz rides 352.8 kHz, etc.
     * Returns 0 for rates that have no standard DoP container.
     */
    fun dopContainerRate(dsdRateHz: Int): Int = when (dsdRateHz) {
        2_822_400 -> 176_400
        5_644_800 -> 352_800
        11_289_600 -> 705_600
        else -> 0
    }

    /**
     * Resolve the route for [dsdRateHz] (the DSD bit clock, e.g. 2.8224 MHz
     * for DSD64) over the DAC's parsed alt settings. Native raw DSD is
     * preferred when the descriptors offer a raw alt whose carrier rate
     * matches the DSD frame rate; otherwise DoP on a 24-bit PCM alt.
     */
    fun resolve(
        alts: List<UacStreamAltSetting>,
        dsdRateHz: Int,
        channels: Int,
        preferNative: Boolean = true,
    ): DsdRoute {
        // Native raw DSD: the alt's stated rate is the per-channel DSD frame
        // rate — bit clock / 32 bits per DSD frame (DSD64 = 2.8224 MHz →
        // 88.2 kHz), independent of channel count.
        val carrierRate = dsdRateHz / 32
        if (preferNative) {
            Uac2DsdDescriptors.selectRawDsd(alts, carrierRate, channels)?.let {
                return DsdRoute.NativeDsd(it, dsdRateHz)
            }
        }
        val container = dopContainerRate(dsdRateHz)
        if (container > 0) {
            Uac2DsdDescriptors.selectDop(alts, container, channels)?.let {
                return DsdRoute.Dop(it, container, dsdRateHz)
            }
        }
        return DsdRoute.Unsupported(
            dsdRateHz,
            "no raw-DSD alt at $carrierRate Hz carrier and no 24-bit DoP alt at ${container} Hz",
        )
    }
}
