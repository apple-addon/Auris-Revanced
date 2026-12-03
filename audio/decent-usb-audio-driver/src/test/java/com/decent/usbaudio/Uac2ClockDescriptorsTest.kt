package com.decent.usbaudio

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class Uac2ClockDescriptorsTest {

    private fun descriptor(vararg bytes: Int): ByteArray = bytes.map { it.toByte() }.toByteArray()

    private fun audioControlInterface() = descriptor(9, 0x04, 0, 0, 1, 1, 1, 0, 0)
    // bInterfaceClass=0x01 (AUDIO), bInterfaceSubClass=0x02 (AUDIOSTREAMING) per UAC2.
    private fun streamingInterface(num: Int) = descriptor(9, 0x04, num, 1, 1, 1, 2, 0, 0)
    private fun clockSource(id: Int) = descriptor(8, 0x24, 0x0A, id, 0x03, 0, 0, 0)
    private fun clockSelector(id: Int, vararg pins: Int) =
        descriptor(5 + pins.size, 0x24, 0x0B, id, pins.size, *pins)
    private fun inputTerminal(termId: Int, clockId: Int) =
        descriptor(12, 0x24, 0x02, termId, 0x01, 0x00, 0x02, clockId, 0, 0, 0, 0)
    private fun asGeneral(terminalLink: Int) = descriptor(7, 0x24, 0x01, terminalLink, 0, 0x01, 0)

    @Test
    fun `parses clock sources and playback-linked clock`() {
        val raw = audioControlInterface() + clockSource(5) + clockSource(6) +
            inputTerminal(1, 5) +
            streamingInterface(1) + asGeneral(1)
        val layout = Uac2ClockDescriptors.parse(raw, playbackInterfaceId = 1)
        assertEquals(listOf(5, 6), layout.clockSourceIds)
        assertEquals(1, layout.playbackTerminalLink)
        assertEquals(5, layout.linkedClockSourceId)
        assertEquals(listOf(5, 6), layout.candidateClockSourceIds())
    }

    @Test
    fun `clock selector pins are parsed`() {
        val raw = audioControlInterface() + clockSource(5) + clockSource(6) +
            clockSelector(9, 5, 6)
        val layout = Uac2ClockDescriptors.parse(raw)
        assertEquals(9, layout.clockSelectorId)
        assertEquals(listOf(5, 6), layout.clockSelectorPins)
    }

    @Test
    fun `linked clock is excluded when it is the selector itself`() {
        val raw = audioControlInterface() + clockSource(5) + clockSelector(9, 5) +
            inputTerminal(1, 9) + streamingInterface(1) + asGeneral(1)
        val layout = Uac2ClockDescriptors.parse(raw)
        // Selector id 9 must not be offered as a clock source to write.
        assertEquals(listOf(5), layout.candidateClockSourceIds())
    }

    private fun subRange(min: Int, max: Int, res: Int): ByteArray = byteArrayOf(
        min.toByte(), (min shr 8).toByte(), (min shr 16).toByte(), (min shr 24).toByte(),
        max.toByte(), (max shr 8).toByte(), (max shr 16).toByte(), (max shr 24).toByte(),
        res.toByte(), (res shr 8).toByte(), (res shr 16).toByte(), (res shr 24).toByte(),
    )

    @Test
    fun `GET_RANGE parses 705600 and every subrange past 258 bytes`() {
        val ranges = buildList {
            add(subRange(44_100, 768_000, 1))
            for (i in 0 until 30) add(subRange(8_000 + i * 1_000, 9_000 + i * 1_000, 1))
        }
        val raw = byteArrayOf(
            ranges.size.toByte(), (ranges.size shr 8).toByte(),
        ) + ranges.reduce { acc, item -> acc + item }
        val parsed = Uac2ClockDescriptors.parseSampleRateRange(raw)
        assertEquals(31, parsed.size)
        assertTrue(parsed.any { 705_600 in it.minHz..it.maxHz })
        assertEquals(44_100, parsed.first().minHz)
        assertEquals(38_000, parsed.last().maxHz)
    }

    @Test
    fun `truncated GET_RANGE stops at complete subranges`() {
        val raw = byteArrayOf(2, 0) + subRange(44_100, 48_000, 1) + byteArrayOf(1, 2, 3)
        val parsed = Uac2ClockDescriptors.parseSampleRateRange(raw)
        assertEquals(1, parsed.size)
    }

    @Test
    fun `malformed descriptors fail closed to empty layout`() {
        val layout = Uac2ClockDescriptors.parse(byteArrayOf(3, 0x24))
        assertEquals(emptyList<Int>(), layout.clockSourceIds)
        assertEquals(-1, layout.linkedClockSourceId)
        assertEquals(emptyList<Int>(), layout.candidateClockSourceIds())
    }

    @Test
    fun `truncated descriptor blob stops parsing`() {
        val raw = audioControlInterface() + byteArrayOf(8, 0x24, 0x0A) // truncated clock source
        val layout = Uac2ClockDescriptors.parse(raw)
        assertEquals(emptyList<Int>(), layout.clockSourceIds)
    }
}
