package com.music.bitchord.playback.audio

import com.music.bitchord.playback.audio.drivers.DsdOutputMode
import com.music.bitchord.playback.audio.drivers.DsdPackingMode
import com.music.bitchord.playback.audio.drivers.withPacking
import com.music.bitchord.playback.decoder.DopPacker
import com.music.bitchord.playback.decoder.RawDsdUac2Packer
import com.music.bitchord.ui.audiophile.BitPerfectSettingsState
import java.nio.ByteOrder

/**
 * DSD Remastering: what the processed PCM is turned into.
 *
 * - Base family 44.1 kHz, or 48 kHz when "Allow 48 kHz-based DSD" is on and
 *   the track is from the 48 kHz family.
 * - SoX resamples the processed PCM to 8x the base (352.8 / 384 kHz); the
 *   native modulator interpolates the last x[upFactor] to the DSD rate.
 * - DoP carries 16 DSD bits per 24-bit carrier sample (carrier = rate/16);
 *   raw UAC2 carries 32 per 32-bit slot (carrier = rate/32).
 */
data class DsdRemasterPlan(
    val baseRateHz: Int,
    val multiple: Int,
    val mode: DsdOutputMode,
    val rawByteOrder: ByteOrder,
    val gainDb: Double,
) {
    val intermediateRateHz: Int get() = baseRateHz * 8
    val upFactor: Int get() = multiple / 8
    val dsdBitRate: Int get() = baseRateHz * multiple
    val carrierRateHz: Int get() = if (mode == DsdOutputMode.DOP) dsdBitRate / 16 else dsdBitRate / 32
    val wireBits: Int get() = if (mode == DsdOutputMode.DOP) 24 else 32
    val label: String get() = "DSD$multiple${if (baseRateHz == 48_000) " (48k)" else ""} " +
        (if (mode == DsdOutputMode.DOP) "DoP" else "Native")

    /** The same plan one DSD rate lower, for a DAC that cannot take this one. */
    fun lower(): DsdRemasterPlan? = if (multiple > 64) copy(multiple = multiple / 2) else null

    companion object {
        val MULTIPLES = listOf(64, 128, 256, 512)

        fun is48kFamily(rateHz: Int): Boolean = rateHz % 8_000 == 0 && rateHz % 11_025 != 0

        /** Null when remastering is off. A PCM DSD output setting remasters over DoP. */
        fun resolve(
            settings: BitPerfectSettingsState,
            sourceRateHz: Int,
            outputMode: DsdOutputMode,
            packing: DsdPackingMode,
        ): DsdRemasterPlan? {
            if (!settings.dsdRemasteringEnabled || sourceRateHz <= 0) return null
            val base = if (settings.dsdRemaster48kFamilyEnabled && is48kFamily(sourceRateHz)) 48_000 else 44_100
            val multiple = settings.dsdRate.multiplier.coerceIn(64, 512)
            val mode = (if (outputMode == DsdOutputMode.PCM) DsdOutputMode.DOP else outputMode).withPacking(packing)
            return DsdRemasterPlan(
                baseRateHz = base,
                multiple = multiple,
                mode = mode,
                rawByteOrder = if (packing == DsdPackingMode.U32_LE) ByteOrder.LITTLE_ENDIAN else ByteOrder.BIG_ENDIAN,
                gainDb = settings.dsdRemasterGainDb.toDouble().coerceIn(-6.0, 0.0),
            )
        }
    }
}

/**
 * Float PCM at [DsdRemasterPlan.intermediateRateHz] -> packed DoP / raw DSD
 * bytes for the USB DSD endpoint. Frames are carried over between calls so
 * every block becomes whole carrier words.
 */
internal class DsdRemasterStage(val plan: DsdRemasterPlan, private val channels: Int) : AutoCloseable {
    private var handle = AurisDspNative.nativeDsdCreate(channels, plan.upFactor, plan.gainDb)
    private val dop = DopPacker(channels)
    private val raw = RawDsdUac2Packer(channels)
    // DoP takes 2 DSD bytes per channel per carrier frame, raw 4: the input
    // frames that make one carrier frame.
    private val framesPerWord = (if (plan.mode == DsdOutputMode.DOP) 16 else 32) / plan.upFactor
    private var carry = FloatArray(0)
    private var carryFrames = 0
    private var work = FloatArray(0)
    private var dsdBytes = ByteArray(0)

    val ok: Boolean get() = handle != 0L
    val loopResets: Long get() = if (handle != 0L) AurisDspNative.nativeDsdLoopResets(handle) else 0L

    fun reset() {
        if (handle != 0L) AurisDspNative.nativeDsdReset(handle)
        carryFrames = 0
        dop.reset()
    }

    /** Converts [frames] interleaved frames; returns packed carrier bytes (possibly empty). */
    fun process(input: FloatArray, frames: Int): ByteArray {
        check(handle != 0L) { "DSD modulator not available" }
        val total = carryFrames + frames
        val usable = total - total % framesPerWord.coerceAtLeast(1)
        if (work.size < total * channels) work = FloatArray(total * channels)
        System.arraycopy(carry, 0, work, 0, carryFrames * channels)
        System.arraycopy(input, 0, work, carryFrames * channels, frames * channels)
        val left = total - usable
        if (carry.size < left * channels) carry = FloatArray(maxOf(left, framesPerWord) * channels)
        System.arraycopy(work, usable * channels, carry, 0, left * channels)
        carryFrames = left
        if (usable == 0) return EMPTY
        val bytes = usable * plan.upFactor / 8 * channels
        if (dsdBytes.size < bytes) dsdBytes = ByteArray(bytes)
        val written = AurisDspNative.nativeDsdProcess(handle, work, usable, dsdBytes)
        check(written == bytes) { "DSD modulator wrote $written of $bytes bytes" }
        return if (plan.mode == DsdOutputMode.DOP) {
            dop.pack(dsdBytes, 0, bytes)
        } else {
            raw.pack(dsdBytes, 0, bytes, plan.rawByteOrder)
        }
    }

    override fun close() {
        if (handle != 0L) {
            AurisDspNative.nativeDsdDestroy(handle)
            handle = 0L
        }
    }

    private companion object {
        val EMPTY = ByteArray(0)
    }
}
