package com.music.bitchord.playback.reference.paws

/**
 * Explicit PAWS sink model.
 *
 * [SINK_TAP] is the only implemented mode: PCM is tapped post-DSP, fed through the
 * bridge WAV pipe into the live Pipeline2 graph and read back from output.cc.
 *
 * [SINK_DIRECT] (feeding PAWS as a terminal/direct sink) is deliberately not
 * implemented yet. It must fail explicitly until Phase 2 lands; it is never
 * silently treated as [SINK_TAP].
 */
enum class PawsSinkMode {
    SINK_TAP,
    SINK_DIRECT;

    /** Fails explicitly for every mode that is not implemented. */
    fun requireSupported() {
        if (this != SINK_TAP) {
            throw PawsReferenceException(
                "PAWS $name is explicitly unsupported until Phase 2; " +
                    "only SINK_TAP (post-DSP tap through the WAV pipe) is implemented",
            )
        }
    }

    val isImplemented: Boolean get() = this == SINK_TAP
}
