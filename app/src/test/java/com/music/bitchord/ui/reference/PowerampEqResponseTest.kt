package com.music.bitchord.ui.reference

import org.junit.Assert.assertEquals
import org.junit.Assert.assertTrue
import org.junit.Test

class PowerampEqResponseTest {

    @Test
    fun analysisGridCoversTwentyHertzToTwentyKilohertz() {
        val frequencies = PowerampEqResponse.frequencies(160)
        assertEquals(160, frequencies.size)
        assertEquals(20f, frequencies.first(), 0.01f)
        assertEquals(20_000f, frequencies.last(), 0.01f)
        for (index in 1 until frequencies.size) {
            assertTrue(frequencies[index] > frequencies[index - 1])
        }
        // Log spacing: equal ratios between neighbouring points.
        val ratio = frequencies[1] / frequencies[0]
        assertEquals(ratio, frequencies[80] / frequencies[79], 0.001f)
    }

    @Test
    fun zeroGainPeakingBiquadIsFlat() {
        val band = PowerampEqBand(frequencyHz = 1_000f, gainDb = 0f, q = 1f)
        listOf(20f, 100f, 1_000f, 5_000f, 20_000f).forEach { frequency ->
            assertEquals(0f, PowerampEqResponse.bandMagnitudeDb(band, frequency), 0.001f)
        }
    }

    @Test
    fun peakingBiquadReachesItsGainAtCenterAndRollsOff() {
        val band = PowerampEqBand(frequencyHz = 1_000f, gainDb = 6f, q = 1f)
        assertEquals(6f, PowerampEqResponse.bandMagnitudeDb(band, 1_000f), 0.05f)
        assertTrue(PowerampEqResponse.bandMagnitudeDb(band, 20f) < 2f)
        assertTrue(PowerampEqResponse.bandMagnitudeDb(band, 20_000f) < 2f)
    }

    @Test
    fun qChangesBandwidthVisibly() {
        val wide = PowerampEqBand(frequencyHz = 1_000f, gainDb = 6f, q = 0.5f)
        val narrow = wide.copy(q = 8f)
        val wideAt500 = PowerampEqResponse.bandMagnitudeDb(wide, 500f)
        val narrowAt500 = PowerampEqResponse.bandMagnitudeDb(narrow, 500f)
        assertTrue("wide=$wideAt500 narrow=$narrowAt500", wideAt500 > narrowAt500 + 1f)
        // The Q=8 centre still hits the requested gain.
        assertEquals(6f, PowerampEqResponse.bandMagnitudeDb(narrow, 1_000f), 0.1f)
    }

    @Test
    fun shelfAndPassFilterShapesAreRealFilters() {
        val highShelf = PowerampEqBand(
            frequencyHz = 1_000f,
            gainDb = 6f,
            q = 0.707f,
            shape = PowerampFilterShape.HIGH_SHELF,
        )
        assertEquals(6f, PowerampEqResponse.bandMagnitudeDb(highShelf, 20_000f), 0.5f)
        assertEquals(0f, PowerampEqResponse.bandMagnitudeDb(highShelf, 20f), 0.5f)

        val lowShelf = highShelf.copy(shape = PowerampFilterShape.LOW_SHELF)
        assertEquals(6f, PowerampEqResponse.bandMagnitudeDb(lowShelf, 20f), 0.5f)
        assertEquals(0f, PowerampEqResponse.bandMagnitudeDb(lowShelf, 20_000f), 0.5f)

        val lowPass = PowerampEqBand(
            frequencyHz = 1_000f,
            gainDb = 0f,
            q = 0.707f,
            shape = PowerampFilterShape.LOW_PASS,
        )
        assertEquals(0f, PowerampEqResponse.bandMagnitudeDb(lowPass, 20f), 0.5f)
        assertTrue(PowerampEqResponse.bandMagnitudeDb(lowPass, 20_000f) < -20f)

        val highPass = lowPass.copy(shape = PowerampFilterShape.HIGH_PASS)
        assertEquals(0f, PowerampEqResponse.bandMagnitudeDb(highPass, 20_000f), 0.5f)
        assertTrue(PowerampEqResponse.bandMagnitudeDb(highPass, 20f) < -20f)

        val bandPass = lowPass.copy(shape = PowerampFilterShape.BAND_PASS, q = 2f)
        assertTrue(PowerampEqResponse.bandMagnitudeDb(bandPass, 40f) < -10f)
        assertEquals(0f, PowerampEqResponse.bandMagnitudeDb(bandPass, 1_000f), 0.01f)
    }

    @Test
    fun compositeResponseIsTheDbSumOfItsBandsPlusPreamp() {
        val bands = listOf(
            PowerampEqBand(80f, gainDb = 4f, q = 1.2f),
            PowerampEqBand(1_000f, gainDb = -3f, q = 2f),
            PowerampEqBand(6_000f, gainDb = 5f, q = 1f, shape = PowerampFilterShape.HIGH_SHELF),
            PowerampEqBand(400f, gainDb = 9f, q = 1f, enabled = false),
        )
        val frequencies = PowerampEqResponse.frequencies(64)
        val composite = PowerampEqResponse.bandsResponseDb(bands, frequencies, preampDb = 2f)
        frequencies.forEachIndexed { index, frequency ->
            val expected = bands.filter { it.enabled }
                .sumOf { PowerampEqResponse.bandMagnitudeDb(it, frequency).toDouble() }
                .toFloat() + 2f
            assertEquals("at $frequency Hz", expected, composite[index], 0.01f)
        }
    }

    @Test
    fun stateResponseReactsToGainQAndShape() {
        val flat = PowerampEqState()
        val boosted = flat.copy(
            bands = flat.bands.mapIndexed { index, band ->
                if (index == 5) band.copy(gainDb = 6f, q = 4f, shape = PowerampFilterShape.PEAK)
                else band
            },
        )
        val flatResponse = PowerampEqResponse.stateResponseDb(flat)
        val boostedResponse = PowerampEqResponse.stateResponseDb(boosted)
        val at1k = PowerampEqResponse.frequencies().indexOfFirst { it >= 1_000f }
        assertTrue(boostedResponse[at1k] > flatResponse[at1k] + 3f)

        val reshaped = boosted.copy(
            bands = boosted.bands.mapIndexed { index, band ->
                if (index == 5) band.copy(shape = PowerampFilterShape.HIGH_PASS) else band
            },
        )
        val reshapedResponse = PowerampEqResponse.stateResponseDb(reshaped)
        val shapeDifference = reshapedResponse.indices.maxOf {
            kotlin.math.abs(reshapedResponse[it] - boostedResponse[it])
        }
        assertTrue("shape must change the curve, max diff $shapeDifference", shapeDifference > 1f)

        val requed = boosted.copy(
            bands = boosted.bands.mapIndexed { index, band ->
                if (index == 5) band.copy(q = 0.5f) else band
            },
        )
        val requedResponse = PowerampEqResponse.stateResponseDb(requed)
        val qDifference = requedResponse.indices.maxOf {
            kotlin.math.abs(requedResponse[it] - boostedResponse[it])
        }
        assertTrue("Q must change the curve, max diff $qDifference", qDifference > 0.5f)
    }

    @Test
    fun previewBandsUseTheClassicTenBandGridOrALogGrid() {
        val tenGains = listOf(1f, 0f, -2f, 0f, 3f, 0f, 0f, -1f, 0f, 2f)
        val tenBands = PowerampEqDefaults.previewBands(tenGains)
        assertEquals(10, tenBands.size)
        assertEquals(PowerampEqDefaults.frequenciesHz, tenBands.map { it.frequencyHz })
        assertEquals(tenGains, tenBands.map { it.gainDb })
        assertEquals(PowerampEqDefaults.previewQ(10), tenBands.first().q, 0.001f)

        val thirtyTwo = PowerampEqDefaults.previewBands(List(32) { 1f })
        assertEquals(32, thirtyTwo.size)
        assertEquals(20f, thirtyTwo.first().frequencyHz, 0.01f)
        assertEquals(20_000f, thirtyTwo.last().frequencyHz, 0.01f)
        assertEquals(1f, thirtyTwo.maxOf { it.gainDb }, 0.001f)
        // A real composite curve, not a flat line: 1 dB peaking bands lift the response.
        val response = PowerampEqResponse.previewResponseDb(thirtyTwo)
        assertTrue(response.min() < 1f)
        assertTrue(response.max() > 1.5f)
    }

    @Test
    fun disabledBandsContributeNothing() {
        val frequencies = PowerampEqResponse.frequencies(32)
        val enabled = PowerampEqBand(500f, gainDb = 9f, q = 2f)
        val one = PowerampEqResponse.bandsResponseDb(listOf(enabled), frequencies)
        val none = PowerampEqResponse.bandsResponseDb(
            listOf(enabled.copy(enabled = false)),
            frequencies,
        )
        none.forEach { assertEquals(0f, it, 0.0001f) }
        assertTrue(one.any { it > 1f })
    }

    @Test
    fun preampIsAConstantOffset() {
        val bands = listOf(PowerampEqBand(1_000f, gainDb = 3f, q = 1f))
        val frequencies = PowerampEqResponse.frequencies(48)
        val without = PowerampEqResponse.bandsResponseDb(bands, frequencies)
        val with = PowerampEqResponse.bandsResponseDb(bands, frequencies, preampDb = -6f)
        without.forEachIndexed { index, value ->
            assertEquals(value - 6f, with[index], 0.001f)
        }
    }
}
