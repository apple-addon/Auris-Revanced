package com.music.bitchord.playback.usb

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertNull
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbExclusiveArbiterTest {

    private class FakeRouter : UsbExclusiveArbiter.SpeakerRouter {
        val calls = mutableListOf<Int?>()
        var result = true
        override fun routeToUsbSpeaker(deviceId: Int?): Boolean {
            calls += deviceId
            return result
        }
    }

    private class MutableClock(var now: Long) : () -> Long {
        override fun invoke(): Long = now
    }

    private fun arbiter(router: FakeRouter = FakeRouter(), clock: MutableClock = MutableClock(0)) =
        UsbExclusiveArbiter(speakerRouter = router, clock = clock) to clock

    @Test
    fun `first claim is granted and records the owner`() {
        val (arbiter, _) = arbiter()
        val result = arbiter.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, "fp-abc")
        assertTrue(result is UsbExclusiveArbiter.ClaimResult.Granted)
        assertEquals(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, arbiter.currentOwner())
        assertTrue(arbiter.isHeldBy(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER))
        val diag = arbiter.diagnostics()
        assertEquals(1, diag.claimCount)
        assertEquals("fp-abc", diag.fingerprint)
        assertEquals(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, diag.lastClaimOwner)
    }

    @Test
    fun `NONE can never claim`() {
        val (arbiter, _) = arbiter()
        val result = arbiter.claim(UsbExclusiveArbiter.Owner.NONE)
        assertTrue(result is UsbExclusiveArbiter.ClaimResult.Rejected)
        assertEquals(UsbExclusiveArbiter.Owner.NONE, arbiter.currentOwner())
    }

    @Test
    fun `second owner is rejected while the first holds the path`() {
        val (arbiter, _) = arbiter()
        assertTrue(arbiter.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER) is UsbExclusiveArbiter.ClaimResult.Granted)
        val result = arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB)
        assertTrue(result is UsbExclusiveArbiter.ClaimResult.Rejected)
        assertEquals(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, arbiter.currentOwner())
        assertEquals(1, arbiter.diagnostics().failedClaimCount)
    }

    @Test
    fun `release by non-owner is a no-op failure`() {
        val (arbiter, _) = arbiter()
        arbiter.claim(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN)
        assertFalse(arbiter.release(UsbExclusiveArbiter.Owner.HIBY_SMART_USB))
        assertEquals(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN, arbiter.currentOwner())
        assertTrue(arbiter.release(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN))
        assertEquals(UsbExclusiveArbiter.Owner.NONE, arbiter.currentOwner())
        assertEquals(1, arbiter.diagnostics().releaseCount)
    }

    @Test
    fun `failed claim starts exponential backoff that blocks the next claim`() {
        val (arbiter, clock) = arbiter()
        arbiter.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
        // First contention: 250 ms backoff.
        assertTrue(arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB) is UsbExclusiveArbiter.ClaimResult.Rejected)
        clock.now = 100
        assertTrue(arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB) is UsbExclusiveArbiter.ClaimResult.Rejected)
        // Backoff expired → contention again, now 500 ms.
        clock.now = 250
        arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB)
        clock.now = 700 // 250 + 500 = 750 > 700
        val rejected = arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB)
        assertTrue(rejected is UsbExclusiveArbiter.ClaimResult.Rejected)
        assertTrue(arbiter.diagnostics().backoffRemainingMs > 0)
    }

    @Test
    fun `successful claim resets the backoff`() {
        val (arbiter, clock) = arbiter()
        arbiter.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
        arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB) // rejected, backoff 250
        arbiter.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
        clock.now = 10_000
        assertTrue(arbiter.claim(UsbExclusiveArbiter.Owner.HIBY_SMART_USB) is UsbExclusiveArbiter.ClaimResult.Granted)
        assertEquals(0L, arbiter.diagnostics().backoffRemainingMs)
    }

    @Test
    fun `speaker delegation goes through the injected router`() {
        val router = FakeRouter()
        val (arbiter, _) = arbiter(router = router)
        assertTrue(arbiter.routeSpeakerToUsb(7))
        assertEquals(listOf(7), router.calls)
        assertEquals(7, arbiter.diagnostics().speakerRoutedDeviceId)
        assertTrue(arbiter.routeSpeakerToUsb(null))
        assertEquals(listOf(7, null), router.calls)
    }

    @Test
    fun `router failure is reported and does not stick a device id`() {
        val router = FakeRouter().apply { result = false }
        val (arbiter, _) = arbiter(router = router)
        assertFalse(arbiter.routeSpeakerToUsb(9))
        assertNull(arbiter.diagnostics().speakerRoutedDeviceId)
    }

    @Test
    fun `diagnostics expose the full transition history`() {
        val (arbiter, _) = arbiter()
        arbiter.claim(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER, "fp1")
        arbiter.release(UsbExclusiveArbiter.Owner.DECENT_UAC2_DRIVER)
        arbiter.claim(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN, "fp2")
        val diag = arbiter.diagnostics()
        assertEquals(UsbExclusiveArbiter.Owner.PAWS_USB_PLUGIN, diag.owner)
        assertEquals(2, diag.claimCount)
        assertEquals(1, diag.releaseCount)
        assertEquals(0, diag.failedClaimCount)
        assertEquals("fp2", diag.fingerprint)
        assertNull(diag.lastError)
    }
}
