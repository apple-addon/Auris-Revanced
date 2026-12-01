package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class Uac2ClockControllerTest {

    /** Fake control endpoint: records transfers, answers GET_CUR from the last SET_CUR. */
    private class FakePort(
        var setCurRet: Int = 4,
        var getCurOverride: Int? = null,
        var clockValid: Int = 1,
    ) : ControlTransferPort {
        val transfers = mutableListOf<List<Int>>()
        var lastSetRate = 0

        override fun controlTransfer(
            requestType: Int, request: Int, value: Int, index: Int,
            buffer: ByteArray, timeoutMs: Int,
        ): Int {
            transfers += listOf(requestType, request, value, index)
            return when {
                requestType == 0x21 && request == 0x01 && value == 0x0100 -> {
                    lastSetRate = buffer[0].toInt() and 0xFF or
                        ((buffer[1].toInt() and 0xFF) shl 8) or
                        ((buffer[2].toInt() and 0xFF) shl 16) or
                        ((buffer[3].toInt() and 0xFF) shl 24)
                    setCurRet
                }
                requestType == 0xA1 && request == 0x01 && value == 0x0100 -> {
                    val rate = getCurOverride ?: lastSetRate
                    buffer[0] = (rate and 0xFF).toByte()
                    buffer[1] = ((rate shr 8) and 0xFF).toByte()
                    buffer[2] = ((rate shr 16) and 0xFF).toByte()
                    buffer[3] = ((rate shr 24) and 0xFF).toByte()
                    4
                }
                requestType == 0xA1 && request == 0x01 && value == 0x0200 -> {
                    buffer[0] = clockValid.toByte()
                    1
                }
                else -> -1
            }
        }
    }

    private fun layout(vararg sources: Int) = Uac2ClockLayout(
        clockSourceIds = sources.toList(),
        clockSelectorId = -1,
        clockSelectorPins = emptyList(),
        terminalClockSource = emptyMap(),
        playbackTerminalLink = -1,
    )

    @Test
    fun `SET_CUR is followed by GET_CUR lock verify`() {
        val port = FakePort()
        val controller = Uac2ClockController(port)
        val result = controller.setAndVerifyRate(layout(5), 96_000)
        assertTrue(result is Uac2ClockController.RateResult.Verified)
        result as Uac2ClockController.RateResult.Verified
        assertEquals(5, result.clockSourceId)
        assertEquals(96_000, result.rateHz)
        assertEquals(true, result.clockValid)
        // First transfer must be the SET_CUR with correct framing.
        assertEquals(listOf(0x21, 0x01, 0x0100, 5 shl 8), port.transfers.first())
        // A GET_CUR readback must follow the write.
        assertTrue(port.transfers.any { it == listOf(0xA1, 0x01, 0x0100, 5 shl 8) })
    }

    @Test
    fun `readback mismatch is unverified, never trusted`() {
        val port = FakePort(getCurOverride = 44_100)
        val controller = Uac2ClockController(port)
        val result = controller.setAndVerifyRate(layout(5), 96_000)
        assertTrue(result is Uac2ClockController.RateResult.Unverified)
    }

    @Test
    fun `all writes rejected fails closed`() {
        val port = FakePort(setCurRet = -1)
        val controller = Uac2ClockController(port)
        val result = controller.setAndVerifyRate(layout(5, 6), 48_000)
        assertTrue(result is Uac2ClockController.RateResult.Failed)
    }

    @Test
    fun `empty layout fails without any transfer`() {
        val port = FakePort()
        val controller = Uac2ClockController(port)
        val result = controller.setAndVerifyRate(layout(), 48_000)
        assertTrue(result is Uac2ClockController.RateResult.Failed)
        assertTrue(port.transfers.isEmpty())
    }

    @Test
    fun `second clock source is tried when the first does not verify`() {
        val base = FakePort()
        val port = object : ControlTransferPort {
            override fun controlTransfer(
                requestType: Int, request: Int, value: Int, index: Int,
                buffer: ByteArray, timeoutMs: Int,
            ): Int {
                // Clock 5 lies about the rate; clock 6 tells the truth.
                base.getCurOverride =
                    if (index == (5 shl 8) && requestType == 0xA1 && value == 0x0100) 44_100 else null
                return base.controlTransfer(requestType, request, value, index, buffer, timeoutMs)
            }
        }
        val controller = Uac2ClockController(port)
        val result = controller.setAndVerifyRate(layout(5, 6), 192_000)
        assertTrue(result is Uac2ClockController.RateResult.Verified)
        assertEquals(6, (result as Uac2ClockController.RateResult.Verified).clockSourceId)
    }

    @Test
    fun `UAC2 SET_CUR 96000 waits the quirk settle then verifies with GET_CUR`() {
        val port = FakePort()
        val sleeps = mutableListOf<Long>()
        val controller = Uac2ClockController(
            port,
            settleMs = 35,
            sleep = { sleeps += it },
        )
        val result = controller.setAndVerifyRate(layout(5), 96_000)
        assertTrue(result is Uac2ClockController.RateResult.Verified)
        assertEquals(listOf(35L), sleeps) // exactly one quirk settle before the readback
    }

    @Test
    fun `mismatched readback carries the exact requested rate, readback and settle`() {
        val port = FakePort(getCurOverride = 48_000)
        val controller = Uac2ClockController(port, settleMs = 35, sleep = {})
        val result = controller.setAndVerifyRate(layout(5), 96_000)
        assertTrue(result is Uac2ClockController.RateResult.Unverified)
        result as Uac2ClockController.RateResult.Unverified
        assertEquals(96_000, result.requestedRateHz)
        assertEquals(48_000, result.readBackHz)
        assertEquals(35, result.settleMs)
        assertTrue(result.reason.contains("96000"))
        assertTrue(result.reason.contains("48000"))
        assertTrue(result.reason.contains("35"))
    }

    @Test
    fun `clock valid bit is read but a missing answer is null not false`() {
        val port = FakePort(clockValid = 0)
        val controller = Uac2ClockController(port)
        assertEquals(false, controller.readClockValid(5))
        val dead = object : ControlTransferPort {
            override fun controlTransfer(
                requestType: Int, request: Int, value: Int, index: Int,
                buffer: ByteArray, timeoutMs: Int,
            ): Int = -1
        }
        assertNull(Uac2ClockController(dead).readClockValid(5))
    }
}
