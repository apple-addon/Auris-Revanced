package com.music.bitchord.data.settings

import com.music.bitchord.playback.audio.drivers.OutputDriver
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The one-way legacy -> 2-mode migration mapping
 * ([AppSettings.legacyAudioModeMapping]): old Prefer USB DAC / Bit-Perfect
 * flags land on PURE_BIT_PERFECT, everything else on UNIFIED_MASTER.
 */
class AppSettingsAudioModeMigrationTest {

    @Test
    fun `legacy bit-perfect maps to PURE_BIT_PERFECT`() {
        assertEquals(
            AudioEngineMode.PURE_BIT_PERFECT,
            AppSettings.legacyAudioModeMapping(legacyBitPerfect = true, legacyPreferUsbDac = false, legacyDriver = null),
        )
    }

    @Test
    fun `legacy prefer USB DAC maps to PURE_BIT_PERFECT`() {
        assertEquals(
            AudioEngineMode.PURE_BIT_PERFECT,
            AppSettings.legacyAudioModeMapping(legacyBitPerfect = false, legacyPreferUsbDac = true, legacyDriver = null),
        )
    }

    @Test
    fun `legacy USB exclusive drivers map to PURE_BIT_PERFECT`() {
        for (driver in listOf(OutputDriver.USB_EXCLUSIVE.name, OutputDriver.USB_SYSTEM_BIT_PERFECT.name)) {
            assertEquals(
                AudioEngineMode.PURE_BIT_PERFECT,
                AppSettings.legacyAudioModeMapping(legacyBitPerfect = false, legacyPreferUsbDac = false, legacyDriver = driver),
            )
        }
    }

    @Test
    fun `fresh install defaults to UNIFIED_MASTER`() {
        assertEquals(
            AudioEngineMode.UNIFIED_MASTER,
            AppSettings.legacyAudioModeMapping(legacyBitPerfect = false, legacyPreferUsbDac = false, legacyDriver = null),
        )
    }
}
