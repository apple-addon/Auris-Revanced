package com.music.bitchord.data.settings

import org.junit.Assert.assertEquals
import org.junit.Assert.assertFalse
import org.junit.Assert.assertTrue
import org.junit.Test

/**
 * AudioEngineMode is the single persisted source of truth. These tests pin the
 * PURE_BIT_PERFECT effective state and prove it is produced identically on
 * hub reopen, track change and process recreation — i.e. from the persisted
 * mode alone, never re-derived from EQ/PEQ/loudness/Perfect-Bit-Perfect flags.
 */
class AudioModePolicyTest {

    @Test
    fun `pure mode atomically bypasses DSP, forces loudness off and follow-track on`() {
        val effective = AudioModePolicy.effective(
            mode = AudioEngineMode.PURE_BIT_PERFECT,
            topology = UnifiedMasterTopology.CASCADE,
            loudnessSetting = true, // stale preference must not win
            followTrackSetting = false, // stale preference must not win
        )
        assertTrue(effective.dspBypassed)
        assertFalse(effective.loudnessNormalizationEnabled)
        assertTrue(effective.followTrackSampleRate)
        assertTrue(effective.duckBecomesPause)
        assertFalse(effective.qualityOptionsActive)
        assertTrue(effective.bitPerfectLegacy)
        assertEquals(ReferenceEngineMode.BIT_PERFECT, effective.referenceEngineMode)
    }

    @Test
    fun `hub reopen derives the same pure state from the persisted mode`() {
        val first = AudioModePolicy.effective(
            AudioEngineMode.PURE_BIT_PERFECT,
            UnifiedMasterTopology.PAWS_ONLY,
            loudnessSetting = false,
            followTrackSetting = true,
        )
        // Reopen: same persisted mode, but the legacy flags may have been
        // written by other editors in between. They must not change the answer.
        val reopened = AudioModePolicy.effective(
            AudioEngineMode.PURE_BIT_PERFECT,
            UnifiedMasterTopology.PAWS_ONLY,
            loudnessSetting = true,
            followTrackSetting = false,
        )
        assertEquals(first, reopened)
    }

    @Test
    fun `track change cannot flip pure mode back to unified from module flags`() {
        val trackStart = AudioModePolicy.effective(
            AudioEngineMode.PURE_BIT_PERFECT,
            UnifiedMasterTopology.PAWS_ONLY,
            loudnessSetting = true,
            followTrackSetting = false,
        )
        // A track change re-reads the persisted mode; EQ/PEQ/loudness flags on
        // the new track are irrelevant to the mode.
        val nextTrack = AudioModePolicy.effective(
            AudioEngineMode.PURE_BIT_PERFECT,
            UnifiedMasterTopology.PAWS_ONLY,
            loudnessSetting = true,
            followTrackSetting = false,
        )
        assertTrue(nextTrack.dspBypassed)
        assertEquals(trackStart, nextTrack)
    }

    @Test
    fun `process recreation only needs the persisted mode`() {
        // Simulate a fresh process: no legacy flags are consulted at all.
        val recreated = AudioModePolicy.effective(
            mode = AudioEngineMode.PURE_BIT_PERFECT,
            topology = UnifiedMasterTopology.PAWS_ONLY,
            loudnessSetting = true,
            followTrackSetting = false,
        )
        assertEquals(
            AudioModePolicy.Effective(
                dspBypassed = true,
                loudnessNormalizationEnabled = false,
                followTrackSampleRate = true,
                duckBecomesPause = true,
                qualityOptionsActive = false,
                bitPerfectLegacy = true,
                referenceEngineMode = ReferenceEngineMode.BIT_PERFECT,
            ),
            recreated,
        )
    }

    @Test
    fun `unified master keeps the listener's loudness and follow-track choices`() {
        val on = AudioModePolicy.effective(
            AudioEngineMode.UNIFIED_MASTER,
            UnifiedMasterTopology.PAWS_ONLY,
            loudnessSetting = true,
            followTrackSetting = true,
        )
        assertFalse(on.dspBypassed)
        assertTrue(on.loudnessNormalizationEnabled)
        assertTrue(on.followTrackSampleRate)
        assertFalse(on.duckBecomesPause)
        assertTrue(on.qualityOptionsActive)

        val off = AudioModePolicy.effective(
            AudioEngineMode.UNIFIED_MASTER,
            UnifiedMasterTopology.HIBY_ONLY,
            loudnessSetting = false,
            followTrackSetting = false,
        )
        assertFalse(off.loudnessNormalizationEnabled)
        assertFalse(off.followTrackSampleRate)
        assertEquals(ReferenceEngineMode.HIBY, off.referenceEngineMode)
    }

    @Test
    fun `schema and legacy reference modes map both ways`() {
        for (topology in UnifiedMasterTopology.entries) {
            assertEquals(
                topology,
                AudioModePolicy.topologyFor(AudioModePolicy.referenceEngineModeFor(topology)),
            )
        }
        assertEquals(UnifiedMasterTopology.PAWS_ONLY, AudioModePolicy.topologyFor(ReferenceEngineMode.BIT_PERFECT))
    }
}
