package com.music.bitchord.data.settings

import com.music.bitchord.playback.audio.drivers.OutputDriver
import org.junit.Assert.assertEquals
import org.junit.Test

/**
 * The one-way legacy -> 2-mode migration mapping
 * ([AppSettings.legacyAudioModeMapping]): old Prefer USB DAC / Bit-Perfect
 * flags land on PURE_BIT_PERFECT, old Quality Options installs land on
 * UNIFIED_MASTER with the topology their reference engine named.
 */
class AppSettingsAudioModeMigrationTest {

    @Test
    fun `legacy bit-perfect maps to PURE_BIT_PERFECT`() {
        val (mode, _) = AppSettings.legacyAudioModeMapping(
            legacyBitPerfect = true,
            legacyPreferUsbDac = false,
            legacyDriver = null,
            legacyQualityOptions = false,
            legacyReferenceMode = null,
        )
        assertEquals(AudioEngineMode.PURE_BIT_PERFECT, mode)
    }

    @Test
    fun `legacy prefer USB DAC maps to PURE_BIT_PERFECT`() {
        val (mode, _) = AppSettings.legacyAudioModeMapping(
            legacyBitPerfect = false,
            legacyPreferUsbDac = true,
            legacyDriver = null,
            legacyQualityOptions = false,
            legacyReferenceMode = null,
        )
        assertEquals(AudioEngineMode.PURE_BIT_PERFECT, mode)
    }

    @Test
    fun `legacy USB exclusive drivers map to PURE_BIT_PERFECT`() {
        for (driver in listOf(OutputDriver.USB_EXCLUSIVE.name, OutputDriver.USB_SYSTEM_BIT_PERFECT.name)) {
            val (mode, _) = AppSettings.legacyAudioModeMapping(
                legacyBitPerfect = false,
                legacyPreferUsbDac = false,
                legacyDriver = driver,
                legacyQualityOptions = true,
                legacyReferenceMode = ReferenceEngineMode.POWERAMP.name,
            )
            assertEquals(AudioEngineMode.PURE_BIT_PERFECT, mode)
        }
    }

    @Test
    fun `legacy quality options maps to UNIFIED_MASTER with the engine topology`() {
        val paws = AppSettings.legacyAudioModeMapping(false, false, null, true, ReferenceEngineMode.POWERAMP.name)
        assertEquals(AudioEngineMode.UNIFIED_MASTER to UnifiedMasterTopology.PAWS_ONLY, paws)
        val hiby = AppSettings.legacyAudioModeMapping(false, false, null, true, ReferenceEngineMode.HIBY.name)
        assertEquals(AudioEngineMode.UNIFIED_MASTER to UnifiedMasterTopology.HIBY_ONLY, hiby)
        val hybrid = AppSettings.legacyAudioModeMapping(false, false, null, true, ReferenceEngineMode.HYBRID.name)
        assertEquals(AudioEngineMode.UNIFIED_MASTER to UnifiedMasterTopology.CASCADE, hybrid)
    }

    @Test
    fun `fresh install defaults to UNIFIED_MASTER PAWS_ONLY`() {
        assertEquals(
            AudioEngineMode.UNIFIED_MASTER to UnifiedMasterTopology.PAWS_ONLY,
            AppSettings.legacyAudioModeMapping(false, false, null, false, null),
        )
    }

    @Test
    fun `quality off ignores the legacy engine name`() {
        assertEquals(
            AudioEngineMode.UNIFIED_MASTER to UnifiedMasterTopology.PAWS_ONLY,
            AppSettings.legacyAudioModeMapping(false, false, null, false, ReferenceEngineMode.HIBY.name),
        )
    }
}
