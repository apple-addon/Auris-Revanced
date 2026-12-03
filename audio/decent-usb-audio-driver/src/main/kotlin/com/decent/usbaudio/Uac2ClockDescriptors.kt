package com.decent.usbaudio

/**
 * UAC2 clock topology parsed from the raw configuration descriptors:
 * CLOCK_SOURCE (0x0A) entities, an optional CLOCK_SELECTOR (0x0B), and the
 * INPUT_TERMINAL → bCSourceID links that say which clock actually feeds the
 * playback path. Pure JVM — no Android types — so it is unit-testable.
 */
data class Uac2ClockLayout(
    val clockSourceIds: List<Int>,
    val clockSelectorId: Int,
    val clockSelectorPins: List<Int>,
    val terminalClockSource: Map<Int, Int>,
    val playbackTerminalLink: Int,
) {
    /** The clock source wired to the playback terminal, or -1 when unknown. */
    val linkedClockSourceId: Int
        get() = terminalClockSource[playbackTerminalLink] ?: -1

    /** Candidate clock source IDs, playback-linked first, then descriptor order. */
    fun candidateClockSourceIds(): List<Int> = buildList {
        val linked = linkedClockSourceId
        if (linked > 0 && linked != clockSelectorId) add(linked)
        addAll(clockSourceIds)
    }.distinct()
}

object Uac2ClockDescriptors {
    data class SampleRateRange(
        val minHz: Int,
        val maxHz: Int,
        val resolutionHz: Int,
    )

    private const val DESC_INTERFACE = 0x04
    private const val DESC_CS_INTERFACE = 0x24
    private const val SUBTYPE_CLOCK_SOURCE = 0x0A
    private const val SUBTYPE_CLOCK_SELECTOR = 0x0B
    private const val SUBTYPE_INPUT_TERMINAL = 0x02
    private const val SUBTYPE_AS_GENERAL = 0x01

    private fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF

    /**
     * @param playbackInterfaceId bInterfaceNumber of the playback
     *        AudioStreaming interface, or -1 when unknown (any AS interface).
     */
    fun parse(raw: ByteArray, playbackInterfaceId: Int = -1): Uac2ClockLayout {
        val sources = mutableListOf<Int>()
        var selectorId = -1
        val selectorPins = mutableListOf<Int>()
        val terminalClock = mutableMapOf<Int, Int>()
        var terminalLink = -1

        var i = 0
        var inAudioControl = false
        var inPlaybackStreaming = false
        while (i + 1 < raw.size) {
            val len = raw.u8(i)
            if (len < 2 || i + len > raw.size) break
            val type = raw.u8(i + 1)
            if (type == DESC_INTERFACE && len >= 9) {
                val ifNumber = raw.u8(i + 2)
                val ifClass = raw.u8(i + 5)
                val ifSub = raw.u8(i + 6)
                inAudioControl = ifClass == 1 && ifSub == 1
                inPlaybackStreaming = ifClass == 1 && ifSub == 2 &&
                    (playbackInterfaceId < 0 || ifNumber == playbackInterfaceId)
            }
            if (inAudioControl && type == DESC_CS_INTERFACE && len >= 4) {
                when (raw.u8(i + 2)) {
                    SUBTYPE_CLOCK_SOURCE -> {
                        val id = raw.u8(i + 3)
                        if (id > 0 && id !in sources) sources += id
                    }
                    SUBTYPE_CLOCK_SELECTOR -> {
                        if (selectorId < 0 && len >= 5) {
                            selectorId = raw.u8(i + 3)
                            val nrPins = raw.u8(i + 4)
                            for (p in 0 until nrPins) {
                                val off = i + 5 + p
                                if (off < i + len) selectorPins += raw.u8(off)
                            }
                        }
                    }
                    SUBTYPE_INPUT_TERMINAL -> {
                        if (len >= 8) {
                            val termId = raw.u8(i + 3)
                            val clockId = raw.u8(i + 7)
                            if (termId > 0 && clockId > 0) terminalClock[termId] = clockId
                        }
                    }
                }
            }
            if (inPlaybackStreaming && type == DESC_CS_INTERFACE && len >= 4 &&
                raw.u8(i + 2) == SUBTYPE_AS_GENERAL
            ) {
                terminalLink = raw.u8(i + 3)
            }
            i += len
        }
        return Uac2ClockLayout(sources, selectorId, selectorPins, terminalClock, terminalLink)
    }

    /**
     * Parse the UAC2 GET_RANGE response for CS_SAM_FREQ_CONTROL:
     * wNumSubRanges (u16) followed by N x (dMin, dMax, dRes) int32 LE.
     *
     * The response has no total-length field, so the caller must supply every
     * byte the control transfer returned. A buffer that stops at 258 bytes
     * can truncate a DAC with more than 21 subranges; this parser has no such
     * fixed ceiling.
     */
    fun parseSampleRateRange(raw: ByteArray): List<SampleRateRange> {
        if (raw.size < 2) return emptyList()
        val count = (raw[0].toInt() and 0xFF) or ((raw[1].toInt() and 0xFF) shl 8)
        val available = (raw.size - 2) / 12
        val entries = minOf(count, available)
        return (0 until entries).mapNotNull { index ->
            val base = 2 + index * 12
            val min = readS32(raw, base)
            val max = readS32(raw, base + 4)
            val res = readS32(raw, base + 8)
            if (min > 0 && max >= min) SampleRateRange(min, max, res) else null
        }
    }

    private fun readS32(raw: ByteArray, offset: Int): Int =
        (raw[offset].toInt() and 0xFF) or
            ((raw[offset + 1].toInt() and 0xFF) shl 8) or
            ((raw[offset + 2].toInt() and 0xFF) shl 16) or
            (raw[offset + 3].toInt() shl 24)
}
