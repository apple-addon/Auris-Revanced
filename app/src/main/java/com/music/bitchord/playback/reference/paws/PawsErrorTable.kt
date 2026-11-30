package com.music.bitchord.playback.reference.paws

/**
 * Exact error texts for the PAWS PCM bridge and the offline renderer harness.
 *
 * Codes -1/-2/-6 are returned by the native bridge (paws_pcm_bridge.cpp);
 * -30/-31/-40/-50 are harness codes from [PawsOfflineRenderer]. Every code maps
 * to one fixed string so logs and tests can assert on exact text.
 */
object PawsErrorTable {
    const val ERR_NATIVE_GENERIC = -1
    const val ERR_NO_BUFFER_OR_DATA = -2
    const val ERR_OUTPUT_COPY_OR_FRAME = -6
    const val ERR_WAV_INVALID = -30
    const val ERR_CONFIG_MISMATCH = -31
    const val ERR_OUTPUT_STALL = -40
    const val ERR_GENERATION_FENCED = -50

    /** Exactly the seven documented codes. */
    val KNOWN_CODES: Set<Int> = setOf(
        ERR_NATIVE_GENERIC,
        ERR_NO_BUFFER_OR_DATA,
        ERR_OUTPUT_COPY_OR_FRAME,
        ERR_WAV_INVALID,
        ERR_CONFIG_MISMATCH,
        ERR_OUTPUT_STALL,
        ERR_GENERATION_FENCED,
    )

    fun text(code: Int): String = when (code) {
        0 -> "OK"
        ERR_NATIVE_GENERIC -> "PAWS native error -1: generic failure"
        ERR_NO_BUFFER_OR_DATA -> "PAWS native error -2: null buffer or no data"
        ERR_OUTPUT_COPY_OR_FRAME -> "PAWS native error -6: output copy failed or not a whole frame"
        ERR_WAV_INVALID -> "PAWS offline error -30: invalid or truncated WAV"
        ERR_CONFIG_MISMATCH -> "PAWS offline error -31: WAV does not match render config"
        ERR_OUTPUT_STALL -> "PAWS offline error -40: output stalled; xrun limit exceeded"
        ERR_GENERATION_FENCED -> "PAWS offline error -50: stale generation fenced out"
        else -> "PAWS unknown error $code"
    }
}
