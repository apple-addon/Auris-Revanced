package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DsdRoutePolicyTest {

    private fun rawDsdAlt(): ByteArray = interfaceAlt(1) + formatAlt(
        raw = true, channels = 2, subframe = 4, bits = 32, rate = 88_200,
    ) + endpoint(0x01, 0x400, 1) + endpoint(0x83, 4, 1)

    private fun dopAlt(): ByteArray = interfaceAlt(2) + formatAlt(
        raw = false, channels = 2, subframe = 3, bits = 24, rate = 176_400,
    ) + endpoint(0x02, 0x400, 1)

    private fun pcmAlt(): ByteArray = interfaceAlt(3) + formatAlt(
        raw = false, channels = 2, subframe = 4, bits = 32, rate = 192_000,
    ) + endpoint(0x03, 0x400, 1)

    private fun interfaceAlt(alt: Int) = byteArrayOf(9, 0x04, 2, alt.toByte(), 2, 1, 2, 0x20, 0)

    private fun formatAlt(raw: Boolean, channels: Int, subframe: Int, bits: Int, rate: Int): ByteArray {
        val format = if (raw) 0x80000000L else 0L
        return byteArrayOf(
            15, 0x24, 0x02, 0x01,
            format.toByte(), (format shr 8).toByte(), (format shr 16).toByte(), (format shr 24).toByte(),
            channels.toByte(), subframe.toByte(), bits.toByte(), 1,
            rate.toByte(), (rate shr 8).toByte(), (rate shr 16).toByte(),
        )
    }

    private fun endpoint(address: Int, maxPacket: Int, interval: Int) = byteArrayOf(
        7, 0x05, address.toByte(), 0x01,
        maxPacket.toByte(), (maxPacket shr 8).toByte(), interval.toByte(),
    )

    @Test
    fun `DoP marker bytes are detected`() {
        assertTrue(DsdRoutePolicy.isDopMarker(byteArrayOf(0x05, 0xFA.toByte(), 0, 0)))
        assertFalse(DsdRoutePolicy.isDopMarker(byteArrayOf(0xFA.toByte(), 0x05, 0, 0)))
        assertFalse(DsdRoutePolicy.isDopMarker(byteArrayOf(0x05)))
        assertFalse(DsdRoutePolicy.isDopMarker(ByteArray(0)))
    }

    @Test
    fun `dop container rates map from the DSD bit clock`() {
        assertEquals(176_400, DsdRoutePolicy.dopContainerRate(2_822_400))
        assertEquals(352_800, DsdRoutePolicy.dopContainerRate(5_644_800))
        assertEquals(705_600, DsdRoutePolicy.dopContainerRate(11_289_600))
        assertEquals(0, DsdRoutePolicy.dopContainerRate(1_411_200))
    }

    @Test
    fun `native DSD route preferred when a raw alt exists`() {
        val alts = Uac2DsdDescriptors.parse(rawDsdAlt() + dopAlt())
        val route = DsdRoutePolicy.resolve(alts, dsdRateHz = 2_822_400, channels = 2)
        assertTrue(route is DsdRoutePolicy.DsdRoute.NativeDsd)
        route as DsdRoutePolicy.DsdRoute.NativeDsd
        assertEquals(2_822_400, route.dsdRateHz)
        assertTrue(route.alt.rawDsd)
    }

    @Test
    fun `DoP route when only a 24-bit alt exists`() {
        val alts = Uac2DsdDescriptors.parse(dopAlt())
        val route = DsdRoutePolicy.resolve(alts, dsdRateHz = 2_822_400, channels = 2, preferNative = false)
        assertTrue(route is DsdRoutePolicy.DsdRoute.Dop)
        route as DsdRoutePolicy.DsdRoute.Dop
        assertEquals(176_400, route.containerRateHz)
        assertFalse(route.alt.rawDsd)
    }

    @Test
    fun `unsupported route fails closed instead of faking PCM`() {
        // Only a 32-bit PCM alt exists: no raw DSD, no DoP container.
        val alts = Uac2DsdDescriptors.parse(pcmAlt())
        val route = DsdRoutePolicy.resolve(alts, dsdRateHz = 2_822_400, channels = 2)
        assertTrue(route is DsdRoutePolicy.DsdRoute.Unsupported)
        assertEquals(2_822_400, (route as DsdRoutePolicy.DsdRoute.Unsupported).dsdRateHz)
    }

    @Test
    fun `unknown DSD rate with no container fails closed`() {
        val alts = Uac2DsdDescriptors.parse(rawDsdAlt())
        val route = DsdRoutePolicy.resolve(alts, dsdRateHz = 1_411_200, channels = 2)
        assertTrue(route is DsdRoutePolicy.DsdRoute.Unsupported)
    }
}
