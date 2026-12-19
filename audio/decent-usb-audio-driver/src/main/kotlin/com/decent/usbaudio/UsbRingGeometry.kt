package com.decent.usbaudio

import kotlin.math.min
import kotlin.math.roundToInt

/**
 * ms-derived URB ring sizing, mirrored 1:1 by `numUrbsForRingMs` in
 * usb-audio-output.cpp — keep both in sync.
 *
 * The ring depth is expressed in milliseconds of in-flight audio and
 * converted to URB count from the bus speed and endpoint interval:
 * - high/super speed: 8 ISO packets per URB = 8 × 2^(bInterval-1)
 *   microframes = 2^(bInterval-1) ms per URB (1 ms at bInterval = 1)
 * - full speed: bInterval counts 1 ms frames, so 8 packets = 8 × bInterval ms
 *
 * The result is clamped to [16, 80]: below 16 URBs the xHCI scheduler
 * underruns on commodity SoCs; above 80 the added latency is pure risk.
 * The default target is 24–32 ms; high rates widen toward 80 ms of ring.
 */
object UsbRingGeometry {
    const val MIN_URBS = 16
    const val MAX_URBS = 80
    const val DEFAULT_RING_MS = 28
    const val MIN_DEFAULT_MS = 24
    const val MAX_DEFAULT_MS = 32
    const val MAX_RING_MS = 80

    const val USB_SPEED_FULL = 2

    /**
     * Default ring target in ms for a sample rate: 24 ms at/below 48 kHz,
     * widening linearly to 32 ms at 384 kHz and above. Callers may widen
     * further up to [MAX_RING_MS] (80 ms) when the DAC misbehaves.
     */
    fun defaultRingMs(sampleRateHz: Int): Int {
        if (sampleRateHz <= 48_000) return MIN_DEFAULT_MS
        if (sampleRateHz >= 384_000) return MAX_DEFAULT_MS
        val t = (sampleRateHz - 48_000).toDouble() / (384_000 - 48_000)
        return (MIN_DEFAULT_MS + t * (MAX_DEFAULT_MS - MIN_DEFAULT_MS)).roundToInt()
    }

    /** Milliseconds of audio one URB carries at the given speed/interval. */
    fun msPerUrb(usbSpeed: Int, dataInterval: Int): Double {
        val interval = if (dataInterval > 0) dataInterval else 1
        return if (usbSpeed == USB_SPEED_FULL) {
            8.0 * interval
        } else {
            (1 shl min(interval - 1, 15)) * 8 / 8.0
        }
    }

    /**
     * URB count for a ring duration in ms, clamped to [MIN_URBS, MAX_URBS].
     * This is the value handed to the native layer at stream creation.
     */
    fun numUrbsForRingMs(ringDurationMs: Int, usbSpeed: Int, dataInterval: Int): Int {
        val msPerUrb = msPerUrb(usbSpeed, dataInterval).let { if (it <= 0) 1.0 else it }
        val urbs = (ringDurationMs / msPerUrb).roundToInt()
        return urbs.coerceIn(MIN_URBS, MAX_URBS)
    }
}
