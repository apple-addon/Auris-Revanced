package com.music.bitchord.playback.reference.paws

import com.music.bitchord.playback.reference.ReferenceNativeBridge
import java.nio.ByteBuffer

/**
 * Kotlin-side view of the Phase-3 PAWS bridge API. The `external` declarations live in
 * `ReferenceNativeBridge` and the implementation in `paws_pcm_bridge.cpp`; both are owned
 * by the bridge agent and are not edited here. Callers go through [PawsBridgeApi.backend]
 * so unit tests can substitute a fake; production uses [NativeBridgeBackend], which calls
 * the real JNI entry points directly:
 *
 *  - nativePawsPrepareTap(path, sha)            -> 0 on success, negative error code
 *  - nativePawsOpenInput(rate, ch, pcmFormat)   -> 0 on success, negative error code
 *  - nativePawsCurrentGeneration()              -> current generation token
 *  - nativePawsWriteInput(buf, off, len, gen)   -> bytes accepted, negative error code
 *  - nativePawsPrepareOutput(gen, frameBytes)   -> 0 on success, negative error code
 *  - nativePawsReadOutput(gen, ref, fb, dst)    -> bytes read (whole frames), negative code
 *  - nativePawsClose(gen)                       -> closes only the matching generation
 *  - nativePawsErrorText(code)                  -> exact text for a bridge error code
 */
internal interface PawsBridgeBackend {
    fun prepareTap(path: String, sha256: String)
    fun openInput(sampleRate: Int, channels: Int, pcmFormat: Int): Int
    fun currentGeneration(): Long
    fun inputFd(): Int
    fun writeInput(buffer: ByteBuffer, byteOffset: Int, byteCount: Int, generation: Long): Int
    fun prepareOutput(generation: Long, frameBytes: Int): Int
    fun readOutput(generation: Long, nativeRef: Long, frameBytes: Int, destination: ByteBuffer): Int
    fun close(generation: Long)
    fun errorText(code: Int): String
}

internal object PawsBridgeApi {
    /** Required entry-point names of the Phase-3 generation bridge. */
    val REQUIRED_ENTRY_POINTS: List<String> = listOf(
        "nativePawsPrepareTap",
        "nativePawsOpenInput",
        "nativePawsCurrentGeneration",
        "nativePawsInputFd",
        "nativePawsWriteInput",
        "nativePawsPrepareOutput",
        "nativePawsReadOutput",
        "nativePawsClose",
        "nativePawsErrorText",
    )

    @Volatile
    var backend: PawsBridgeBackend = NativeBridgeBackend
}

/** Direct calls into the bridge agent's JNI entry points. No reflection, no fallback. */
internal object NativeBridgeBackend : PawsBridgeBackend {
    override fun prepareTap(path: String, sha256: String) {
        val result = ReferenceNativeBridge.nativePawsPrepareTap(path, sha256)
        check(result >= 0) {
            "nativePawsPrepareTap=$result ${ReferenceNativeBridge.nativePawsErrorText(result)}"
        }
    }

    override fun openInput(sampleRate: Int, channels: Int, pcmFormat: Int): Int =
        ReferenceNativeBridge.nativePawsOpenInput(sampleRate, channels, pcmFormat)

    override fun currentGeneration(): Long =
        ReferenceNativeBridge.nativePawsCurrentGeneration()

    override fun inputFd(): Int =
        ReferenceNativeBridge.nativePawsInputFd()

    override fun writeInput(buffer: ByteBuffer, byteOffset: Int, byteCount: Int, generation: Long): Int =
        ReferenceNativeBridge.nativePawsWriteInput(buffer, byteOffset, byteCount, generation)

    override fun prepareOutput(generation: Long, frameBytes: Int): Int =
        ReferenceNativeBridge.nativePawsPrepareOutput(generation, frameBytes)

    override fun readOutput(generation: Long, nativeRef: Long, frameBytes: Int, destination: ByteBuffer): Int =
        ReferenceNativeBridge.nativePawsReadOutput(generation, nativeRef, frameBytes, destination)

    override fun close(generation: Long) =
        ReferenceNativeBridge.nativePawsClose(generation)

    override fun errorText(code: Int): String =
        ReferenceNativeBridge.nativePawsErrorText(code)
}
