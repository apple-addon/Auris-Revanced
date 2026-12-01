package com.decent.usbaudio

/**
 * UAC2 Clock Source control over a [ControlTransferPort]:
 * SET_CUR to write a sample rate, then GET_CUR readback plus CLOCK_VALID to
 * prove the PLL actually locked on it. A SET_CUR that returns success but
 * reads back a different rate is NOT trusted — fail closed.
 */
class Uac2ClockController(
    private val port: ControlTransferPort,
    private val controlInterfaceId: Int = 0,
    private val timeoutMs: Int = 1000,
    /** Per-DAC PLL settle delay applied between SET_CUR and GET_CUR. */
    private val settleMs: Int = DacQuirkProfile.DEFAULT_SETTLE_DELAY_MS,
    private val sleep: (Long) -> Unit = { Thread.sleep(it) },
) {
    sealed interface RateResult {
        /** SET_CUR accepted and GET_CUR read back exactly [rateHz]. */
        data class Verified(val clockSourceId: Int, val rateHz: Int, val clockValid: Boolean?) : RateResult

        /** Every candidate clock source rejected the write. */
        object Failed : RateResult

        /**
         * Writes went through but no GET_CUR confirmed the rate. [reason]
         * carries the exact requested/read-back values for the readout.
         */
        data class Unverified(
            val reason: String = "GET_CUR did not confirm the requested rate",
            val requestedRateHz: Int = 0,
            val readBackHz: Int? = null,
            val settleMs: Int = 0,
        ) : RateResult
    }

    private fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF
    private fun ByteArray.u32(i: Int): Int =
        u8(i) or (u8(i + 1) shl 8) or (u8(i + 2) shl 16) or (u8(i + 3) shl 24)

    /** SET_CUR SAM_FREQ_CONTROL (wValue = 0x0100) on [clockSourceId]. */
    fun setCurRate(clockSourceId: Int, rateHz: Int): Boolean {
        val data = ByteArray(4)
        data[0] = (rateHz and 0xFF).toByte()
        data[1] = ((rateHz shr 8) and 0xFF).toByte()
        data[2] = ((rateHz shr 16) and 0xFF).toByte()
        data[3] = ((rateHz shr 24) and 0xFF).toByte()
        val ret = port.controlTransfer(
            0x21, 0x01, 0x0100, (clockSourceId shl 8) or controlInterfaceId,
            data, timeoutMs,
        )
        return ret == data.size
    }

    /** GET_CUR SAM_FREQ_CONTROL readback, or null when the DAC won't answer. */
    fun readCurRate(clockSourceId: Int): Int? {
        val data = ByteArray(4)
        val ret = port.controlTransfer(
            0xA1, 0x01, 0x0100, (clockSourceId shl 8) or controlInterfaceId,
            data, timeoutMs,
        )
        return if (ret >= 4) data.u32(0) else null
    }

    /** GET_CUR CLOCK_VALID_CONTROL (wValue = 0x0200): PLL locked bit. */
    fun readClockValid(clockSourceId: Int): Boolean? {
        val data = ByteArray(1)
        val ret = port.controlTransfer(
            0xA1, 0x01, 0x0200, (clockSourceId shl 8) or controlInterfaceId,
            data, timeoutMs,
        )
        return if (ret >= 1) (data.u8(0) and 0x01) == 1 else null
    }

    /**
     * Write [rateHz] to every candidate clock source (playback-linked first)
     * and verify with GET_CUR. The first source whose readback matches wins.
     * When no candidate verifies, the result is [RateResult.Unverified] —
     * the caller must not treat the rate as set.
     */
    fun setAndVerifyRate(layout: Uac2ClockLayout, rateHz: Int): RateResult {
        val candidates = layout.candidateClockSourceIds()
        if (candidates.isEmpty()) return RateResult.Failed
        var anyWrite = false
        var lastReadBack: Int? = null
        for (csId in candidates) {
            // A DAC's PLL needs the settle window to relock; one bounded
            // retry covers a GET_CUR that still answers with the old rate.
            repeat(CLOCK_VERIFY_ATTEMPTS) { attempt ->
                if (!setCurRate(csId, rateHz)) return@repeat
                anyWrite = true
                if (settleMs > 0) sleep(settleMs.toLong())
                val readBack = readCurRate(csId)
                lastReadBack = readBack
                if (readBack == rateHz) {
                    return RateResult.Verified(csId, rateHz, readClockValid(csId))
                }
                if (attempt == CLOCK_VERIFY_ATTEMPTS - 1) return@repeat
            }
        }
        return if (anyWrite) {
            RateResult.Unverified(
                reason = "UAC2 SET_CUR $rateHz Hz accepted but GET_CUR read back " +
                    "${lastReadBack ?: "nothing"} Hz after ${settleMs}ms settle " +
                    "(clock sources ${candidates.joinToString()})",
                requestedRateHz = rateHz,
                readBackHz = lastReadBack,
                settleMs = settleMs,
            )
        } else {
            RateResult.Failed
        }
    }

    private companion object {
        const val CLOCK_VERIFY_ATTEMPTS = 2
    }
}
