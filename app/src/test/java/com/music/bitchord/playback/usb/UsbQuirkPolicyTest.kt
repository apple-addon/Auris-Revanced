package com.music.bitchord.playback.usb

import com.decent.usbaudio.DacQuirkProfile
import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbQuirkPolicyTest {
    @Test
    fun `auto follows the descriptor and preserves UA4 behavior`() {
        val ua4 = resolve(uacVersion = 200, feedback = true, mode = UsbAsyncFeedbackMode.AUTO)
        assertTrue(ua4.continuousFeedback)

        val uac2WithoutFeedback = resolve(
            uacVersion = 200,
            feedback = false,
            mode = UsbAsyncFeedbackMode.AUTO,
        )
        assertFalse(uac2WithoutFeedback.continuousFeedback)
    }

    @Test
    fun `auto does not invent feedback for UAC1`() {
        val uac1 = resolve(uacVersion = 100, feedback = true, mode = UsbAsyncFeedbackMode.AUTO)
        assertFalse(uac1.continuousFeedback)
    }

    @Test
    fun `explicit modes override the descriptor`() {
        assertTrue(
            resolve(uacVersion = 100, feedback = false, mode = UsbAsyncFeedbackMode.CONTINUOUS)
                .continuousFeedback,
        )
        assertFalse(
            resolve(uacVersion = 200, feedback = true, mode = UsbAsyncFeedbackMode.NOMINAL)
                .continuousFeedback,
        )
    }

    @Test
    fun `rate sequence and settle delay are applied and clamped`() {
        val dropped = resolve(
            rateSequence = UsbRateSwitchSequence.DROP_ALT_FIRST,
            settleMs = 80,
        )
        assertTrue(dropped.altBeforeSetCur)
        assertEquals(80, dropped.settleDelayMs)

        val clamped = resolve(settleMs = 500)
        assertEquals(100, clamped.settleDelayMs)
        assertEquals(0, resolve(settleMs = -5).settleDelayMs)
    }

    private fun resolve(
        uacVersion: Int = 200,
        feedback: Boolean = true,
        mode: UsbAsyncFeedbackMode = UsbAsyncFeedbackMode.AUTO,
        rateSequence: UsbRateSwitchSequence = UsbRateSwitchSequence.STANDARD,
        settleMs: Int = 35,
    ): DacQuirkProfile = UsbQuirkPolicy.resolve(
        base = DacQuirkProfile(),
        uacVersion = uacVersion,
        hasFeedbackEndpoint = feedback,
        asyncFeedbackMode = mode,
        rateSwitchSequence = rateSequence,
        settleDelayMs = settleMs,
    )
}
