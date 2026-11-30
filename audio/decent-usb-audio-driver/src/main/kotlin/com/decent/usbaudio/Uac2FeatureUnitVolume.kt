package com.decent.usbaudio

import kotlin.math.abs
import kotlin.math.roundToInt

/**
 * UAC2 Feature Unit hardware volume over a [ControlTransferPort].
 *
 * The PCM payload stays bit-identical at any level — the DAC's analog/digital
 * stage does the attenuation. Range discovery uses UAC2 GET_RANGE (0x02) and
 * falls back to UAC1 GET_MIN/GET_MAX/GET_RES (0x82/0x83/0x84). The levels the
 * DAC already had are recorded on attach and can be restored on release:
 * the app offsets them, it never replaces them.
 *
 * Attach fails closed: a control whose SET_CUR does not change GET_CUR is
 * not hardware volume, and this class refuses to claim it.
 */
class Uac2FeatureUnitVolume(
    private val port: ControlTransferPort,
    private val controlInterfaceId: Int = 0,
    private val timeoutMs: Int = 80,
) {
    data class Range(val minRaw: Int, val maxRaw: Int, val resRaw: Int)

    var available: Boolean = false
        private set

    var featureUnitId: Int = 0
        private set

    var channels: IntArray = intArrayOf()
        private set

    var range: Range = Range(DEFAULT_MIN_RAW, DEFAULT_MAX_RAW, DEFAULT_RES_RAW)
        private set

    /** What each channel was set to before the app wrote anything (raw units). */
    private val channelOriginals = mutableMapOf<Int, Int>()

    private fun ByteArray.u8(i: Int): Int = this[i].toInt() and 0xFF
    private fun ByteArray.s16(i: Int): Int =
        (u8(i) or (u8(i + 1) shl 8)).toShort().toInt()

    /** Discover Feature Unit IDs from raw descriptors, playback path first. */
    fun featureUnitIds(rawDescriptors: ByteArray): List<Int> {
        val featureUnits = mutableListOf<Int>()
        val outputTerminals = mutableListOf<Pair<Int, Int>>()
        val unitSources = mutableMapOf<Int, Int>()
        var i = 0
        var inAudioControl = false
        while (i + 1 < rawDescriptors.size) {
            val len = rawDescriptors.u8(i)
            if (len < 2 || i + len > rawDescriptors.size) break
            when (rawDescriptors.u8(i + 1)) {
                0x04 -> if (len >= 9) {
                    inAudioControl = rawDescriptors.u8(i + 5) == 1 && rawDescriptors.u8(i + 6) == 1
                }
                0x24 -> if (inAudioControl && len >= 4) {
                    when (rawDescriptors.u8(i + 2)) {
                        0x06 -> { // FEATURE_UNIT
                            val id = rawDescriptors.u8(i + 3)
                            featureUnits += id
                            if (len >= 5) unitSources[id] = rawDescriptors.u8(i + 4)
                        }
                        0x03 -> if (len >= 8) { // OUTPUT_TERMINAL
                            val termType = rawDescriptors.u8(i + 4) or (rawDescriptors.u8(i + 5) shl 8)
                            outputTerminals += (termType to rawDescriptors.u8(i + 7))
                        }
                        else -> if (len >= 5) unitSources[rawDescriptors.u8(i + 3)] = rawDescriptors.u8(i + 4)
                    }
                }
            }
            i += len
        }
        val playbackFus = mutableListOf<Int>()
        for ((termType, srcId) in outputTerminals) {
            if ((termType and 0xFF00) == 0x0300) {
                var curr = srcId
                val visited = mutableSetOf<Int>()
                while (curr in unitSources && visited.add(curr)) {
                    if (curr in featureUnits) { playbackFus += curr; break }
                    curr = unitSources[curr] ?: break
                }
                if (srcId in featureUnits && srcId !in playbackFus) playbackFus += srcId
            }
        }
        return (playbackFus + featureUnits).distinct()
    }

    /**
     * Find a writable Feature Unit, read its range, and record the DAC's own
     * levels. Returns false when no usable hardware volume exists — the caller
     * must then software-scale instead of pretending.
     */
    fun attach(rawDescriptors: ByteArray): Boolean {
        available = false
        val ids = featureUnitIds(rawDescriptors).ifEmpty { FALLBACK_UNIT_IDS.toList() }
        for (id in ids.distinct()) {
            val found = discoverChannels(id)
            if (found.isEmpty()) continue
            range = queryRange(id, found)
            val verified = verifyWritableChannels(id, found)
            if (verified.isEmpty()) continue
            featureUnitId = id
            channels = verified
            available = true
            return true
        }
        return false
    }

    private fun discoverChannels(unitId: Int): IntArray {
        channelOriginals.clear()
        val found = mutableListOf<Int>()
        for (ch in CHANNELS_TO_TRY) {
            val original = readVolume(unitId, ch)
            if (original != null) {
                channelOriginals[ch] = original
                found += ch
                continue
            }
            if (writeVolume(unitId, ch, range.maxRaw)) {
                channelOriginals[ch] = range.maxRaw
                found += ch
            }
        }
        return found.toIntArray()
    }

    private fun queryRange(unitId: Int, found: IntArray): Range {
        for (ch in found) {
            readUac2Range(unitId, ch)?.let { return it }
            readUac1Range(unitId, ch)?.let { return it }
        }
        return Range(DEFAULT_MIN_RAW, DEFAULT_MAX_RAW, DEFAULT_RES_RAW)
    }

    /** UAC2 GET_RANGE (0x02): wNumSubRanges + N × [min, max, res] (2 B each). */
    private fun readUac2Range(unitId: Int, channel: Int): Range? {
        val buf = ByteArray(64)
        val ret = port.controlTransfer(
            0xA1, 0x02, VOLUME_WVALUE or (channel and 0xFF),
            (unitId shl 8) or controlInterfaceId, buf, timeoutMs,
        )
        if (ret < 8) return null
        val count = buf.u8(0) or (buf.u8(1) shl 8)
        if (count <= 0) return null
        var overallMin = Int.MAX_VALUE
        var overallMax = Int.MIN_VALUE
        var bestRes = DEFAULT_RES_RAW
        val maxEntries = ((ret - 2) / 6).coerceAtMost(count)
        for (idx in 0 until maxEntries) {
            val base = 2 + idx * 6
            overallMin = minOf(overallMin, buf.s16(base))
            overallMax = maxOf(overallMax, buf.s16(base + 2))
            val res = buf.s16(base + 4)
            if (res > 0 && res < bestRes) bestRes = res
        }
        if (overallMin >= overallMax) return null
        return Range(
            overallMin.coerceIn(-32767, -256),
            overallMax.coerceIn(overallMin + 256, 0),
            bestRes.coerceIn(1, 1024),
        )
    }

    /** UAC1 GET_MIN (0x82) / GET_MAX (0x83) / GET_RES (0x84). */
    private fun readUac1Range(unitId: Int, channel: Int): Range? {
        val minVal = readControlShort(unitId, channel, 0x82) ?: return null
        val maxVal = readControlShort(unitId, channel, 0x83) ?: return null
        if (minVal >= maxVal) return null
        val resVal = readControlShort(unitId, channel, 0x84)?.takeIf { it > 0 } ?: DEFAULT_RES_RAW
        return Range(
            minVal.coerceIn(-32767, -256),
            maxVal.coerceIn(minVal + 256, 0),
            resVal.coerceIn(1, 1024),
        )
    }

    private fun readControlShort(unitId: Int, channel: Int, request: Int): Int? {
        val data = ByteArray(2)
        val ret = port.controlTransfer(
            0xA1, request, VOLUME_WVALUE or (channel and 0xFF),
            (unitId shl 8) or controlInterfaceId, data, timeoutMs,
        )
        return if (ret >= 2) data.s16(0) else null
    }

    private fun verifyWritableChannels(unitId: Int, found: IntArray): IntArray {
        if (0 in found && verifyChannelWritable(unitId, 0)) {
            // Master channel drives the cluster; leave the DAC's own per-
            // channel trims exactly where they were.
            for (ch in intArrayOf(1, 2)) {
                if (ch in found) channelOriginals[ch]?.let { writeVolume(unitId, ch, it) }
            }
            return intArrayOf(0)
        }
        if (1 in found && 2 in found &&
            verifyChannelWritable(unitId, 1) && verifyChannelWritable(unitId, 2)
        ) {
            return intArrayOf(1, 2)
        }
        return intArrayOf()
    }

    private fun verifyChannelWritable(unitId: Int, channel: Int): Boolean {
        val original = readVolume(unitId, channel)
        val step = range.resRaw.coerceAtLeast(256)
        val candidate = (range.maxRaw - 12 * step).coerceIn(range.minRaw, range.maxRaw - step)
        val test = if (original != null && abs(original - candidate) >= step) candidate
        else (range.minRaw + 2 * step).coerceIn(range.minRaw, range.maxRaw)
        if (!writeVolume(unitId, channel, test)) return false
        val updated = readVolume(unitId, channel)
        val restored = if (original != null) writeVolume(unitId, channel, original)
        else writeVolume(unitId, channel, range.maxRaw)
        return (updated != null && updated != original) || restored
    }

    fun readVolume(unitId: Int, channel: Int): Int? {
        val data = ByteArray(2)
        for (request in intArrayOf(0x01, 0x81)) {
            val ret = port.controlTransfer(
                0xA1, request, VOLUME_WVALUE or (channel and 0xFF),
                (unitId shl 8) or controlInterfaceId, data, timeoutMs,
            )
            if (ret >= 2) return data.s16(0)
        }
        return null
    }

    fun writeVolume(unitId: Int, channel: Int, coded: Int): Boolean {
        val data = ByteArray(2)
        data[0] = (coded and 0xFF).toByte()
        data[1] = ((coded shr 8) and 0xFF).toByte()
        val ret = port.controlTransfer(
            0x21, 0x01, VOLUME_WVALUE or (channel and 0xFF),
            (unitId shl 8) or controlInterfaceId, data, timeoutMs,
        )
        return ret >= 0
    }

    /** Absolute level in dB, aligned to the DAC's resolution. */
    fun setDb(db: Double): Boolean {
        if (!available || featureUnitId == 0) return false
        val coded = encodedDb(db, range.minRaw, range.maxRaw, range.resRaw)
        var ok = false
        for (channel in channels) ok = writeVolume(featureUnitId, channel, coded) || ok
        return ok
    }

    /**
     * The listener's slider as an offset from the DAC's own level — never an
     * absolute level. [offsetDb] is added to what the DAC was set to on
     * attach, so the DAC's knob stays where the listener put it.
     */
    fun setOffsetDb(offsetDb: Double): Boolean {
        val channel = channels.firstOrNull() ?: return false
        val base = channelOriginals[channel] ?: return false
        if (base == MUTE_RAW) return false
        return setDb(base / 256.0 + offsetDb)
    }

    /** The DAC's own level in dB before the app touched anything, if known. */
    fun originalDb(): Double? {
        val channel = channels.firstOrNull() ?: return null
        val raw = channelOriginals[channel] ?: return null
        if (raw == MUTE_RAW) return null
        return raw / 256.0
    }

    fun currentDb(): Double? {
        if (!available || featureUnitId == 0 || channels.isEmpty()) return null
        val raw = readVolume(featureUnitId, channels.first()) ?: return null
        if (raw == MUTE_RAW) return null
        return raw / 256.0
    }

    fun minDb(): Double = range.minRaw / 256.0
    fun maxDb(): Double = range.maxRaw / 256.0
    fun resolutionDb(): Double = (range.resRaw / 256.0).coerceAtLeast(0.05)

    /** Put the DAC's own levels back. Call on release of the exclusive path. */
    fun restoreOriginals(): Boolean {
        if (featureUnitId == 0) return false
        var ok = false
        for ((channel, raw) in channelOriginals) {
            ok = writeVolume(featureUnitId, channel, raw) || ok
        }
        return ok
    }

    companion object {
        const val VOLUME_WVALUE = 0x0200
        const val MUTE_RAW = -32768
        const val DEFAULT_MIN_RAW = -15872 // -62.0 dB in 1/256 dB units
        const val DEFAULT_MAX_RAW = 0      // 0.0 dB
        const val DEFAULT_RES_RAW = 256    // 1.0 dB
        val CHANNELS_TO_TRY = intArrayOf(0, 1, 2)
        val FALLBACK_UNIT_IDS = intArrayOf(0x02, 0x03, 0x04, 0x05, 0x06, 0x07, 0x08, 0x09, 0x0A)

        /** Raw value for an absolute level in dB, aligned to the DAC's step. */
        fun encodedDb(db: Double, minRaw: Int = DEFAULT_MIN_RAW, maxRaw: Int = DEFAULT_MAX_RAW, resRaw: Int = DEFAULT_RES_RAW): Int {
            val rawTarget = (db.coerceIn(minRaw / 256.0, maxRaw / 256.0) * 256.0).roundToInt()
            val step = resRaw.coerceAtLeast(1)
            val aligned = if (step > 1) minRaw + ((rawTarget - minRaw + step / 2) / step) * step
            else rawTarget
            return aligned.coerceIn(minRaw, maxRaw)
        }
    }
}
