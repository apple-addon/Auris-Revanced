package com.music.bitchord.playback.reference

import com.music.bitchord.playback.reference.paws.PawsEqBand
import com.music.bitchord.ui.reference.MsebState
import com.music.bitchord.ui.reference.PeqFilterType
import com.music.bitchord.ui.reference.PeqState
import com.music.bitchord.ui.reference.PowerampEqState
import kotlin.math.abs
import kotlin.math.ln
import kotlin.math.pow

/**
 * HiBy MSEB/PEQ mapped onto the PAWS 10-band graph for the phone speaker.
 *
 * HiBy's own renderer is USB-only. On the speaker the PAWS graph is the only
 * live DSP, so an MSEB or PEQ switch that is ON has to reach it through bands
 * rather than through `libhibyservice`. The mapping is deliberately
 * conservative: it keeps the control directions and the PEQ frequency/Q/gain,
 * and leaves the native HiBy engine untouched on USB, where it still runs.
 */
internal object SpeakerHibyEq {

    /**
     * Input gain applied by the app before the PAWS EQ, set by the control
     * collector. It carries the one-way headroom so the merged HiBy curve can
     * boost back to full scale without the vendor's S16 tap clipping first.
     */
    @Volatile
    var appliedHeadroom: Float = 1f

    private val FREQUENCIES = listOf(31, 62, 125, 250, 500, 1_000, 2_000, 4_000, 8_000, 16_000)

    /** The PAWS bands for the speaker, with Poweramp EQ folded in when it is on. */
    fun bands(eq: PowerampEqState, mseb: MsebState, peq: PeqState): List<PawsEqBand> {
        // Both HiBy modules on: one fixed 12-band curve carries both. Sampling
        // PEQ at MSEB's own frequencies would drop MSEB's bass/air, and the
        // PAWS graph has only 12 bands.
        if (peq.enabled && mseb.enabled) return combinedBands(eq, mseb, peq)
        val hiby = when {
            peq.enabled -> peqBands(peq)
            mseb.enabled -> msebBands(mseb)
            else -> return powerampBands(eq)
        }
        if (!eq.equEnabled) return hiby
        return hiby.map { band ->
            band.copy(
                gainDb = (band.gainDb + powerampGainAt(eq, band.frequencyHz))
                    .coerceIn(-12f, 12f),
            )
        }
    }

    /** One-way headroom, so a +9 dB PEQ band cannot clip the S16 tap. */
    fun preampLinear(eq: PowerampEqState, mseb: MsebState, peq: PeqState): Float {
        val maxBoost = bands(eq, mseb, peq).maxOfOrNull { it.gainDb }?.coerceAtLeast(0f) ?: 0f
        val requested = when {
            peq.enabled && mseb.enabled -> peq.preampDb + mseb.preampDb
            peq.enabled -> peq.preampDb
            mseb.enabled -> mseb.preampDb
            else -> eq.preampDb
        }
        val total = (requested - maxBoost - 1.5f).coerceAtMost(0f)
        return 10f.pow(total / 20f).coerceIn(0f, 1f)
    }

    private fun combinedBands(
        eq: PowerampEqState,
        mseb: MsebState,
        peq: PeqState,
    ): List<PawsEqBand> {
        // Keep PEQ's real filters; add MSEB where it has nowhere to land. Do
        // not resample the PEQ response into 12 new bands — its broad low-Q
        // filters would then be counted once per band and overdrive the DSPI.
        val curve = msebBands(mseb)
        val adjusted = peqBands(peq).toMutableList()
        for (index in adjusted.indices) {
            val extra = msebGainAt(curve, adjusted[index].frequencyHz)
            adjusted[index] = adjusted[index].copy(
                gainDb = (adjusted[index].gainDb + extra).coerceIn(-12f, 12f),
            )
        }
        for (frequency in listOf(31, 62, 16_000)) {
            if (adjusted.none { kotlin.math.abs(it.frequencyHz - frequency) <= frequency * 0.2f }) {
                adjusted += PawsEqBand(
                    frequencyHz = frequency,
                    gainDb = msebGainAt(curve, frequency).coerceIn(-12f, 12f),
                    q = 1f,
                    type = 0,
                    enabled = true,
                    parametric = true,
                )
            }
        }
        val folded = adjusted.sortedBy { it.frequencyHz }.take(12).toMutableList()
        if (eq.equEnabled) {
            for (index in folded.indices) {
                folded[index] = folded[index].copy(
                    gainDb = (folded[index].gainDb + powerampGainAt(eq, folded[index].frequencyHz))
                        .coerceIn(-12f, 12f),
                )
            }
        }
        return folded
    }

    fun peqBands(peq: PeqState): List<PawsEqBand> = peq.bands.take(12).map { band ->
        PawsEqBand(
            frequencyHz = band.frequencyHz.toInt().coerceIn(30, 20_000),
            gainDb = band.gainDb.coerceIn(-12f, 12f),
            q = band.q.coerceIn(0.2f, 20f),
            type = when (band.type) {
                // PAWS wire order: 0 peak, 1 low shelf, 2 high shelf.
                PeqFilterType.LOW_SHELF -> 1
                PeqFilterType.HIGH_SHELF -> 2
                else -> 0
            },
            enabled = band.enabled,
            parametric = true,
        )
    }

    fun msebBands(mseb: MsebState): List<PawsEqBand> {
        val v = { index: Int -> mseb.values.getOrElse(index) { 0f }.coerceIn(-100f, 100f) / 100f }
        val gain = DoubleArray(FREQUENCIES.size)

        fun add(index: Int, db: Float) {
            gain[index] += db.toDouble()
        }

        val temperature = v(0) * 6f
        add(0, temperature)
        add(1, temperature * 0.7f)
        add(8, -temperature * 0.5f)
        add(9, -temperature)

        add(0, v(1) * 6f)
        add(1, v(1) * 4f)
        add(1, v(2) * 5f)
        add(2, v(2) * 3f)

        add(2, v(3) * 4f)
        add(3, v(3) * 2f)
        add(3, v(4) * 3f)
        add(4, v(4) * 4f)
        add(5, v(4) * 2f)
        add(5, v(5) * 3f)
        add(6, v(5) * 4f)

        add(6, v(6) * 3f)
        add(7, v(6) * 2f)
        add(7, v(7) * 3f)
        add(8, v(7) * 2f)
        add(4, v(8) * 2f)
        add(5, v(8) * 2f)
        add(9, v(9) * 6f)

        return FREQUENCIES.mapIndexed { index, frequency ->
            PawsEqBand(
                frequencyHz = frequency,
                gainDb = gain[index].toFloat().coerceIn(-12f, 12f),
                q = 1f,
                type = 0,
                enabled = true,
                parametric = true,
            )
        }
    }

    private fun powerampBands(eq: PowerampEqState): List<PawsEqBand> = eq.bands.map { band ->
        PawsEqBand(
            frequencyHz = band.frequencyHz.toInt(),
            gainDb = band.gainDb,
            q = band.q,
            type = band.shape.ordinal.coerceIn(0, 5),
            enabled = eq.equEnabled && band.enabled,
            parametric = eq.parametricMode,
        )
    }

    private fun msebGainAt(curve: List<PawsEqBand>, frequencyHz: Int): Float {
        if (curve.isEmpty()) return 0f
        val target = ln(frequencyHz.toFloat())
        val nearest = curve.minByOrNull { abs(ln(it.frequencyHz.toFloat()) - target) } ?: return 0f
        return nearest.gainDb
    }

    private fun powerampGainAt(eq: PowerampEqState, frequencyHz: Int): Float {
        val active = eq.bands.filter { it.enabled && it.frequencyHz > 0f }
        if (active.isEmpty()) return 0f
        val target = ln(frequencyHz.toFloat())
        val nearest = active.minByOrNull { abs(ln(it.frequencyHz) - target) } ?: return 0f
        return nearest.gainDb
    }
}
