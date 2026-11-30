package com.music.bitchord.playback.reference.paws

/**
 * PCM format policy for the PAWS bridge WAV pipe.
 *
 * The pipe into the live Pipeline2 graph supports exactly [PawsAbi.PCM_FLOAT32] and
 * [PawsAbi.PCM_S32]. The output.cc side accepts S32/S24/Float32
 * ([PawsAbi.CC_SUPPORTED_PCM_FORMATS]), but S24 is not a pipe format here. PCM_FLOAT64
 * and raw DSD are explicitly unsupported in the WAV pipe and must fail loudly, never
 * be silently coerced.
 */
object PawsPcmPipeFormat {
    /** Formats the WAV pipe carries into the PAWS graph. */
    val WAV_PIPE_FORMATS: Set<Int> = setOf(PawsAbi.PCM_FLOAT32, PawsAbi.PCM_S32)

    /** Fails explicitly for any format the WAV pipe does not carry. */
    fun requireWavPipeFormat(format: Int) {
        when (format) {
            PawsAbi.PCM_FLOAT32, PawsAbi.PCM_S32 -> Unit
            PawsAbi.PCM_FLOAT64 -> throw PawsReferenceException(
                "PCM_FLOAT64 is explicitly unsupported in the PAWS WAV pipe: output.cc " +
                    "rejects Float64 (ccAcceptsFloat64=false); the 64-bit pipeline stays UNRESOLVED",
            )
            else -> throw PawsReferenceException(
                "PAWS WAV pipe supports only PCM_FLOAT32 and PCM_S32 (raw DSD and format " +
                    "$format are explicitly unsupported); output.cc itself accepts " +
                    "S32/S24/Float32 only",
            )
        }
    }

    /** Whole-frame byte size for [channels] channels of [format]; 0 when unsupported. */
    fun frameBytes(format: Int, channels: Int): Int {
        if (channels <= 0) return 0
        val perSample = PawsAbi.bytesPerSample(format)
        if (perSample <= 0) return 0
        return channels * perSample
    }

    /**
     * WAV `audioFormat` tag for the streaming header: 3 (IEEE float) for Float32,
     * 1 (PCM integer) for S32/S24/S16 — the exact rule recorded in the native audit.
     */
    fun wavAudioFormatTag(format: Int): Int = when (format) {
        PawsAbi.PCM_FLOAT32 -> 3
        PawsAbi.PCM_S32, PawsAbi.PCM_S24_PACKED, PawsAbi.PCM_S16 -> 1
        else -> throw PawsReferenceException("No WAV audioFormat tag for PAWS pipe format $format")
    }

    fun name(format: Int): String = when (format) {
        PawsAbi.PCM_FLOAT32 -> "PCM_FLOAT32"
        PawsAbi.PCM_S32 -> "PCM_S32"
        PawsAbi.PCM_FLOAT64 -> "PCM_FLOAT64"
        PawsAbi.PCM_S24_PACKED -> "PCM_S24_PACKED"
        PawsAbi.PCM_S16 -> "PCM_S16"
        PawsAbi.PCM_U8 -> "PCM_U8"
        else -> "PCM_$format"
    }
}
