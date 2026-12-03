package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

class DsdRoutePolicyTest {

    private fun rawDsdAlt(): ByteArray = interfaceAlt(1) + asGeneral(0x80000000L) +
        formatAlt(channels = 2, subframe = 4, bits = 32, rate = 88_200) +
        endpoint(0x01, 0x400, 1) + endpoint(0x83, 4, 1)

    private fun dopAlt(): ByteArray = interfaceAlt(2) + asGeneral(1L) + formatAlt(
        channels = 2, subframe = 3, bits = 24, rate = 176_400,
    ) + endpoint(0x02, 0x400, 1)

    private fun pcmAlt(): ByteArray = interfaceAlt(3) + asGeneral(1L) + formatAlt(
        channels = 2, subframe = 4, bits = 32, rate = 192_000,
    ) + endpoint(0x03, 0x400, 1)

    private fun interfaceAlt(alt: Int) = byteArrayOf(9, 0x04, 2, alt.toByte(), 2, 1, 2, 0x20, 0)

    private fun asGeneral(formats: Long, channels: Int = 2): ByteArray = byteArrayOf(
        16, 0x24, 0x01, 1, 5, 1,
        formats.toByte(), (formats shr 8).toByte(), (formats shr 16).toByte(), (formats shr 24).toByte(),
        channels.toByte(), 0x03, 0, 0, 0, 0,
    )

    private fun formatAlt(channels: Int, subframe: Int, bits: Int, rate: Int): ByteArray = byteArrayOf(
        11, 0x24, 0x02, 0x01,
        channels.toByte(), subframe.toByte(), bits.toByte(), 1,
        rate.toByte(), (rate shr 8).toByte(), (rate shr 16).toByte(),
    )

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
    fun `Shanling UA4 alt4 RAW_DATA is native DSD at DSD64 through DSD512 carriers`() {
        // The UA4's six-byte vendor FORMAT_TYPE is followed by AS_GENERAL
        // bmFormats=0x80000000. The raw bit is in AS_GENERAL, not FORMAT_TYPE.
        val ua4 = interfaceAlt(4) + asGeneral(0x80000000L) +
            byteArrayOf(6, 0x24, 0x02, 0x01, 4, 32) + endpoint(0x01, 776, 1) +
            endpoint(0x81, 4, 4)
        val alts = Uac2DsdDescriptors.parse(ua4)
        assertEquals(1, alts.size)
        assertTrue(alts.single().rawDsd)
        assertEquals(0x80000000L, alts.single().rawFormats)
        assertEquals(32, alts.single().bitResolution)
        for (dsd in listOf(2_822_400, 5_644_800, 11_289_600, 22_579_200)) {
            val route = DsdRoutePolicy.resolve(alts, dsdRateHz = dsd, channels = 2)
            assertTrue("DSD $dsd", route is DsdRoutePolicy.DsdRoute.NativeDsd)
            assertEquals(dsd, (route as DsdRoutePolicy.DsdRoute.NativeDsd).dsdRateHz)
            assertEquals(4, route.alt.alternateSetting)
        }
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
