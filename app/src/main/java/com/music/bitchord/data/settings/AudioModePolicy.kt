package com.music.bitchord.data.settings

/**
 * Effective audio behaviour derived from the single persisted source of
 * truth, [AudioEngineMode].
 *
 * PURE_BIT_PERFECT is not a "suggestion" the rest of the app may re-derive
 * from EQ/PEQ/loudness/Perfect-Bit-Perfect flags: it atomically implies
 * DSP bypass, loudness normalization OFF, Follow Track Sample Rate ON and
 * audio-focus duck -> pause. Everything here is pure so the same answer is
 * produced on hub reopen, track change and process recreation.
 */
object AudioModePolicy {

    /** Effective, derived state for the whole runtime (never persisted itself). */
    data class Effective(
        val dspBypassed: Boolean,
        val loudnessNormalizationEnabled: Boolean,
        val followTrackSampleRate: Boolean,
        val duckBecomesPause: Boolean,
        val qualityOptionsActive: Boolean,
        val bitPerfectLegacy: Boolean,
        val referenceEngineMode: ReferenceEngineMode,
    )

    fun effective(
        mode: AudioEngineMode,
        topology: UnifiedMasterTopology,
        loudnessSetting: Boolean,
        followTrackSetting: Boolean,
    ): Effective = when (mode) {
        AudioEngineMode.PURE_BIT_PERFECT -> Effective(
            dspBypassed = true,
            loudnessNormalizationEnabled = false,
            followTrackSampleRate = true,
            duckBecomesPause = true,
            qualityOptionsActive = false,
            bitPerfectLegacy = true,
            referenceEngineMode = ReferenceEngineMode.BIT_PERFECT,
        )
        AudioEngineMode.UNIFIED_MASTER -> Effective(
            dspBypassed = false,
            loudnessNormalizationEnabled = loudnessSetting,
            followTrackSampleRate = followTrackSetting,
            duckBecomesPause = false,
            qualityOptionsActive = true,
            bitPerfectLegacy = false,
            referenceEngineMode = referenceEngineModeFor(topology),
        )
    }

    fun referenceEngineModeFor(topology: UnifiedMasterTopology): ReferenceEngineMode = when (topology) {
        UnifiedMasterTopology.PAWS_ONLY -> ReferenceEngineMode.POWERAMP
        UnifiedMasterTopology.HIBY_ONLY -> ReferenceEngineMode.HIBY
        UnifiedMasterTopology.CASCADE -> ReferenceEngineMode.HYBRID
    }

    fun topologyFor(referenceEngineMode: ReferenceEngineMode): UnifiedMasterTopology = when (referenceEngineMode) {
        ReferenceEngineMode.POWERAMP -> UnifiedMasterTopology.PAWS_ONLY
        ReferenceEngineMode.HIBY -> UnifiedMasterTopology.HIBY_ONLY
        ReferenceEngineMode.HYBRID -> UnifiedMasterTopology.CASCADE
        ReferenceEngineMode.BIT_PERFECT -> UnifiedMasterTopology.PAWS_ONLY
    }

    /** What the 2-mode schema implies for the legacy Quality Options gate readers. */
    fun qualityOptionsFor(mode: AudioEngineMode): Boolean = mode == AudioEngineMode.UNIFIED_MASTER

    /** What the 2-mode schema implies for the legacy Bit-Perfect readers. */
    fun bitPerfectFor(mode: AudioEngineMode): Boolean = mode == AudioEngineMode.PURE_BIT_PERFECT
}
