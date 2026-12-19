package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class UsbRingGeometryTest {

    @Test
    fun `high speed interval 1 gives 1 ms per URB`() {
        // 8 packets × 1 microframe = 1 ms per URB at high speed.
        assertEquals(1.0, UsbRingGeometry.msPerUrb(3, 1), 0.0001)
    }

    @Test
    fun `full speed interval 1 gives 8 ms per URB`() {
        assertEquals(8.0, UsbRingGeometry.msPerUrb(UsbRingGeometry.USB_SPEED_FULL, 1), 0.0001)
    }

    @Test
    fun `ring is clamped to 16-80`() {
        // 1 ms/URB: 5 ms target clamps up to the 16-URB floor.
        assertEquals(16, UsbRingGeometry.numUrbsForRingMs(5, 3, 1))
        // 500 ms target clamps down to the 80-URB ceiling.
        assertEquals(80, UsbRingGeometry.numUrbsForRingMs(500, 3, 1))
        // 28 ms target at 1 ms/URB = 28 URBs, inside the default 24..32 band.
        assertEquals(28, UsbRingGeometry.numUrbsForRingMs(28, 3, 1))
    }

    @Test
    fun `full speed 24 ms target hits the 16 URB floor not below`() {
        // 8 ms/URB → 3 URBs wanted, clamped to 16.
        assertEquals(16, UsbRingGeometry.numUrbsForRingMs(24, UsbRingGeometry.USB_SPEED_FULL, 1))
    }

    @Test
    fun `default ring ms stays within 24-32 and widens with rate`() {
        assertEquals(24, UsbRingGeometry.defaultRingMs(44_100))
        assertEquals(24, UsbRingGeometry.defaultRingMs(48_000))
        assertEquals(32, UsbRingGeometry.defaultRingMs(384_000))
        assertEquals(32, UsbRingGeometry.defaultRingMs(768_000))
        val mid = UsbRingGeometry.defaultRingMs(192_000)
        assertTrue(mid in 24..32)
        assertTrue(UsbRingGeometry.defaultRingMs(96_000) >= UsbRingGeometry.defaultRingMs(48_000))
    }

    @Test
    fun `widening to 80 ms yields the 80 URB ceiling at high speed`() {
        assertEquals(80, UsbRingGeometry.numUrbsForRingMs(UsbRingGeometry.MAX_RING_MS, 3, 1))
    }
}
